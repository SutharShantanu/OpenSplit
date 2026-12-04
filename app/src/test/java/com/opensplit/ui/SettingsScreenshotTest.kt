package com.opensplit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.opensplit.domain.model.User
import com.opensplit.ui.components.AppNavigationBar
import com.opensplit.ui.components.AppNavigationItem
import com.opensplit.ui.screens.AccountOverviewScreen
import com.opensplit.ui.screens.AiProvidersSubScreen
import com.opensplit.ui.screens.AppearanceSettingsSubScreen
import com.opensplit.ui.screens.BugReportSubScreen
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTheme
import com.opensplit.ui.viewmodel.AccountUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Golden images for settings screens in light and dark; run `./gradlew recordRoborazziDebug` to refresh. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun aiContent(dark: Boolean) {
        compose.setContent {
            OpenSplitTheme(darkTheme = dark, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    AiProvidersSubScreen(
                        activeProvider = "anthropic",
                        providerApiKeys = mapOf("anthropic" to "sk-ant-xxxx1234"),
                        customEndpoint = "http://localhost:11434/v1",
                        customModel = "llama3:latest",
                        onSelectProvider = {}, onSaveProviderKey = { _, _ -> }, onSaveCustomSettings = { _, _ -> },
                        aiEnabled = true, disabledFeatures = setOf("INSIGHTS"), providerModels = emptyMap(),
                        usage = mapOf("anthropic" to 12),
                        onToggleAi = {}, onToggleFeature = { _, _ -> }, onSetModel = { _, _ -> },
                        onTestKey = { _, _, _, _, _ -> }, onBack = {}
                    )
                }
            }
        }
    }

    private fun accountContent(dark: Boolean) {
        compose.setContent {
            OpenSplitTheme(darkTheme = dark, dynamicColor = false) {
                val snackbarHostState = androidx.compose.runtime.remember { androidx.compose.material3.SnackbarHostState() }
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val snackbarController = androidx.compose.runtime.remember {
                    com.opensplit.ui.components.SnackbarController(snackbarHostState, scope)
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    com.opensplit.ui.components.LocalSnackbarController provides snackbarController
                ) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                AccountOverviewScreen(
                                    data = AccountUiState(
                                        user = User(
                                            uid = "",
                                            displayName = "Shantanu",
                                            email = "shantanu@opensplit.org"
                                        ),
                                        groupCount = 3,
                                        friendCount = 8,
                                        netByCurrency = mapOf("INR" to 2450.0),
                                        defaultCurrency = "INR",
                                        allExpenses = emptyList(),
                                        pendingInvites = emptyList()
                                    ),
                                    theme = if (dark) "dark" else "light",
                                    dynamicColor = true,
                                    aiProvider = "anthropic",
                                    providerApiKeys = mapOf("anthropic" to "sk-..."),
                                    onSelectCategory = {},
                                    onSignOutClick = {},
                                    onNavigateToHistory = {},
                                    onNavigateToActivity = {}
                                )
                            }
                            AppNavigationBar(
                                items = listOf(
                                    AppNavigationItem("Groups", OpenSplitIcons.Groups, false, {}),
                                    AppNavigationItem("People", OpenSplitIcons.Friends, false, {}),
                                    AppNavigationItem("Activity", OpenSplitIcons.Activity, false, {}),
                                    AppNavigationItem("Insights", OpenSplitIcons.Insights, false, {}),
                                    AppNavigationItem("Settings", OpenSplitIcons.Account, true, {})
                                ),
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun appearanceContent(dark: Boolean, fontScale: Float = 1f, rtl: Boolean = false) {
        compose.setContent {
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(baseDensity.density, fontScale),
                androidx.compose.ui.platform.LocalLayoutDirection provides if (rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
            ) {
            OpenSplitTheme(darkTheme = dark, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    AppearanceSettingsSubScreen(
                        theme = if (dark) "dark" else "light",
                        onThemeChange = {},
                        font = "default",
                        onFontChange = {},
                        dynamicColor = false,
                        onDynamicColorChange = {},
                        reduceMotion = false,
                        onReduceMotionChange = {},
                        haptics = true,
                        onHapticsChange = {},
                        onBack = {}
                    )
                }
            }
            }
        }
    }

    private fun bugReportContent(dark: Boolean, fontScale: Float = 1f) {
        compose.setContent {
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(baseDensity.density, fontScale)
            ) {
            OpenSplitTheme(darkTheme = dark, dynamicColor = false) {
                val snackbarHostState = androidx.compose.runtime.remember { androidx.compose.material3.SnackbarHostState() }
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val snackbarController = androidx.compose.runtime.remember {
                    com.opensplit.ui.components.SnackbarController(snackbarHostState, scope)
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    com.opensplit.ui.components.LocalSnackbarController provides snackbarController
                ) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        BugReportSubScreen(onBack = {})
                    }
                }
            }
            }
        }
    }

    @Test
    fun aiSettingsLight() {
        aiContent(dark = false)
        compose.onRoot().captureRoboImage("src/test/screenshots/ai_settings_light.png")
    }

    @Test
    fun aiSettingsDark() {
        aiContent(dark = true)
        compose.onRoot().captureRoboImage("src/test/screenshots/ai_settings_dark.png")
    }

    @Test
    fun accountOverviewLight() {
        accountContent(dark = false)
        compose.onRoot().captureRoboImage("src/test/screenshots/settings_light.png")
    }

    @Test
    fun accountOverviewDark() {
        accountContent(dark = true)
        compose.onRoot().captureRoboImage("src/test/screenshots/settings_dark.png")
    }

    @Test
    fun appearanceSettingsLight() {
        appearanceContent(dark = false)
        compose.onRoot().captureRoboImage("src/test/screenshots/appearance_light.png")
    }

    @Test
    fun appearanceSettingsDarkAndScaledAndRtl() {
        appearanceContent(dark = true, fontScale = 2.0f, rtl = true)
        compose.onRoot().captureRoboImage("src/test/screenshots/appearance_dark_2x_rtl.png")
    }

    @Test
    fun bugReportLight() {
        bugReportContent(dark = false)
        compose.onRoot().captureRoboImage("src/test/screenshots/bug_report_light.png")
    }

    @Test
    fun bugReportDarkAndScaled() {
        bugReportContent(dark = true, fontScale = 2.0f)
        compose.onRoot().captureRoboImage("src/test/screenshots/bug_report_dark_2x.png")
    }
}
