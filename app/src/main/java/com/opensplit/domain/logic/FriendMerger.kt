package com.opensplit.domain.logic

import com.opensplit.data.importing.ImportedMember
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.User
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.abs

/**
 * Unifies duplicate friend entries — primarily CSV-imported guest placeholders
 * (`csv-guest:<scope>:<name>`) that share a person's identity with a registered account
 * or another CSV guest — without ever collapsing distinct registered accounts.
 */
object FriendMerger {

    data class MergedEntry(
        val canonicalUser: User,
        val aliasUids: Set<String>,
        val balancesByCurrency: Map<String, Double>
    )

    data class IdentityCluster(
        val canonicalUser: User,
        val aliasUids: Set<String>
    )

    private const val BALANCE_EPSILON = 0.005

    /**
     * Computes [userId]'s pairwise net balance against every other member in a single group
     * (positive = peer owes [userId]). Shared by both FriendRepositoryImpl and PersonBalanceViewModel.
     */
    fun calculatePeerBalances(
        userId: String,
        expenses: List<Expense>,
        settlements: List<Settlement>
    ): Map<String, Double> {
        val balances = mutableMapOf<String, Double>()
        for (expense in expenses) {
            if (expense.isDeleted) continue
            val payers = if (!expense.multiPayer.isNullOrEmpty()) {
                expense.multiPayer
            } else {
                mapOf(expense.paidBy to expense.amount)
            }
            val totalPaid = payers.values.sum()
            if (totalPaid <= 0.0) continue

            val userPaidAmount = payers[userId] ?: 0.0
            if (userPaidAmount > 0.0) {
                val proportion = userPaidAmount / totalPaid
                for (split in expense.splits) {
                    if (split.uid != userId) {
                        balances[split.uid] = (balances[split.uid] ?: 0.0) + split.amount * proportion
                    }
                }
            }

            val userSplitAmount = expense.splits.find { it.uid == userId }?.amount ?: 0.0
            if (userSplitAmount > 0.0) {
                for ((payerUid, paidAmount) in payers) {
                    if (payerUid != userId) {
                        val proportion = paidAmount / totalPaid
                        balances[payerUid] = (balances[payerUid] ?: 0.0) - userSplitAmount * proportion
                    }
                }
            }
        }

        for (settlement in settlements) {
            if (settlement.fromUid == userId && settlement.toUid != userId) {
                balances[settlement.toUid] = (balances[settlement.toUid] ?: 0.0) + settlement.amount
            } else if (settlement.toUid == userId && settlement.fromUid != userId) {
                balances[settlement.fromUid] = (balances[settlement.fromUid] ?: 0.0) - settlement.amount
            }
        }
        return balances
    }

    /**
     * Resolves all UIDs in [balancesByUid] via [fetchUser] and merges duplicate friend rows.
     */
    suspend fun mergeBalances(
        balancesByUid: Map<String, Map<String, Double>>,
        fetchUser: suspend (String) -> User?
    ): List<MergedEntry> {
        if (balancesByUid.isEmpty()) return emptyList()
        val entries = coroutineScope {
            balancesByUid.map { (uid, byCurrency) ->
                async { fetchUser(uid)?.let { it to byCurrency } }
            }.awaitAll().filterNotNull()
        }
        return merge(entries)
    }

    /**
     * Groups `(User, byCurrency)` rows belonging to the same person, picking one canonical
     * [User] profile and summing balances per currency across all merged UIDs.
     */
    fun merge(entries: List<Pair<User, Map<String, Double>>>): List<MergedEntry> {
        if (entries.isEmpty()) return emptyList()

        val clusters = clusterUsers(entries.map { it.first })
        val balancesByUid = mutableMapOf<String, MutableMap<String, Double>>()
        for ((user, currencyMap) in entries) {
            val acc = balancesByUid.getOrPut(user.uid) { mutableMapOf() }
            for ((currency, amount) in currencyMap) {
                acc[currency] = (acc[currency] ?: 0.0) + amount
            }
        }

        return clusters.map { cluster ->
            val summed = mutableMapOf<String, Double>()
            for (uid in cluster.aliasUids) {
                val map = balancesByUid[uid].orEmpty()
                for ((currency, amount) in map) {
                    summed[currency] = (summed[currency] ?: 0.0) + amount
                }
            }
            val cleaned = summed.filterValues { abs(it) >= BALANCE_EPSILON }
            MergedEntry(
                canonicalUser = cluster.canonicalUser,
                aliasUids = cluster.aliasUids,
                balancesByCurrency = cleaned
            )
        }
    }

