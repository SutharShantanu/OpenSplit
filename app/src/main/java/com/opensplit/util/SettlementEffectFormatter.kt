package com.opensplit.util

import com.opensplit.domain.model.Settlement
import kotlin.math.abs
import kotlin.math.round

object SettlementEffectFormatter {

    fun describeGroupSuggestion(
        amount: Double,
        currency: String,
        fromName: String,
        toName: String
    ): String =
        "Group-level suggestion: $fromName pays $toName ${CurrencyFormatter.format(amount, currency)}. " +
            "This may settle balances across the group, not a direct debt between these two people."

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
        val before = roundToCurrencyDecimals(balanceBefore, currency)
        val after = roundToCurrencyDecimals(before - amount, currency)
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
            before < -EPSILON || abs(before) < EPSILON -> when (viewerUid) {
                fromUid -> "$toName now owes you ${money(after)}"
                toUid -> "you now owe $fromName ${money(after)}"
                else -> "$toName now owes $fromName ${money(after)}"
            }
            after > 0 -> "${money(after)} remaining"
            viewerUid == fromUid -> "${money(after)} now owed back to you"
            viewerUid == toUid -> "you now owe $fromName ${money(after)}"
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

    private const val EPSILON = 0.0005

    private fun roundToCurrencyDecimals(value: Double, currency: String): Double {
        val digits = CurrencyFormatter.fractionDigits(currency)
        val scale = when (digits) {
            0 -> 1.0
            3 -> 1000.0
            else -> 100.0
        }
        return round(value * scale) / scale
    }
}
