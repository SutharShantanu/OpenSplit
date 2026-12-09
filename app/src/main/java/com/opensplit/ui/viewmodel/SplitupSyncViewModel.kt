package com.opensplit.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FieldValue
import com.opensplit.data.importing.ImportedMember
import com.opensplit.data.splitup.Reconciliation
import com.opensplit.data.splitup.SplitupError
import com.opensplit.data.splitup.SplitupMapper
import com.opensplit.data.splitup.SplitupPuller
import com.opensplit.data.splitup.SplitupReconciler
import com.opensplit.data.work.SplitupSyncWorker
import com.opensplit.di.AppContainer
import com.opensplit.domain.logic.BalanceCalculator
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SplitupLink
import com.opensplit.domain.model.SplitupRef
import com.opensplit.domain.model.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

data class SplitupGroupOption(val id: Long, val name: String, val currency: String)
data class SplitupPerson(val id: String, val name: String, val isMe: Boolean)

/** What the creator decides for an item that exists only in OpenSplit. */
enum class LocalOnlyChoice { KEEP_LOCAL, SEND, DELETE }

/** One row of the review list: an OpenSplit item Splitup doesn't have, or a conflict. */
data class ReviewItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val isSettlement: Boolean,
    val conflict: Boolean = false,
    val error: String? = null
)

sealed interface SplitupSyncStep {
    data object Loading : SplitupSyncStep
    data object NotCreator : SplitupSyncStep
    data object NotConnected : SplitupSyncStep
    data class PickGroup(val groups: List<SplitupGroupOption>, val currency: String) : SplitupSyncStep
    data class MatchPeople(
        val group: SplitupGroupOption,
        val people: List<SplitupPerson>,
        val members: List<User>,
        /** Splitup person id -> member uid; null means "add as guest". */
        val choices: Map<String, String?>
    ) : SplitupSyncStep
    data class Preview(
        val group: SplitupGroupOption,
        val people: Map<String, String>,
        val reconciliation: Reconciliation,
        val myLocalBalance: Double,
        val mySplitupBalance: Double,
        val currency: String,
        val choices: Map<String, LocalOnlyChoice>
    ) : SplitupSyncStep
    data class Linked(val link: SplitupLink, val review: List<ReviewItem>) : SplitupSyncStep
}

data class SplitupSyncUiState(
    val step: SplitupSyncStep = SplitupSyncStep.Loading,
    val busy: Boolean = false,
    val message: String? = null
)

