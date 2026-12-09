package com.opensplit.ui

import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.opensplit.ui.components.DailySpendPulseChart
import com.opensplit.ui.components.InteractiveCategoryDonutChart
import com.opensplit.ui.components.SpendTrendLineChart
import com.opensplit.ui.screens.CashFlowBarChart
import com.opensplit.ui.theme.OpenSplitTheme
import com.opensplit.ui.viewmodel.CategorySpend
import com.opensplit.ui.viewmodel.DailySpendPoint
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
    @Config(qualifiers = "ar-rEG-ldrtl-w320dp-h640dp-xxhdpi")
    fun denseBarsRemainReachableAtLargeFontScaleInRtl() {
        val selected = mutableIntStateOf(0)
        compose.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)
            ) {
                OpenSplitTheme(dynamicColor = false) {
                    CashFlowBarChart(List(12) { 100.0 }, (1..12).map { "Month $it" }, "₹",
                        selected.intValue, { selected.intValue = it })
                }
            }
        }
        compose.onNodeWithContentDescription("Month 12,", substring = true)
            .performScrollTo().assertWidthIsAtLeast(48.dp).assertIsDisplayed().performClick()
        assertEquals(11, selected.intValue)
    }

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
        compose.onNodeWithText("Week 2").assertIsDisplayed()
        compose.onNodeWithText("2,500", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Up 2400 percent versus previous period").assertIsDisplayed()
        compose.onNodeWithContentDescription("Average ₹1.1k per period").assertExists()
    }

    @Test
    fun trendAndDailyAndCategoryDonutChartsRenderSummaries() {
        val selectedCategory = mutableStateOf<String?>("Food")
        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                androidx.compose.foundation.layout.Column {
                    SpendTrendLineChart(
                        values = listOf(500.0, 1400.0, 900.0),
                        labels = listOf("Oct", "Nov", "Dec"),
                        currency = "₹",
                        selectedIndex = 1
                    )
                    DailySpendPulseChart(
                        series = listOf(
                            DailySpendPoint(1, "Dec 1", 400.0),
                            DailySpendPoint(2, "Dec 2", 1200.0)
                        ),
                        currency = "₹"
                    )
                    InteractiveCategoryDonutChart(
                        categories = listOf(
                            CategorySpend("Food", 1200.0, 0.75f, count = 2),
                            CategorySpend("Coffee", 400.0, 0.25f, count = 1)
                        ),
                        currency = "₹",
                        selectedCategory = selectedCategory.value,
                        onSelectCategory = { selectedCategory.value = it }
                    )
                }
            }
        }

        compose.onNodeWithText("Nov · ₹1.4k").assertIsDisplayed()
        compose.onNodeWithText("Daily spend pulse").assertIsDisplayed()
        compose.onNodeWithText("Max ₹1.2k · Avg ₹800").assertIsDisplayed()
        compose.onNodeWithText("FOOD").assertIsDisplayed()
        compose.onNodeWithText("75% of spend").assertIsDisplayed()
    }
}
