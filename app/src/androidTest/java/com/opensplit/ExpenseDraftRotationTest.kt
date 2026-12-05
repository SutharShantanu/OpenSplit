package com.opensplit

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.opensplit.data.local.InMemoryDataStore
import com.opensplit.domain.model.Group
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Rule
import org.junit.Test

/** Exercises the real navigation dialog against the debug Firebase emulators. */
class ExpenseDraftRotationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.waitUntil(30_000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun rotate(request: Int, expected: Int) {
        ui.activityRule.scenario.onActivity { it.requestedOrientation = request }
        ui.waitUntil(15_000) { ui.activity.resources.configuration.orientation == expected }
    }

    private fun checkPdfAttachmentAcrossRecreation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val file = File.createTempFile("draft-invoice-", ".pdf", context.cacheDir)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val monitor = instrumentation.addMonitor(
            IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); addDataType("*/*") },
            Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri)),
            true
        )
        try {
            val invoiceFixture = InstrumentationRegistry.getArguments().getString("invoiceFixture")
            if (invoiceFixture != null) {
                File(context.cacheDir, invoiceFixture).copyTo(file, overwrite = true)
                ui.onNode(hasText("120.75") and hasSetTextAction()).performTextClearance()
            } else {
                val pdf = PdfDocument()
                try {
                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(300, 400, 1).create())
                    page.canvas.drawText("Test invoice - Total 100.00", 12f, 32f, Paint().apply { textSize = 16f })
                    pdf.finishPage(page)
                    file.outputStream().use { pdf.writeTo(it) }
                } finally {
                    pdf.close()
                }
            }
            ui.onNodeWithText("AI entry").performScrollTo().performClick()
            ui.onNodeWithText("Attach or Scan Receipt (Optional)").performScrollTo().performClick()
            ui.onNodeWithText("Browse files").performClick()
            waitFor(hasText("Receipt Attached") or hasText(file.name))
            ui.activityRule.scenario.recreate()
            waitFor(hasText("Receipt Attached") or hasText(file.name))
            if (invoiceFixture != null) {
                val expected = requireNotNull(InstrumentationRegistry.getArguments().getString("expectedTotal"))
                ui.waitUntil(120_000) {
                    ui.onAllNodes(hasText(expected) and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
                }
            }
            ui.onNodeWithText("Manual entry").performClick()
            ui.onNodeWithText(file.name).assertExists()
        } finally {
            instrumentation.removeMonitor(monitor)
            file.delete()
        }
    }

    @Test fun draftSurvivesRotationAndBackground() {
        val auth = FirebaseAuth.getInstance()
        val owner = requireNotNull(auth.currentUser) { "Sign into the debug emulator before running this test" }.uid
        val ref = FirebaseFirestore.getInstance().collection("groups").document()
        val name = "Draft test ${ref.id.takeLast(6)}"
        val db = FirebaseFirestore.getInstance()
        runBlocking { db.disableNetwork().await() }
        InMemoryDataStore.addGroup(Group(id = ref.id, name = name, createdBy = owner, memberIds = listOf(owner)))
        try {
            waitFor(hasText(name))
            ui.onNodeWithText(name).performClick()
            waitFor(hasContentDescription("Add expense"))
            ui.onNodeWithContentDescription("Add expense").performClick()
            waitFor(hasText("Manual entry"))
            ui.onNodeWithText("Manual entry").performClick()
            ui.onAllNodes(hasSetTextAction())[0].performTextReplacement("37.25")
            ui.onNodeWithText("Description").performTextReplacement("Rotation groceries")
            rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            waitFor(hasText("Rotation groceries"))
            ui.onNode(hasText("37.25") and hasSetTextAction()).assertExists()
            rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            ui.activityRule.scenario.recreate()
            ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            waitFor(hasText("Rotation groceries"))
            ui.onNode(hasText("37.25") and hasSetTextAction()).assertExists()
            ui.onNodeWithText("AI entry").performClick()
            ui.onAllNodes(hasSetTextAction())[0].performTextReplacement("Split my invoice equally")
            ui.activityRule.scenario.recreate()
            waitFor(hasText("Split my invoice equally"))
            ui.onNodeWithText("Manual entry").performClick()
            ui.onNodeWithText("Rotation groceries").assertExists()
            ui.onNodeWithText("Itemized").performScrollTo().performClick()
            ui.onNodeWithText("Item Name").performTextReplacement("Bread")
            ui.onNodeWithText("Price").performTextReplacement("100")
            ui.onNode(hasContentDescription("Assign item to ", substring = true)).performScrollTo().performClick()
            ui.onNodeWithText("Add Item to List").performScrollTo().performClick()
            for ((label, value) in listOf("Handling fee" to "3.50", "Delivery charge" to "10", "Tax rate (%)" to "7.25")) {
                ui.onNodeWithText(label).performScrollTo().performTextReplacement(value)
            }
            ui.activityRule.scenario.recreate()
            waitFor(hasText("Rotation groceries"))
            ui.onNodeWithText("Bread", substring = true).assertExists()
            ui.onNode(hasText("Handling fee") and hasText("3.50")).assertExists()
            ui.onNode(hasText("Delivery charge") and hasText("10")).assertExists()
            ui.onNode(hasText("120.75") and hasSetTextAction()).assertExists()
            checkPdfAttachmentAcrossRecreation()
        } finally {
            InMemoryDataStore.removeGroup(ref.id)
            runBlocking { db.enableNetwork().await() }
        }
    }
}
