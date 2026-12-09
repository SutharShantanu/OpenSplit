package com.opensplit.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.opensplit.data.splitup.Reconciliation
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.SplitupRef
import com.opensplit.ui.screens.SplitupSyncContent
import com.opensplit.ui.screens.canEditExpense
import com.opensplit.ui.viewmodel.LocalOnlyChoice
import com.opensplit.ui.viewmodel.SplitupGroupOption
import com.opensplit.ui.viewmodel.SplitupSyncStep
import com.opensplit.ui.viewmodel.SplitupSyncUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SplitupSyncScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun nonCreatorSeesNoControls() {
        rule.setContent { SplitupSyncContent(SplitupSyncUiState(step = SplitupSyncStep.NotCreator)) }
        rule.onNodeWithText("Only the person who created this group can manage Splitup sync.").assertExists()
        rule.onAllNodesWithText("Connect Splitup").assertCountEquals(0)
    }

    @Test
    fun previewShowsCountsAndKeepLocalIsDefault() {
        val local = Expense(id = "l9", description = "Only here", amount = 50.0)
        val r = Reconciliation(
            matched = List(3) { Expense(id = "m$it") to Expense(id = "splitup-$it") },
            splitupOnly = List(2) { Expense(id = "s$it") },
            localOnly = listOf(local)
        )
        val step = SplitupSyncStep.Preview(
            group = SplitupGroupOption(20, "OpenSplit sync test", "INR"), people = emptyMap(), reconciliation = r,
            myLocalBalance = 10.0, mySplitupBalance = 10.0, currency = "INR",
            choices = mapOf("l9" to LocalOnlyChoice.KEEP_LOCAL)
        )
        rule.setContent { SplitupSyncContent(SplitupSyncUiState(step = step)) }
        rule.onNodeWithText("3 matched").assertExists()
        rule.onNodeWithText("2 only in Splitup").assertExists()
        rule.onNodeWithText("1 only in OpenSplit").assertExists()
        rule.onNodeWithText("Only here").assertExists()
        rule.onNodeWithText("Keep local").assertIsSelected()
    }

    @Test
    fun syncedExpensesAreReadOnlyForOtherMembers() {
        val synced = Expense(splitup = SplitupRef(id = 42))
        assertTrue(canEditExpense(synced, currentUid = "creator", groupCreatorId = "creator"))
        assertFalse(canEditExpense(synced, currentUid = "zeeshan", groupCreatorId = "creator"))
        assertTrue(canEditExpense(Expense(), currentUid = "zeeshan", groupCreatorId = "creator"))
    }
}
