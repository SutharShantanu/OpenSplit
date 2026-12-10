package com.opensplit.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.opensplit.data.ai.AiService
import com.opensplit.data.ai.CLOUD_FREE_PROVIDER_ID
import com.opensplit.data.repository.FriendRepositoryImpl
import com.opensplit.data.update.AppUpdater
import com.opensplit.di.AppContainer
import com.opensplit.domain.model.Activity
import com.opensplit.domain.model.ActivityType
import com.opensplit.domain.model.Comment
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.ExpenseSplit
import com.opensplit.domain.model.FriendInvite
import com.opensplit.domain.model.FriendLink
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.InviteLink
import com.opensplit.domain.model.PendingInvite
import com.opensplit.domain.model.RecurrenceFrequency
import com.opensplit.domain.model.RecurrenceRule
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SettlementMethod
import com.opensplit.domain.model.SplitType
import com.opensplit.domain.model.User
import com.opensplit.domain.repository.ActivityRepository
import com.opensplit.domain.repository.AuthRepository
import com.opensplit.domain.repository.AuthState
import com.opensplit.domain.repository.ExpenseRepository
import com.opensplit.domain.repository.FriendInviteRepository
import com.opensplit.domain.repository.GroupRepository
import com.opensplit.domain.repository.InviteLinkRepository
import com.opensplit.domain.repository.PendingInviteRepository
import com.opensplit.domain.repository.SettlementRepository
import com.opensplit.domain.repository.StorageRepository
import com.opensplit.domain.repository.UserPreferencesRepository
import com.opensplit.domain.repository.UserRepository
import com.opensplit.ui.components.BusyController
import com.opensplit.ui.components.CreateGroupDialog
import com.opensplit.ui.components.InviteFriendSheet
import com.opensplit.ui.components.LocalAiService
import com.opensplit.ui.components.LocalAppUpdater
import com.opensplit.ui.components.LocalBusy
import com.opensplit.ui.components.LocalSnackbarController
import com.opensplit.ui.components.SnackbarController
import com.opensplit.ui.screens.AddExpenseScreen
import com.opensplit.ui.screens.AiProvidersSubScreen
import com.opensplit.ui.screens.AppearanceSettingsSubScreen
import com.opensplit.ui.screens.BugReportSubScreen
import com.opensplit.ui.screens.GroupDetailScreen
import com.opensplit.ui.screens.MainDashboard
import com.opensplit.ui.screens.auth.WelcomeScreen
import com.opensplit.ui.theme.OpenSplitTheme
import com.opensplit.ui.viewmodel.AuthViewModel
import com.opensplit.ui.viewmodel.GroupDetailViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File
import java.util.Calendar
import java.util.Date

