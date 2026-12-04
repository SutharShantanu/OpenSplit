package com.opensplit

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.opensplit.data.repository.ActivityRepositoryImpl
import com.opensplit.data.repository.InviteLinkRepositoryImpl
import com.opensplit.data.repository.JoinException
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.InviteLink
import com.opensplit.domain.model.JoinError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * End-to-end invite-link checks against the local Auth/Firestore emulators.
 *
 * Run with:
 *   adb shell am instrument -w -e class com.opensplit.InviteFlowIntegrationTest \
 *     open.split_07.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class InviteFlowIntegrationTest {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private val repo = InviteLinkRepositoryImpl(db, ActivityRepositoryImpl(db))

    private data class TestUser(val uid: String, val idToken: String)

    private suspend fun newUser(): TestUser {
        auth.signOut()
        val user = requireNotNull(auth.signInAnonymously().await().user)
        val token = requireNotNull(user.getIdToken(false).await().token)
        return TestUser(user.uid, token)
    }

    private suspend fun newGroup(owner: String): Group {
        val id = "invite-it-" + UUID.randomUUID()
        val group = Group(
            id = id,
            name = "Invite IT ${id.takeLast(6)}",
            createdBy = owner,
            memberIds = listOf(owner)
        )
        db.collection("groups").document(id).set(group).await()
        return group
    }

    /**
     * Group documents are private to members, so a joiner's failed join must be checked from the
     * owner's side. The emulator REST API needs a real ID token (a bare UID is not a JWT), which we
     * capture before switching accounts.
     */
    private fun groupMembers(groupId: String, ownerIdToken: String): List<String> {
        val conn = URL(
            "http://10.0.2.2:8080/v1/projects/opensplit-fe83f/databases/(default)/documents/groups/$groupId"
        ).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.setRequestProperty("Authorization", "Bearer $ownerIdToken")
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val array = JSONObject(body).getJSONObject("fields")
            .getJSONObject("memberIds")
            .getJSONObject("arrayValue")
            .getJSONArray("values")
        return (0 until array.length()).map { array.getJSONObject(it).getString("stringValue") }
    }

    private suspend fun uses(token: String): Long =
        db.collection("inviteLinks").document(token).get(Source.SERVER).await().getLong("uses") ?: -1

    private fun assertJoinError(expected: JoinError, result: Result<String>) {
        val error = (result.exceptionOrNull() as? JoinException)?.error
        assertEquals("expected $expected but was ${result.exceptionOrNull()}", expected, error)
    }

    @Test
    fun sharedUrlParsing() {
        val token = "usMZfhCSHeb8n8rmR5GX"
        assertEquals(token, InviteLink.tokenFrom("https://opensplit-fe83f.firebaseapp.com/join/$token"))
        assertEquals(token, InviteLink.tokenFrom("  https://opensplit-fe83f.firebaseapp.com/join/$token?x=1  "))
        assertEquals(token, InviteLink.tokenFrom("$token"))
        assertEquals("join", InviteLink.kindOf("https://opensplit-fe83f.firebaseapp.com/join/$token"))
    }

    @Test
    fun sharedUrlIsRoutedToTheApp() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val url = "https://opensplit-fe83f.firebaseapp.com/join/usMZfhCSHeb8n8rmR5GX"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(context.packageName)
        val resolved = context.packageManager.resolveActivity(intent, 0)
        assertEquals(
            "no intent filter handles $url",
            MainActivity::class.java.name,
            resolved?.activityInfo?.name
        )
    }

    @Test
    fun newLinkJoinsAndIsIdempotent() = runBlocking<Unit> {
        val owner = newUser()
        val group = newGroup(owner.uid)
        val link = repo.create(group, owner.uid, null, 0).getOrThrow()

        assertNotNull("creator must read their own link", repo.get(link.token))
        assertNull("unknown token must be null", repo.get("missing${UUID.randomUUID().toString().take(8)}"))

        val joiner = newUser()
        val loaded = repo.get(link.token)
        assertNotNull("a second signed-in user must read the link", loaded)
        assertEquals(group.id, loaded!!.groupId)
        assertEquals(group.name, loaded.groupName)

        val joined = repo.join(link.token, joiner.uid)
        assertTrue("join failed: ${joined.exceptionOrNull()}", joined.isSuccess)
        assertEquals(group.id, joined.getOrNull())
        assertTrue(joiner.uid in groupMembers(group.id, owner.idToken))
        assertEquals(1L, uses(link.token))

        assertJoinError(JoinError.ALREADY_MEMBER, repo.join(link.token, joiner.uid))
        assertEquals("a failed re-join must not bump uses", 1L, uses(link.token))
    }

    @Test
    fun singleUseLinkStopsAfterOneJoin() = runBlocking<Unit> {
        val owner = newUser()
        val group = newGroup(owner.uid)
        val link = repo.create(group, owner.uid, null, 1).getOrThrow()

        val first = newUser()
        assertTrue(repo.join(link.token, first.uid).isSuccess)

        val second = newUser()
        assertJoinError(JoinError.USED_UP, repo.join(link.token, second.uid))
        assertTrue("second user must not be added", second.uid !in groupMembers(group.id, owner.idToken))
    }

    @Test
    fun expiredLinkIsRejected() = runBlocking<Unit> {
        val owner = newUser()
        val group = newGroup(owner.uid)
        val link = repo.create(group, owner.uid, -60, 0).getOrThrow()

        val joiner = newUser()
        assertJoinError(JoinError.EXPIRED, repo.join(link.token, joiner.uid))
        assertTrue(joiner.uid !in groupMembers(group.id, owner.idToken))
    }

    @Test
    fun revokedLinkIsRejected() = runBlocking<Unit> {
        val owner = newUser()
        val group = newGroup(owner.uid)
        val link = repo.create(group, owner.uid, null, 0).getOrThrow()
        assertTrue(repo.revoke(link.token).isSuccess)

        val joiner = newUser()
        assertJoinError(JoinError.NOT_FOUND, repo.join(link.token, joiner.uid))
        assertTrue(joiner.uid !in groupMembers(group.id, owner.idToken))
    }
}
