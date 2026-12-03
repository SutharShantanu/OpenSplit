package com.opensplit.ui

import com.opensplit.ui.theme.FontChoices
import com.opensplit.ui.theme.MoneyFontFamily
import com.opensplit.ui.theme.Typography
import com.opensplit.ui.theme.monoText
import com.opensplit.ui.theme.openSplitTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TypographyFontTest {
    @Test
    fun baseTypographyAlwaysUsesGoogleSansFlexEvenForLegacyMonoPref() {
        assertSame(Typography, openSplitTypography("default"))
        assertSame(Typography, openSplitTypography("mono"))
        assertSame(Typography, openSplitTypography("something-else"))
        assertEquals(listOf("default"), FontChoices.map { it.first })
    }

    @Test
    fun monoTextAppliesMoneyFontFamilyOnlyToNumericSpans() {
        val label = monoText {
            append("Owes you ")
            appendMono("₹6,557.31")
        }
        assertEquals("Owes you ₹6,557.31", label.text)
        assertEquals(1, label.spanStyles.size)
        val span = label.spanStyles.single()
        assertEquals("₹6,557.31", label.text.substring(span.start, span.end))
        assertEquals(MoneyFontFamily, span.item.fontFamily)
        assertNull(label.spanStyles.firstOrNull { it.start == 0 && it.end > "Owes you ".length })
    }

    @Test
    fun appendCurrencyAmountsStylesMoneyOnlyAndSkipsNames() {
        val label = monoText {
            appendCurrencyAmounts("You added 'Wi-Fi' (₹1,800.00) in 'Apartment 4B'")
        }
        assertEquals(1, label.spanStyles.size)
        val span = label.spanStyles.single()
        assertEquals("₹1,800.00", label.text.substring(span.start, span.end))
        assertEquals(MoneyFontFamily, span.item.fontFamily)
    }
}