class SplitupSyncViewModel(private val groupId: String, private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(SplitupSyncUiState())
    val state: StateFlow<SplitupSyncUiState> = _state

    /** Browser URLs to open (Splitup sign-in). */
    private val _openUrl = Channel<String>(Channel.BUFFERED)
    val openUrl = _openUrl.receiveAsFlow()

    private val me get() = container.authRepository.currentUserId.orEmpty()
    private val call: suspend (String, JSONObject) -> JSONObject = { tool, args -> container.splitupClient.call(tool, args) }
    private var group: Group? = null

    init {
        load()
        // Keep the review list live while linked.
        viewModelScope.launch {
            combine(
                container.expenseRepository.getExpensesForGroup(groupId),
                container.settlementRepository.getSettlementsForGroup(groupId)
            ) { e, s -> e to s }.collect { (e, s) ->
                val step = _state.value.step
                if (step is SplitupSyncStep.Linked) _state.value = _state.value.copy(step = step.copy(review = review(e, s)))
            }
        }
    }

    fun load() = work {
        val g = container.groupRepository.getGroup(groupId) ?: error("Group not found")
        group = g
        val link = g.splitup
        _state.value = _state.value.copy(step = when {
            g.createdBy != me -> SplitupSyncStep.NotCreator
            !container.splitupAuth.isConnected() -> SplitupSyncStep.NotConnected
            link != null -> SplitupSyncStep.Linked(link, review(container.splitupStore.expenses(groupId), container.splitupStore.settlements(groupId)))
            else -> pickGroup(g)
        })
    }

    private suspend fun pickGroup(g: Group): SplitupSyncStep.PickGroup {
        val list = call("list_groups", JSONObject()).optJSONArray("groups")
        val groups = (0 until (list?.length() ?: 0)).map { list!!.getJSONObject(it) }
            .filterNot { it.optBoolean("archived") }
            .map { SplitupGroupOption(it.getLong("id"), it.optString("name"), it.optString("currency")) }
        return SplitupSyncStep.PickGroup(groups, g.currency)
    }

    fun connect() = work {
        val auth = container.splitupAuth
        val url = auth.startSignIn()
        // Listen before the browser opens so the redirect can't arrive first.
        val callback = viewModelScope.launch {
            try {
                auth.complete(auth.awaitCallback()).getOrThrow()
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(message = e.message ?: "Couldn't connect Splitup")
            }
        }
        _openUrl.send(url.toString())
        callback.join()
    }

    fun choose(option: SplitupGroupOption) = work {
        val g = group ?: return@work
        require(option.currency.equals(g.currency, ignoreCase = true)) { "Pick a Splitup group in ${g.currency}." }
        val json = call("get_group", JSONObject().put("group", option.id.toString()).put("expense_limit", 0))
        val arr = json.optJSONArray("members")
        val people = (0 until (arr?.length() ?: 0)).map { arr!!.getJSONObject(it) }
            .map { SplitupPerson(it.get("id").toString(), it.optString("name"), it.optBoolean("isMe")) }
        val members = memberUsers(g)
        val guesses = SplitupReconciler.matchPeople(members, people.map { it.id to it.name })
        val choices = people.associate { p -> p.id to if (p.isMe) me else guesses[p.id] }
        _state.value = _state.value.copy(step = SplitupSyncStep.MatchPeople(option, people, members, choices))
    }

    fun setPerson(personId: String, uid: String?) {
        val step = _state.value.step as? SplitupSyncStep.MatchPeople ?: return
        _state.value = _state.value.copy(step = step.copy(choices = step.choices + (personId to uid)))
    }

    /** Reads both sides without writing anything and shows what linking would do. */
    fun preview() = work {
        val step = _state.value.step as? SplitupSyncStep.MatchPeople ?: return@work
        val people = step.people.associate { p ->
            p.id to (step.choices[p.id] ?: ImportedMember.id("splitup${step.group.id}", p.name))
        }
        val puller = SplitupPuller(call, container.splitupStore)
        val details = puller.details(puller.index(step.group.id).map { it.getLong("id") })
        val remoteExpenses = details.filter { it.optString("type") != "payment" }.map { SplitupMapper.toExpense(it, groupId, people) }
        val remoteSettlements = details.filter { it.optString("type") == "payment" }.map { SplitupMapper.toSettlement(it, groupId, people) }
        val localExpenses = container.splitupStore.expenses(groupId)
        val localSettlements = container.splitupStore.settlements(groupId)
        val r = SplitupReconciler.reconcile(localExpenses, localSettlements, remoteExpenses, remoteSettlements)
        _state.value = _state.value.copy(step = SplitupSyncStep.Preview(
            group = step.group,
            people = people,
            reconciliation = r,
            myLocalBalance = BalanceCalculator.netBalances(localExpenses.filterNot { it.isDeleted }, localSettlements.filterNot { it.isDeleted })[me] ?: 0.0,
            mySplitupBalance = BalanceCalculator.netBalances(remoteExpenses, remoteSettlements)[me] ?: 0.0,
            currency = group?.currency ?: "INR",
            choices = (r.localOnly.map { it.id } + r.localOnlySettlements.map { it.id }).associateWith { LocalOnlyChoice.KEEP_LOCAL }
        ))
    }

    fun setChoice(id: String, choice: LocalOnlyChoice) {
        val step = _state.value.step as? SplitupSyncStep.Preview ?: return
        _state.value = _state.value.copy(step = step.copy(choices = step.choices + (id to choice)))
    }

    fun cancelPreview() = work { group?.let { _state.value = _state.value.copy(step = pickGroup(it)) } }

    /** Applies the preview: Splitup wins for matched items, the creator's choices for OpenSplit-only ones. */
    fun link() = work {
        val step = _state.value.step as? SplitupSyncStep.Preview ?: return@work
        val store = container.splitupStore
        val r = step.reconciliation
        val cursor = call("list_activity", JSONObject().put("group", step.group.id.toString()).put("limit", 1))
            .optJSONArray("activity")?.optJSONObject(0)?.get("id")?.toString()

        val expenses = mutableListOf<Expense>()
        val settlements = mutableListOf<Settlement>()
        val removed = mutableListOf<String>()
        r.matched.forEach { (local, remote) ->
            expenses += SplitupPuller.mergeLocal(remote, local).copy(id = remote.id)
            if (local.id != remote.id) removed += local.id
        }
        r.matchedSettlements.forEach { (local, remote) -> settlements += local.copy(splitup = remote.splitup) }
        expenses += r.splitupOnly
        settlements += r.splitupOnlySettlements
        val toSend = mutableListOf<Pair<String, String>>() // op to doc id
        r.localOnly.forEach { e ->
            when (step.choices[e.id]) {
                LocalOnlyChoice.SEND -> { expenses += e.copy(splitup = SplitupRef(pending = "link")); toSend += "add" to e.id }
                LocalOnlyChoice.DELETE -> container.expenseRepository.deleteExpense(groupId, e.id)
                else -> expenses += e.copy(splitup = SplitupRef(localOnly = true))
            }
        }
        r.localOnlySettlements.forEach { s ->
            when (step.choices[s.id]) {
                LocalOnlyChoice.SEND -> { settlements += s.copy(splitup = SplitupRef(pending = "link")); toSend += "pay" to s.id }
                LocalOnlyChoice.DELETE -> container.settlementRepository.undoSettlement(groupId, s.id)
                else -> settlements += s.copy(splitup = SplitupRef(localOnly = true))
            }
        }
        store.ensureMembers(groupId, step.people.values.filter { it.startsWith("csv-guest:splitup") }.toSet())
        store.write(groupId, expenses, settlements)
        store.removeExpenses(groupId, removed)
        val link = SplitupLink(groupId = step.group.id, linkedBy = me, activityCursor = cursor, people = step.people)
        store.saveLink(groupId, link)
        toSend.forEach { (op, id) -> container.splitupSync.queue(groupId, op, id) }
        SplitupSyncWorker.now(container.applicationContext)
        load()
    }

    fun syncNow() {
        SplitupSyncWorker.now(container.applicationContext)
        _state.value = _state.value.copy(message = "Syncing with Splitup…")
    }

    fun send(item: ReviewItem) = work {
        val store = container.splitupStore
        if (item.isSettlement) {
            store.settlements(groupId).firstOrNull { it.id == item.id }?.let {
                store.write(groupId, emptyList(), listOf(it.copy(splitup = SplitupRef(pending = "review"))))
            }
            container.splitupSync.queue(groupId, "pay", item.id)
        } else {
            store.expenses(groupId).firstOrNull { it.id == item.id }?.let {
                store.write(groupId, listOf(it.copy(splitup = SplitupRef(pending = "review"))), emptyList())
            }
            container.splitupSync.queue(groupId, "add", item.id)
        }
    }

    fun keepLocal(item: ReviewItem) = work {
        val store = container.splitupStore
        if (item.isSettlement) {
            store.settlements(groupId).firstOrNull { it.id == item.id }?.let {
                store.write(groupId, emptyList(), listOf(it.copy(splitup = SplitupRef(localOnly = true))))
            }
        } else {
            store.expenses(groupId).firstOrNull { it.id == item.id }?.let {
                store.write(groupId, listOf(it.copy(splitup = SplitupRef(localOnly = true))), emptyList())
            }
        }
    }

    fun delete(item: ReviewItem) = work {
        if (item.isSettlement) container.settlementRepository.undoSettlement(groupId, item.id)
        else container.expenseRepository.deleteExpense(groupId, item.id)
    }

    fun resolve(item: ReviewItem, keepMine: Boolean) = work {
        container.splitupPusher.resolveConflict(groupId, item.id, keepMine)
        if (keepMine) SplitupSyncWorker.now(container.applicationContext)
    }

    fun unlink() = work {
        container.firestore.collection("groups").document(groupId).update("splitup", FieldValue.delete()).await()
        load()
    }

    fun disconnect() = work {
        container.splitupAuth.disconnect()
        load()
    }

    fun messageShown() { _state.value = _state.value.copy(message = null) }

    private fun review(expenses: List<Expense>, settlements: List<Settlement>): List<ReviewItem> {
        val currency = group?.currency ?: "INR"
        val e = expenses.filter { !it.isDeleted && (it.splitup == null || it.splitup.conflict || it.splitup.error != null) }
            .map {
                ReviewItem(it.id, it.description.ifBlank { "Expense" },
                    "${SplitupMapper.formatDate(it.date)} · ${com.opensplit.util.CurrencyFormatter.format(it.amount, currency)}",
                    isSettlement = false, conflict = it.splitup?.conflict == true, error = it.splitup?.error)
            }
        val s = settlements.filter { !it.isDeleted && (it.splitup == null || it.splitup.error != null) }
            .map {
                ReviewItem(it.id, "Payment", "${SplitupMapper.formatDate(it.date)} · ${com.opensplit.util.CurrencyFormatter.format(it.amount, currency)}",
                    isSettlement = true, error = it.splitup?.error)
            }
        return e + s
    }

    private suspend fun memberUsers(g: Group): List<User> = g.memberIds.mapNotNull { uid ->
        ImportedMember.user(uid) ?: container.userRepository.getUser(uid)
    }

    private fun work(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SplitupError.Unauthorized) {
                _state.value = _state.value.copy(step = SplitupSyncStep.NotConnected, message = e.message)
            } catch (e: Exception) {
                _state.value = _state.value.copy(message = e.message ?: "Something went wrong")
            } finally {
                _state.value = _state.value.copy(busy = false)
            }
        }
    }
}

class SplitupSyncViewModelFactory(private val groupId: String, private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = SplitupSyncViewModel(groupId, container) as T
}
