package com.opensplit.ui.screens

import android.content.Context
import android.net.Uri
import com.opensplit.data.ai.ParsedReceipt
import com.opensplit.domain.model.ExpenseItem
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper

internal object PdfInvoiceReader {
    private val order = Regex("""\bOD\d{12,}\b""")
    private val invoice = Regex("""Invoice\s+Number\s*#?\s*([A-Z0-9-]+)""", RegexOption.IGNORE_CASE)
    private val seller = Regex("""Sold By:\s*([^,\r\n]+)""", RegexOption.IGNORE_CASE)
    private val total = Regex("""Grand\s+Total\s*(?:₹|Rs\.?|INR)\s*([\d,]+\.\d{2})""", RegexOption.IGNORE_CASE)

    fun pages(context: Context, uri: Uri): List<String>? = runCatching {
        PDFBoxResourceLoader.init(context.applicationContext)
        context.contentResolver.openInputStream(uri)?.use { stream ->
            PDDocument.load(stream).use { doc ->
                if (doc.numberOfPages !in 1..100) return null
                val stripper = PDFTextStripper().apply {
                    sortByPosition = true
                    pageEnd = "\u000c"
                }
                stripper.getText(doc).trimEnd('\u000c', '\n', '\r').split('\u000c')
                    .takeIf { it.size == doc.numberOfPages && it.all(String::isNotBlank) }
            }
        }
    }.getOrNull()

    /** Only aggregate separately numbered invoices for one order. A repeated copy counts once. */
    fun orderSummary(pages: List<String>): ParsedReceipt? {
        if (pages.isEmpty()) return null
        val amounts = linkedMapOf<String, ExpenseItem>()
        var orderId: String? = null
        for (page in pages) {
            val pageOrder = order.findAll(page).map { it.value }.distinct().singleOrNull() ?: return null
            if (orderId != null && pageOrder != orderId) return null
            orderId = pageOrder
            val id = invoice.find(page)?.groupValues?.get(1) ?: return null
            val merchant = seller.find(page)?.groupValues?.get(1)?.trim() ?: return null
            val printedTotal = total.findAll(page).singleOrNull()?.groupValues?.get(1) ?: return null
            val amount = printedTotal.replace(",", "").toDoubleOrNull() ?: return null
            val item = ExpenseItem(id = id, name = merchant, price = amount)
            val previous = amounts.put(id, item)
            if (previous != null && previous != item) return null
        }
        return ParsedReceipt(
            merchant = if (amounts.size == 1) amounts.values.first().name else "Order $orderId",
            total = amounts.values.sumOf { it.price }, currency = "INR", dateIso = null,
            items = amounts.values.toList(), lowConfidence = false
        )
    }
}
