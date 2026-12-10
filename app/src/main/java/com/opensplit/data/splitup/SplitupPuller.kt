package com.opensplit.data.splitup

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.opensplit.data.repository.awaitWrite
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SplitupLink
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/** One Splitup MCP tool call; [SplitupClient.call] in the app, a fake in tests. */
typealias SplitupCall = suspend (tool: String, args: JSONObject) -> JSONObject

/** Where synced data lands. Writes go straight to Firestore, never through the repositories, so a pull never queues a push. */
interface SplitupStore {
    /** All expenses of the group, including deleted ones. */
    suspend fun expenses(groupId: String): List<Expense>
    /** All settlements of the group, including undone ones. */
    suspend fun settlements(groupId: String): List<Settlement>
    suspend fun write(groupId: String, expenses: List<Expense>, settlements: List<Settlement>)
    suspend fun removeExpenses(groupId: String, ids: List<String>)
    suspend fun ensureMembers(groupId: String, uids: Set<String>)
    suspend fun saveLink(groupId: String, link: SplitupLink)
}

class FirestoreSplitupStore(private val db: FirebaseFirestore) : SplitupStore {
    private fun group(id: String) = db.collection("groups").document(id)

    override suspend fun expenses(groupId: String): List<Expense> =
        group(groupId).collection("expenses").get().await().documents
            .mapNotNull { it.toObject(Expense::class.java)?.copy(id = it.id, groupId = groupId) }

    override suspend fun settlements(groupId: String): List<Settlement> =
        group(groupId).collection("settlements").get().await().documents
            .mapNotNull { it.toObject(Settlement::class.java)?.copy(id = it.id, groupId = groupId) }

    override suspend fun write(groupId: String, expenses: List<Expense>, settlements: List<Settlement>) {
        val ops = expenses.map { group(groupId).collection("expenses").document(it.id) to (it.copy(groupId = groupId) as Any) } +
            settlements.map { group(groupId).collection("settlements").document(it.id) to (it.copy(groupId = groupId) as Any) }
        ops.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { (ref, value) -> batch.set(ref, value) }
            batch.commit().awaitWrite()
        }
    }

    override suspend fun removeExpenses(groupId: String, ids: List<String>) {
        ids.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(group(groupId).collection("expenses").document(it)) }
            batch.commit().awaitWrite()
        }
    }

    override suspend fun ensureMembers(groupId: String, uids: Set<String>) {
        if (uids.isNotEmpty()) group(groupId).update("memberIds", FieldValue.arrayUnion(*uids.toTypedArray())).awaitWrite()
    }

    override suspend fun saveLink(groupId: String, link: SplitupLink) {
        group(groupId).update("splitup", link).awaitWrite()
    }
}

