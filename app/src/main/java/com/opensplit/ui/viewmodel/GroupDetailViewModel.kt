package com.opensplit.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opensplit.domain.model.Activity
import com.opensplit.domain.model.ActivityType
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.User
import com.opensplit.domain.repository.ActivityRepository
import com.opensplit.domain.repository.AuthRepository
import com.opensplit.domain.repository.ExpenseRepository
import com.opensplit.domain.repository.GroupRepository
import com.opensplit.domain.repository.PendingInviteRepository
import com.opensplit.domain.repository.SettlementRepository
import com.opensplit.domain.repository.StorageRepository
import com.opensplit.domain.repository.UserRepository
import com.opensplit.domain.logic.BalanceCalculator
import com.opensplit.domain.logic.DebtSimplifier
import com.opensplit.domain.model.PendingInvite
import com.opensplit.domain.model.Settlement
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class GroupDetailUiState(
    val group: Group,
    val expenses: List<Expense>,
    val members: List<User>,
    val balances: Map<String, Double>,
    val simplifiedSettlements: List<DebtSimplifier.SettlementSuggestion>,
    val settlements: List<Settlement> = emptyList(),
    val pendingInvites: List<PendingInvite> = emptyList(),
    /** People who left or were removed; shown with a "Left" badge, names kept on old expenses. */
    val formerMembers: List<User> = emptyList()
)

