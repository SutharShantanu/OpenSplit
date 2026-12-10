package com.opensplit.util

import com.opensplit.domain.model.Expense
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Month-to-date spending for a group, compared with the same span of the previous month.
 *
 * Comparing a partial month against a full previous month would always look like a drop early in
 * the month, so [previousTotal] only counts expenses up to the same day and time last month.
 */
data class MonthSpending(
    val currentTotal: Double = 0.0,
    val currentCount: Int = 0,
    val previousTotal: Double = 0.0,
) {
    /** Signed percent change vs the same span last month, or null when there is no prior spend. */
    val percentChange: Int?
        get() = if (previousTotal > 0.005) {
            (((currentTotal - previousTotal) / previousTotal) * 100).roundToInt()
        } else {
            null
        }
}

fun monthToDateSpending(
    expenses: List<Expense>,
    now: Calendar = Calendar.getInstance(),
): MonthSpending {
    val currentStart = now.startOfMonth()
    val previousStart = now.startOfMonth().apply { add(Calendar.MONTH, -1) }
    val previousEnd = (now.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
    val nowMillis = now.timeInMillis

    var currentTotal = 0.0
    var currentCount = 0
    var previousTotal = 0.0

    for (expense in expenses) {
        val at = expense.date.toDate().time
        when {
            at in currentStart.timeInMillis..nowMillis -> {
                currentTotal += expense.amount
                currentCount++
            }
            at in previousStart.timeInMillis..previousEnd.timeInMillis -> {
                previousTotal += expense.amount
            }
        }
    }

    return MonthSpending(
        currentTotal = currentTotal,
        currentCount = currentCount,
        previousTotal = previousTotal,
    )
}

private fun Calendar.startOfMonth(): Calendar = (clone() as Calendar).apply {
    set(Calendar.DAY_OF_MONTH, 1)
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}
