package com.opensplit

import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.opensplit.data.importing.GroupCsv
import com.opensplit.data.importing.GroupCsvDestination
import com.opensplit.data.importing.GroupCsvImporter
import com.opensplit.domain.logic.BalanceCalculator
import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Group
import com.opensplit.domain.model.Settlement
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID

class GroupCsvImportIntegrationTest {
    /** Opt in with instrumentation argument csvEmulator=true and local Auth/Firestore emulators. */
    @Test fun importsMultipleChunksAndPreservesEditsOnRetry() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("csvEmulator") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, UUID.randomUUID().toString())
        val auth = FirebaseAuth.getInstance(app)
        auth.useEmulator("10.0.2.2", 9099)
        val db = FirebaseFirestore.getInstance(app)
        db.useEmulator("10.0.2.2", 8080)
        try {
            val owner = requireNotNull(auth.signInAnonymously().await().user).uid
            val input = buildString {
                appendLine("Date,Description,Category,Cost,Currency,Alex,Blair")
                repeat(200) { appendLine("2026-10-01,Lunch,Food,10.00,INR,5,-5") }
                appendLine("2026-10-02,Payment,Payment,7.00,INR,-7,7")
            }
            val csv = GroupCsv.parse(input)
            val importer = GroupCsvImporter(db)
            val digest = GroupCsvImporter.fingerprint(input)
            val id = importer.import(csv, digest, owner, GroupCsvDestination.NewGroup("Trip"), listOf(owner, null))
            val group = db.collection("groups").document(id)
            val members = group.get(Source.SERVER).await().get("memberIds") as List<*>
            assertEquals(2, members.size)
            group.update("name", "Renamed trip").await()
            assertEquals(id, importer.import(csv, digest, owner, GroupCsvDestination.NewGroup("Trip"), listOf(owner, null)))
            assertEquals("Renamed trip", group.get(Source.SERVER).await().getString("name"))
            val expenses = group.collection("expenses").get(Source.SERVER).await().toObjects(Expense::class.java)
            val payments = group.collection("settlements").get(Source.SERVER).await().toObjects(Settlement::class.java)
            assertEquals(200, expenses.size)
            assertEquals(1, payments.size)
            assertEquals(993.0, BalanceCalculator.netBalances(expenses, payments).getValue(owner), 0.001)
            val otherInput = input.replace("Lunch", "Dinner")
            val otherId = importer.import(GroupCsv.parse(otherInput), GroupCsvImporter.fingerprint(otherInput),
                owner, GroupCsvDestination.NewGroup("Second trip"), listOf(owner, null))
            val other = db.collection("groups").document(otherId)
            val otherExpenses = other.collection("expenses").get(Source.SERVER).await().toObjects(Expense::class.java)
            val otherPayments = other.collection("settlements").get(Source.SERVER).await().toObjects(Settlement::class.java)
            assertEquals(400, (expenses + otherExpenses).distinctBy { it.id }.size)
            assertEquals(2, (payments + otherPayments).distinctBy { it.id }.size)

            val existingId = "existing-${UUID.randomUUID()}"
            val existing = db.collection("groups").document(existingId)
            existing.set(Group(id = existingId, name = "Current", createdBy = owner, memberIds = listOf(owner, "friend"), currency = "INR")).await()
            val existingImportId = importer.import(
                csv,
                digest,
                owner,
                GroupCsvDestination.ExistingGroup(existingId),
                listOf("friend", owner)
            )
            assertEquals(existingId, existingImportId)
            assertEquals(listOf(owner, "friend"), existing.get(Source.SERVER).await().get("memberIds"))
            val importedExpense = existing.collection("expenses").document("$existingId-csv-$digest-row-1")
            importedExpense.update("description", "Edited after import").await()
            importer.import(csv, digest, owner, GroupCsvDestination.ExistingGroup(existingId), listOf("friend", owner))
            assertEquals("Edited after import", importedExpense.get(Source.SERVER).await().getString("description"))
            assertEquals(200, existing.collection("expenses").get(Source.SERVER).await().size())
        } finally {
            db.terminate().await()
            app.delete()
        }
    }
}
