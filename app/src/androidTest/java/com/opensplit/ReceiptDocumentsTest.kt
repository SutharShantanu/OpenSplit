package com.opensplit

import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opensplit.ui.screens.ReceiptDocuments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Attachment routing for Add Expense: photos, PDFs and text statements. */
@RunWith(AndroidJUnit4::class)
class ReceiptDocumentsTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun fileUri(name: String, body: (File) -> Unit = {}): Uri {
        val file = File(context.cacheDir, name)
        body(file)
        return Uri.fromFile(file)
    }

    @Test
    fun pickerAcceptsImagesPdfAndText() {
        assertTrue(ReceiptDocuments.PICKER_MIME_TYPES.contains("image/*"))
        assertTrue(ReceiptDocuments.PICKER_MIME_TYPES.contains("application/pdf"))
        assertTrue(ReceiptDocuments.PICKER_MIME_TYPES.any { it.startsWith("text/") })
    }

    @Test
    fun mimeTypeFallsBackToFileExtension() {
        assertEquals("application/pdf", ReceiptDocuments.mimeType(context, fileUri("invoice.PDF"), "invoice.PDF"))
        assertEquals("text/plain", ReceiptDocuments.mimeType(context, fileUri("statement.csv"), "statement.csv"))
        assertEquals("image/jpeg", ReceiptDocuments.mimeType(context, fileUri("receipt.jpg"), "receipt.jpg"))
        assertTrue(ReceiptDocuments.isPdf("application/pdf", null))
        assertTrue(ReceiptDocuments.isPdf("application/octet-stream", "bill.pdf"))
        assertTrue(ReceiptDocuments.isText("application/octet-stream", "statement.csv"))
        assertFalse(ReceiptDocuments.isText("image/jpeg", "photo.jpg"))
        assertEquals("PDF", ReceiptDocuments.describe("application/pdf", "bill.pdf"))
        assertEquals("text file", ReceiptDocuments.describe("text/plain", "bill.txt"))
    }

    @Test
    fun rendersPdfPagesForVisionAi() {
        val uri = fileUri("two-page.pdf") { file ->
            val document = PdfDocument()
            val paint = Paint().apply { textSize = 24f }
            repeat(2) { index ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(300, 400, index + 1).create())
                page.canvas.drawText("Receipt page ${index + 1}", 20f, 60f, paint)
                page.canvas.drawText("Total 123.45", 20f, 120f, paint)
                document.finishPage(page)
            }
            file.outputStream().use { document.writeTo(it) }
            document.close()
        }

        val jpeg = ReceiptDocuments.renderPdfForAi(context, uri, maxPages = 2, maxWidth = 300, maxPageHeight = 300)
        assertNotNull("PDF pages should render for the vision model", jpeg)
        assertTrue(jpeg!!.size > 0)
        assertEquals(0xFF.toByte(), jpeg[0])
        assertEquals(0xD8.toByte(), jpeg[1])
        val bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertNotNull(bitmap)
        // Two 300x400 pages side by side vertically: the stitched image is clearly taller than one.
        assertTrue("expected a stitched two-page image, got ${bitmap!!.width}x${bitmap.height}", bitmap.height > 500)
    }

    @Test
    fun readsTextStatement() {
        val uri = fileUri("statement.txt") { it.writeText("Merchant: Cafe\nTotal 456.78\nTax 23.40") }
        val text = ReceiptDocuments.readText(context, uri)
        assertNotNull(text)
        assertTrue(text!!.contains("456.78"))
        assertTrue(text.contains("Tax 23.40"))
    }
}