/**
 * Renders full-screen UI flows and optionally updates the README screenshots in docs/screenshots
 * when invoked with `GENERATE_DOCS_SCREENSHOTS=true`. Always asserts key UI elements so normal
 * `testDebugUnitTest` verifies all screens with zero skipped tests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReadmeScreenshotsTest {

    @get:Rule
    val compose = createComposeRule()

    private val shouldCaptureDocs: Boolean
        get() = System.getenv("GENERATE_DOCS_SCREENSHOTS") == "true"

    private lateinit var context: Context
    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        markNetworkValidated(context)
        container = createSampleContainer(context)
    }

    @Test
    fun onboardingAndSignInFlows() {
        val authViewModel = AuthViewModel(container.authRepository, container.userRepository)
        compose.setContent {
            TestHarness(container) {
                WelcomeScreen(viewModel = authViewModel)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Track expenses together").assertIsDisplayed()
        captureDoc("onboarding_1.png")

        compose.onNodeWithText("Get started").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Splitting just got smarter").assertIsDisplayed()
        captureDoc("onboarding_2.png")

        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Always open. No hidden plans.").assertIsDisplayed()
        captureDoc("onboarding_3.png")

        compose.onNodeWithText("Continue to sign in").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Effortless expense sharing.").assertIsDisplayed()
        captureDoc("signin.png")
    }

    @Test
    fun mainDashboardTabsAndSheets() {
        compose.setContent {
            TestHarness(container) {
                MainDashboard(
                    appContainer = container,
                    rootNavController = rememberNavController()
                )
            }
        }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithText("Goa Trip").assertIsDisplayed()
        captureDoc("groups.png")

        compose.onNodeWithContentDescription("People", substring = true).performClick()
        compose.mainClock.advanceTimeBy(450)
        compose.waitForIdle()
        compose.onAllNodesWithText("Rahul").onFirst().assertIsDisplayed()
        compose.onNodeWithText("Your invite link").assertDoesNotExist()
        compose.onNodeWithContentDescription("Active invites and invite history").assertIsDisplayed()
        captureDoc("people.png")

        compose.onNodeWithContentDescription("Activity", substring = true).performClick()
        compose.mainClock.advanceTimeBy(450)
        compose.waitForIdle()
        compose.onAllNodesWithText("Activity").onFirst().assertIsDisplayed()
        captureDoc("activity.png")

        compose.onNodeWithContentDescription("Insights", substring = true).performClick()
        compose.mainClock.advanceTimeBy(450)
        compose.waitForIdle()
        compose.onNodeWithText("Month summary").assertIsDisplayed()
        captureDoc("insights.png")

        compose.onNodeWithContentDescription("Settings", substring = true).performClick()
        compose.mainClock.advanceTimeBy(450)
        compose.waitForIdle()
        compose.onNodeWithText("Open-Source AI").assertIsDisplayed()
        captureDoc("settings.png")
    }

    @Test
    fun newGroupSheetRenders() {
        compose.setContent {
            TestHarness(container) {
                MainDashboard(
                    appContainer = container,
                    rootNavController = rememberNavController()
                )
            }
        }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Create").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNodeWithText("New group").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithText("New group").assertIsDisplayed()
        compose.onNodeWithText("Group name").performTextInput("Goa Trip")
        compose.onNodeWithText("Trip").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        captureScreenDoc("new_group.png")
    }

    @Test
    fun inviteFriendSheetRenders() {
        compose.setContent {
            TestHarness(container) {
                MainDashboard(
                    appContainer = container,
                    rootNavController = rememberNavController()
                )
            }
        }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("People", substring = true).performClick()
        compose.mainClock.advanceTimeBy(450)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Show or scan a QR code").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription("QR code that adds you as a friend")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText("Add a friend").assertIsDisplayed()
        captureScreenDoc("invite_qr.png")
    }

    @Test
    fun inviteHistoryHeaderButtonOpensSheet() {
        compose.setContent {
            TestHarness(container) {
                MainDashboard(
                    appContainer = container,
                    rootNavController = rememberNavController()
                )
            }
        }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("People", substring = true).performClick()
        compose.mainClock.advanceTimeBy(450)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Active invites and invite history").performClick()
        compose.mainClock.advanceTimeBy(450)
        compose.waitForIdle()
        compose.onNodeWithText("Invites & history").assertIsDisplayed()
        compose.onNodeWithText("Your invite link").assertIsDisplayed()
    }

    @Test
    fun groupDetailScreenRenders() {
        val vm = GroupDetailViewModel(
            groupId = "g_goa",
            groupRepository = container.groupRepository,
            expenseRepository = container.expenseRepository,
            userRepository = container.userRepository,
            activityRepository = container.activityRepository,
            settlementRepository = container.settlementRepository,
            pendingInviteRepository = container.pendingInviteRepository,
            authRepository = container.authRepository,
            storageRepository = container.storageRepository,
            inviteLinkRepository = container.inviteLinkRepository
        )
        compose.setContent {
            TestHarness(container) {
                GroupDetailScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    onNavigateToAddExpense = {},
                    onNavigateToExpenseDetail = { _, _ -> }
                )
            }
        }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithText("Goa Trip").assertIsDisplayed()
        compose.onNodeWithText("Seafood Dinner").assertIsDisplayed()
        captureDoc("group_detail.png")
    }

    @Test
    fun addExpenseSheetRenders() {
        val vm = GroupDetailViewModel(
            groupId = "g_goa",
            groupRepository = container.groupRepository,
            expenseRepository = container.expenseRepository,
            userRepository = container.userRepository,
            activityRepository = container.activityRepository,
            settlementRepository = container.settlementRepository,
            pendingInviteRepository = container.pendingInviteRepository,
            authRepository = container.authRepository,
            storageRepository = container.storageRepository,
            inviteLinkRepository = container.inviteLinkRepository
        )
        compose.setContent {
            TestHarness(container) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AddExpenseScreen(
                        viewModel = vm,
                        onNavigateBack = {},
                        prefillAmount = 1500.0,
                        prefillDescription = "Seafood Dinner"
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithText("Manual entry").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onNodeWithText("Add expense").assertIsDisplayed()
        compose.onNodeWithText("Food").assertIsDisplayed()
        captureScreenDoc("add_expense.png")
        compose.onNodeWithText("Date, notes, receipt & repeat").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Change expense time").performScrollTo().performClick()
        compose.onNodeWithText("Type time").performScrollTo().performClick()
        compose.onNodeWithText("Use clock dial").assertIsDisplayed()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithContentDescription("Change expense time").assertIsDisplayed()
    }

    @Test
    fun aiSettingsRenders() {
        compose.setContent {
            TestHarness(container) {
                AiProvidersSubScreen(
                    activeProvider = CLOUD_FREE_PROVIDER_ID,
                    providerApiKeys = mapOf("anthropic" to "sk-ant-xxxx1234"),
                    customEndpoint = "http://localhost:11434/v1",
                    customModel = "llama3:latest",
                    onSelectProvider = {},
                    onSaveProviderKey = { _, _ -> },
                    onSaveCustomSettings = { _, _ -> },
                    aiEnabled = true,
                    disabledFeatures = setOf("INSIGHTS"),
                    providerModels = emptyMap(),
                    usage = mapOf("anthropic" to 12),
                    onToggleAi = {},
                    onToggleFeature = { _, _ -> },
                    onSetModel = { _, _ -> },
                    onTestKey = { _, _, _, _, _ -> },
                    dailyQuotaRemaining = 18,
                    dailyQuotaLimit = 20,
                    userAiPlan = "standard",
                    isDailyQuotaExhausted = false,
                    onRefreshQuota = {},
                    onBack = {}
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("OpenSplit AI").assertIsDisplayed()
        captureDoc("ai_settings.png")
    }

    @Test
    fun appearanceSettingsRenders() {
        compose.setContent {
            TestHarness(container) {
                AppearanceSettingsSubScreen(
                    theme = "light",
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
        compose.waitForIdle()
        compose.onNodeWithText("Wallpaper colours").assertIsDisplayed()
        compose.onNodeWithText("JetBrains Mono").assertDoesNotExist()
        captureDoc("appearance.png")
    }

    @Test
    fun bugReportRenders() {
        compose.setContent {
            TestHarness(container) {
                BugReportSubScreen(onBack = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Report a bug").assertIsDisplayed()
        captureDoc("bug_report.png")
    }

    private fun docPath(name: String): String {
        val docsDir = File("../docs/screenshots")
        if (!docsDir.exists()) docsDir.mkdirs()
        return "../docs/screenshots/$name"
    }

    private fun captureDoc(name: String) {
        if (shouldCaptureDocs) {
            compose.onRoot().captureRoboImage(docPath(name))
        }
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun captureScreenDoc(name: String) {
        if (shouldCaptureDocs) {
            captureScreenRoboImage(docPath(name))
        }
    }

    @Composable
    private fun TestHarness(appContainer: AppContainer, content: @Composable () -> Unit) {
        OpenSplitTheme(darkTheme = false, dynamicColor = false) {
            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()
            val snackbarController = remember(snackbarHostState, scope) { SnackbarController(snackbarHostState, scope) }
            val busyController = remember { BusyController() }
            val appUpdater = remember { AppUpdater(context) }
            CompositionLocalProvider(
                LocalSnackbarController provides snackbarController,
                LocalAiService provides appContainer.aiService,
                LocalBusy provides busyController,
                LocalAppUpdater provides appUpdater
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        content()
                    }
                }
            }
        }
    }
}

private fun markNetworkValidated(context: Context) {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val active = cm.activeNetwork ?: return
    val caps = ShadowNetworkCapabilities.newInstance()
    Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    Shadows.shadowOf(cm).setNetworkCapabilities(active, caps)
}

private fun fixedTimestamp(daysAgo: Int): Timestamp {
    val cal = Calendar.getInstance()
    val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
    if (daysAgo in 0 until dayOfMonth) {
        cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
    } else if (daysAgo > 0) {
        cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
    } else {
        cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
    }
    return Timestamp(Date(cal.timeInMillis))
}

private fun currentMonthTimestamp(dayOfMonth: Int): Timestamp {
    val cal = Calendar.getInstance()
    val maxSafe = cal.get(Calendar.DAY_OF_MONTH).coerceAtLeast(1)
    cal.set(Calendar.DAY_OF_MONTH, dayOfMonth.coerceAtMost(maxSafe))
    cal.set(Calendar.HOUR_OF_DAY, 14)
    cal.set(Calendar.MINUTE, 30)
    return Timestamp(cal.time)
}

private fun prevMonthTimestamp(dayOfMonth: Int): Timestamp {
    val cal = Calendar.getInstance()
    cal.add(Calendar.MONTH, -1)
    cal.set(Calendar.DAY_OF_MONTH, dayOfMonth.coerceAtMost(28))
    return Timestamp(cal.time)
}

private fun createSampleContainer(context: Context): AppContainer {
    val me = User(
        uid = "u_me",
        displayName = "Shantanu",
        email = "shantanu@opensplit.org",
        defaultCurrency = "INR",
        upiId = "shantanu@okaxis",
        plan = "standard"
    )
    val rahul = User(uid = "u_rahul", displayName = "Rahul", email = "rahul@example.com")
    val priya = User(uid = "u_priya", displayName = "Priya", email = "priya@example.com")
    val alex = User(uid = "u_alex", displayName = "Alex", email = "alex@example.com")
    val sam = User(uid = "u_sam", displayName = "Sam", email = "sam@example.com")
    val users = mapOf(me.uid to me, rahul.uid to rahul, priya.uid to priya, alex.uid to alex, sam.uid to sam)

    val goaGroup = Group(
        id = "g_goa",
        name = "Goa Trip",
        avatarKey = "travel",
        createdBy = me.uid,
        memberIds = listOf(me.uid, rahul.uid, priya.uid),
        currency = "INR",
        createdAt = prevMonthTimestamp(10)
    )
    val aptGroup = Group(
        id = "g_apt",
        name = "Apartment 4B",
        avatarKey = "home",
        createdBy = me.uid,
        memberIds = listOf(me.uid, alex.uid),
        currency = "INR",
        createdAt = prevMonthTimestamp(5)
    )
    val coffeeGroup = Group(
        id = "g_coffee",
        name = "Coffee Club",
        avatarKey = "food",
        createdBy = me.uid,
        memberIds = listOf(me.uid, sam.uid),
        currency = "USD",
        createdAt = prevMonthTimestamp(2)
    )
    val allGroups = listOf(goaGroup, aptGroup, coffeeGroup)

    val allExpenses = listOf(
        Expense(
            id = "e1",
            groupId = "g_goa",
            description = "Seafood Dinner",
            amount = 2400.0,
            currency = "INR",
            paidBy = me.uid,
            splitType = SplitType.EQUAL,
            splits = listOf(
                ExpenseSplit(me.uid, 800.0),
                ExpenseSplit(rahul.uid, 800.0),
                ExpenseSplit(priya.uid, 800.0)
            ),
            category = "Food",
            date = currentMonthTimestamp(2),
            createdBy = me.uid
        ),
        Expense(
            id = "e2",
            groupId = "g_goa",
            description = "Beach Villa",
            amount = 6000.0,
            currency = "INR",
            paidBy = rahul.uid,
            splitType = SplitType.EQUAL,
            splits = listOf(
                ExpenseSplit(me.uid, 2000.0),
                ExpenseSplit(rahul.uid, 2000.0),
                ExpenseSplit(priya.uid, 2000.0)
            ),
            category = "Travel",
            date = currentMonthTimestamp(1),
            createdBy = rahul.uid
        ),
        Expense(
            id = "e3",
            groupId = "g_goa",
            description = "Scooter Rental",
            amount = 900.0,
            currency = "INR",
            paidBy = me.uid,
            splitType = SplitType.EQUAL,
            splits = listOf(
                ExpenseSplit(me.uid, 300.0),
                ExpenseSplit(rahul.uid, 300.0),
                ExpenseSplit(priya.uid, 300.0)
            ),
            category = "Transport",
            date = currentMonthTimestamp(1),
            createdBy = me.uid
        ),
        Expense(
            id = "e4",
            groupId = "g_apt",
            description = "Wi-Fi & Utilities",
            amount = 1800.0,
            currency = "INR",
            paidBy = me.uid,
            splitType = SplitType.EQUAL,
            splits = listOf(
                ExpenseSplit(me.uid, 900.0),
                ExpenseSplit(alex.uid, 900.0)
            ),
            recurrence = RecurrenceRule(frequency = RecurrenceFrequency.MONTHLY),
            category = "Utilities",
            date = currentMonthTimestamp(1),
            createdBy = me.uid
        ),
        Expense(
            id = "e5",
            groupId = "g_coffee",
            description = "Artisan Pour Over",
            amount = 18.0,
            currency = "USD",
            paidBy = sam.uid,
            splitType = SplitType.EQUAL,
            splits = listOf(
                ExpenseSplit(me.uid, 9.0),
                ExpenseSplit(sam.uid, 9.0)
            ),
            category = "Coffee",
            date = currentMonthTimestamp(1),
            createdBy = sam.uid
        ),
        Expense(
            id = "e6",
            groupId = "g_apt",
            description = "Groceries Run",
            amount = 2400.0,
            currency = "INR",
            paidBy = me.uid,
            splitType = SplitType.EQUAL,
            splits = listOf(
                ExpenseSplit(me.uid, 1200.0),
                ExpenseSplit(alex.uid, 1200.0)
            ),
            category = "Groceries",
            date = prevMonthTimestamp(12),
            createdBy = me.uid
        )
    )

    val allSettlements = listOf(
        Settlement(
            id = "s1",
            groupId = "g_goa",
            fromUid = priya.uid,
            toUid = me.uid,
            amount = 500.0,
            currency = "INR",
            date = fixedTimestamp(daysAgo = 0),
            method = SettlementMethod.UPI
        )
    )

    val allActivities = listOf(
        Activity(
            id = "a1",
            type = ActivityType.EXPENSE_ADDED,
            actorUid = me.uid,
            message = "You added 'Seafood Dinner' (₹2,400.00) in 'Goa Trip'",
            timestamp = fixedTimestamp(daysAgo = 0),
            relatedExpenseId = "e1",
            groupId = "g_goa"
        ),
        Activity(
            id = "a3",
            type = ActivityType.EXPENSE_ADDED,
            actorUid = rahul.uid,
            message = "Rahul added 'Beach Villa' (₹6,000.00) in 'Goa Trip'",
            timestamp = fixedTimestamp(daysAgo = 1),
            relatedExpenseId = "e2",
            groupId = "g_goa"
        ),
        Activity(
            id = "a4",
            type = ActivityType.EXPENSE_ADDED,
            actorUid = me.uid,
            message = "You added 'Wi-Fi & Utilities' (₹1,800.00) in 'Apartment 4B'",
            timestamp = fixedTimestamp(daysAgo = 2),
            relatedExpenseId = "e4",
            groupId = "g_apt"
        )
    )

    val authRepo = object : AuthRepository {
        override val currentUser: FirebaseUser? = null
        override val currentUserId: String = me.uid
        override fun getAuthState(): Flow<AuthState> = flowOf(AuthState.LoggedIn(me.uid))
        override suspend fun getCurrentUserId(): String = me.uid
        override suspend fun signInWithEmail(email: String, password: String) = Result.success(me.uid)
        override suspend fun signUpWithEmail(email: String, password: String) = Result.success(me.uid)
        override suspend fun signInWithGoogle(idToken: String) = Result.success(me.uid)
        override suspend fun sendPasswordResetEmail(email: String) = Result.success(Unit)
        override suspend fun confirmPasswordReset(oobCode: String, newPassword: String) = Result.success(Unit)
        override suspend fun updateProfile(displayName: String) = Result.success(Unit)
        override suspend fun reauthenticateWithEmail(password: String) = Result.success(Unit)
        override suspend fun reauthenticateWithGoogle(idToken: String) = Result.success(Unit)
        override suspend fun deleteAccount() = Result.success(Unit)
        override suspend fun signOut() {}
    }

    val userRepo = object : UserRepository {
        override suspend fun getUser(uid: String) = users[uid]
        override fun getUserFlow(uid: String) = flowOf(users[uid])
        override suspend fun saveUser(user: User) = Result.success(Unit)
        override suspend fun createUserIfNotFound(uid: String, displayName: String?, email: String?, photoUrl: String?) = Result.success(Unit)
        override suspend fun updateCurrency(currency: String) = Result.success(Unit)
        override suspend fun updateUpiId(upiId: String?) = Result.success(Unit)
        override suspend fun updateUser(user: User) = Result.success(Unit)
        override suspend fun updateLastSeenActivity(uid: String, timestamp: Timestamp) = Result.success(Unit)
        override fun searchUsersByEmail(query: String) = flowOf(emptyList<User>())
    }

    val groupRepo = object : GroupRepository {
        override fun getGroupsForUser(userId: String) = flowOf(allGroups)
        override suspend fun getGroup(groupId: String) = allGroups.firstOrNull { it.id == groupId }
        override fun getGroupFlow(groupId: String) = flowOf(allGroups.firstOrNull { it.id == groupId })
        override suspend fun getOrCreateDirectGroup(me: String, other: String, currency: String) = Result.success(goaGroup)
        override suspend fun createGroup(group: Group) = Result.success("new_g")
        override suspend fun updateGroup(group: Group) = Result.success(Unit)
        override suspend fun deleteGroup(groupId: String) = Result.success(Unit)
    }

    val expenseRepo = object : ExpenseRepository {
        // Mirror ExpenseRepositoryImpl: an empty onStart placeholder, then the real list (AnalyticsViewModel drops the first).
        override fun getExpensesForGroup(groupId: String) = flowOf(emptyList(), allExpenses.filter { it.groupId == groupId })
        override fun getExpensesForUser(userId: String) = flowOf(emptyList(), allExpenses)
        override fun getCommentsForExpense(groupId: String, expenseId: String) = flowOf(emptyList<Comment>())
        override suspend fun addComment(groupId: String, expenseId: String, comment: Comment) = Result.success("c1")
        override suspend fun addExpense(expense: Expense) = Result.success("e_new")
        override suspend fun updateExpense(expense: Expense, actorUid: String) = Result.success(Unit)
        override suspend fun deleteExpense(groupId: String, expenseId: String) = Result.success(Unit)
        override suspend fun restoreExpense(groupId: String, expenseId: String) = Result.success(Unit)
        override suspend fun purgeExpense(groupId: String, expenseId: String) = Result.success(Unit)
        override fun getDeletedExpensesForGroups(groupIds: List<String>) = flowOf(emptyList<Expense>())
        override suspend fun getDueRecurringExpenses(groupId: String, nowSeconds: Long) = emptyList<Expense>()
    }

    val settlementRepo = object : SettlementRepository {
        override fun getSettlementsForGroup(groupId: String) = flowOf(allSettlements.filter { it.groupId == groupId })
        override suspend fun addSettlement(groupId: String, settlement: Settlement) = Result.success("s_new")
        override suspend fun undoSettlement(groupId: String, settlementId: String) = Result.success(Unit)
    }

    val activityRepo = object : ActivityRepository {
        override fun getActivityForGroup(groupId: String) = flowOf(allActivities.filter { it.groupId == groupId })
        override fun getActivityForUser(userId: String, groupIds: List<String>) = flowOf(allActivities)
        override suspend fun logActivity(groupId: String, activity: Activity) = Result.success("a_new")
    }

    val pendingInviteRepo = object : PendingInviteRepository {
        override fun getPendingInvites(groupId: String) = flowOf(emptyList<PendingInvite>())
        override suspend fun addInvite(invite: PendingInvite) = Result.success("pi_1")
        override suspend fun revokeInvite(groupId: String, inviteId: String) = Result.success(Unit)
    }

    val friendInviteRepo = object : FriendInviteRepository {
        override fun getInvites(inviterUid: String) = flowOf(emptyList<FriendInvite>())
        override suspend fun sendInvite(inviterUid: String, email: String, inviterName: String) = Result.success("fi_1")
        override suspend fun revokeInvite(inviteId: String) = Result.success(Unit)
        override fun getIncomingInvites(email: String) = flowOf(emptyList<FriendInvite>())
        override suspend fun respond(inviteId: String, accept: Boolean) = Result.success(Unit)
        override suspend fun getOrCreateFriendLink(uid: String, displayName: String) = Result.success(
            FriendLink("https://opensplit-fe83f.firebaseapp.com/friend/demoFriendToken123", "demoFriendToken123", fixedTimestamp(-29))
        )
        override suspend fun acceptFriendLink(token: String, me: String, currency: String) = Result.success("u_rahul")
    }

    val inviteLinkRepo = object : InviteLinkRepository {
        override suspend fun create(group: Group, createdBy: String, expiresInSeconds: Long?, maxUses: Int) =
            Result.success(InviteLink(token = "joinToken123", groupId = group.id, groupName = group.name, createdBy = createdBy))
        override suspend fun get(token: String): InviteLink? = null
        override suspend fun isMember(groupId: String, uid: String) = false
        override fun linksForGroup(groupId: String) = flowOf(emptyList<InviteLink>())
        override suspend fun revoke(token: String) = Result.success(Unit)
        override suspend fun join(token: String, uid: String) = Result.success("g_goa")
    }

    val storageRepo = object : StorageRepository {
        override suspend fun uploadReceipt(groupId: String, localUri: android.net.Uri) = Result.success("")
    }

    val prefsRepo = InMemoryPreferencesRepository()
    val fakeAiService = AiService(prefs = prefsRepo, hasSignedInUser = { true }).apply {
        userAiPlan.value = "open_source"
        dailyQuotaLimit.value = 20
        dailyQuotaRemaining.value = 18
        isDailyQuotaExhausted.value = false
    }

    return AppContainer(
        applicationContext = context,
        authRepositoryOverride = authRepo,
        userRepositoryOverride = userRepo,
        activityRepositoryOverride = activityRepo,
        groupRepositoryOverride = groupRepo,
        expenseRepositoryOverride = expenseRepo,
        settlementRepositoryOverride = settlementRepo,
        pendingInviteRepositoryOverride = pendingInviteRepo,
        friendInviteRepositoryOverride = friendInviteRepo,
        inviteLinkRepositoryOverride = inviteLinkRepo,
        userPreferencesRepositoryOverride = prefsRepo,
        friendRepositoryOverride = FriendRepositoryImpl(groupRepo, expenseRepo, settlementRepo),
        storageRepositoryOverride = storageRepo,
        aiServiceOverride = fakeAiService
    )
}

private class InMemoryPreferencesRepository : UserPreferencesRepository {
    private val theme = MutableStateFlow("light")
    private val primer = MutableStateFlow(true)
    private val notifications = MutableStateFlow(true)
    private val disabledNotifications = MutableStateFlow<Set<String>>(emptySet())
    private val budgets = MutableStateFlow(mapOf("Food" to 6000.0, "Travel" to 10000.0, "Utilities" to 3000.0))
    private val muted = MutableStateFlow<Set<String>>(emptySet())
    private val pinned = MutableStateFlow(listOf("g_goa"))
    private val archived = MutableStateFlow<Set<String>>(emptySet())
    private val openAiKey = MutableStateFlow("")
    private val geminiKey = MutableStateFlow("")
    private val aiProvider = MutableStateFlow(CLOUD_FREE_PROVIDER_ID)
    private val dynamicColor = MutableStateFlow(false)
    private val font = MutableStateFlow("default")
    private val reduceMotion = MutableStateFlow(false)
    private val haptics = MutableStateFlow(true)
    private val paymentDetection = MutableStateFlow(false)
    private val detectCredits = MutableStateFlow(true)
    private val detectRefunds = MutableStateFlow(false)
    private val providerKeys = MutableStateFlow<Map<String, String>>(emptyMap())
    private val customEndpoint = MutableStateFlow("http://localhost:11434/v1")
    private val customModel = MutableStateFlow("llama3:latest")
    private val aiEnabled = MutableStateFlow(true)
    private val disabledFeatures = MutableStateFlow<Set<String>>(emptySet())
    private val providerModels = MutableStateFlow<Map<String, String>>(emptyMap())
    private val usage = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val tokens = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val lastSeen = MutableStateFlow(System.currentTimeMillis() / 1000)

    override val themeFlow: Flow<String> = theme
    override suspend fun setTheme(theme: String) { this.theme.value = theme }
    override val hasCompletedPermissionPrimer: Flow<Boolean> = primer
    override suspend fun setHasCompletedPermissionPrimer(completed: Boolean) { primer.value = completed }
    override val notificationsEnabledFlow: Flow<Boolean> = notifications
    override suspend fun setNotificationsEnabled(enabled: Boolean) { notifications.value = enabled }
    override val disabledNotificationTypesFlow: Flow<Set<String>> = disabledNotifications
    override suspend fun setNotificationTypeEnabled(typeId: String, enabled: Boolean) {
        disabledNotifications.value = if (enabled) disabledNotifications.value - typeId else disabledNotifications.value + typeId
    }
    override val categoryBudgetsFlow: Flow<Map<String, Double>> = budgets
    override suspend fun setCategoryBudget(category: String, amount: Double?) {
        budgets.value = if (amount == null) budgets.value - category else budgets.value + (category to amount)
    }
    override val mutedGroupIdsFlow: Flow<Set<String>> = muted
    override suspend fun setGroupMuted(groupId: String, muted: Boolean) {
        this.muted.value = if (muted) this.muted.value + groupId else this.muted.value - groupId
    }
    override val pinnedGroupIdsFlow: Flow<List<String>> = pinned
    override suspend fun togglePinnedGroup(groupId: String): Boolean {
        pinned.value = if (groupId in pinned.value) pinned.value - groupId else (pinned.value + groupId).take(3)
        return true
    }
    override suspend fun setPinnedGroups(ordered: List<String>) { pinned.value = ordered }
    override val archivedGroupIdsFlow: Flow<Set<String>> = archived
    override suspend fun setGroupArchived(groupId: String, archived: Boolean) {
        this.archived.value = if (archived) this.archived.value + groupId else this.archived.value - groupId
    }
    override val openAiApiKeyFlow: Flow<String> = openAiKey
    override suspend fun setOpenAiApiKey(key: String) { openAiKey.value = key }
    override val geminiApiKeyFlow: Flow<String> = geminiKey
    override suspend fun setGeminiApiKey(key: String) { geminiKey.value = key }
    override val aiProviderFlow: Flow<String> = aiProvider
    override suspend fun setAiProvider(provider: String) { aiProvider.value = provider }
    override val dynamicColorFlow: Flow<Boolean> = dynamicColor
    override suspend fun setDynamicColor(enabled: Boolean) { dynamicColor.value = enabled }
    override val fontFlow: Flow<String> = font
    override suspend fun setFont(font: String) { this.font.value = font }
    override val reduceMotionFlow: Flow<Boolean> = reduceMotion
    override suspend fun setReduceMotion(enabled: Boolean) { reduceMotion.value = enabled }
    override val hapticsFlow: Flow<Boolean> = haptics
    override suspend fun setHaptics(enabled: Boolean) { haptics.value = enabled }
    override val paymentDetectionFlow: Flow<Boolean> = paymentDetection
    override suspend fun setPaymentDetection(enabled: Boolean) { paymentDetection.value = enabled }
    override val detectCreditsFlow: Flow<Boolean> = detectCredits
    override suspend fun setDetectCredits(enabled: Boolean) { detectCredits.value = enabled }
    override val detectRefundsFlow: Flow<Boolean> = detectRefunds
    override suspend fun setDetectRefunds(enabled: Boolean) { detectRefunds.value = enabled }
    override val providerApiKeysFlow: Flow<Map<String, String>> = providerKeys
    override suspend fun setProviderApiKey(providerId: String, key: String) {
        providerKeys.value = if (key.isBlank()) providerKeys.value - providerId else providerKeys.value + (providerId to key)
    }
    override val customEndpointFlow: Flow<String> = customEndpoint
    override suspend fun setCustomEndpoint(endpoint: String) { customEndpoint.value = endpoint }
    override val customModelFlow: Flow<String> = customModel
    override suspend fun setCustomModel(model: String) { customModel.value = model }
    override val aiEnabledFlow: Flow<Boolean> = aiEnabled
    override suspend fun setAiEnabled(enabled: Boolean) { aiEnabled.value = enabled }
    override val aiDisabledFeaturesFlow: Flow<Set<String>> = disabledFeatures
    override suspend fun setAiFeatureEnabled(featureId: String, enabled: Boolean) {
        disabledFeatures.value = if (enabled) disabledFeatures.value - featureId else disabledFeatures.value + featureId
    }
    override val providerModelsFlow: Flow<Map<String, String>> = providerModels
    override suspend fun setProviderModel(providerId: String, model: String) {
        providerModels.value = providerModels.value + (providerId to model)
    }
    override val aiUsageFlow: Flow<Map<String, Int>> = usage
    override val aiTokensFlow: Flow<Map<String, Int>> = tokens
    override suspend fun incrementAiUsage(providerId: String, tokens: Int) {
        usage.value = usage.value + (providerId to (usage.value[providerId] ?: 0) + 1)
        this.tokens.value = this.tokens.value + (providerId to (this.tokens.value[providerId] ?: 0) + tokens)
    }
    override val lastSeenActivityFlow: Flow<Long> = lastSeen
    override suspend fun setLastSeenActivity(epochSeconds: Long) { lastSeen.value = epochSeconds }
    override suspend fun exportSettings(): String = "{}"
    override suspend fun importSettings(json: String): Int = 0
}
