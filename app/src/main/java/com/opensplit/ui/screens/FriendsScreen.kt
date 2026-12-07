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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.opensplit.ui.components.AppSearchBar
import com.opensplit.ui.components.ExpressiveEmptyState
import com.opensplit.ui.components.ExpressiveScrollBar
import androidx.compose.foundation.lazy.rememberLazyListState
import com.opensplit.ui.components.FriendInvitesSection
import com.opensplit.ui.components.HeroBalanceCard
import com.opensplit.ui.components.IncomingFriendRequestsCard
import com.opensplit.ui.components.StateLayout
import com.opensplit.ui.components.responsiveContentWidth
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
    val snackbar = LocalSnackbarController.current

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val openInvites = remember(friendInvites) {
            friendInvites.filter { it.status != "accepted" && it.status != "declined" }
        }
        val nowSeconds = remember(openInvites) { System.currentTimeMillis() / 1000 }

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
                val showInlineInvites = balances.isEmpty() && (myLink != null || openInvites.isNotEmpty())
                val headerItemCount =
                    (if (incomingInvites.isNotEmpty()) 1 else 0) +
                    (if (showInlineInvites) 1 else 0) +
                    (if (balances.isNotEmpty()) 4 else 0)

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = friendsListState,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(
                            start = OpenSplitTokens.SpaceLG,
                            end = OpenSplitTokens.SpaceLG,
                            top = OpenSplitTokens.SpaceMD,
                            bottom = com.opensplit.ui.components.AppNavigationBarClearance + 24.dp
                        ),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // Friend requests addressed to me
                        if (incomingInvites.isNotEmpty()) {
                            item(key = "incoming_invites") {
                                Column(modifier = Modifier.padding(bottom = OpenSplitTokens.SpaceMD)) {
                                    Text(
                                        text = com.opensplit.ui.theme.monoText {
                                            append("Friend requests (")
                                            appendMono(incomingInvites.size.toString())
                                            append(")")
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                                    IncomingFriendRequestsCard(
                                        incomingInvites = incomingInvites,
                                        onRespond = { invite, accept ->
                                            viewModel.respondToFriendInvite(invite, accept = accept) { ok ->
                                                val msg = when {
                                                    !accept -> "Request ignored"
                                                    ok -> "You're now friends with ${invite.inviterName.ifBlank { "them" }}"
                                                    else -> "Couldn't accept"
                                                }
                                                snackbar.showMessage(msg)
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // Show inline active invites & invite link only when the user has no friends yet;
                        // once friends exist, invites and history move to the People top-header sheet.
                        if (showInlineInvites) {
                            item(key = "sent_invites") {
                                Column(modifier = Modifier.padding(bottom = OpenSplitTokens.SpaceMD)) {
                                    Text(
                                        text = "Invites",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(OpenSplitTokens.SpaceXS))
                                    FriendInvitesSection(
                                        myLink = myLink,
                                        sentInvites = friendInvites,
                                        includeResolvedHistory = false,
                                        onShareLink = onAddFriend,
                                        onRevokeInvite = { invite ->
                                            viewModel.revokeFriendInvite(invite.id)
                                            val expired = invite.expiresAt.seconds <= nowSeconds
                                            snackbar.showMessage(if (expired) "Expired invite removed" else "Invite to ${invite.email} revoked")
                                        }
                                    )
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
                            item(key = "total_balance_card") {
                                val summary = remember(balances) {
                                    val byCurrency = linkedMapOf<String, Double>()
                                    val owedByCur = linkedMapOf<String, Double>()
                                    val oweByCur = linkedMapOf<String, Double>()
                                    balances.forEach { fb ->
                                        fb.nonZeroBalances.forEach { (cur, amt) ->
                                            byCurrency[cur] = (byCurrency[cur] ?: 0.0) + amt
                                            if (amt > 0.01) owedByCur[cur] = (owedByCur[cur] ?: 0.0) + amt
                                            else if (amt < -0.01) oweByCur[cur] = (oweByCur[cur] ?: 0.0) + (-amt)
                                        }
                                    }
                                    val primaryCur = byCurrency.entries
                                        .maxByOrNull { abs(it.value) }?.key
                                        ?: balances.firstOrNull()?.nonZeroBalances?.firstOrNull()?.first
                                        ?: "INR"
                                    val net = byCurrency[primaryCur] ?: 0.0
                                    val owed = owedByCur[primaryCur] ?: 0.0
                                    val owe = oweByCur[primaryCur] ?: 0.0
                                    val extraCount = (byCurrency.keys - primaryCur).count { abs(byCurrency[it] ?: 0.0) > 0.01 }
                                    Triple(primaryCur, Triple(net, owed, owe), extraCount)
                                }
                                val (primaryCurrency, figures, extraCurrencies) = summary
                                val (netTotal, totalOwed, totalOwe) = figures

                                HeroBalanceCard(
                                    amount = netTotal,
                                    currency = primaryCurrency,
                                    youAreOwed = totalOwed,
                                    youOwe = totalOwe,
                                    subtitle = if (extraCurrencies > 0) {
                                        "Showing $primaryCurrency balances (+$extraCurrencies more)"
                                    } else null,
                                    onOwedToYouClick = {
                                        selectedFilter = if (selectedFilter == FriendFilterOption.OWED_TO_YOU) {
                                            FriendFilterOption.ALL
                                        } else {
                                            FriendFilterOption.OWED_TO_YOU
                                        }
                                    },
                                    onYouOweClick = {
                                        selectedFilter = if (selectedFilter == FriendFilterOption.YOU_OWE) {
                                            FriendFilterOption.ALL
                                        } else {
                                            FriendFilterOption.YOU_OWE
                                        }
                                    },
                                    modifier = Modifier.padding(bottom = OpenSplitTokens.SpaceSM)
                                )
                            }

                            item(key = "search_friends") {
                                AppSearchBar(
                                    query = searchQuery,
                                    onQueryChange = { searchQuery = it },
                                    placeholderText = "Search friends...",
                                    modifier = Modifier.padding(bottom = OpenSplitTokens.SpaceSM)
                                )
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
                                    com.opensplit.ui.theme.monoText { append("Settled up") }
                                } else {
                                    com.opensplit.ui.theme.monoText {
                                        lines.forEachIndexed { lineIdx, (currency, bal) ->
                                            if (lineIdx > 0) append("\n")
                                            val amt = com.opensplit.util.CurrencyFormatter.format(abs(bal), currency)
                                            append(if (bal > 0.01) "Owes you " else "You owe ")
                                            appendMono(amt)
                                        }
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
                                            if (lines.isEmpty()) {
                                                Text(
                                                    text = "Settled up",
                                                    color = MaterialTheme.colorScheme.financialNeutral,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    textAlign = TextAlign.End
                                                )
                                            } else {
                                                Column(horizontalAlignment = Alignment.End) {
                                                    lines.forEach { (currency, bal) ->
                                                        val amt = com.opensplit.util.CurrencyFormatter.format(abs(bal), currency)
                                                        val lineColor = if (bal > 0.01) {
                                                            MaterialTheme.colorScheme.financialPositive
                                                        } else {
                                                            MaterialTheme.colorScheme.financialNegative
                                                        }
                                                        Text(
                                                            text = com.opensplit.ui.theme.monoText {
                                                                append(if (bal > 0.01) "Owes you " else "You owe ")
                                                                appendMono(amt)
                                                            },
                                                            color = lineColor,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            textAlign = TextAlign.End,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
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