/** Brings Splitup's state of one linked group into OpenSplit. */
class SplitupPuller(
    private val call: SplitupCall,
    private val store: SplitupStore,
    /** Docs of a group with a queued push; the pull leaves them alone until the push settles them. */
    private val pendingDocIds: (groupId: String) -> Set<String> = { emptySet() }
) {
    /** Search summaries of every live expense and payment, newest first, and whether the list is known to be complete. */
    data class Index(val items: List<JSONObject>, val complete: Boolean)

    suspend fun index(splitupGroup: Long): Index {
        val seen = linkedMapOf<Long, JSONObject>()
        var to: String? = null
        var complete = true
        while (true) {
            val args = JSONObject().put("group", splitupGroup.toString()).put("type", "all").put("limit", 100)
            to?.let { args.put("to", it) }
            val page = call("search_expenses", args).optJSONArray("expenses") ?: break
            var added = 0
            for (i in 0 until page.length()) {
                val item = page.getJSONObject(i)
                if (seen.putIfAbsent(item.getLong("id"), item) == null) added++
            }
            if (page.length() < 100) break
            // ponytail: pages by date; a full page with nothing new means 100+ items share one day,
            // so older items can't be reached. Report it so nothing is treated as deleted.
            if (added == 0) { complete = false; break }
            to = page.getJSONObject(page.length() - 1).getString("date")
        }
        return Index(seen.values.toList(), complete)
    }

    /** Full details (shares, settlement) for [ids], a few requests at a time. */
    suspend fun details(ids: Collection<Long>): List<JSONObject> = coroutineScope {
        val gate = Semaphore(4)
        ids.map { id ->
            async { gate.withPermit { call("get_expense", JSONObject().put("expense_id", id.toString())) } }
        }.map { it.await() }
    }

    suspend fun pull(groupId: String, link: SplitupLink): SplitupLink {
        val localExpenses = store.expenses(groupId)
        val localSettlements = store.settlements(groupId)
        val known = HashMap<Long, String>()
        localExpenses.forEach { e -> e.splitup?.takeIf { it.id > 0 }?.let { known[it.id] = it.updatedAt } }
        localSettlements.forEach { s -> s.splitup?.takeIf { it.id > 0 }?.let { known[it.id] = it.updatedAt } }

        val activity = call("list_activity", JSONObject().put("group", link.groupId.toString()).put("limit", ACTIVITY_LIMIT))
            .optJSONArray("activity")
        val newest = activity?.optJSONObject(0)?.get("id")?.toString()
        val cursorAt = (0 until (activity?.length() ?: 0)).firstOrNull {
            activity!!.getJSONObject(it).get("id").toString() == link.activityCursor
        }

        val toFetch: Set<Long>
        var vanished = emptySet<Long>()
        if (link.activityCursor != null && cursorAt != null) {
            toFetch = (0 until cursorAt).mapNotNull { activity!!.getJSONObject(it).optLong("expenseId").takeIf { id -> id > 0 } }.toSet()
        } else {
            // First sync, or more activity than one page holds: compare against the full list.
            val remote = index(link.groupId)
            toFetch = remote.items.filter { known[it.getLong("id")] != it.optString("updatedAt") }.map { it.getLong("id") }.toSet()
            if (remote.complete) vanished = known.keys - remote.items.map { it.getLong("id") }.toSet()
        }
        val pending = pendingDocIds(groupId)

        val expensesOut = mutableListOf<Expense>()
        val settlementsOut = mutableListOf<Settlement>()
        val standIns = localSettlements.filter { it.splitup?.kind == STAND_IN }.associateBy { it.splitup!!.id }
        val byDocId = localExpenses.associateBy { it.id }
        val bySplitupId = localExpenses.filter { (it.splitup?.id ?: 0) > 0 }.associateBy { it.splitup!!.id }
        // Payments we recorded but could not link yet; the first matching Splitup payment adopts them.
        val recorded = localSettlements.filter { it.splitup?.kind == RECORDED && !it.isDeleted }.toMutableList()

        for (json in details(toFetch)) {
            val id = json.getLong("id")
            val updatedAt = json.optString("updatedAt")
            if (known[id] == updatedAt) continue
            val standIn = standIns[id]
            when {
                standIn != null -> {
                    val currency = json.getJSONObject("amount").getString("currency")
                    settlementsOut += standIn.copy(
                        amount = SplitupMapper.toExpense(json, groupId, link.people).amount,
                        currency = currency,
                        date = SplitupMapper.parseDate(json.getString("date")),
                        isDeleted = json.optBoolean("deleted"),
                        splitup = standIn.splitup!!.copy(updatedAt = updatedAt)
                    )
                }
                json.optString("type") == "payment" -> {
                    val mapped = SplitupMapper.toSettlement(json, groupId, link.people)
                    if (mapped == null) {
                        // Splitup kept the row but dropped payer/payee (undone payment): delete our copy by id.
                        if (json.optBoolean("deleted")) {
                            localSettlements.firstOrNull { it.splitup?.id == id && !it.isDeleted && it.id !in pending }
                                ?.let { settlementsOut += it.copy(isDeleted = true) }
                        }
                        continue
                    }
                    val existing = localSettlements.firstOrNull { it.splitup?.id == id }
                        ?: recorded.firstOrNull {
                            it.fromUid == mapped.fromUid && it.toUid == mapped.toUid &&
                                SplitupMapper.decimal(it.amount, it.currency) == SplitupMapper.decimal(mapped.amount, mapped.currency)
                        }?.also { recorded.remove(it) }
                    if (existing != null && existing.id in pending) continue
                    settlementsOut += if (existing != null) mapped.copy(id = existing.id, createdBy = existing.createdBy, createdAt = existing.createdAt) else mapped
                }
                else -> {
                    val mapped = SplitupMapper.toExpense(json, groupId, link.people)
                    val existing = bySplitupId[id] ?: byDocId[mapped.id]
                    // A local change waiting to be pushed wins until the push settles it.
                    if (existing != null && existing.id in pending) continue
                    expensesOut += mergeLocal(mapped, existing)
                }
            }
        }
        for (id in vanished) {
            localExpenses.firstOrNull { it.splitup?.id == id && !it.isDeleted && it.id !in pending }?.let { expensesOut += it.copy(isDeleted = true, deletedAt = Timestamp.now()) }
            localSettlements.firstOrNull { it.splitup?.id == id && !it.isDeleted && it.id !in pending }?.let { settlementsOut += it.copy(isDeleted = true) }
        }

        val guests = (expensesOut.flatMap { e -> e.splits.map { it.uid } + listOf(e.paidBy) + e.multiPayer.orEmpty().keys } +
            settlementsOut.flatMap { listOf(it.fromUid, it.toUid) })
            .filter { it.startsWith("csv-guest:splitup") }.toSet()
        store.ensureMembers(groupId, guests)
        store.write(groupId, expensesOut, settlementsOut)

        val updated = link.copy(activityCursor = newest ?: link.activityCursor, lastSyncAt = Timestamp.now())
        store.saveLink(groupId, updated)
        return updated
    }

    companion object {
        /**
         * Splitup's version of an expense, keeping what only OpenSplit holds: the doc id (so comments and
         * open screens stay valid), category detail, receipt, history, recurrence and bill items.
         */
        fun mergeLocal(mapped: Expense, existing: Expense?): Expense = mapped.copy(
            id = existing?.id ?: mapped.id,
            recurrence = existing?.recurrence,
            items = existing?.items,
            taxAmount = existing?.taxAmount,
            tipAmount = existing?.tipAmount,
            handlingFee = existing?.handlingFee,
            deliveryCharge = existing?.deliveryCharge,
            category = SplitupMapper.toOpenSplitCategory(mapped.splitup?.category ?: "general", existing?.category),
            createdBy = existing?.createdBy ?: mapped.createdBy,
            createdAt = existing?.createdAt ?: mapped.createdAt,
            receiptImageUrl = existing?.receiptImageUrl,
            receiptName = existing?.receiptName,
            receiptMimeType = existing?.receiptMimeType,
            history = existing?.history ?: emptyList(),
            splitup = mapped.splitup?.copy(conflict = existing?.splitup?.conflict == true)
        )

        const val STAND_IN = "standin"
        /** A payment Splitup recorded that we could not identify yet; the next pull links it. */
        const val RECORDED = "recorded"
        /** list_activity has no paging; if the cursor is older than this many entries, do a full sync. */
        const val ACTIVITY_LIMIT = 200
    }
}
