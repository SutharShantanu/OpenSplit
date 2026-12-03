package com.opensplit.ui.viewmodel

import java.util.Calendar
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class WeeklyBucketsTest {
    @Test
    fun `sums real amounts per 7-day range`() {
        val weeks = weeklyBuckets(31, listOf(1 to 100.0, 7 to 50.0, 8 to 20.0, 31 to 5.0))
        assertEquals(listOf("1–7", "8–14", "15–21", "22–28", "29–31"), weeks.map { it.monthLabel })
        assertEquals(listOf(150.0, 20.0, 0.0, 0.0, 5.0), weeks.map { it.amount })
    }

    @Test
    fun `february has four weeks`() {
        assertEquals(4, weeklyBuckets(28, emptyList()).size)
    }

    @Test
    fun `dailyMonthSeries maps all days and sums duplicate entries`() {
        val series = dailyMonthSeries(
            daysInMonth = 30,
            shortMonth = "Dec",
            dayAmounts = listOf(1 to 120.0, 1 to 80.0, 15 to 450.0, 30 to 50.0)
        )
        assertEquals(30, series.size)
        assertEquals("Dec 1", series.first().label)
        assertEquals(200.0, series.first().amount, 0.001)
        assertEquals(450.0, series[14].amount, 0.001)
        assertEquals(50.0, series.last().amount, 0.001)
    }

    @Test
    fun `weekBoundsMillis starts on Monday and steps by whole weeks`() {
        val wed = Calendar.getInstance(Locale.US).apply {
            set(2026, Calendar.DECEMBER, 2, 15, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val (curStart, curEnd) = weekBoundsMillis(wed, 0)
        assertEquals("Nov 30–Dec 6, 2026".replace("–Dec", " – Dec"), formatWeekRangeLabel(curStart, curEnd, Locale.US))

        val (prevStart, prevEnd) = weekBoundsMillis(wed, -1)
        assertEquals("Nov 23–29, 2026", formatWeekRangeLabel(prevStart, prevEnd, Locale.US))

        val series = dailyWeekSeries(
            weekStartMs = curStart,
            datedAmounts = listOf(curStart + 3_600_000L to 300.0, curEnd - 1_000L to 120.0),
            locale = Locale.US
        )
        assertEquals(7, series.size)
        assertEquals("Mon", series.first().label)
        assertEquals(300.0, series.first().amount, 0.001)
        assertEquals("Sun", series.last().label)
        assertEquals(120.0, series.last().amount, 0.001)
    }
}