    /**
     * Resolves all UIDs belonging to the same person as [targetUid] among [candidates],
     * along with the preferred canonical [User] profile.
     */
    fun resolveIdentity(targetUid: String, candidates: Collection<User>): IdentityCluster? {
        if (candidates.isEmpty()) return null
        val clusters = clusterUsers(candidates.toList())
        return clusters.firstOrNull { targetUid in it.aliasUids }
    }

    internal fun clusterUsers(users: List<User>): List<IdentityCluster> {
        val uniqueByUid = LinkedHashMap<String, User>()
        for (user in users) {
            uniqueByUid.putIfAbsent(user.uid, user)
        }
        val distinct = uniqueByUid.values.toList()
        if (distinct.isEmpty()) return emptyList()

        // First collapse registered users sharing the exact same non-empty email.
        val realGroupsByKey = LinkedHashMap<String, MutableList<User>>()
        val guestUsers = mutableListOf<User>()
        distinct.forEachIndexed { idx, user ->
            if (isGuestUser(user)) {
                guestUsers += user
            } else {
                val emailKey = normalizeEmail(user.email)
                val key = if (emailKey.isNotEmpty()) "email:$emailKey" else "uid:${user.uid}"
                realGroupsByKey.getOrPut(key) { mutableListOf() }.add(user)
            }
        }

        // Index distinct real-account groups by normalized displayName so guests only merge
        // into a real account when that displayName identifies a single unambiguous account.
        val realKeysByName = mutableMapOf<String, MutableSet<String>>()
        for ((realKey, members) in realGroupsByKey) {
            for (member in members) {
                val nameKey = normalizeName(member.displayName)
                if (nameKey.isNotEmpty()) {
                    realKeysByName.getOrPut(nameKey) { linkedSetOf() }.add(realKey)
                }
            }
        }

        val combinedGroups = LinkedHashMap<String, MutableList<User>>()
        for ((realKey, members) in realGroupsByKey) {
            combinedGroups[realKey] = members.toMutableList()
        }

        for (guest in guestUsers) {
            val nameKey = normalizeName(guest.displayName)
            val matchingRealKeys = if (nameKey.isNotEmpty()) realKeysByName[nameKey].orEmpty() else emptySet()
            val targetKey = when {
                matchingRealKeys.size == 1 -> matchingRealKeys.first()
                nameKey.isNotEmpty() && matchingRealKeys.isEmpty() -> "guest-name:$nameKey"
                else -> "uid:${guest.uid}"
            }
            combinedGroups.getOrPut(targetKey) { mutableListOf() }.add(guest)
        }

        return combinedGroups.values.map { members ->
            val canonical = pickCanonicalUser(members)
            IdentityCluster(
                canonicalUser = canonical,
                aliasUids = members.map { it.uid }.toCollection(LinkedHashSet())
            )
        }
    }

    private fun isGuestUser(user: User): Boolean =
        ImportedMember.isGuest(user.uid)

    private fun normalizeEmail(email: String): String =
        email.trim().lowercase()

    private fun normalizeName(name: String): String =
        name.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun pickCanonicalUser(members: List<User>): User =
        members.minWith(
            compareBy<User>(
                { isGuestUser(it) },
                { normalizeEmail(it.email).isEmpty() },
                { it.photoUrl.isNullOrBlank() },
                { it.uid }
            )
        )
}
