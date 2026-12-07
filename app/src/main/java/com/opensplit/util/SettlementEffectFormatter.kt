package com.opensplit.util

import com.opensplit.domain.model.Settlement
import kotlin.math.abs
import kotlin.math.round

object SettlementEffectFormatter {

    fun describe(
        balanceBefore: Double,
        amount: Double,
        currency: String,
        fromUid: String,
        toUid: String,
        viewerUid: String?,
        fromName: String,
        toName: String,
        paymentVerb: String = "Paid"
    ): String {
        val before = roundToTwoDecimals(balanceBefore)
        val after = roundToTwoDecimals(before - amount)
        fun money(value: Double) = CurrencyFormatter.format(abs(value), currency)

        val beforeText = when {
            abs(before) < EPSILON -> "No outstanding balance"
            viewerUid == fromUid && before > 0 -> "You owed $toName ${money(before)}"
            viewerUid == fromUid -> "You were owed ${money(before)} by $toName"
            viewerUid == toUid && before > 0 -> "$fromName owed you ${money(before)}"
            viewerUid == toUid -> "You owed $fromName ${money(before)}"
            before > 0 -> "$fromName owed $toName ${money(before)}"
            else -> "$toName owed $fromName ${money(before)}"
        }

        val paymentText = "$paymentVerb ${money(amount)}"

        val afterText = when {
            abs(after) < EPSILON -> "settled up"
            after > 0 -> "${money(after)} remaining"
            before < 0 -> "${money(after)} remaining"
            viewerUid == fromUid -> "${money(after)} now owed back to you"
            else -> "${money(after)} now owed to $fromName"
        }

        return "$beforeText · $paymentText · $afterText"
    }

    fun describe(
        settlement: Settlement,
        viewerUid: String?,
        fromName: String,
        toName: String
    ): String? = settlement.balanceBefore?.let { balanceBefore ->
        describe(
            balanceBefore = balanceBefore,
            amount = settlement.amount,
            currency = settlement.currency,
            fromUid = settlement.fromUid,
            toUid = settlement.toUid,
            viewerUid = viewerUid,
            fromName = fromName,
            toName = toName
        )
    }

    private const val EPSILON = 0.005

    private fun roundToTwoDecimals(value: Double): Double = round(value * 100) / 100.0
}
