package com.opensplit.util

import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Parses monetary amounts entered by the user using currency decimal rules and locale conventions.
 * Never strips a decimal-like comma into an unintended 100x multiple.
 */
object AmountParser {

    sealed interface ParseResult {
        data object Empty : ParseResult
        data class Valid(val amount: Double) : ParseResult
        data class Invalid(val message: String) : ParseResult
    }

    private val US_GROUPING = Regex("^\\d{1,3}(,\\d{3})+$")
    private val INDIAN_GROUPING = Regex("^\\d{1,2}(,\\d{2})*,\\d{3}$")
    private val DOT_GROUPING = Regex("^\\d{1,3}(\\.\\d{3})+$")

    fun parse(
        raw: String,
        currencyCode: String,
        locale: Locale = Locale.getDefault()
    ): ParseResult {
        val trimmed = raw.trim().replace(" ", "")
        if (trimmed.isEmpty()) return ParseResult.Empty
        if (trimmed.any { !it.isDigit() && it != '.' && it != ',' }) {
            return ParseResult.Invalid("Enter numbers only")
        }

        val maxDecimals = CurrencyFormatter.fractionDigits(currencyCode)
        val dotCount = trimmed.count { it == '.' }
        val commaCount = trimmed.count { it == ',' }
        val decimalSep = DecimalFormatSymbols.getInstance(locale).decimalSeparator

        val normalized: String = when {
            dotCount > 0 && commaCount > 0 -> {
                val decimalIndex = maxOf(trimmed.lastIndexOf('.'), trimmed.lastIndexOf(','))
                val decimalSeparator = trimmed[decimalIndex]
                val groupingSeparator = if (decimalSeparator == '.') ',' else '.'
                val intPart = trimmed.substring(0, decimalIndex)
                val fracPart = trimmed.substring(decimalIndex + 1)
                val validGrouping = when (groupingSeparator) {
                    ',' -> US_GROUPING.matches(intPart) || INDIAN_GROUPING.matches(intPart)
                    else -> DOT_GROUPING.matches(intPart)
                }
                val decimalCount = if (decimalSeparator == '.') dotCount else commaCount
                val groupingCount = if (groupingSeparator == '.') dotCount else commaCount
                if (decimalCount != 1 || !validGrouping || fracPart.isEmpty() || !fracPart.all(Char::isDigit)) {
                    return ParseResult.Invalid("Check grouping and decimal separator placement")
                }
                "${intPart.replace(groupingSeparator.toString(), "")}.$fracPart"
            }

            dotCount > 0 || commaCount > 0 -> {
                val separator = if (dotCount > 0) '.' else ','
                val count = maxOf(dotCount, commaCount)
                if (count > 1) {
                    val validGrouping = when (separator) {
                        ',' -> US_GROUPING.matches(trimmed) || INDIAN_GROUPING.matches(trimmed)
                        else -> DOT_GROUPING.matches(trimmed)
                    }
                    if (!validGrouping) return ParseResult.Invalid("Check number grouping")
                    trimmed.replace(separator.toString(), "")
                } else {
                    val idx = trimmed.indexOf(separator)
                    val left = trimmed.substring(0, idx)
                    val right = trimmed.substring(idx + 1)
                    if (left.isEmpty() || right.isEmpty()) {
                        return ParseResult.Invalid("Finish entering the amount")
                    }
                    val isLocaleDecimal = separator == decimalSep
                    val validGrouping = when (separator) {
                        ',' -> US_GROUPING.matches(trimmed) || INDIAN_GROUPING.matches(trimmed)
                        else -> DOT_GROUPING.matches(trimmed)
                    }
                    when {
                        isLocaleDecimal && right.all(Char::isDigit) -> "$left.$right"
                        validGrouping && !isLocaleDecimal -> trimmed.replace(separator.toString(), "")
                        separator == '.' && !isLocaleDecimal && right.all(Char::isDigit) -> "$left.$right"
                        maxDecimals == 0 -> return ParseResult.Invalid("$currencyCode does not use decimals")
                        else -> return ParseResult.Invalid(
                            if (separator == ',') {
                                "Did you mean $left.$right? Use '.' for decimals or valid comma grouping"
                            } else {
                                "Check number grouping or decimal point placement"
                            }
                        )
                    }
                }
            }

            else -> trimmed
        }

        val dotIdx = normalized.indexOf('.')
        if (dotIdx >= 0) {
            val frac = normalized.substring(dotIdx + 1)
            if (maxDecimals == 0) {
                return ParseResult.Invalid("$currencyCode does not use decimals")
            }
            if (frac.length > maxDecimals) {
                val unit = if (maxDecimals == 1) "decimal place" else "decimal places"
                return ParseResult.Invalid("$currencyCode supports at most $maxDecimals $unit")
            }
        }

        val parsed = normalized.toDoubleOrNull()
            ?: return ParseResult.Invalid("Enter a valid amount")
        if (!parsed.isFinite() || parsed <= 0.0) {
            return ParseResult.Invalid("Enter an amount above 0")
        }

        val scale = 10.0.pow(maxDecimals)
        val scaled = parsed * scale
        if (!scaled.isFinite() || scaled > Long.MAX_VALUE.toDouble()) {
            return ParseResult.Invalid("Amount is too large")
        }
        val rounded = scaled.roundToLong() / scale
        return ParseResult.Valid(rounded)
    }

    /** Formats [amount] cleanly for editable text fields with the right decimal count for [currencyCode]. */
    fun formatForInput(amount: Double, currencyCode: String): String {
        val decimals = CurrencyFormatter.fractionDigits(currencyCode)
        return if (decimals == 0) {
            amount.roundToLong().toString()
        } else {
            String.format(Locale.US, "%.${decimals}f", amount)
        }
    }
}
