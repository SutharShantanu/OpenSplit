package com.opensplit.data.importing

import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Currency
import java.util.Date
import java.util.Locale

internal data class CsvTransaction(
    val date: Date, val description: String, val category: String, val amount: BigDecimal,
    val net: List<BigDecimal>, val payer: Int, val payment: Boolean
) {
    // Each member column is paid minus owed. The payer also owes their own share.
    fun share(index: Int): BigDecimal = if (index == payer) amount - net[index] else -net[index]
}

internal data class GroupCsv(val members: List<String>, val currency: String, val rows: List<CsvTransaction>) {
    companion object {
        fun parse(text: String): GroupCsv {
            val records = csvRecords(text.removePrefix("\uFEFF"))
            val header = records.firstOrNull()?.map { it.trim() }.orEmpty()
            require(header.take(5) == listOf("Date", "Description", "Category", "Cost", "Currency")) {
                "Expected the columns Date, Description, Category, Cost, Currency, followed by member names."
            }
            val names = header.drop(5)
            require(names.isNotEmpty() && names.all { it.isNotBlank() && it.toByteArray().size <= 200 } &&
                names.map { it.lowercase(Locale.ROOT) }.distinct().size == names.size) {
                "Each member column needs a distinct name of up to 200 bytes."
            }
            val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
            var currency: String? = null
            val rows = records.drop(1).mapIndexedNotNull { index, fields ->
                if (fields.all { it.isBlank() }) return@mapIndexedNotNull null
                if (fields.first().isBlank() && fields.getOrNull(1)?.trim().equals("Total balance", true) &&
                    fields.getOrNull(3).isNullOrBlank()) return@mapIndexedNotNull null
                try {
                    require(fields.size == header.size) { "Column count differs from the header." }
                    val (dateText, description, category, cost, code) = fields
                    require(description.isNotBlank()) { "Missing description." }
                    require(dateText.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) { "Expected a YYYY-MM-DD date." }
                    val date = requireNotNull(dateFormat.parse(dateText))
                    Currency.getInstance(code)
                    require(currency == null || currency == code) { "A group must use one currency." }
                    currency = code
                    val amount = money(cost)
                    val net = fields.drop(5).map(::money)
                    require(amount.signum() > 0 && net.fold(BigDecimal.ZERO, BigDecimal::add).signum() == 0) {
                        "Expected a positive cost and member balances that sum to zero."
                    }
                    val payer = net.indices.singleOrNull { net[it].signum() > 0 }
                    require(payer != null && net[payer] <= amount) { "Cannot determine a single payer from the member balances." }
                    val payment = category.equals("Payment", true)
                    require(!payment || (net[payer].compareTo(amount) == 0 && net.count { it.signum() < 0 } == 1)) {
                        "Payment must have one sender and one recipient for the full cost."
                    }
                    CsvTransaction(date, description, category, amount, net, payer, payment)
                } catch (e: Exception) {
                    throw IllegalArgumentException("CSV row ${index + 2}: ${e.message ?: "Invalid transaction."}", e)
                }
            }
            require(rows.isNotEmpty()) { "The file contains no transactions." }
            return GroupCsv(names, requireNotNull(currency), rows)
        }

        private fun money(value: String): BigDecimal {
            require(value.matches(Regex("-?[0-9]{1,12}(\\.[0-9]{1,2})?"))) { "Invalid amount." }
            return value.toBigDecimal()
        }
    }
}

/** Handles quoted commas, embedded line breaks and doubled quotation marks. */
private fun csvRecords(input: String): List<List<String>> {
    val records = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var closed = false
    var i = 0
    fun finishField() {
        row.add(field.toString())
        field.clear()
        closed = false
    }
    while (i < input.length) {
        val c = input[i++]
        if (quoted) {
            if (c != '"') field.append(c)
            else if (input.getOrNull(i) == '"') { field.append('"'); i++ }
            else { quoted = false; closed = true }
        } else when (c) {
            ',' -> finishField()
            '\r', '\n' -> {
                if (c == '\r' && input.getOrNull(i) == '\n') i++
                finishField()
                records.add(row)
                row = mutableListOf()
            }
            '"' -> {
                require(field.isEmpty() && !closed) { "Unexpected quote in CSV." }
                quoted = true
            }
            else -> {
                require(!closed) { "Unexpected text after a quoted CSV field." }
                field.append(c)
            }
        }
    }
    require(!quoted) { "Unclosed quoted CSV field." }
    finishField()
    records.add(row)
    return records
}
