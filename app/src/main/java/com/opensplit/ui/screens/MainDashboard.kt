package com.opensplit.ui.screens

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.ui.theme.Symbol
import com.opensplit.ui.components.SymbolIcon
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import kotlinx.coroutines.flow.collect
import com.opensplit.di.AppContainer
import com.opensplit.ui.components.CreateGroupDialog
import com.opensplit.ui.components.GlobalSearchSheet
import com.opensplit.ui.components.LocalSnackbarController
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitMotion
import com.opensplit.ui.viewmodel.AccountViewModel
import com.opensplit.ui.viewmodel.ActivityViewModel
import com.opensplit.ui.viewmodel.AnalyticsViewModel
import com.opensplit.ui.viewmodel.HomeViewModel
import com.opensplit.ui.viewmodel.MainViewModel
import com.opensplit.ui.viewmodel.ScreenState
import com.opensplit.ui.viewmodel.ViewModelFactory
import kotlinx.coroutines.launch

/** Top-level destinations. Order is the bar order. */
enum class DashboardTab(val label: String, val icon: Symbol) {
    GROUPS("Groups", OpenSplitIcons.Groups),
    PEOPLE("People", OpenSplitIcons.Friends),
    ACTIVITY("Activity", OpenSplitIcons.Activity),
    INSIGHTS("Insights", OpenSplitIcons.Insights),
    SETTINGS("Settings", OpenSplitIcons.Settings)
}

