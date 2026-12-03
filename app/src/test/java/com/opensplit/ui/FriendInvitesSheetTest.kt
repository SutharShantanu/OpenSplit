package com.opensplit.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.google.firebase.Timestamp
import com.opensplit.domain.model.FriendInvite
import com.opensplit.domain.model.FriendLink
import com.opensplit.ui.components.FriendInvitesSection
import com.opensplit.ui.components.FriendInvitesSheet
import com.opensplit.ui.theme.OpenSplitTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class FriendInvitesSheetTest {

    @get:Rule
    val compose = createComposeRule()

    private val nowSec = System.currentTimeMillis() / 1000
    private val sampleLink = FriendLink(
        url = "https://opensplit.app/f/tok123",
        token = "tok123",
        expiresAt = Timestamp(nowSec + 10 * 86400, 0)
    )
    private val sampleInvites = listOf(
        FriendInvite(
            id = "inv_pending",
            inviterUid = "me",
            email = "pending@example.com",
            createdAt = Timestamp(nowSec - 3600, 0),
            expiresAt = Timestamp(nowSec + 6 * 86400, 0),
            status = "pending"
        ),
        FriendInvite(
            id = "inv_accepted",
            inviterUid = "me",
            email = "accepted@example.com",
            createdAt = Timestamp(nowSec - 2 * 86400, 0),
            expiresAt = Timestamp(nowSec + 5 * 86400, 0),
            status = "accepted"
        ),
        FriendInvite(
            id = "inv_expired",
            inviterUid = "me",
            email = "expired@example.com",
            createdAt = Timestamp(nowSec - 10 * 86400, 0),
            expiresAt = Timestamp(nowSec - 3600, 0),
            status = "pending"
        )
    )

    @Test
    fun headerSheetShowsActiveLinkAndFullInviteHistory() {
        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                FriendInvitesSheet(
                    link = sampleLink,
                    sentInvites = sampleInvites,
                    incomingInvites = emptyList(),
                    onShareLink = {},
                    onRevokeInvite = {},
                    onRespondIncoming = { _, _ -> },
                    onDismiss = {}
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Invites & history").assertIsDisplayed()
        compose.onNodeWithText("Your invite link").assertIsDisplayed()
        compose.onNodeWithText("pending@example.com").assertIsDisplayed()
        compose.onNodeWithText("Invite history").assertIsDisplayed()
        compose.onNodeWithText("accepted@example.com").assertIsDisplayed()
        compose.onNodeWithText("expired@example.com").assertIsDisplayed()
    }

    @Test
    fun inlineEmptyPeopleInvitesOmitsResolvedHistory() {
        compose.setContent {
            OpenSplitTheme(darkTheme = false, dynamicColor = false) {
                FriendInvitesSection(
                    myLink = sampleLink,
                    sentInvites = sampleInvites,
                    includeResolvedHistory = false,
                    onShareLink = {},
                    onRevokeInvite = {}
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Your invite link").assertIsDisplayed()
        compose.onNodeWithText("pending@example.com").assertIsDisplayed()
        compose.onNodeWithText("accepted@example.com").assertDoesNotExist()
        compose.onNodeWithText("Expired").assertIsDisplayed()
    }
}
