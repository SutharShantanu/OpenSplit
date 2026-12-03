package com.opensplit.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportPeriodFilterTest {
    @Test
    fun rollingPeriodIncludesItsBoundaryButExcludesOlderAndFutureDates() {
        val now = 1_700_000_000_000L
        val boundary = now - 30L * 86_400_000L

        assertTrue(matchesReportPeriod(boundary, ExpenseReportPeriod.LAST_30_DAYS, now))
        assertTrue(matchesReportPeriod(now, ExpenseReportPeriod.LAST_30_DAYS, now))
        assertFalse(matchesReportPeriod(boundary - 1, ExpenseReportPeriod.LAST_30_DAYS, now))
        assertFalse(matchesReportPeriod(now + 1, ExpenseReportPeriod.LAST_30_DAYS, now))
    }
}
