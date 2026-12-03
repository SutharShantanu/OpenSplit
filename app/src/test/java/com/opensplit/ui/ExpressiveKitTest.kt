package com.opensplit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import com.opensplit.ui.components.DigitRoll
import com.opensplit.ui.components.ExpressiveBottomSheetHeader
import com.opensplit.ui.components.ExpressiveCard
import com.opensplit.ui.components.ExpressiveGroupedList
import com.opensplit.ui.components.ExpressiveRotaryDial
import com.opensplit.ui.components.ExpressiveSlider
import com.opensplit.ui.components.ExpressiveStatTile
import com.opensplit.ui.components.ExpressiveSummaryList
import com.opensplit.ui.components.ExpressiveTone
import com.opensplit.ui.components.ExpressiveValuePill
import com.opensplit.ui.components.ShapeAvatar
import com.opensplit.ui.components.StatusBadge
import com.opensplit.ui.components.SummaryLineItem
import com.opensplit.ui.components.ValueDirection
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExpressiveKitTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun digitRoll_exposesUnifiedContentDescriptionAndUpdates() {
        var amount by mutableStateOf("₹1,250.00")
        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                DigitRoll(
                    text = amount,
                    style = MaterialTheme.typography.headlineLarge,
                    contentDescription = "Total $amount"
                )
            }
        }
        compose.onNodeWithContentDescription("Total ₹1,250.00").assertIsDisplayed()
        amount = "₹2,500.50"
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Total ₹2,500.50").assertIsDisplayed()
    }

    @Test
    fun rotaryDial_supportsAccessibleStepButtonsAndRangeSemantics() {
        var lastTip = 15
        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                var tip by remember { mutableIntStateOf(15) }
                ExpressiveRotaryDial(
                    label = "Fine-tune tip",
                    value = tip,
                    onValueChange = {
                        tip = it
                        lastTip = it
                    },
                    range = 0..30,
                    step = 1,
                    majorEvery = 5,
                    formatValue = { "$it%" }
                )
            }
        }
        compose.onNodeWithContentDescription("Fine-tune tip")
            .assertRangeInfoEquals(ProgressBarRangeInfo(15f, 0f..30f, steps = 29))

        compose.onNodeWithContentDescription("Increase Fine-tune tip").performClick()
        compose.waitForIdle()
        assertEquals(16, lastTip)
        compose.onNodeWithText("16%").assertIsDisplayed()

        compose.onNodeWithContentDescription("Decrease Fine-tune tip").performClick()
        compose.waitForIdle()
        assertEquals(15, lastTip)
    }

    @Test
    fun slider_stepsCleanlyWithAccessibleButtons() {
        var latestLimit = 5000f
        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                var limit by remember { mutableFloatStateOf(5000f) }
                ExpressiveSlider(
                    label = "Monthly limit",
                    value = limit,
                    onValueChange = {
                        limit = it
                        latestLimit = it
                    },
                    valueRange = 500f..50000f,
                    stepAmount = 500f,
                    formatValue = { "₹${it.toInt()}" }
                )
            }
        }
        compose.onNodeWithText("₹5000").assertIsDisplayed()
        compose.onNodeWithContentDescription("Increase Monthly limit").performClick()
        compose.waitForIdle()
        assertEquals(5500f, latestLimit, 0.01f)
        compose.onNodeWithText("₹5500").assertIsDisplayed()
    }

    @Test
    fun expressiveKitContainersAndDataDisplaysRenderTogether() {
        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ExpressiveBottomSheetHeader(
                            title = "Review receipt",
                            subtitle = "3 items scanned",
                            eyebrow = "AI scan",
                            icon = OpenSplitIcons.ReceiptLong,
                            onDismiss = {}
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExpressiveStatTile(
                                label = "This month",
                                value = "₹1,250.00",
                                highlighted = true,
                                modifier = Modifier.weight(1f)
                            )
                            ExpressiveStatTile(
                                label = "Last month",
                                value = "₹980.00",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExpressiveValuePill(
                                valueText = "12%",
                                direction = ValueDirection.Down,
                                suffix = "vs last month"
                            )
                            StatusBadge(label = "Synced", tone = ExpressiveTone.Positive, liveDot = true)
                            ShapeAvatar(morphed = true) { Text("O") }
                        }
                        ExpressiveCard(onClick = {}) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Receipt summary")
                            }
                        }
                        ExpressiveSummaryList(
                            rows = listOf(
                                SummaryLineItem("Items subtotal", "₹1,000.00"),
                                SummaryLineItem("Delivery", "Free", tone = ExpressiveTone.Positive),
                                SummaryLineItem("Total", "₹1,000.00", isTotal = true)
                            ),
                            footnote = "Split across 3 members"
                        )
                        ExpressiveGroupedList(
                            items = listOf("First row", "Second row")
                        ) { _, label ->
                            Text(label, modifier = Modifier.padding(16.dp))
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Review receipt").assertIsDisplayed()
        compose.onNodeWithText("Free").assertIsDisplayed()
        compose.onAllNodesWithText("₹1,000.00").assertCountEquals(2)
        compose.onNodeWithContentDescription("Down 12% vs last month").assertIsDisplayed()
    }
}
