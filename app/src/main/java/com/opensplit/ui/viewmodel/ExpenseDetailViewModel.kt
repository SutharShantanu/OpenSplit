package com.opensplit.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.opensplit.di.AppContainer
import com.opensplit.domain.model.Comment
import com.opensplit.domain.model.Expense
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ExpenseDetailUiState(
    val expense: Expense? = null,
    val comments: List<Comment> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val currency: String = "$",
    val groupCreatorId: String = ""
)

class ExpenseDetailViewModel(
    val groupId: String,
    val expenseId: String,
    private val appContainer: AppContainer
) : ViewModel() {

    val currentUserId: String? get() = appContainer.authRepository.currentUserId

    private val _uiState = MutableStateFlow<ScreenState<ExpenseDetailUiState>>(ScreenState.Loading)
    val uiState: StateFlow<ScreenState<ExpenseDetailUiState>> = _uiState.asStateFlow()

    init {
        loadData()
    }

    private fun loadData() {
        viewModelScope.launch {
            // Resolve member uid -> display name once, so the split breakdown shows names.
            val memberNames = mutableMapOf<String, String>()
            val currentAuth = appContainer.authRepository.currentUser
            if (currentAuth != null) {
                memberNames[currentAuth.uid] = currentAuth.displayName?.ifBlank { "You" } ?: "You"
            }
            var groupCreatorId = ""
            if (groupId.isNotBlank()) {
                val group = appContainer.groupRepository.getGroup(groupId)
                groupCreatorId = group?.createdBy.orEmpty()
                group?.memberIds?.forEach { uid ->
                    if (!memberNames.containsKey(uid)) {
                        appContainer.userRepository.getUser(uid)?.let { memberNames[uid] = it.displayName }
                    }
                }
            }
            appContainer.expenseRepository.getExpensesForGroup(groupId)
                .combine(appContainer.expenseRepository.getCommentsForExpense(groupId, expenseId)) { expenses, comments ->
                    val expense = expenses.find { it.id == expenseId }
                    if (expense != null) {
                        ScreenState.Success(
                            ExpenseDetailUiState(
                                expense = expense,
                                comments = comments,
                                memberNames = memberNames,
                                groupCreatorId = groupCreatorId
                            )
                        )
                    } else if (expenses.isEmpty()) {
                        ScreenState.Loading
                    } else {
                        ScreenState.Error("Expense not found")
                    }
                }
                .catch { e -> _uiState.value = ScreenState.Error(e.message ?: "Failed to load expense") { loadData() } }
                .collect {
                    _uiState.value = it
                }
        }
    }

    fun addComment(text: String) {
        val uid = appContainer.authRepository.currentUserId ?: return
        viewModelScope.launch {
            val comment = Comment(
                uid = uid,
                text = text,
                timestamp = Timestamp.now()
            )
            appContainer.expenseRepository.addComment(groupId, expenseId, comment)
        }
    }

    /**
     * Deletes the expense and hands the caller the pre-delete snapshot, so the UI can offer an
     * Undo that restores it verbatim via [restoreExpense].
     */
    fun deleteExpense(onSuccess: (deleted: Expense?) -> Unit) {
        viewModelScope.launch {
            val snapshot = (_uiState.value as? ScreenState.Success)?.data?.expense
            val result = appContainer.expenseRepository.deleteExpense(groupId, expenseId)
            if (result.isSuccess) {
                onSuccess(snapshot)
            }
        }
    }

    /** Un-deletes the expense in place (the Undo half of [deleteExpense]); history and comments survive. */
    fun restoreExpense(expense: Expense) {
        viewModelScope.launch {
            appContainer.expenseRepository.restoreExpense(expense.groupId, expense.id)
        }
    }
}

class ExpenseDetailViewModelFactory(
    private val groupId: String,
    private val expenseId: String,
    private val appContainer: AppContainer
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ExpenseDetailViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ExpenseDetailViewModel(groupId, expenseId, appContainer) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