/** Material 3 window-size breakpoints: rail from Medium (600dp), 2-pane detail from Expanded (840dp). */
internal fun useNavigationRail(screenWidthDp: Int): Boolean = screenWidthDp >= 600
internal fun useTwoPaneDetail(screenWidthDp: Int): Boolean = screenWidthDp >= 840

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MainDashboard(
    appContainer: AppContainer,
    rootNavController: NavHostController,
    pendingWidgetAction: String? = null,
    onWidgetActionConsumed: () -> Unit = {},
    tabState: androidx.compose.runtime.MutableState<DashboardTab> = rememberSaveable { mutableStateOf(DashboardTab.GROUPS) },
    onUnreadCountChanged: (Int) -> Unit = {}
) {
    var selectedTab by tabState
    var headerCollapsed by remember { mutableStateOf(false) }
    var isSettingsSubScreenOpen by remember { mutableStateOf(false) }
    val snackbar = LocalSnackbarController.current
    val busy = com.opensplit.ui.components.LocalBusy.current
    val density = LocalDensity.current
    val screenWidthDp = with(density) {
        LocalWindowInfo.current.containerSize.width.toDp().value.toInt()
    }
    val fontScale = density.fontScale
    val wide = useNavigationRail(screenWidthDp)
    val wideDetail = useTwoPaneDetail(screenWidthDp)

    val mainViewModel: MainViewModel = viewModel(factory = ViewModelFactory(appContainer))
    val homeViewModel: HomeViewModel = viewModel(factory = ViewModelFactory(appContainer))
    // Coming back from the background re-subscribes the home balances. Snapshot listeners can
    // sit on a stale cache while backgrounded; without this the Groups/Balances tabs kept
    // showing a debt that had already been settled until the app was restarted.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { homeViewModel.refresh() }
    val analyticsViewModel: AnalyticsViewModel = viewModel(factory = ViewModelFactory(appContainer))
    val activityViewModel: ActivityViewModel = viewModel(factory = ViewModelFactory(appContainer))
    val accountViewModel: AccountViewModel = viewModel(factory = ViewModelFactory(appContainer))

    val currentUid = appContainer.authRepository.currentUserId ?: ""
    val currentUserFlow = remember(currentUid) { appContainer.userRepository.getUserFlow(currentUid) }
    val currentUserState by currentUserFlow.collectAsStateWithLifecycle(initialValue = null)
    val userGroupsState by mainViewModel.userGroups.collectAsStateWithLifecycle()
    val allGroups = (userGroupsState as? ScreenState.Success)?.data ?: emptyList()
    val groupIds = allGroups.map { it.id }
    val activitiesFlow = remember(currentUid, groupIds) {
        appContainer.activityRepository.getActivityForUser(currentUid, groupIds)
    }
    val activities by activitiesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val lastSeenLocal by mainViewModel.lastSeenActivity.collectAsStateWithLifecycle()
    val unreadCount = remember(activities, currentUserState, lastSeenLocal) {
        val lastSeen = maxOf(lastSeenLocal, currentUserState?.lastSeenActivityTimestamp?.seconds ?: 0L)
        // Your own actions are never "unread"; only other members' activity counts.
        activities.count { it.timestamp.seconds > lastSeen && it.actorUid != currentUid }
    }
    androidx.compose.runtime.LaunchedEffect(unreadCount) { onUnreadCountChanged(unreadCount) }
    // Opening the Activity tab (or new items arriving while it is open) marks everything read.
    androidx.compose.runtime.LaunchedEffect(selectedTab, activities.firstOrNull()?.id) {
        if (selectedTab == DashboardTab.ACTIVITY) mainViewModel.markActivitySeen()
    }

    var showGlobalSearch by remember { mutableStateOf(false) }
    var showAddExpensePicker by remember { mutableStateOf(false) }
    var showSettleUpPicker by remember { mutableStateOf(false) }
    var showCreateGroup by remember { mutableStateOf(false) }
    var showQrSheet by remember { mutableStateOf(false) }
    var showInviteHistorySheet by remember { mutableStateOf(false) }
    val friendsState by mainViewModel.friendsBalances.collectAsStateWithLifecycle()
    val hasFriends = ((friendsState as? ScreenState.Success)?.data?.isNotEmpty() == true)
    val myFriendLink by mainViewModel.friendLink.collectAsStateWithLifecycle()
    val myFriendLinkError by mainViewModel.friendLinkError.collectAsStateWithLifecycle()
    val friendInvites by mainViewModel.friendInvites.collectAsStateWithLifecycle()
    val incomingFriendInvites by mainViewModel.incomingFriendInvites.collectAsStateWithLifecycle()
    // On wide layouts Groups and People keep their detail open beside the list.
    var detailGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailFriendId by rememberSaveable { mutableStateOf<String?>(null) }

    // Query added to the add-expense route, e.g. a detected payment's amount; kept for the group picker.
    var addExpenseQuery by remember { mutableStateOf("") }
    fun addExpense(query: String = "") {
        addExpenseQuery = query
        when (allGroups.size) {
            0 -> snackbar.showMessage("Create a group first")
            1 -> rootNavController.navigate("add_expense/${allGroups.first().id}$query")
            else -> showAddExpensePicker = true
        }
    }

    // Settling needs someone else in the group: open the only such group, pick between several, or say there is none.
    var settleQuery by remember { mutableStateOf("") }
    fun settleUp(query: String = "") {
        settleQuery = query
        val settleable = allGroups.filter { it.memberIds.size > 1 }
        when (settleable.size) {
            0 -> snackbar.showMessage("Nobody to settle with yet. Add people to a group first.")
            1 -> rootNavController.navigate("settle_up/${settleable.first().id}$query")
            else -> showSettleUpPicker = true
        }
    }

    // Widget, shortcut, tile and notification actions. Wait for the groups to load: on a cold
    // start the list is empty for a moment, and acting then would say there is nothing to settle.
    val groupsLoaded = userGroupsState is ScreenState.Success
    androidx.compose.runtime.LaunchedEffect(pendingWidgetAction, groupsLoaded) {
        if (pendingWidgetAction != null && groupsLoaded) {
            when (pendingWidgetAction) {
                com.opensplit.widget.OpenSplitBalanceWidgetProvider.ACTION_ADD_EXPENSE -> {
                    addExpense()
                    onWidgetActionConsumed()
                }
                com.opensplit.widget.OpenSplitBalanceWidgetProvider.ACTION_SETTLE_UP -> {
                    settleUp()
                    onWidgetActionConsumed()
                }
                com.opensplit.widget.OpenSplitBalanceWidgetProvider.ACTION_SCAN_QR -> {
                    mainViewModel.ensureFriendLink()
                    showQrSheet = true
                    onWidgetActionConsumed()
                }
                com.opensplit.widget.OpenSplitQuickActionsWidgetProvider.ACTION_ACTIVITY -> {
                    selectedTab = DashboardTab.ACTIVITY
                    onWidgetActionConsumed()
                }
                com.opensplit.service.PaymentDetector.ACTION_REVIEW -> {
                    rootNavController.navigate("payment_detection")
                    onWidgetActionConsumed()
                }
                else -> if (pendingWidgetAction.startsWith(com.opensplit.service.PaymentDetector.ACTION_EXPENSE_PREFIX) ||
                    pendingWidgetAction.startsWith(com.opensplit.service.PaymentDetector.ACTION_SETTLE_PREFIX)
                ) {
                    // A detected payment: open the form with its amount filled in.
                    val expense = pendingWidgetAction.startsWith(com.opensplit.service.PaymentDetector.ACTION_EXPENSE_PREFIX)
                    val id = pendingWidgetAction.substringAfter(':').toLongOrNull()
                    val p = id?.let { appContainer.detectedPayments.get(it) }
                    if (p == null) snackbar.showMessage("That payment is no longer in the list")
                    else if (expense) addExpense("?amount=${p.amount}&paymentId=${p.id}" + (p.counterparty?.let { "&desc=" + android.net.Uri.encode(it) } ?: ""))
                    else settleUp("?amount=${p.amount}&paymentId=${p.id}")
                    onWidgetActionConsumed()
                } else if (pendingWidgetAction.startsWith(com.opensplit.service.NotificationHelper.ACTION_OPEN_GROUP_PREFIX)) {
                    // Tapped a notification about a group.
                    rootNavController.navigate("group_detail/" + pendingWidgetAction.removePrefix(com.opensplit.service.NotificationHelper.ACTION_OPEN_GROUP_PREFIX))
                    onWidgetActionConsumed()
                }
            }
        }
    }

    // One contextual FAB per tab; tabs without a primary create action have none.
    // No FAB while a tab shows its empty state; the empty state already carries the one call to action.
    // Both FAB lambdas exist unconditionally; the `when` only picks one. Creating composable
    // lambdas inside `when` branches shifted the slot table when switching tabs, which made
    // Compose rebuild everything below (and skip the tab slide).
    // M3 Expressive FAB menu: the create actions for money and groups in one place. It floats
    // above the nav bar (not docked in it), so opening it never resizes the bar.
    val groupsFabMenu: @Composable (Modifier) -> Unit = { menuModifier ->
        com.opensplit.ui.components.ActionFabMenu(
            modifier = menuModifier,
            icon = OpenSplitIcons.AddExpense,
            contentDescription = "Create",
            actions = listOf(
                com.opensplit.ui.components.FabAction("Add expense", OpenSplitIcons.AddExpense) { addExpense() },
                com.opensplit.ui.components.FabAction("Settle up", OpenSplitIcons.Settle) { settleUp() },
                com.opensplit.ui.components.FabAction("New group", OpenSplitIcons.GroupAdd) { showCreateGroup = true },
                com.opensplit.ui.components.FabAction("Add friend", OpenSplitIcons.PersonAdd) { mainViewModel.ensureFriendLink(); showQrSheet = true }
            )
        )
    }
    val groupsFab: @Composable () -> Unit = {}
    val peopleFab: @Composable () -> Unit = {
        FloatingActionButton(
            onClick = { mainViewModel.ensureFriendLink(); showQrSheet = true },
            shape = androidx.compose.foundation.shape.CircleShape,
            modifier = Modifier.size(if (screenWidthDp < 360) 56.dp else 72.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) { SymbolIcon(OpenSplitIcons.PersonAdd, contentDescription = "Add friend") }
    }
    val fab: (@Composable () -> Unit)? = when (selectedTab) {
        DashboardTab.GROUPS -> groupsFab
        DashboardTab.PEOPLE -> peopleFab
        else -> null
    }

    val activityBadge: (@Composable (@Composable () -> Unit) -> Unit)? =
        if (unreadCount > 0) {
            { content ->
                BadgedBox(badge = { Badge { Text(if (unreadCount > 99) "99+" else "$unreadCount") } }) { content() }
            }
        } else null

    // Title and actions share one row (a two-row bar left a blank strip beside the buttons); the
    // pinned scroll behavior tints the bar once the tab's list scrolls under it.
    val dashboardHeader: @Composable (DashboardTab, androidx.compose.material3.TopAppBarScrollBehavior) -> Unit = { tab, scroll ->
        val headerColor = if (scroll.state.collapsedFraction > 0f) {
            MaterialTheme.colorScheme.background
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        }
        val titleStyle = when {
            screenWidthDp < 360 && fontScale >= 1.4f -> MaterialTheme.typography.titleLarge
            screenWidthDp < 360 || fontScale >= 1.4f -> MaterialTheme.typography.headlineSmall
            else -> MaterialTheme.typography.headlineLarge
        }
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.matchParentSize().background(headerColor))
            TopAppBar(
                expandedHeight = 88.dp,
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
                scrollBehavior = scroll,
                title = {
                    Text(
                        text = tab.label,
                        style = titleStyle,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    scrolledContainerColor = androidx.compose.ui.graphics.Color.Transparent
                ),
                actions = {
                    val c = MaterialTheme.colorScheme
                    val search = com.opensplit.ui.components.MenuAction(OpenSplitIcons.Search, "Search") { showGlobalSearch = true }
                    when (tab) {
                        // Related actions as one connected button group.
                        DashboardTab.GROUPS -> com.opensplit.ui.components.HeaderButtonGroup(listOf(
                            com.opensplit.ui.components.MenuAction(OpenSplitIcons.GroupAdd, "New group") { showCreateGroup = true },
                            com.opensplit.ui.components.MenuAction(OpenSplitIcons.History, "Settlement history") { rootNavController.navigate("settlement_history") },
                            search
                        ))
                        DashboardTab.PEOPLE -> com.opensplit.ui.components.HeaderButtonGroup(listOf(
                            com.opensplit.ui.components.MenuAction(OpenSplitIcons.QrCode, "Show or scan a QR code") { mainViewModel.ensureFriendLink(); showQrSheet = true },
                            com.opensplit.ui.components.MenuAction(OpenSplitIcons.History, "Active invites and invite history") { mainViewModel.ensureFriendLink(); showInviteHistorySheet = true },
                            search
                        ))
                        else -> com.opensplit.ui.components.HeaderAction(OpenSplitIcons.Search, "Search", c.primaryContainer, c.onPrimaryContainer) { showGlobalSearch = true }
                    }
                    Spacer(Modifier.width(8.dp))
                }
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
    // Each tab draws its own header (see dashboardHeader) so titles slide with their pages and
    // switching to Settings (which has its own header) doesn't make the content jump.

        // No Scaffold: none of its slots are used, and its content subcomposition was being
        // recreated on some tab switches, which reset SlidingTabHost and skipped the slide.
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Top
                    )
                )
        ) {
            androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxSize()) {
            com.opensplit.ui.components.OfflineBanner()
            // Pull down on any tab to refresh. Firestore streams live, so a refresh means: flush queued
            // writes to the server and re-subscribe any flow that is sitting in an error state.
            // Healthy flows are left alone (re-subscribing them flashes their empty state).
            var refreshing by remember { mutableStateOf(false) }
            val refreshScope = androidx.compose.runtime.rememberCoroutineScope()
            val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
            val pullRefreshEnabled = remember { mutableStateOf(true) }
            androidx.compose.runtime.CompositionLocalProvider(com.opensplit.ui.components.LocalPullRefreshEnabled provides pullRefreshEnabled) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.fillMaxSize().pullToRefresh(
                isRefreshing = refreshing,
                state = pullState,
                enabled = pullRefreshEnabled.value,
                onRefresh = {
                    refreshing = true
                    // Home balances are safe to restart (the ViewModel keeps the last frame up),
                    // so a manual refresh always re-reads them. The other flows still only
                    // restart when they are in an error state to avoid an empty-state flash.
                    homeViewModel.refresh()
                    if (mainViewModel.userGroups.value is ScreenState.Error || mainViewModel.friendsBalances.value is ScreenState.Error) mainViewModel.retry()
                    if (activityViewModel.uiState.value is ScreenState.Error) activityViewModel.retry()
                    if (analyticsViewModel.uiState.value is ScreenState.Error) analyticsViewModel.retry()
                    if (accountViewModel.uiState.value is ScreenState.Error) accountViewModel.retry()
                    refreshScope.launch {
                        val flush = launch {
                            kotlinx.coroutines.withTimeoutOrNull(2000) {
                                kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                                    com.google.firebase.firestore.FirebaseFirestore.getInstance().waitForPendingWrites()
                                        .addOnCompleteListener { if (cont.isActive) cont.resume(Unit) {} }
                                }
                            }
                        }
                        kotlinx.coroutines.delay(700)
                        flush.join()
                        refreshing = false
                    }
                })
            ) {
                androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter).zIndex(1f)
                )
                // Content follows the finger (Gmail-style): it slides down by the pull distance and the
                // indicator sits in the gap it opens, instead of floating over the list.
                val pullOffsetPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                    androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.PositionalThreshold.toPx()
                }
                // Tabs stay composed and slide along the bar's axis (see SlidingTabHost).
                com.opensplit.ui.components.SlidingTabHost(
                    selected = selectedTab,
                    tabs = DashboardTab.entries,
                    modifier = Modifier.graphicsLayer {
                        translationY = pullState.distanceFraction.coerceIn(0f, 1f) * pullOffsetPx
                    }
                ) { tab ->
                    // One scroll behavior per tab, so each page's header reacts to its own list.
                    val headerScroll = TopAppBarDefaults.pinnedScrollBehavior()
                    androidx.compose.runtime.LaunchedEffect(tab, selectedTab, headerScroll) {
                        androidx.compose.runtime.snapshotFlow { headerScroll.state.collapsedFraction > 0f }
                            .collect { collapsed ->
                                if (tab == selectedTab) headerCollapsed = collapsed
                            }
                    }
                    androidx.compose.foundation.layout.Column(
                        Modifier
                            .fillMaxSize()
                            .background(
                                if (tab != DashboardTab.SETTINGS && headerScroll.state.collapsedFraction == 0f) {
                                    MaterialTheme.colorScheme.surfaceContainer
                                } else {
                                    MaterialTheme.colorScheme.background
                                }
                            )
                            .then(
                                if (tab != DashboardTab.SETTINGS) Modifier.nestedScroll(headerScroll.nestedScrollConnection) else Modifier
                            )
                    ) {
                    if (tab != DashboardTab.SETTINGS) dashboardHeader(tab, headerScroll)
                    androidx.compose.foundation.layout.Box(
                        Modifier.weight(1f).then(
                            if (tab != DashboardTab.SETTINGS) {
                                Modifier
                                    .clip(com.opensplit.ui.theme.OpenSplitTokens.BottomSheetShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            } else {
                                Modifier
                            }
                        )
                    ) {
                    when (tab) {
                        DashboardTab.GROUPS -> ListDetail(wide = wideDetail, detailKey = detailGroupId,
                            list = {
                                GroupsScreen(
                                    viewModel = mainViewModel,
                                    homeViewModel = homeViewModel,
                                    onGroupClick = { if (wideDetail) detailGroupId = it else rootNavController.navigate("group_detail/$it") },
                                    onAddExpense = { rootNavController.navigate("add_expense/$it") },
                                    onSettleUp = { rootNavController.navigate("settle_up/$it") },
                                    onPersonClick = { rootNavController.navigate("person_balance/$it") }
                                )
                            },
                            detail = { gId ->
                                val vm: com.opensplit.ui.viewmodel.GroupDetailViewModel = viewModel(key = "group_$gId", factory = com.opensplit.ui.viewmodel.GroupDetailViewModelFactory(gId, appContainer))
                                GroupDetailScreen(
                                    viewModel = vm,
                                    onNavigateBack = { detailGroupId = null },
                                    onNavigateToAddExpense = { rootNavController.navigate("add_expense/$gId") },
                                    onNavigateToExpenseDetail = { g, e -> rootNavController.navigate("expense_detail/$g/$e") },
                                    onNavigateToSettleUp = { fUid, tUid, amt, method ->
                                        val uri = buildString {
                                            append("settle_up/$gId")
                                            val params = mutableListOf<String>()
                                            if (!fUid.isNullOrEmpty()) params.add("fromUid=$fUid")
                                            if (!tUid.isNullOrEmpty()) params.add("toUid=$tUid")
                                            if (amt != null && amt > 0) params.add("amount=$amt")
                                            if (method != null) params.add("method=$method")
                                            if (params.isNotEmpty()) append("?${params.joinToString("&")}")
                                        }
                                        rootNavController.navigate(uri)
                                    },
                                    onNavigateToEditExpense = { g, e -> rootNavController.navigate("edit_expense/$g/$e") },
                                    onOpenLink = { kind, token ->
                                        if (kind == "join") rootNavController.navigate("join/$token")
                                    }
                                )
                            },
                            placeholder = "Pick a group to see its expenses, balances and members here."
                        )
                        DashboardTab.PEOPLE -> ListDetail(wide = wideDetail, detailKey = detailFriendId,
                            list = {
                                FriendsScreen(
                                    viewModel = mainViewModel,
                                    onAddFriend = { mainViewModel.ensureFriendLink(); showQrSheet = true },
                                    onFriendClick = { if (wideDetail) detailFriendId = it else rootNavController.navigate("person_balance/$it") },
                                    onAddExpense = { rootNavController.navigate("add_expense/$it") },
                                    onSettleUp = { rootNavController.navigate("settle_up/$it") }
                                )
                            },
                            detail = { fId ->
                                val vm: com.opensplit.ui.viewmodel.PersonBalanceViewModel = viewModel(key = "person_$fId", factory = com.opensplit.ui.viewmodel.PersonBalanceViewModelFactory(fId, appContainer))
                                PersonBalanceScreen(
                                    viewModel = vm,
                                    onNavigateBack = { detailFriendId = null },
                                    onNavigateToSettleUp = { groupId, fromUid, toUid, amount ->
                                        val args = listOfNotNull(
                                            fromUid?.let { "fromUid=$it" },
                                            toUid?.let { "toUid=$it" },
                                            amount?.let { "amount=$it" }
                                        )
                                        rootNavController.navigate(
                                            "settle_up/$groupId" + if (args.isEmpty()) "" else "?${args.joinToString("&")}"
                                        )
                                    },
                                    onNavigateToGroup = { rootNavController.navigate("group_detail/$it") },
                                    onNavigateToAddExpense = { rootNavController.navigate("add_expense/$it") },
                                    onOpenExpense = { groupId, expenseId ->
                                        rootNavController.navigate("expense_detail/$groupId/$expenseId")
                                    }
                                )
                            },
                            placeholder = "Pick a person to see what you share and settle up."
                        )
                        DashboardTab.ACTIVITY -> ActivityScreen(
                            viewModel = activityViewModel,
                            onNavigateBack = {},
                            showTopBar = false,
                            onOpenExpense = { gId, eId -> rootNavController.navigate("expense_detail/$gId/$eId") },
                            onOpenGroup = { gId -> rootNavController.navigate("group_detail/$gId") }
                        )
                        DashboardTab.INSIGHTS -> AnalyticsScreen(
                            viewModel = analyticsViewModel,
                            onNavigateToExpenseDetail = { gId, eId -> rootNavController.navigate("expense_detail/$gId/$eId") }
                        )
                        DashboardTab.SETTINGS -> AccountScreen(
                            appContainer = appContainer,
                            rootNavController = rootNavController,
                            viewModel = accountViewModel,
                            onSubScreenChanged = { isSettingsSubScreenOpen = it }
                        )
                    }
                    }
                    }
                }
            }
            }
            }
        }

    // Full-width M3 Expressive bar styled like OpenFinance's; lists scroll behind it and keep
    // AppNavigationBarClearance at the end.
    val showBottomBar = !wide && !(selectedTab == DashboardTab.SETTINGS && isSettingsSubScreenOpen)
    androidx.compose.animation.AnimatedVisibility(
        visible = showBottomBar,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it },
        modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
    ) {
        com.opensplit.ui.components.AppNavigationBar(
            items = DashboardTab.entries.map { tab ->
                com.opensplit.ui.components.AppNavigationItem(
                    label = tab.label,
                    icon = tab.icon,
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    badge = if (tab == DashboardTab.ACTIVITY) activityBadge else null
                )
            }
        )
    }
    if (wide || showBottomBar) {
        val actionModifier = Modifier.align(androidx.compose.ui.Alignment.BottomEnd)
            .navigationBarsPadding().padding(end = 16.dp, bottom = if (wide) 16.dp else 100.dp)
        if (fab === groupsFab) groupsFabMenu(actionModifier)
        else if (fab != null) Box(actionModifier) { fab() }

    }
    if (selectedTab != DashboardTab.SETTINGS) {
        Box(
            Modifier
                .align(androidx.compose.ui.Alignment.TopCenter)
                .fillMaxWidth()
                .height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
                .background(
                    if (headerCollapsed) MaterialTheme.colorScheme.background
                    else MaterialTheme.colorScheme.surfaceContainer
                )
        )
    }
    }

    if (showGlobalSearch) {
        GlobalSearchSheet(
            appContainer = appContainer,
            onDismiss = { showGlobalSearch = false },
            onNavigateToGroup = { rootNavController.navigate("group_detail/$it") },
            onNavigateToExpense = { groupId, expenseId -> rootNavController.navigate("expense_detail/$groupId/$expenseId") },
            onNavigateToFriend = { rootNavController.navigate("person_balance/$it") },
            onAddExpense = { addExpense() },
            onCreateGroup = { showCreateGroup = true },
            onSettleUp = { settleUp() },
            onInviteFriend = { mainViewModel.ensureFriendLink(); showQrSheet = true }
        )
    }

    if (showAddExpensePicker) {
        GroupSelectionDialog(
            title = "Select Group for New Expense",
            groups = allGroups,
            onDismiss = { showAddExpensePicker = false },
            onSelectGroup = {
                showAddExpensePicker = false
                rootNavController.navigate("add_expense/$it$addExpenseQuery")
            }
        )
    }

    if (showSettleUpPicker) {
        GroupSelectionDialog(
            title = "Select Group to Settle Up",
            groups = allGroups.filter { it.memberIds.size > 1 },
            onDismiss = { showSettleUpPicker = false },
            onSelectGroup = {
                showSettleUpPicker = false
                rootNavController.navigate("settle_up/$it$settleQuery")
            }
        )
    }

    if (showCreateGroup) {
        CreateGroupDialog(
            defaultCurrency = currentUserState?.defaultCurrency?.ifBlank { null } ?: "INR",
            onDismiss = { showCreateGroup = false },
            onCreate = { name, currency, avatarKey ->
                showCreateGroup = false
                busy.show("Creating group…")
                mainViewModel.createGroup(name, currency, avatarKey) { busy.hide(); snackbar.showMessage("Created $name") }
            }
        )
    }

    if (showQrSheet) {
        com.opensplit.ui.components.InviteFriendSheet(
            link = myFriendLink,
            linkError = myFriendLinkError,
            onRetry = { mainViewModel.ensureFriendLink(force = true) },
            onDismiss = { showQrSheet = false },
            onOpenLink = { kind, token -> rootNavController.navigate(if (kind == "join") "join/$token" else "friend/$token") }
        )
    }

    if (showInviteHistorySheet) {
        com.opensplit.ui.components.FriendInvitesSheet(
            link = myFriendLink,
            sentInvites = friendInvites,
            incomingInvites = incomingFriendInvites,
            onShareLink = {
                showInviteHistorySheet = false
                mainViewModel.ensureFriendLink()
                showQrSheet = true
            },
            onRevokeInvite = { invite ->
                mainViewModel.revokeFriendInvite(invite.id)
                val expired = invite.expiresAt.seconds <= System.currentTimeMillis() / 1000
                snackbar.showMessage(if (expired) "Expired invite removed" else "Invite to ${invite.email} revoked")
            },
            onRespondIncoming = { invite, accept ->
                mainViewModel.respondToFriendInvite(invite, accept) { ok ->
                    val msg = when {
                        !accept -> "Request ignored"
                        ok -> "You're now friends with ${invite.inviterName.ifBlank { "them" }}"
                        else -> "Couldn't accept"
                    }
                    snackbar.showMessage(msg)
                }
            },
            onDismiss = { showInviteHistorySheet = false }
        )
    }
}

/** Side-by-side list and detail on medium/expanded widths; the list alone on phones. */
@Composable
private fun ListDetail(
    wide: Boolean,
    detailKey: String?,
    list: @Composable () -> Unit,
    detail: @Composable (String) -> Unit,
    placeholder: String
) {
    if (!wide) { list(); return }
    Row(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(0.42f).fillMaxSize()) { list() }
        androidx.compose.material3.VerticalDivider()
        Box(modifier = Modifier.weight(0.58f).fillMaxSize()) {
            if (detailKey != null) detail(detailKey) else {
                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
