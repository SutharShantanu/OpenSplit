package com.opensplit.ui

import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.opensplit.ui.components.CollapsibleSection
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTheme
import com.opensplit.ui.theme.appIconButtonShapes
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CollapsibleSectionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun activeStartsExpandedAndCollapsesOnTap_expiredStartsCollapsedAndExpandsOnTap() {
        var revoked = false
        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false, reduceMotion = true) {
                androidx.compose.foundation.layout.Column {
                    CollapsibleSection(title = "Active", count = 1, initiallyExpanded = true) {
                        Text("alice@opensplit.test")
                        IconButton(shapes = appIconButtonShapes(), onClick = { revoked = true }) {
                            SymbolIcon(OpenSplitIcons.DeleteOutline, contentDescription = "Revoke invite")
                        }
                    }
                    CollapsibleSection(title = "Expired", count = 1, initiallyExpanded = false) {
                        Text("old@opensplit.test")
                    }
                }
            }
        }

        compose.onNodeWithText("alice@opensplit.test").assertIsDisplayed()
        compose.onNodeWithText("old@opensplit.test").assertDoesNotExist()

        compose.onNodeWithContentDescription("Revoke invite").performClick()
        assertTrue(revoked)

        compose.onNodeWithText("Active").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("alice@opensplit.test").assertDoesNotExist()

        compose.onNodeWithText("Expired").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("old@opensplit.test").assertIsDisplayed()
    }

    @Test
    fun exposesExpandedCollapsedStateInRtl() {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                OpenSplitTheme(darkTheme = false, dynamicColor = false, reduceMotion = true) {
                    CollapsibleSection(title = "Active", count = 1, initiallyExpanded = false) {
                        Text("rtl@opensplit.test")
                    }
                }
            }
        }

        compose.onNodeWithText("Active").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
        compose.onNodeWithText("Active").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Active").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
        compose.onNodeWithText("rtl@opensplit.test").assertIsDisplayed()
    }
}
