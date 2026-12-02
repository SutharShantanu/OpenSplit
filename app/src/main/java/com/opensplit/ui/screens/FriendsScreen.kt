package com.opensplit.ui.screens

import com.opensplit.ui.components.FilterChip
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.components.LocalSnackbarController

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.opensplit.domain.model.FriendInvite
import com.opensplit.ui.components.AppSearchBar
import com.opensplit.ui.components.CollapsibleSection
import com.opensplit.ui.components.ExpressiveEmptyState
import com.opensplit.ui.components.ExpressiveScrollBar
import androidx.compose.foundation.lazy.rememberLazyListState
import com.opensplit.ui.components.StateLayout
import com.opensplit.ui.components.responsiveContentWidth
import com.opensplit.ui.components.segmentShape
import com.opensplit.ui.theme.financialPositive
import com.opensplit.ui.theme.financialNegative
import com.opensplit.ui.theme.financialNeutral
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.viewmodel.MainViewModel
import kotlin.math.abs

enum class FriendFilterOption(val label: String) {
    ALL("All"),
    OWED_TO_YOU("Owed to you"),
    YOU_OWE("You owe"),
    SETTLED("Settled")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendsScreen(
    viewModel: MainViewModel,
    onAddFriend: () -> Unit = {},
    onFriendClick: (String) -> Unit,
    onAddExpense: (groupId: String) -> Unit = {},
    onSettleUp: (groupId: String) -> Unit = {}
) {
    val busy = com.opensplit.ui.components.LocalBusy.current
    val friendsState by viewModel.friendsBalances.collectAsStateWithLifecycle()
    val friendInvites by viewModel.friendInvites.collectAsStateWithLifecycle()
    val incomingInvites by viewModel.incomingFriendInvites.collectAsStateWithLifecycle()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(FriendFilterOption.ALL) }
    val myLink by viewModel.friendLink.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.ensureFriendLink() }
    val context = LocalContext.current
    val snackbar = LocalSnackbarController.current

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val openInvites = remember(friendInvites) {
            friendInvites.filter { it.status != "accepted" && it.status != "declined" }
        }
        val nowSeconds = remember(openInvites) { System.currentTimeMillis() / 1000 }
        val activeInvites = remember(openInvites, nowSeconds) {
            openInvites.filter { it.expiresAt.seconds > nowSeconds }
        }
        val expiredInvites = remember(openInvites, nowSeconds) {
            openInvites.filter { it.expiresAt.seconds <= nowSeconds }
        }
        val activeCount = activeInvites.size + if (myLink != null) 1 else 0

        val friendsListState = rememberLazyListState()
        Box(
            modifier = Modifier
                .responsiveContentWidth(maxWidth = 860.dp)
                .fillMaxHeight()
        ) {
            StateLayout(state = friendsState) { balances ->
                val processedBalances = remember(balances, searchQuery, selectedFilter) {
                    balances.filter { fb ->
                        val matchesSearch = fb.user.displayName.contains(searchQuery, ignoreCase = true) ||
                                fb.user.email.contains(searchQuery, ignoreCase = true)
                        val matchesFilter = when (selectedFilter) {
                            FriendFilterOption.ALL -> true
                            FriendFilterOption.OWED_TO_YOU -> fb.owesYou
                            FriendFilterOption.YOU_OWE -> fb.youOwe
                            FriendFilterOption.SETTLED -> !fb.owesYou && !fb.youOwe
                        }
                        matchesSearch && matchesFilter
                    }.sortedByDescending { it.maxMagnitude }
                }
                val headerItemCount =
                    (if (incomingInvites.isNotEmpty()) 1 else 0) +
                    (if (myLink != null || openInvites.isNotEmpty()) 1 else 0) +
                    (if (balances.isNotEmpty()) 4 else 0)

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = friendsListState,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(
                            start = OpenSplitTokens.SpaceLG,
                            end = OpenSplitTokens.SpaceLG,
                            top = OpenSplitTokens.SpaceMD,
                            bottom = com.opensplit.ui.components.FloatingNavBarClearance
                        ),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // Friend requests addressed to me
                        if (incomingInvites.isNotEmpty()) {
                            item(key = "incoming_invites") {
                                Column(modifier = Modifier.padding(bottom = OpenSplitTokens.SpaceMD)) {
                                    Text(
                                        text = "Friend requests (${incomingInvites.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.large,
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                                    ) {
                                        Column {
                                            incomingInvites.forEachIndexed { index, invite ->
                                                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                                ListItem(
                                                    colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                                                    headlineContent = { Text(invite.inviterName.ifBlank { "Someone" }, fontWeight = FontWeight.SemiBold) },
                                                    supportingContent = { Text("wants to split expenses with you", style = MaterialTheme.typography.bodySmall) },
                                                    trailingContent = {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                            TextButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = {
                                                                viewModel.respondToFriendInvite(invite, accept = false) { snackbar.showMessage("Request ignored") }
                                                            }) { Text("Ignore") }
                                                            Button(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = {
                                                                viewModel.respondToFriendInvite(invite, accept = true) { ok ->
                                                                    snackbar.showMessage(if (ok) "You're now friends with ${invite.inviterName.ifBlank { "them" }}" else "Couldn't accept")
                                                                }
                                                            }) { Text("Accept") }
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Invites you've sent: active (link + pending email invites) and expired grouped in collapsible sections.
                        if (myLink != null || openInvites.isNotEmpty()) {
                            item(key = "sent_invites") {
                                Column(modifier = Modifier.padding(bottom = OpenSplitTokens.SpaceMD)) {
                                    Text(
                                        text = "Invites",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                                    Column(verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)) {
                                        if (activeCount > 0) {
                                            CollapsibleSection(
                                                title = "Active",
                                                count = activeCount,
                                                initiallyExpanded = true,
                                                icon = OpenSplitIcons.Pending,
                                                badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ) {
                                                var rowIndex = 0
                                                myLink?.let { link ->
                                                    val shape = segmentShape(rowIndex++, activeCount)
                                                    ListItem(
                                                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(shape)
                                                            .clickable(onClick = onAddFriend),
                                                        leadingContent = { SymbolIcon(OpenSplitIcons.QrCode, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                                        headlineContent = { Text("Your invite link", fontWeight = FontWeight.Medium) },
                                                        supportingContent = { Text(expiryLabel(link.expiresAt) + " · friends who join appear above", style = MaterialTheme.typography.bodySmall) },
                                                        trailingContent = {
                                                            IconButton(
                                                                shapes = com.opensplit.ui.theme.appIconButtonShapes(),
                                                                onClick = onAddFriend
                                                            ) {
                                                                SymbolIcon(
                                                                    OpenSplitIcons.Share,
                                                                    contentDescription = "Share invite link",
                                                                    tint = MaterialTheme.colorScheme.primary
                                                                )
                                                            }
                                                        }
                                                    )
                                                }
                                                activeInvites.forEach { invite ->
                                                    val shape = segmentShape(rowIndex++, activeCount)
                                                    InviteRow(
                                                        invite = invite,
                                                        expired = false,
                                                        shape = shape,
                                                        onRevoke = {
                                                            viewModel.revokeFriendInvite(invite.id)
                                                            snackbar.showMessage("Invite to ${invite.email} revoked")
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        if (expiredInvites.isNotEmpty()) {
                                            CollapsibleSection(
                                                title = "Expired",
                                                count = expiredInvites.size,
                                                initiallyExpanded = false,
                                                icon = OpenSplitIcons.History,
                                                badgeContainerColor = MaterialTheme.colorScheme.errorContainer,
                                                badgeContentColor = MaterialTheme.colorScheme.onErrorContainer
                                            ) {
                                                expiredInvites.forEachIndexed { index, invite ->
                                                    InviteRow(
                                                        invite = invite,
                                                        expired = true,
                                                        shape = segmentShape(index, expiredInvites.size),
                                                        onRevoke = {
                                                            viewModel.revokeFriendInvite(invite.id)
                                                            snackbar.showMessage("Expired invite removed")
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (balances.isEmpty()) {
                            item(key = "empty_friends") {
                                ExpressiveEmptyState(
                                    title = "No friends yet",
                                    subtitle = "Add friends to split one-on-one expenses without creating a group.",
                                    symbol = OpenSplitIcons.PersonAdd,
                                    actionLabel = "Add a friend",
                                    onActionClick = onAddFriend
                                )
                            }
                        } else {
                            item(key = "search_friends") {
                                AppSearchBar(
                                    query = searchQuery,
                                    onQueryChange = { searchQuery = it },
                                    placeholderText = "Search friends...",
                                    modifier = Modifier.padding(bottom = OpenSplitTokens.SpaceSM)
                                )
                            }

                            item(key = "total_balance_card") {
                                val netTotal = remember(balances) {
                                    balances.sumOf { fb ->
                                        fb.nonZeroBalances.sumOf { it.second }
                                    }
                                }
                                val formattedNet = remember(netTotal) {
                                    val sign = if (netTotal > 0.01) "+" else if (netTotal < -0.01) "-" else ""
                                    val absVal = com.opensplit.util.CurrencyFormatter.format(abs(netTotal), showSymbol = true)
                                    "$sign$absVal"
                                }

                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = OpenSplitTokens.SpaceSM),
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(OpenSplitTokens.SpaceLG)
                                    ) {
                                        Text(
                                            text = "Total Balance",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = formattedNet,
                                            style = MaterialTheme.typography.displayMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (netTotal > 0.01) MaterialTheme.colorScheme.financialPositive else if (netTotal < -0.01) MaterialTheme.colorScheme.financialNegative else MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = if (netTotal > 0.01) "You are owed in total" else if (netTotal < -0.01) "You owe in total" else "All settled up",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f)
                                        )
                                    }
                                }
                            }

                            item(key = "filter_row") {
                                com.opensplit.ui.components.ChoiceToggleRow(
                                    options = FriendFilterOption.entries.map { it.label },
                                    selectedIndex = selectedFilter.ordinal,
                                    onSelect = { selectedFilter = FriendFilterOption.entries[it] },
                                    modifier = Modifier.padding(bottom = OpenSplitTokens.SpaceSM)
                                )
                            }

                            item(key = "friends_header") {
                                Text(
                                    text = "Your friends",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                                )
                            }

                            items(
                                count = processedBalances.size,
                                key = { processedBalances[it].user.uid }
                            ) { index ->
                                val fb = processedBalances[index]
                                val lines = fb.nonZeroBalances
                                val hasOwed = lines.any { it.second > 0.01 }
                                val hasOwe = lines.any { it.second < -0.01 }
                                val color = when {
                                    hasOwed && !hasOwe -> MaterialTheme.colorScheme.financialPositive
                                    hasOwe && !hasOwed -> MaterialTheme.colorScheme.financialNegative
                                    else -> MaterialTheme.colorScheme.financialNeutral
                                }
                                val text = if (lines.isEmpty()) {
                                    "Settled up"
                                } else {
                                    lines.joinToString("\n") { (currency, bal) ->
                                        val amt = com.opensplit.util.CurrencyFormatter.format(abs(bal), currency)
                                        if (bal > 0.01) "Owes you $amt" else "You owe $amt"
                                    }
                                }

                                val openDirect: (String, (String) -> Unit) -> Unit = { label, go ->
                                    busy.show(label)
                                    viewModel.openDirectGroup(fb.user.uid) { gId ->
                                        busy.hide()
                                        if (gId != null) go(gId) else snackbar.showMessage("Couldn't open a direct group with ${fb.user.displayName}")
                                    }
                                }
                                val tileShape = com.opensplit.ui.components.segmentShape(index, processedBalances.size)
                                com.opensplit.ui.components.SwipeActionRow(
                                    modifier = Modifier.animateItem(),
                                    startAction = com.opensplit.ui.components.SwipeAction(
                                        icon = OpenSplitIcons.AddExpense, label = "Expense",
                                        container = MaterialTheme.colorScheme.primaryContainer,
                                        onContainer = MaterialTheme.colorScheme.onPrimaryContainer
                                    ) { openDirect("Opening…", onAddExpense) },
                                    endAction = com.opensplit.ui.components.SwipeAction(
                                        icon = OpenSplitIcons.Settle, label = "Settle up",
                                        container = MaterialTheme.colorScheme.tertiaryContainer,
                                        onContainer = MaterialTheme.colorScheme.onTertiaryContainer
                                    ) { openDirect("Opening…", onSettleUp) }
                                ) {
                                    ListItem(
                                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(tileShape)
                                            .clickable { onFriendClick(fb.user.uid) },
                                        headlineContent = {
                                            Text(
                                                text = fb.user.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                        },
                                        supportingContent = {
                                            Text(
                                                text = fb.user.email,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                        },
                                        leadingContent = {
                                            com.opensplit.ui.components.UserAvatar(fb.user.photoUrl, fb.user.displayName, size = 44.dp)
                                        },
                                        trailingContent = {
                                            Text(
                                                text = text,
                                                color = color,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                textAlign = TextAlign.End,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (processedBalances.isNotEmpty()) {
                        ExpressiveScrollBar(
                            listState = friendsListState,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(end = OpenSplitTokens.SpaceSM),
                            labelResolver = { index ->
                                processedBalances.getOrNull(index - headerItemCount)?.user?.displayName?.firstOrNull()?.uppercaseChar()?.toString()
                            }
                        )
                    }
                }
            }
        }
    }

}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InviteRow(
    invite: FriendInvite,
    expired: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    onRevoke: () -> Unit
) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape),
        headlineContent = { Text(invite.email, fontWeight = FontWeight.Medium) },
        supportingContent = {
            Text(
                text = expiryLabel(invite.expiresAt),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = if (expired) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SymbolIcon(
                        if (expired) OpenSplitIcons.History else OpenSplitIcons.Invite,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = if (expired) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        },
        trailingContent = {
            IconButton(
                shapes = com.opensplit.ui.theme.appIconButtonShapes(),
                onClick = onRevoke
            ) {
                SymbolIcon(
                    OpenSplitIcons.DeleteOutline,
                    contentDescription = if (expired) "Remove expired invite" else "Revoke invite",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    )
}

private fun expiryLabel(expiresAt: Timestamp): String {
    val nowSeconds = System.currentTimeMillis() / 1000
    val diff = expiresAt.seconds - nowSeconds
    return when {
        diff <= 0 -> "Expired"
        diff < 3600 -> "Expires in under an hour"
        diff < 86400 -> "Expires in ${diff / 3600}h"
        else -> "Valid for ${diff / 86400} more days"
    }
}