class GroupDetailViewModel(
    val groupId: String,
    private val groupRepository: GroupRepository,
    private val expenseRepository: ExpenseRepository,
    private val userRepository: UserRepository,
    private val activityRepository: ActivityRepository,
    private val settlementRepository: SettlementRepository,
    private val pendingInviteRepository: PendingInviteRepository,
    private val authRepository: AuthRepository? = null,
    private val storageRepository: StorageRepository? = null,
    private val inviteLinkRepository: com.opensplit.domain.repository.InviteLinkRepository? = null,
    private val userPreferencesRepository: com.opensplit.domain.repository.UserPreferencesRepository? = null
) : ViewModel() {

    val isGroupMuted: StateFlow<Boolean> = (userPreferencesRepository?.mutedGroupIdsFlow ?: flowOf(emptySet()))
        .map { groupId in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun setGroupMuted(muted: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository?.setGroupMuted(groupId, muted)
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    /** Null until the first snapshot arrives; an empty list means "loaded, none exist". */
    val inviteLinks: StateFlow<List<com.opensplit.domain.model.InviteLink>?> =
        (inviteLinkRepository?.linksForGroup(groupId) ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun createInviteLink(expiresInSeconds: Long?, maxUses: Int, onResult: (Boolean) -> Unit = {}) {
        val g = currentGroup() ?: return
        viewModelScope.launch {
            val uid = authRepository?.getCurrentUserId() ?: return@launch
            onResult(inviteLinkRepository?.create(g, uid, expiresInSeconds, maxUses)?.isSuccess == true)
        }
    }

    fun revokeInviteLink(token: String) {
        viewModelScope.launch { inviteLinkRepository?.revoke(token) }
    }

    fun setDefaultSplitType(type: com.opensplit.domain.model.SplitType) {
        val g = currentGroup() ?: return
        viewModelScope.launch { groupRepository.updateGroup(g.copy(defaultSplitType = type)); retry() }
    }

    /** Net balance of [uid] in this group; leaving is only allowed at zero. */
    fun balanceOf(uid: String): Double = (uiState.value as? ScreenState.Success)?.data?.balances?.get(uid) ?: 0.0

    private val retryTrigger = MutableStateFlow(0)
    private var lastKnownGroup: Group? = null

    /** True once a group has been shown; later retries must not flash Loading and reset the form. */
    @Volatile
    private var hasContent = false

    val uiState: StateFlow<ScreenState<GroupDetailUiState>> = retryTrigger.flatMapLatest {
        flow {
            // Only the very first load shows a spinner. Re-emitting Loading on a retry (or when
            // the screen resumes after a file picker/camera) would dispose the whole Success
            // branch, resetting the Add Expense form and unregistering its picker launchers.
            if (!hasContent) emit(ScreenState.Loading)
            // Navigation should never produce this, but a blank id must surface as a clean
            // "not found" instead of a Firestore "Invalid document reference" crash.
            if (groupId.isBlank()) throw IllegalArgumentException("Missing group ID")
            val initialGroup = groupRepository.getGroup(groupId) ?: lastKnownGroup
            if (initialGroup != null) lastKnownGroup = initialGroup
            // Observe the group document, not a one-shot read: members joining from an invite
            // link must appear here without leaving and reopening the screen. The in-memory
            // copy can be older than the server document, so it is only the first frame.
            val groupFlow = groupRepository.getGroupFlow(groupId)
                .filterNotNull()
                .onStart { if (initialGroup != null) emit(initialGroup) }

            combine(
                groupFlow,
                expenseRepository.getExpensesForGroup(groupId),
                settlementRepository.getSettlementsForGroup(groupId),
                pendingInviteRepository.getPendingInvites(groupId)
            ) { g, expList, settleList, pendingList ->
                lastKnownGroup = g
                val members = loadMembers(g.memberIds)
                val former = loadMembers(g.formerMemberIds.filterNot { it in g.memberIds })
                val balances = BalanceCalculator.netBalances(expList, settleList)
                val suggestions = BalanceCalculator.settlementSuggestions(expList, settleList, g.simplifyDebts)
                val resolvedMembers = members.map { member ->
                    if (com.opensplit.data.importing.ImportedMember.isGuest(member.uid)) {
                        member
                    } else if (member.displayName == "Member" || member.email.isBlank()) {
                        val match = pendingList.firstOrNull { it.groupId == groupId }
                        if (match != null && match.email.isNotBlank()) {
                            val name = match.email.substringBefore("@")
                                .replace(".", " ")
                                .split(" ")
                                .joinToString(" ") { word -> word.replaceFirstChar { c -> c.uppercase() } }
                            val updated = member.copy(displayName = name, email = match.email)
                            userRepository.saveUser(updated)
                            updated
                        } else member
                    } else member
                }
                GroupDetailUiState(g, expList, resolvedMembers, balances, suggestions, settleList, pendingList, former)
            }.collect { state ->
                hasContent = true
                emit(ScreenState.Success(state))
            }
        }.catch { e ->
            val message = when {
                e is com.google.firebase.firestore.FirebaseFirestoreException &&
                    e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Group not found"
                else -> e.message ?: "Unknown error"
            }
            emit(ScreenState.Error(message) { retry() })
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ScreenState.Loading)

    fun retry() { retryTrigger.value++ }

    /**
     * Re-subscribes the group/expense/settlement listeners when the screen becomes visible
     * again. A listener that went quiet in the background could otherwise keep serving a
     * cached balance (e.g. "Priya owes you ₹600") after the debt was already settled.
     */
    fun refresh() {
        if (uiState.value is ScreenState.Loading) return
        retry()
    }

    val currentUserId: String get() = authRepository?.currentUserId ?: ""

    private suspend fun loadMembers(userIds: List<String>): List<User> {
        val currentUser = authRepository?.currentUser
        val currentUid = authRepository?.currentUserId
        return userIds.map { uid ->
            // Prefer the stored profile: auth displayName can be blank/stale (e.g. test accounts),
            // which used to render the owner's row in settings with no name at all.
            val stored = userRepository.getUser(uid)
            val user = stored ?: if (currentUid != null && currentUid == uid) {
                User(
                    uid = uid,
                    displayName = currentUser?.displayName ?: "",
                    email = currentUser?.email ?: "",
                    photoUrl = currentUser?.photoUrl?.toString()
                )
            } else {
                User(uid = uid, displayName = "Member", email = "")
            }
            if (user.displayName.isBlank()) {
                user.copy(displayName = user.email.ifBlank { "Member" })
            } else user
        }
    }

    /** Uploads [receiptUri] (if any) to storage first, then persists the expense with its resulting URL. */
    private suspend fun withUploadedReceipt(expense: Expense, receiptUri: android.net.Uri?): Expense {
        if (receiptUri == null || storageRepository == null) return expense
        val uploaded = storageRepository.uploadReceipt(groupId, receiptUri).getOrNull()
        return if (uploaded != null) expense.copy(receiptImageUrl = uploaded) else expense
    }

    fun addExpense(expense: Expense, receiptUri: android.net.Uri? = null, onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            val finalExpense = withUploadedReceipt(expense, receiptUri)
            expenseRepository.addExpense(finalExpense)
                .onSuccess { onSuccess() }
                .onFailure { onError(it.message ?: "Couldn't save the expense") }
        }
    }

    fun updateExpense(expense: Expense, receiptUri: android.net.Uri? = null, onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            val finalExpense = withUploadedReceipt(expense, receiptUri)
            val actor = authRepository?.getCurrentUserId() ?: expense.createdBy
            expenseRepository.updateExpense(finalExpense, actor)
                .onSuccess { onSuccess() }
                .onFailure { onError(it.message ?: "Couldn't update the expense") }
        }
    }

    // --- Group management ---

    private fun currentGroup(): Group? = (uiState.value as? ScreenState.Success)?.data?.group

    fun renameGroup(newName: String) {
        val g = currentGroup() ?: return
        if (newName.isBlank() || newName.trim() == g.name) return
        val updated = g.copy(name = newName.trim())
        lastKnownGroup = updated
        viewModelScope.launch {
            groupRepository.updateGroup(updated)
            retry()
        }
    }

    fun setGroupCurrency(currency: String) {
        val g = currentGroup() ?: return
        if (currency == g.currency) return
        val updated = g.copy(currency = currency)
        lastKnownGroup = updated
        viewModelScope.launch {
            groupRepository.updateGroup(updated)
            retry()
        }
    }

    fun setSimplifyDebts(enabled: Boolean) {
        val g = currentGroup() ?: return
        if (enabled == g.simplifyDebts) return
        val updated = g.copy(simplifyDebts = enabled)
        lastKnownGroup = updated
        viewModelScope.launch {
            groupRepository.updateGroup(updated)
            retry()
        }
    }

    fun setGroupAvatar(avatarKey: String) {
        val g = currentGroup() ?: return
        if (avatarKey == g.avatarKey) return
        val updated = g.copy(avatarKey = avatarKey)
        lastKnownGroup = updated
        viewModelScope.launch {
            groupRepository.updateGroup(updated)
            retry()
        }
    }

    /** Puts a removed member back into the group (the Undo half of [removeMember]). */
    fun restoreMember(uid: String) {
        val g = currentGroup() ?: return
        if (g.memberIds.contains(uid)) return
        viewModelScope.launch {
            groupRepository.updateGroup(g.copy(memberIds = g.memberIds + uid, formerMemberIds = g.formerMemberIds - uid))
            retry()
        }
    }

    fun removeMember(uid: String) {
        val g = currentGroup() ?: return
        if (!g.memberIds.contains(uid)) return
        viewModelScope.launch {
            groupRepository.updateGroup(g.copy(memberIds = g.memberIds - uid, formerMemberIds = (g.formerMemberIds + uid).distinct()))
            val actor = authRepository?.getCurrentUserId() ?: ""
            val name = (uiState.value as? ScreenState.Success)?.data?.members?.find { it.uid == uid }?.displayName ?: "a member"
            activityRepository.logActivity(
                groupId,
                Activity(type = ActivityType.MEMBER_REMOVED, actorUid = actor, message = "removed '$name'")
            )
            retry()
        }
    }

    fun leaveGroup(onDone: () -> Unit) {
        val g = currentGroup() ?: return
        viewModelScope.launch {
            val uid = authRepository?.getCurrentUserId() ?: return@launch
            groupRepository.updateGroup(g.copy(memberIds = g.memberIds - uid, formerMemberIds = (g.formerMemberIds + uid).distinct()))
            activityRepository.logActivity(groupId, Activity(type = ActivityType.MEMBER_REMOVED, actorUid = uid, message = "left the group"))
            onDone()
        }
    }

    fun deleteExpense(expenseId: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(expenseRepository.deleteExpense(groupId, expenseId).isSuccess) }
    }

    fun restoreExpense(expenseId: String) {
        viewModelScope.launch { expenseRepository.restoreExpense(groupId, expenseId) }
    }

    fun deleteGroup(onDone: () -> Unit) {
        viewModelScope.launch {
            groupRepository.deleteGroup(groupId)
            onDone()
        }
    }

    fun addMemberByEmail(email: String) {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isBlank()) return
        viewModelScope.launch {
            val currentState = uiState.value
            if (currentState !is ScreenState.Success) return@launch

            val users = userRepository.searchUsersByEmail(trimmedEmail).first()
            val user = users.firstOrNull { it.email.equals(trimmedEmail, ignoreCase = true) }
            val actorUid = authRepository?.getCurrentUserId() ?: ""
            val currentGroup = currentState.data.group

            if (user == null) {
                // Not a registered user yet: keep this as a pending invite only. Adding a
                // placeholder uid to memberIds would create a ghost member who can never sign in,
                // and revoking the invite would leave them behind.
                val alreadyInvited = currentState.data.pendingInvites
                    .any { it.email.equals(trimmedEmail, ignoreCase = true) }
                if (!alreadyInvited) {
                    pendingInviteRepository.addInvite(
                        PendingInvite(groupId = groupId, email = trimmedEmail, invitedBy = actorUid)
                    )
                }
                return@launch
            }

            if (!currentGroup.memberIds.contains(user.uid)) {
                val updatedMembers = currentGroup.memberIds + user.uid
                val updatedGroup = currentGroup.copy(memberIds = updatedMembers)
                groupRepository.updateGroup(updatedGroup)

                activityRepository.logActivity(
                    groupId,
                    Activity(
                        type = ActivityType.MEMBER_ADDED,
                        actorUid = actorUid,
                        message = "added member '${user.displayName}'"
                    )
                )
                retry()
            }
        }
    }

    fun revokeInvite(inviteId: String) {
        viewModelScope.launch {
            pendingInviteRepository.revokeInvite(groupId, inviteId)
        }
    }

}
