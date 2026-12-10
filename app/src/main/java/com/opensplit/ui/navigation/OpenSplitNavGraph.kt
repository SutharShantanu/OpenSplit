package com.opensplit.ui.navigation

import kotlinx.coroutines.flow.flatMapLatest
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.ui.components.AppLoadingIndicator

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.compose.rememberNavController
import com.opensplit.di.AppContainer
import com.opensplit.ui.theme.OpenSplitMotion
import com.opensplit.domain.repository.AuthState
import com.opensplit.ui.screens.SplashScreen
import com.opensplit.ui.screens.auth.WelcomeScreen
import com.opensplit.ui.viewmodel.AuthViewModel
import com.opensplit.ui.viewmodel.ViewModelFactory
import kotlinx.coroutines.launch

@Composable
fun OpenSplitNavGraph(
    appContainer: AppContainer,
    pendingResetOobCode: String? = null,
    onResetOobCodeConsumed: () -> Unit = {},
    pendingJoinToken: String? = null,
    onJoinTokenConsumed: () -> Unit = {},
    pendingWidgetAction: String? = null,
    onWidgetActionConsumed: () -> Unit = {}
) {
    val authViewModel: AuthViewModel = viewModel(
        factory = ViewModelFactory(appContainer)
    )

    // Create the flow once: a new flow per recomposition restarted collection at Loading, which
    // tore down and rebuilt the whole signed-in UI (and skipped the dashboard's tab animation).
    val authStateFlow = remember(appContainer) { appContainer.authRepository.getAuthState() }
    val authState by authStateFlow.collectAsStateWithLifecycle(
        initialValue = appContainer.authRepository.currentUserId?.let { AuthState.LoggedIn(it) } ?: AuthState.Loading
    )
    var splashFinished by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    if (pendingResetOobCode != null) {
        // Interrupts the normal splash/auth flow: a password-reset link can arrive whether the
        // user is logged in or out, and confirmPasswordReset doesn't need an active session.
        com.opensplit.ui.screens.SetNewPasswordScreen(
            oobCode = pendingResetOobCode,
            appContainer = appContainer,
            onDone = onResetOobCodeConsumed
        )
    } else if (!splashFinished) {
        SplashScreen(onTimeout = { splashFinished = true })
    } else {
        when (authState) {
            is AuthState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AppLoadingIndicator()
                }
            }
            is AuthState.LoggedOut -> {
                AuthNavHost(navController = rememberNavController(), authViewModel = authViewModel)
            }
            is AuthState.LoggedIn -> {
                val navController = rememberNavController()
                MainNavHost(
                    navController = navController,
                    appContainer = appContainer,
                    pendingWidgetAction = pendingWidgetAction,
                    onWidgetActionConsumed = onWidgetActionConsumed
                )
                // An invite link opened while signed in (or after signing in) lands on the join screen.
                androidx.compose.runtime.LaunchedEffect(pendingJoinToken) {
                    if (pendingJoinToken != null) {
                        navController.navigate(if (pendingJoinToken.startsWith("friend:")) "friend/${pendingJoinToken.removePrefix("friend:")}" else "join/$pendingJoinToken")
                        onJoinTokenConsumed()
                    }
                }
            }
        }
    }
}

@Composable
fun AuthNavHost(navController: NavHostController, authViewModel: AuthViewModel) {
    NavHost(navController = navController, startDestination = "welcome") {
        composable("welcome") {
            // Google is the only supported sign-in method.
            WelcomeScreen(viewModel = authViewModel)
        }
    }
}


@Composable
fun MainNavHost(
    navController: NavHostController,
    appContainer: AppContainer,
    pendingWidgetAction: String? = null,
    onWidgetActionConsumed: () -> Unit = {}
) {
    val tab = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(com.opensplit.ui.screens.DashboardTab.GROUPS) }
    var unread by remember { mutableStateOf(0) }
    val entry by navController.currentBackStackEntryAsState()
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize
    val railVisible = window.width >= 600.dp && entry != null && entry?.destination?.route != "permission_primer"
    val shortWindow = window.height < 500.dp
    // Create actions the dashboard hands to the rail's FAB; empty while another screen is on top.
    var railActions by remember { mutableStateOf<List<com.opensplit.ui.components.FabAction>>(emptyList()) }
    androidx.compose.foundation.layout.Row(Modifier.fillMaxSize()) {
        if (railVisible) {
            DashboardRail(
                selected = tab.value,
                unread = unread,
                shortWindow = shortWindow,
                expandByDefault = window.width >= 1200.dp,
                createActions = if (entry?.destination?.route == "home") railActions else emptyList()
            ) { destination ->
                tab.value = destination
                if (entry?.destination?.route != "home") navController.popBackStack("home", false)
            }
        }
        SignedInDestinations(navController, appContainer, tab, { unread = it }, { railActions = it }, pendingWidgetAction, onWidgetActionConsumed)
    }
}

