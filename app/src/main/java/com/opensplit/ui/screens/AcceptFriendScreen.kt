package com.opensplit.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.opensplit.di.AppContainer
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import kotlinx.coroutines.launch

/** Landing for a friend link: previews inviter and asks explicit confirmation before adding. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AcceptFriendScreen(token: String, appContainer: AppContainer, onNavigateBack: () -> Unit, onAccepted: (uid: String) -> Unit) {
    var error by remember { mutableStateOf<String?>(null) }
    var inviterName by remember { mutableStateOf<String?>(null) }
    var accepting by remember { mutableStateOf(false) }
    val busy = com.opensplit.ui.components.LocalBusy.current
    val snackbar = com.opensplit.ui.components.LocalSnackbarController.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(token) {
        val me = appContainer.authRepository.getCurrentUserId() ?: run {
            error = "Sign in first, then open the invite again."
            return@LaunchedEffect
        }
        appContainer.friendInviteRepository.previewFriendLink(token, me)
            .fold(
                onSuccess = { name -> inviterName = name.ifBlank { "a friend" } },
                onFailure = { error = it.message ?: "This friend link doesn't work." }
            )
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Add friend", fontWeight = FontWeight.Bold) }, navigationIcon = { com.opensplit.ui.components.RoundBackButton(onClick = onNavigateBack) })
    }) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).padding(OpenSplitTokens.SpaceXL), contentAlignment = Alignment.Center) {
            when {
                error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SymbolIcon(OpenSplitIcons.Link, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(OpenSplitTokens.SpaceLG))
                    Text("This link won't work", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(OpenSplitTokens.SpaceSM))
                    Text(error!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(OpenSplitTokens.SpaceXL))
                    OutlinedButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = onNavigateBack) { Text("Back") }
                }
                inviterName == null -> com.opensplit.ui.components.AppLoadingIndicator()
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SymbolIcon(OpenSplitIcons.PersonAdd, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(OpenSplitTokens.SpaceLG))
                    Text("Add ${inviterName} as a friend?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(OpenSplitTokens.SpaceSM))
                    Text(
                        "Accepting creates a 1:1 split balance with ${inviterName}. Nothing changes until you confirm.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(OpenSplitTokens.SpaceXL))
                    androidx.compose.material3.Button(
                        shapes = com.opensplit.ui.theme.appButtonShapes(),
                        enabled = !accepting,
                        onClick = {
                            accepting = true
                            scope.launch {
                                val me = appContainer.authRepository.getCurrentUserId()
                                if (me == null) {
                                    error = "Sign in first, then open the invite again."
                                    accepting = false
                                    return@launch
                                }
                                val currency = appContainer.userRepository.getUser(me)?.defaultCurrency ?: "INR"
                                busy.run("Adding friend…") { appContainer.friendInviteRepository.acceptFriendLink(token, me, currency) }
                                    .fold(
                                        onSuccess = { uid ->
                                            val name = appContainer.userRepository.getUser(uid)?.displayName?.takeIf { it.isNotBlank() } ?: inviterName
                                            snackbar.showMessage(if (name != null) "You're now friends with $name" else "Friend added")
                                            onAccepted(uid)
                                        },
                                        onFailure = {
                                            error = it.message ?: "Could not add friend."
                                            accepting = false
                                        }
                                    )
                            }
                        }
                    ) { Text(if (accepting) "Adding…" else "Add friend") }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(shapes = com.opensplit.ui.theme.appButtonShapes(), onClick = onNavigateBack) { Text("Cancel") }
                }
            }
        }
    }
}
