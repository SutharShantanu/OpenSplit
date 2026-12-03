package com.opensplit.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Classifies timestamps into human-friendly chronological buckets for grouped expense and activity lists:
 * `"Today"`, `"Yesterday"`, `"This week"`, `"Last week"`, `"This month"`, `"Last month"`,
 * or `"MMM yyyy"` (for example `"Oct 2025"`).
 */
object DateBuckets {
    fun labelFor(
        date: Date,
        now: Date = Date(),
        locale: Locale = Locale.getDefault()
    ): String {
        val today = Calendar.getInstance(locale).apply {
            time = now
            zeroTimeOfDay()
        }
        val target = Calendar.getInstance(locale).apply {
            time = date
            zeroTimeOfDay()
        }
        if (target.after(today)) {
            return "Upcoming"
        }
        if (sameDay(today, target)) {
            return "Today"
        }
        val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        if (sameDay(yesterday, target)) {
            return "Yesterday"
        }

        val daysIntoWeek = (today.get(Calendar.DAY_OF_WEEK) - today.firstDayOfWeek + 7) % 7
        val startOfThisWeek = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -daysIntoWeek) }
        if (!target.before(startOfThisWeek)) {
            return "This week"
        }
        val startOfLastWeek = (startOfThisWeek.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }
        if (!target.before(startOfLastWeek)) {
            return "Last week"
        }

        if (target.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            target.get(Calendar.MONTH) == today.get(Calendar.MONTH)
        ) {
            return "This month"
        }

        val lastMonth = (today.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, -1)
        }
        if (target.get(Calendar.YEAR) == lastMonth.get(Calendar.YEAR) &&
            target.get(Calendar.MONTH) == lastMonth.get(Calendar.MONTH)
        ) {
            return "Last month"
        }

        return SimpleDateFormat("MMM yyyy", locale).format(date)
    }

    private fun Calendar.zeroTimeOfDay() {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun sameDay(a: Calendar, b: Calendar): Boolean =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}
