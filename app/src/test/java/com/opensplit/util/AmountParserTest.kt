package com.opensplit.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AmountParserTest {

    @Test
    fun parse_rejectsAmbiguousCommaDecimalInUsLocaleInsteadOfMultiplying() {
        val result = AmountParser.parse("12,50", "USD", Locale.US)
        assertTrue(result is AmountParser.ParseResult.Invalid)
    }

    @Test
    fun parse_rejectsMalformedGroupingAndAmountsOutsideSupportedRange() {
        assertTrue(AmountParser.parse("12,50", "JPY", Locale.US) is AmountParser.ParseResult.Invalid)
        assertTrue(AmountParser.parse("1234,567", "USD", Locale.US) is AmountParser.ParseResult.Invalid)
        assertTrue(AmountParser.parse("999999999999999999999999999", "USD", Locale.US) is AmountParser.ParseResult.Invalid)
    }

    @Test
    fun parse_acceptsDecimalCommaInEuropeanLocale() {
        val result = AmountParser.parse("12,50", "EUR", Locale.GERMANY)
        assertEquals(AmountParser.ParseResult.Valid(12.50), result)
    }

    @Test
    fun parse_acceptsUsAndIndianGroupingWithDotDecimal() {
        assertEquals(
            AmountParser.ParseResult.Valid(1250.50),
            AmountParser.parse("1,250.50", "USD", Locale.US)
        )
        assertEquals(
            AmountParser.ParseResult.Valid(100000.50),
            AmountParser.parse("1,00,000.50", "INR", Locale.forLanguageTag("en-IN"))
        )
    }

    @Test
    fun parse_acceptsLocaleGroupingAndCommaDecimalsWithoutChangingMagnitude() {
        assertEquals(
            AmountParser.ParseResult.Valid(1234.50),
            AmountParser.parse("1.234,50", "EUR", Locale.GERMANY)
        )
        assertEquals(
            AmountParser.ParseResult.Valid(1234.0),
            AmountParser.parse("1,234", "JPY", Locale.US)
        )
        assertEquals(
            AmountParser.ParseResult.Valid(12.345),
            AmountParser.parse("12,345", "KWD", Locale.GERMANY)
        )
    }

    @Test
    fun parse_enforcesCurrencyFractionDigitsForJpyAndKwd() {
        assertEquals(
            AmountParser.ParseResult.Valid(1500.0),
            AmountParser.parse("1500", "JPY", Locale.US)
        )
        assertEquals(
            AmountParser.ParseResult.Valid(1500.0),
            AmountParser.parse("1,500", "JPY", Locale.US)
        )
        assertTrue(AmountParser.parse("12.50", "JPY", Locale.US) is AmountParser.ParseResult.Invalid)
        assertEquals(
            AmountParser.ParseResult.Valid(12.345),
            AmountParser.parse("12.345", "KWD", Locale.US)
        )
        assertTrue(AmountParser.parse("12.3456", "KWD", Locale.US) is AmountParser.ParseResult.Invalid)
        assertTrue(AmountParser.parse("12.345", "USD", Locale.US) is AmountParser.ParseResult.Invalid)
    }
}
