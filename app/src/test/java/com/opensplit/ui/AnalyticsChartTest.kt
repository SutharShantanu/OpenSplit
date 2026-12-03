package com.opensplit.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.mutableIntStateOf
import com.opensplit.ui.screens.CashFlowBarChart
import com.opensplit.ui.theme.OpenSplitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AnalyticsChartTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun selectingBarUpdatesAccessiblePeriodSummary() {
        val selected = mutableIntStateOf(0)
        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                CashFlowBarChart(
                    values = listOf(100.0, 2500.0, 750.0),
                    labels = listOf("Week 1", "Week 2", "Week 3"),
                    currency = "₹",
                    selectedIndex = selected.intValue,
                    onSelect = { selected.intValue = it }
                )
            }
        }

        compose.onNodeWithContentDescription("Week 2, ₹2.5k").performClick()
        compose.waitForIdle()

        assertEquals(1, selected.intValue)
        compose.onNodeWithText("Week 2 · ₹2.5k").assertIsDisplayed()
    }
}
