package com.opensplit.data.update

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.opensplit.data.payment.DetectedPaymentStore
import com.opensplit.data.repository.UserPreferencesRepositoryImpl
import com.opensplit.service.PaymentDetector
import com.opensplit.ui.components.LocalSnackbarController
import com.opensplit.ui.components.SnackbarController
import com.opensplit.ui.components.UpdateSheet
import com.opensplit.ui.screens.PaymentDetectionScreen
import com.opensplit.ui.theme.OpenSplitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class UpdateSheetTest {
    @get:Rule val compose = createComposeRule()

    private val sampleRelease = AppUpdater.Release(
        tag = "v1.0.81-pd",
        version = listOf(1, 0, 81),
        notes = "• Payment detection build",
        pageUrl = "https://github.com/SutharShantanu/OpenSplit/releases/tag/v1.0.81-pd",
        apkUrl = "https://github.com/SutharShantanu/OpenSplit/releases/download/v1.0.81-pd/OpenSplit-v1.0.81-pd.apk",
        apkBytes = 7_100_000L
    )

    private fun popStartedIntent(hostContext: Context?, app: Application): Intent? =
        (hostContext as? Activity)?.let { Shadows.shadowOf(it).nextStartedActivity }
            ?: Shadows.shadowOf(app).nextStartedActivity

    @Test
    fun failedInstallKeepsSheetVisibleAndRedirectsApkDownloadToBrowser() {
        val app: Application = RuntimeEnvironment.getApplication()
        val updater = AppUpdater(app)
        updater.offer(sampleRelease)
        updater.onInstallFailed("Install blocked by Play Protect or device security")
        var hostContext: Context? = null

        compose.setContent {
            hostContext = LocalContext.current
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                UpdateSheet(updater)
            }
        }

        compose.onNodeWithText("Install didn't finish").assertIsDisplayed()
        compose.onNodeWithText("Download APK in browser").assertIsDisplayed()
        compose.onNodeWithText("Try again").assertIsDisplayed()
        compose.onNodeWithText("Close").assertIsDisplayed()

        compose.onNodeWithText("Download APK in browser").performClick()
        val started = popStartedIntent(hostContext, app)
        assertNotNull(started)
        assertEquals(Intent.ACTION_VIEW, started?.action)
        assertEquals(sampleRelease.apkUrl, started?.dataString)
    }

    @Test
    fun checkFailureWithoutReleaseDoesNotOpenUpdateSheet() {
        val app: Application = RuntimeEnvironment.getApplication()
        val updater = AppUpdater(app)
        updater.onInstallFailed("Couldn't check for updates")

        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                UpdateSheet(updater)
            }
        }

        compose.onNodeWithText("Install didn't finish").assertDoesNotExist()
    }

    @Test
    fun paymentDetectionFallbackOffersDirectGitHubReleasesRedirect() {
        val app: Application = RuntimeEnvironment.getApplication()
        val updater = AppUpdater(app)
        var hostContext: Context? = null

        compose.setContent {
            hostContext = LocalContext.current
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                val hostState = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()
                CompositionLocalProvider(
                    LocalSnackbarController provides SnackbarController(hostState, scope)
                ) {
                    PaymentDetectionScreen(
                        prefs = UserPreferencesRepositoryImpl(app),
                        store = DetectedPaymentStore(File(app.cacheDir, "payments-test.json")),
                        onOpenAction = {},
                        onNavigateBack = {},
                        updater = updater
                    )
                }
            }
        }

        if (PaymentDetector.isIncluded(app)) {
            compose.onNodeWithText("Allow notification access").assertIsDisplayed()
            compose.onNodeWithText("Nothing to review").assertIsDisplayed()
            compose.onNodeWithText("Get the payment-detection build").assertDoesNotExist()
        } else {
            compose.onNodeWithText("Get the payment-detection build").assertIsDisplayed()
            compose.onNodeWithText("Open GitHub releases").assertIsDisplayed().performClick()

            val started = popStartedIntent(hostContext, app)
            assertNotNull(started)
            assertEquals(Intent.ACTION_VIEW, started?.action)
            assertEquals("https://github.com/SutharShantanu/OpenSplit/releases", started?.dataString)
        }
    }

    @Test
    fun updaterUsesExplicitChannelFlagIndependentOfManifest() {
        val app: Application = RuntimeEnvironment.getApplication()
        val updater = AppUpdater(app)
        // Normal builds default PAYMENT_DETECTION_CHANNEL to false regardless of manifest lookups.
        assertEquals(com.opensplit.BuildConfig.PAYMENT_DETECTION_CHANNEL, updater.usesPaymentDetectionChannel())
        updater.setPaymentDetectionChannelForTest(true)
        assertEquals(true, updater.usesPaymentDetectionChannel())
        updater.setPaymentDetectionChannelForTest(false)
        assertEquals(false, updater.usesPaymentDetectionChannel())

        // Standard feed allows cross-grade into newer -pd build; PD feed requires strictly newer PD version.
        assertEquals(true, AppUpdater.shouldOfferPaymentDetectionBuild(false, listOf(1, 0, 81), listOf(1, 0, 81)))
        assertEquals(false, AppUpdater.shouldOfferPaymentDetectionBuild(true, listOf(1, 0, 81), listOf(1, 0, 81)))
        assertEquals(true, AppUpdater.shouldOfferPaymentDetectionBuild(true, listOf(1, 0, 82), listOf(1, 0, 81)))
    }
}
