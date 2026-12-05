package com.opensplit.ui

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.opensplit.ui.screens.PdfInvoiceReader
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class PdfInvoiceReaderTest {
    private fun page(id: String, amount: String, order: String = "OD123456789012") =
        "Order ID: $order\nInvoice Number # $id\nSold By: Shop,\nGrand Total ₹ $amount"

    @Test fun aggregatesOneOrderAndIgnoresDuplicateCopies() {
        val first = page("A1", "97.00")
        val pages = listOf(first, page("B2", "10.00"), page("C3", "549.00"), first)
        val receipt = requireNotNull(PdfInvoiceReader.orderSummary(pages))
        assertEquals(656.0, receipt.total!!, 0.001)
        assertEquals(3, receipt.items.size)
        assertNull(PdfInvoiceReader.orderSummary(pages + page("D4", "1.00", "OD999999999999")))
        assertNull(PdfInvoiceReader.orderSummary(pages + first.replace("97.00", "99.00")))
    }

    @Test fun readsOriginalInvoiceWhenProvided() {
        val path = System.getenv("OPENSPLIT_TEST_INVOICE")
        org.junit.Assume.assumeTrue(path != null)
        val pages = requireNotNull(PdfInvoiceReader.pages(ApplicationProvider.getApplicationContext(), Uri.fromFile(File(path!!))))
        assertEquals(3, pages.size)
        val receipt = requireNotNull(PdfInvoiceReader.orderSummary(pages))
        assertEquals(listOf(97.0, 10.0, 549.0), receipt.items.map { it.price })
        assertEquals(656.0, receipt.total!!, 0.001)
    }
}
