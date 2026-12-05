package com.opensplit.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.opensplit.data.ai.AiService
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.ExpenseItem
import com.opensplit.domain.model.ExpenseSplit
import com.opensplit.domain.model.SplitType
import com.opensplit.ui.screens.ExpenseDetailBody
import com.opensplit.ui.theme.OpenSplitTheme
import com.opensplit.ui.viewmodel.ExpenseDetailUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ExpenseDetailAndReceiptTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun parseReceiptJsonExtractsTaxTipAndItems() {
        val raw = """
            ```json
            {
              "merchant": "Bistro Nine",
              "total": 633.5,
              "tax": 50.0,
              "tip": 70.0,
              "handlingFee": 3.5,
              "deliveryCharge": 10,
              "currency": "INR",
              "date": "2026-12-03",
              "paidBy": "Zeeshan",
              "items": [
                {"name": "Margherita Pizza", "price": 320.0, "assignedTo": ["Shantanu", "Zeeshan"]},
                {"name": "Cold Coffee", "price": 180.0, "assignedTo": ["Sahil"]}
              ],
              "confidence": "high"
            }
            ```
        """.trimIndent()

        val parsed = AiService.parseReceiptJson(raw)
        assertNotNull(parsed)
        assertEquals("Bistro Nine", parsed?.merchant)
        assertEquals(633.5, parsed?.total ?: 0.0, 0.001)
        assertEquals(50.0, parsed?.tax ?: 0.0, 0.001)
        assertEquals(70.0, parsed?.tip ?: 0.0, 0.001)
        assertEquals(3.5, parsed?.handlingFee ?: 0.0, 0.001)
        assertEquals(10.0, parsed?.deliveryCharge ?: 0.0, 0.001)
        assertEquals(2, parsed?.items?.size)
        assertEquals(listOf("Shantanu", "Zeeshan"), parsed?.items?.first()?.assignedUids)
    }

    @Test
    fun expenseDetailBodyDisplaysItemsAssignedMembersTaxAndTip() {
        val exp = Expense(
            id = "e1",
            groupId = "g1",
            description = "Bistro Nine",
            amount = 620.0,
            currency = "INR",
            paidBy = "u_me",
            splitType = SplitType.ITEMIZED,
            items = listOf(
                ExpenseItem(id = "i1", name = "Margherita Pizza", price = 320.0, assignedUids = listOf("u_me", "u_z")),
                ExpenseItem(id = "i2", name = "Cold Coffee", price = 180.0, assignedUids = listOf("u_s"))
            ),
            taxAmount = 50.0,
            tipAmount = 70.0,
            splits = listOf(
                ExpenseSplit(uid = "u_me", amount = 198.40),
                ExpenseSplit(uid = "u_z", amount = 198.40),
                ExpenseSplit(uid = "u_s", amount = 223.20)
            ),
            notes = "Dinner bill after team meetup"
        )
        val state = ExpenseDetailUiState(
            expense = exp,
            memberNames = mapOf("u_me" to "You", "u_z" to "Zeeshan Beg", "u_s" to "Sahil Negi")
        )

        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                ExpenseDetailBody(
                    exp = exp,
                    detailState = state,
                    currentUserId = "u_me"
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("ITEMS (2)").assertIsDisplayed()
        compose.onNodeWithText("Margherita Pizza").assertIsDisplayed()
        compose.onNodeWithText("You, Zeeshan Beg · ₹160.00 each").assertIsDisplayed()
        compose.onNodeWithText("Cold Coffee").assertIsDisplayed()
        compose.onNodeWithText("Items subtotal").assertIsDisplayed()
        compose.onNodeWithText("Tax (10%)").assertIsDisplayed()
        compose.onNodeWithText("Tip (14%)").assertIsDisplayed()
        compose.onNodeWithText("NOTES").assertIsDisplayed()
        compose.onNodeWithText("Dinner bill after team meetup").assertIsDisplayed()
    }

    @Test
    fun expenseDetailCommentButtonGroupsFillClearAndSendNotes() {
        val exp = Expense(
            id = "e1",
            groupId = "g1",
            description = "daSusy",
            amount = 2100.0,
            currency = "INR",
            paidBy = "u_me"
        )
        val state = ExpenseDetailUiState(
            expense = exp,
            memberNames = mapOf("u_me" to "You")
        )
        var draft by mutableStateOf("")
        var sentComment = ""

        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                ExpenseDetailBody(
                    exp = exp,
                    detailState = state,
                    currentUserId = "u_me",
                    commentText = draft,
                    onCommentTextChange = { draft = it },
                    onSendComment = {
                        sentComment = draft
                        draft = ""
                    }
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Send comment").assertIsNotEnabled()
        compose.onNodeWithText("Looks good").performClick()
        compose.waitForIdle()
        assertEquals("Looks good", draft)
        compose.onNodeWithContentDescription("Send comment").assertIsEnabled()

        compose.onNodeWithContentDescription("Clear comment").performClick()
        compose.waitForIdle()
        assertEquals("", draft)

        compose.onNodeWithText("Paid").performClick()
        compose.onNodeWithContentDescription("Send comment").performClick()
        compose.waitForIdle()
        assertEquals("Paid", sentComment)
        assertEquals("", draft)
    }
}
