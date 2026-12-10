package com.opensplit.util

import com.google.firebase.Timestamp
import com.opensplit.domain.model.Expense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar

class MonthSpendingTest {

    private fun at(year: Int, month: Int, day: Int, hour: Int = 12): Date =
        GregorianCalendar(year, month, day, hour, 0).time

    private fun expense(amount: Double, date: Date) =
        Expense(amount = amount, date = Timestamp(date))

    private fun now(year: Int, month: Int, day: Int, hour: Int = 18): Calendar =
        GregorianCalendar(year, month, day, hour, 0)

    @Test
    fun comparesMonthToDateAgainstTheSameSpanLastMonth() {
        val expenses = listOf(
            expense(1000.0, at(2026, Calendar.DECEMBER, 1)),
            expense(500.0, at(2026, Calendar.DECEMBER, 15, hour = 17)),
            expense(900.0, at(2026, Calendar.NOVEMBER, 10)),
            // Later than the comparison cutoff, so it must not count.
            expense(777.0, at(2026, Calendar.NOVEMBER, 20)),
            expense(300.0, at(2026, Calendar.OCTOBER, 5)),
        )

        val result = monthToDateSpending(expenses, now(2026, Calendar.DECEMBER, 15))

        assertEquals(1500.0, result.currentTotal, 0.001)
        assertEquals(2, result.currentCount)
        assertEquals(900.0, result.previousTotal, 0.001)
        assertEquals(67, result.percentChange)
    }

    @Test
    fun handlesYearRollover() {
        val expenses = listOf(
            expense(400.0, at(2025, Calendar.DECEMBER, 5)),
            expense(100.0, at(2025, Calendar.NOVEMBER, 5)),
        )

        val result = monthToDateSpending(expenses, now(2026, Calendar.JANUARY, 10))

        assertEquals(0.0, result.currentTotal, 0.001)
        assertEquals(0, result.currentCount)
        assertEquals(400.0, result.previousTotal, 0.001)
        assertEquals(-100, result.percentChange)
    }

    @Test
    fun hasNoPercentChangeWithoutPriorSpending() {
        val expenses = listOf(expense(250.0, at(2026, Calendar.DECEMBER, 2)))

        val result = monthToDateSpending(expenses, now(2026, Calendar.DECEMBER, 3))

        assertEquals(250.0, result.currentTotal, 0.001)
        assertEquals(1, result.currentCount)
        assertEquals(0.0, result.previousTotal, 0.001)
        assertNull(result.percentChange)
    }
}