@Composable
private fun SignedInDestinations(
    navController: NavHostController,
    appContainer: AppContainer,
    tab: androidx.compose.runtime.MutableState<com.opensplit.ui.screens.DashboardTab>,
    onUnreadCountChanged: (Int) -> Unit,
    onRailActions: (List<com.opensplit.ui.components.FabAction>) -> Unit,
    pendingWidgetAction: String?,
    onWidgetActionConsumed: () -> Unit
) {
    val hasCompletedPrimer by appContainer.userPreferencesRepository.hasCompletedPermissionPrimer.collectAsStateWithLifecycle(initialValue = true)
    val startDest = if (!hasCompletedPrimer) "permission_primer" else "home"
    // Actions raised inside the app (e.g. "Add expense" on a detected payment), run by the dashboard
    // the same way as widget and notification actions.
    var inAppAction by remember { mutableStateOf<String?>(null) }
    val reduceMotion = com.opensplit.ui.theme.LocalReduceMotion.current

    // M3 shared-axis (X): pushing a destination slides content forward, popping mirrors it,
    // so the back gesture reads as reversing the same motion. Defined once here so every
    // destination inherits it. `dialog()` destinations are unaffected.
    NavHost(
        navController = navController,
        startDestination = startDest,
        enterTransition = { OpenSplitMotion.sharedAxisX(forward = true, reduced = reduceMotion).targetContentEnter },
        exitTransition = { OpenSplitMotion.sharedAxisX(forward = true, reduced = reduceMotion).initialContentExit },
        popEnterTransition = { OpenSplitMotion.sharedAxisX(forward = false, reduced = reduceMotion).targetContentEnter },
        popExitTransition = { OpenSplitMotion.sharedAxisX(forward = false, reduced = reduceMotion).initialContentExit }
    ) {
        composable("permission_primer") {
            val vm = remember { com.opensplit.ui.viewmodel.PermissionPrimerViewModel(appContainer.userPreferencesRepository) }
            com.opensplit.ui.screens.PermissionPrimerScreen(
                viewModel = vm,
                onComplete = {
                    if (navController.previousBackStackEntry != null) {
                        navController.popBackStack()
                    } else {
                        navController.navigate("home") {
                            popUpTo("permission_primer") { inclusive = true }
                        }
                    }
                }
            )
        }
        composable("home") {
            com.opensplit.ui.screens.MainDashboard(
                appContainer = appContainer,
                rootNavController = navController,
                tabState = tab,
                onUnreadCountChanged = onUnreadCountChanged,
                onRailActions = onRailActions,
                pendingWidgetAction = pendingWidgetAction ?: inAppAction,
                onWidgetActionConsumed = { onWidgetActionConsumed(); inAppAction = null }
            )
        }

        composable("activity") {
            val activityViewModel: com.opensplit.ui.viewmodel.ActivityViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = ViewModelFactory(appContainer)
            )
            com.opensplit.ui.screens.ActivityScreen(
                viewModel = activityViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable("account") {
            val accountViewModel: com.opensplit.ui.viewmodel.AccountViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = ViewModelFactory(appContainer)
            )
            com.opensplit.ui.screens.AccountScreen(
                appContainer = appContainer,
                rootNavController = navController,
                viewModel = accountViewModel
            )
        }
        composable("group_detail/{groupId}") { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: return@composable
            val groupDetailViewModel: com.opensplit.ui.viewmodel.GroupDetailViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = com.opensplit.ui.viewmodel.GroupDetailViewModelFactory(groupId, appContainer)
            )
            com.opensplit.ui.screens.GroupDetailScreen(
                viewModel = groupDetailViewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToAddExpense = { navController.navigate("add_expense/$groupId") },
                onNavigateToExpenseDetail = { gId, eId -> navController.navigate("expense_detail/$gId/$eId") },
                onNavigateToSettleUp = { fUid, tUid, amt, method ->
                    val uri = buildString {
                        append("settle_up/$groupId")
                        val params = mutableListOf<String>()
                        if (!fUid.isNullOrEmpty()) params.add("fromUid=$fUid")
                        if (!tUid.isNullOrEmpty()) params.add("toUid=$tUid")
                        if (amt != null && amt > 0) params.add("amount=$amt")
                        if (method != null) params.add("method=$method")
                        if (params.isNotEmpty()) append("?${params.joinToString("&")}")
                    }
                    navController.navigate(uri)
                },
                onNavigateToEditExpense = { gId, eId -> navController.navigate("edit_expense/$gId/$eId") },
                onOpenLink = { kind, token ->
                    if (kind == "join") navController.navigate("join/$token")
                },
                onOpenSplitupSync = { navController.navigate("splitup_sync/$groupId") }
            )
        }
        composable("splitup_sync/{groupId}") { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: return@composable
            val vm: com.opensplit.ui.viewmodel.SplitupSyncViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = com.opensplit.ui.viewmodel.SplitupSyncViewModelFactory(groupId, appContainer)
            )
            com.opensplit.ui.screens.SplitupSyncScreen(vm, onNavigateBack = { navController.popBackStack() })
        }
        composable("expense_detail/{groupId}/{expenseId}") { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: return@composable
            val expenseId = backStackEntry.arguments?.getString("expenseId") ?: return@composable
            val vm: com.opensplit.ui.viewmodel.ExpenseDetailViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = com.opensplit.ui.viewmodel.ExpenseDetailViewModelFactory(groupId, expenseId, appContainer)
            )
            com.opensplit.ui.screens.ExpenseDetailScreen(
                viewModel = vm,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToEdit = { navController.navigate("edit_expense/$groupId/$expenseId") },
                onNavigateToRecurringBills = { navController.navigate("recurring_expenses") }
            )
        }

        dialog("edit_expense/{groupId}/{expenseId}", dialogProperties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: return@dialog
            val expenseId = backStackEntry.arguments?.getString("expenseId") ?: return@dialog
            val groupDetailViewModel: com.opensplit.ui.viewmodel.GroupDetailViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = com.opensplit.ui.viewmodel.GroupDetailViewModelFactory(groupId, appContainer)
            )
            val state by groupDetailViewModel.uiState.collectAsStateWithLifecycle()
            val expense = (state as? com.opensplit.ui.viewmodel.ScreenState.Success)?.data?.expenses?.find { it.id == expenseId }
            if (expense != null) {
                com.opensplit.ui.screens.AddExpenseScreen(
                    viewModel = groupDetailViewModel,
                    onNavigateBack = { navController.popBackStack() },
                    editingExpense = expense
                )
            }
        }

        composable("person_balance/{friendId}") { backStackEntry ->
            val friendId = backStackEntry.arguments?.getString("friendId") ?: return@composable
            val vm: com.opensplit.ui.viewmodel.PersonBalanceViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = com.opensplit.ui.viewmodel.PersonBalanceViewModelFactory(friendId, appContainer)
            )
            com.opensplit.ui.screens.PersonBalanceScreen(
                viewModel = vm,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToSettleUp = { groupId, fromUid, toUid, amount ->
                    val args = listOfNotNull(
                        fromUid?.let { "fromUid=$it" },
                        toUid?.let { "toUid=$it" },
                        amount?.let { "amount=$it" }
                    )
                    navController.navigate(
                        "settle_up/$groupId" + if (args.isEmpty()) "" else "?${args.joinToString("&")}"
                    )
                },
                onNavigateToGroup = { groupId -> navController.navigate("group_detail/$groupId") },
                onNavigateToAddExpense = { groupId -> navController.navigate("add_expense/$groupId") },
                onOpenExpense = { groupId, expenseId -> navController.navigate("expense_detail/$groupId/$expenseId") }
            )
        }

        dialog(
            "add_expense/{groupId}?amount={amount}&desc={desc}&paymentId={paymentId}&tab={tab}&sourceCurrency={sourceCurrency}&direction={direction}",
            arguments = listOf("amount", "desc", "paymentId", "tab", "sourceCurrency", "direction").map {
                androidx.navigation.navArgument(it) { type = androidx.navigation.NavType.StringType; nullable = true; defaultValue = null }
            },
            dialogProperties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: return@dialog
            // Set when the form was opened from a detected payment.
            val paymentId = backStackEntry.arguments?.getString("paymentId")?.toLongOrNull()
            val groupDetailViewModel: com.opensplit.ui.viewmodel.GroupDetailViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = com.opensplit.ui.viewmodel.GroupDetailViewModelFactory(groupId, appContainer)
            )
            com.opensplit.ui.screens.AddExpenseScreen(
                viewModel = groupDetailViewModel,
                onNavigateBack = { navController.popBackStack() },
                prefillAmount = backStackEntry.arguments?.getString("amount")?.toDoubleOrNull(),
                prefillDescription = backStackEntry.arguments?.getString("desc"),
                startInManualMode = backStackEntry.arguments?.getString("tab") == "manual",
                prefillSourceCurrency = backStackEntry.arguments?.getString("sourceCurrency"),
                prefillDirection = backStackEntry.arguments?.getString("direction"),
                onSaved = { paymentId?.let { appContainer.detectedPayments.setStatus(it, com.opensplit.data.payment.DetectedPayment.Status.ADDED) } }
            )
        }

        composable(
            route = "settle_up/{groupId}?fromUid={fromUid}&toUid={toUid}&amount={amount}&paymentId={paymentId}&method={method}&direction={direction}&counterparty={counterparty}&sourceCurrency={sourceCurrency}",
            arguments = listOf(
                "fromUid", "toUid", "amount", "paymentId", "method",
                "direction", "counterparty", "sourceCurrency"
            ).map {
                androidx.navigation.navArgument(it) {
                    type = androidx.navigation.NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            }
        ) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: return@composable
            val fromUid = backStackEntry.arguments?.getString("fromUid")
            val toUid = backStackEntry.arguments?.getString("toUid")
            val amount = backStackEntry.arguments?.getString("amount")?.toDoubleOrNull()
            val paymentId = backStackEntry.arguments?.getString("paymentId")?.toLongOrNull()
            val direction = backStackEntry.arguments?.getString("direction")
            val counterparty = backStackEntry.arguments?.getString("counterparty")
            val sourceCurrency = backStackEntry.arguments?.getString("sourceCurrency")
            val vm: com.opensplit.ui.viewmodel.SettleUpViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = com.opensplit.ui.viewmodel.SettleUpViewModelFactory(
                    groupId = groupId,
                    suggestedToUid = toUid,
                    suggestedAmount = amount,
                    container = appContainer
                )
            )
            com.opensplit.ui.screens.SettleUpScreen(
                viewModel = vm,
                suggestedFromUid = fromUid,
                suggestedToUid = toUid,
                suggestedAmount = amount,
                suggestedMethod = backStackEntry.arguments?.getString("method")
                    ?.let { m -> com.opensplit.domain.model.SettlementMethod.entries.firstOrNull { it.name == m } },
                isDetectedPayment = paymentId != null,
                detectedDirection = direction,
                detectedCounterparty = counterparty,
                detectedSourceCurrency = sourceCurrency,
                onNavigateBack = { navController.popBackStack() },
                onOpenReceipt = { savedId ->
                    navController.navigate(
                        if (!savedId.isNullOrBlank()) "settlement_history?inspectId=$savedId" else "settlement_history"
                    ) {
                        popUpTo("settle_up/$groupId") { inclusive = true }
                    }
                },
                onSaved = {
                    paymentId?.let {
                        appContainer.detectedPayments.setStatus(it, com.opensplit.data.payment.DetectedPayment.Status.ADDED)
                    }
                }
            )
        }

        composable("recurring_expenses") {
            com.opensplit.ui.screens.RecurringExpensesScreen(
                appContainer = appContainer,
                onNavigateBack = { navController.popBackStack() },
                onOpenExpense = { gId, eId -> navController.navigate("expense_detail/$gId/$eId") }
            )
        }

        composable("join/{token}") { backStackEntry ->
            val token = backStackEntry.arguments?.getString("token") ?: ""
            com.opensplit.ui.screens.JoinGroupScreen(
                token = token,
                appContainer = appContainer,
                onNavigateBack = { navController.popBackStack() },
                onJoined = { gId ->
                    navController.navigate("group_detail/$gId") { popUpTo("home") }
                }
            )
        }

        composable("friend/{token}") { backStackEntry ->
            val token = backStackEntry.arguments?.getString("token") ?: ""
            com.opensplit.ui.screens.AcceptFriendScreen(
                token = token,
                appContainer = appContainer,
                onNavigateBack = { navController.popBackStack() },
                onAccepted = { uid -> navController.navigate("person_balance/$uid") { popUpTo("home") } }
            )
        }

        composable("recently_deleted") {
            com.opensplit.ui.screens.RecentlyDeletedScreen(
                appContainer = appContainer,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable("payment_detection") {
            com.opensplit.ui.screens.PaymentDetectionScreen(
                prefs = appContainer.userPreferencesRepository,
                store = appContainer.detectedPayments,
                onOpenAction = { inAppAction = it; navController.popBackStack("home", inclusive = false) },
                onNavigateBack = { navController.popBackStack() },
                updater = appContainer.appUpdater
            )
        }

        composable("notification_settings") {
            com.opensplit.ui.screens.NotificationSettingsScreen(
                onNavigateBack = { navController.popBackStack() },
                prefs = appContainer.userPreferencesRepository
            )
        }

        composable("analytics") {
            val analyticsViewModel: com.opensplit.ui.viewmodel.AnalyticsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = ViewModelFactory(appContainer)
            )
            com.opensplit.ui.screens.AnalyticsScreen(
                viewModel = analyticsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "settlement_history?inspectId={inspectId}",
            arguments = listOf(
                androidx.navigation.navArgument("inspectId") {
                    type = androidx.navigation.NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val inspectId = backStackEntry.arguments?.getString("inspectId")
            val currentUid = appContainer.authRepository.currentUserId ?: ""
            // Every settlement across the user's groups, newest first.
            @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
            val groups by remember(currentUid) {
                appContainer.groupRepository.getGroupsForUser(currentUid)
            }.collectAsStateWithLifecycle(initialValue = emptyList())
            val groupNames = remember(groups) { groups.associate { it.id to it.name } }
            @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
            val settlements by remember(currentUid, groups) {
                if (groups.isEmpty()) kotlinx.coroutines.flow.flowOf(emptyList())
                else kotlinx.coroutines.flow.combine(
                    groups.map { appContainer.settlementRepository.getSettlementsForGroup(it.id) }
                ) { lists -> lists.flatMap { it }.sortedByDescending { it.date } }
            }.collectAsStateWithLifecycle(initialValue = emptyList())
            val userMap by androidx.compose.runtime.produceState(emptyMap<String, com.opensplit.domain.model.User>(), settlements) {
                value = settlements.flatMap { listOf(it.fromUid, it.toUid) }.distinct()
                    .mapNotNull { uid -> appContainer.userRepository.getUser(uid)?.let { uid to it } }
                    .toMap()
            }
            val defaultCurrency by androidx.compose.runtime.produceState("INR", currentUid) {
                value = appContainer.userRepository.getUser(currentUid)?.defaultCurrency ?: "INR"
            }
            val undoScope = androidx.compose.runtime.rememberCoroutineScope()
            com.opensplit.ui.screens.SettlementHistoryScreen(
                settlements = settlements,
                userMap = userMap,
                groupNames = groupNames,
                initialInspectId = inspectId,
                currentUid = currentUid,
                defaultCurrency = userMap[currentUid]?.defaultCurrency ?: defaultCurrency,
                onNavigateBack = { navController.popBackStack() },
                canUndoSettlement = { s ->
                    com.opensplit.ui.screens.canUndoSettlement(s, currentUid, groups.firstOrNull { it.id == s.groupId }?.createdBy.orEmpty())
                },
                onUndoSettlement = { s ->
                    undoScope.launch {
                        appContainer.settlementRepository.undoSettlement(s.groupId, s.id)
                            .onSuccess {
                                val name = { uid: String -> userMap[uid]?.displayName ?: "Someone" }
                                appContainer.activityRepository.logActivity(
                                    s.groupId,
                                    com.opensplit.domain.model.Activity(
                                        type = com.opensplit.domain.model.ActivityType.SETTLEMENT_ADDED,
                                        actorUid = currentUid,
                                        message = "${name(currentUid)} undid the ${com.opensplit.util.CurrencyFormatter.format(s.amount, s.currency)} payment from ${name(s.fromUid)} to ${name(s.toUid)}",
                                        relatedExpenseId = s.id
                                    )
                                )
                            }
                    }
                }
            )
        }

        composable("profile_setup") {
            val user = appContainer.authRepository.currentUser
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val snackbar = com.opensplit.ui.components.LocalSnackbarController.current

            com.opensplit.ui.screens.auth.ProfileSetupScreen(
                initialName = user?.displayName ?: "",
                initialPhone = user?.phoneNumber ?: "",
                initialPhotoUrl = user?.photoUrl?.toString(),
                onSaveProfile = { name, phone, photoUri ->
                    scope.launch {
                        try {
                            if (user != null) {
                                val updatedUser = com.opensplit.domain.model.User(
                                    uid = user.uid,
                                    email = user.email ?: "",
                                    displayName = name,
                                    photoUrl = photoUri?.toString() ?: user.photoUrl?.toString()
                                )
                                appContainer.userRepository.saveUser(updatedUser)
                                snackbar.showMessage("Profile updated successfully")
                            }
                            navController.popBackStack()
                        } catch (e: Exception) {
                            snackbar.showMessage("Failed to update profile")
                        }
                    }
                },
                onDismiss = { navController.popBackStack() }
            )
        }
    }
}
