package com.opensplit.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DateBucketsTest {

    private fun date(year: Int, monthOneBased: Int, day: Int, hour: Int = 12): Date =
        Calendar.getInstance(Locale.US).apply {
            clear()
            set(year, monthOneBased - 1, day, hour, 0, 0)
        }.time

    @Test
    fun classifiesTodayYesterdayWeeksMonthsAndOlderMonths() {
        // Dec 24, 2026 is Thursday; with Locale.US Sunday-start week:
        // This week starts Sun Dec 20; Last week is Dec 13..19; earlier Dec is This month; Nov is Last month.
        val now = date(2026, 12, 24, 18)

        assertEquals("Today", DateBuckets.labelFor(date(2026, 12, 24, 9), now, Locale.US))
        assertEquals("Yesterday", DateBuckets.labelFor(date(2026, 12, 23, 21), now, Locale.US))
        assertEquals("This week", DateBuckets.labelFor(date(2026, 12, 21, 10), now, Locale.US))
        assertEquals("This week", DateBuckets.labelFor(date(2026, 12, 20, 10), now, Locale.US))
        assertEquals("Last week", DateBuckets.labelFor(date(2026, 12, 16, 10), now, Locale.US))
        assertEquals("Last week", DateBuckets.labelFor(date(2026, 12, 13, 10), now, Locale.US))
        assertEquals("This month", DateBuckets.labelFor(date(2026, 12, 5, 10), now, Locale.US))
        assertEquals("Last month", DateBuckets.labelFor(date(2026, 11, 20, 10), now, Locale.US))
        assertEquals("Oct 2025", DateBuckets.labelFor(date(2025, 10, 14, 10), now, Locale.US))
    }

    @Test
    fun handlesJanuaryToDecemberYearBoundaryCleanly() {
        val now = date(2026, 1, 1, 10) // Thursday Jan 1, 2026

        assertEquals("Today", DateBuckets.labelFor(date(2026, 1, 1, 8), now, Locale.US))
        assertEquals("Yesterday", DateBuckets.labelFor(date(2025, 12, 31, 22), now, Locale.US))
        assertEquals("This week", DateBuckets.labelFor(date(2025, 12, 28, 12), now, Locale.US))
        assertEquals("Last week", DateBuckets.labelFor(date(2025, 12, 22, 12), now, Locale.US))
        assertEquals("Last month", DateBuckets.labelFor(date(2025, 12, 5, 12), now, Locale.US))
        assertEquals("Nov 2025", DateBuckets.labelFor(date(2025, 11, 15, 12), now, Locale.US))
    }
}
