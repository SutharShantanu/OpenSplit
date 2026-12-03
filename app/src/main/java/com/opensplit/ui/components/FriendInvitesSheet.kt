package com.opensplit.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.opensplit.domain.model.FriendInvite
import com.opensplit.domain.model.FriendLink
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.theme.appButtonShapes
import com.opensplit.ui.theme.appIconButtonShapes
import com.opensplit.ui.theme.financialPositive
import com.opensplit.ui.theme.financialPositiveContainer
import com.opensplit.ui.theme.monoText
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Displays active friend invites (`Your invite link` + pending invites) and past/expired invites.
 * Reused both inline on `People` when a user has no friends yet and inside [FriendInvitesSheet].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FriendInvitesSection(
    myLink: FriendLink?,
    sentInvites: List<FriendInvite>,
    includeResolvedHistory: Boolean,
    onShareLink: () -> Unit,
    onRevokeInvite: (FriendInvite) -> Unit,
    modifier: Modifier = Modifier
) {
    val nowSeconds = remember(sentInvites, myLink) { System.currentTimeMillis() / 1000 }
    val activeInvites = remember(sentInvites, nowSeconds) {
        sentInvites.filter { it.status == "pending" && it.expiresAt.seconds > nowSeconds }
    }
    val historyInvites = remember(sentInvites, nowSeconds, includeResolvedHistory) {
        sentInvites.filter { invite ->
            when (invite.status) {
                "accepted", "declined" -> includeResolvedHistory
                else -> invite.expiresAt.seconds <= nowSeconds
            }
        }
    }
    val activeCount = activeInvites.size + if (myLink != null && myLink.expiresAt.seconds > nowSeconds) 1 else 0
    val activeLink = myLink?.takeIf { it.expiresAt.seconds > nowSeconds }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceSM)
    ) {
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
                activeLink?.let { link ->
                    val shape = segmentShape(rowIndex++, activeCount)
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .clickable(onClick = onShareLink),
                        leadingContent = {
                            SymbolIcon(
                                OpenSplitIcons.QrCode,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        headlineContent = { Text("Your invite link", fontWeight = FontWeight.Medium) },
                        supportingContent = {
                            Text(
                                monoText {
                                    append(formatInviteExpiryLabel(link.expiresAt))
                                    append(" · friends who join appear in People")
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        trailingContent = {
                            IconButton(
                                shapes = appIconButtonShapes(),
                                onClick = onShareLink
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
                    FriendInviteRow(
                        invite = invite,
                        nowSeconds = nowSeconds,
                        shape = shape,
                        onRevoke = { onRevokeInvite(invite) }
                    )
                }
            }
        }

        if (historyInvites.isNotEmpty()) {
            val historyTitle = if (includeResolvedHistory) "Invite history" else "Expired"
            CollapsibleSection(
                title = historyTitle,
                count = historyInvites.size,
                initiallyExpanded = includeResolvedHistory,
                icon = OpenSplitIcons.History,
                badgeContainerColor = if (includeResolvedHistory) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                badgeContentColor = if (includeResolvedHistory) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                }
            ) {
                historyInvites.forEachIndexed { index, invite ->
                    FriendInviteRow(
                        invite = invite,
                        nowSeconds = nowSeconds,
                        shape = segmentShape(index, historyInvites.size),
                        onRevoke = { onRevokeInvite(invite) }
                    )
                }
            }
        }
    }
}

/**
 * Modal bottom sheet opened from the People header icon next to QR, showing incoming requests,
 * active invite link & pending invites, and sent invite history (`accepted`, `declined`, `expired`).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FriendInvitesSheet(
    link: FriendLink?,
    sentInvites: List<FriendInvite>,
    incomingInvites: List<FriendInvite>,
    onShareLink: () -> Unit,
    onRevokeInvite: (FriendInvite) -> Unit,
    onRespondIncoming: (FriendInvite, accept: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BottomSheetDefaults.ContainerColor,
        shape = BottomSheetDefaults.ExpandedShape
    ) {
        Column(
            modifier = Modifier
                .responsiveDialogWidth(maxWidth = 560.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OpenSplitTokens.SpaceLG)
                .padding(bottom = OpenSplitTokens.SpaceXL),
            verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Invites & history",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Active links, pending requests, and past invites",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                TextButton(shapes = appButtonShapes(), onClick = onShareLink) {
                    SymbolIcon(OpenSplitIcons.QrCode, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("QR / Share")
                }
            }

            if (incomingInvites.isNotEmpty()) {
                Text(
                    text = monoText {
                        append("Incoming requests (")
                        appendMono(incomingInvites.size.toString())
                        append(")")
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                IncomingFriendRequestsCard(
                    incomingInvites = incomingInvites,
                    onRespond = onRespondIncoming
                )
            }

            if (link == null && sentInvites.isEmpty() && incomingInvites.isEmpty()) {
                ExpressiveEmptyState(
                    title = "No invites yet",
                    subtitle = "Share your QR code or invite link to add friends in one tap.",
                    symbol = OpenSplitIcons.Invite,
                    actionLabel = "Open QR & invite",
                    onActionClick = onShareLink
                )
            } else if (link != null || sentInvites.isNotEmpty()) {
                FriendInvitesSection(
                    myLink = link,
                    sentInvites = sentInvites,
                    includeResolvedHistory = true,
                    onShareLink = onShareLink,
                    onRevokeInvite = onRevokeInvite
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IncomingFriendRequestsCard(
    incomingInvites: List<FriendInvite>,
    onRespond: (FriendInvite, accept: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
    ) {
        Column {
            incomingInvites.forEachIndexed { index, invite ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(invite.inviterName.ifBlank { "Someone" }, fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text("wants to split expenses with you", style = MaterialTheme.typography.bodySmall) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                shapes = appButtonShapes(),
                                onClick = { onRespond(invite, false) }
                            ) { Text("Ignore") }
                            Button(
                                shapes = appButtonShapes(),
                                onClick = { onRespond(invite, true) }
                            ) { Text("Accept") }
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FriendInviteRow(
    invite: FriendInvite,
    nowSeconds: Long,
    shape: Shape,
    onRevoke: () -> Unit
) {
    val isExpired = invite.status == "pending" && invite.expiresAt.seconds <= nowSeconds
    val isAccepted = invite.status == "accepted"
    val isDeclined = invite.status == "declined"
    val canDelete = !isAccepted && !isDeclined

    val icon = when {
        isAccepted -> OpenSplitIcons.CheckCircle
        isDeclined -> OpenSplitIcons.Close
        isExpired -> OpenSplitIcons.History
        else -> OpenSplitIcons.Invite
    }
    val containerColor = when {
        isAccepted -> MaterialTheme.colorScheme.financialPositiveContainer
        isDeclined -> MaterialTheme.colorScheme.surfaceContainerHighest
        isExpired -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = when {
        isAccepted -> MaterialTheme.colorScheme.financialPositive
        isDeclined -> MaterialTheme.colorScheme.onSurfaceVariant
        isExpired -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onTertiaryContainer
    }
    val statusText = remember(invite, nowSeconds) {
        val dateText = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(invite.createdAt.toDate())
        when {
            isAccepted -> AnnotatedString("Accepted · $dateText")
            isDeclined -> AnnotatedString("Declined · $dateText")
            else -> formatInviteExpiryLabel(invite.expiresAt, nowSeconds)
        }
    }

    ListItem(
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape),
        headlineContent = { Text(invite.email, fontWeight = FontWeight.Medium) },
        supportingContent = {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = containerColor,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SymbolIcon(
                        icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = contentColor
                    )
                }
            }
        },
        trailingContent = if (canDelete) {
            {
                IconButton(
                    shapes = appIconButtonShapes(),
                    onClick = onRevoke
                ) {
                    SymbolIcon(
                        OpenSplitIcons.DeleteOutline,
                        contentDescription = if (isExpired) "Remove expired invite" else "Revoke invite",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        } else null
    )
}

internal fun formatInviteExpiryLabel(
    expiresAt: Timestamp,
    nowSeconds: Long = System.currentTimeMillis() / 1000
): AnnotatedString = monoText {
    val diff = expiresAt.seconds - nowSeconds
    when {
        diff <= 0 -> append("Expired")
        diff < 3600 -> append("Expires in under an hour")
        diff < 86400 -> {
            append("Expires in ")
            appendMono((diff / 3600).toString())
            append("h")
        }
        else -> {
            append("Valid for ")
            appendMono((diff / 86400).toString())
            append(" more days")
        }
    }
}
