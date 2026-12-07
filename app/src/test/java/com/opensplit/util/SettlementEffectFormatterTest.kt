package com.opensplit.util

import com.opensplit.domain.model.Settlement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettlementEffectFormatterTest {

    private val payer = "zeeshan"
    private val payee = "me"

    private fun describe(
        balanceBefore: Double,
        amount: Double,
        viewerUid: String?,
        paymentVerb: String = "Paid"
    ) = SettlementEffectFormatter.describe(
        balanceBefore = balanceBefore,
        amount = amount,
        currency = "INR",
        fromUid = payer,
        toUid = payee,
        viewerUid = viewerUid,
        fromName = "Zeeshan",
        toName = "You",
        paymentVerb = paymentVerb
    )

    @Test
    fun describe_payeeSeesBeforePaymentAndRemaining() {
        val text = describe(
            balanceBefore = 500.0,
            amount = 300.0,
            viewerUid = payee
        )

        assertEquals("Zeeshan owed you ₹500.00 · Paid ₹300.00 · ₹200.00 remaining", text)
    }

    @Test
    fun describe_payerSeesPreviewWhilePaying() {
        val text = SettlementEffectFormatter.describe(
            balanceBefore = 500.0,
            amount = 300.0,
            currency = "INR",
            fromUid = payee,
            toUid = payer,
            viewerUid = payee,
            fromName = "You",
            toName = "Zeeshan",
            paymentVerb = "Paying"
        )

        assertEquals("You owed Zeeshan ₹500.00 · Paying ₹300.00 · ₹200.00 remaining", text)
    }

    @Test
    fun describe_fullPaymentSettlesUp() {
        val text = describe(
            balanceBefore = 300.0,
            amount = 300.0,
            viewerUid = payee
        )

        assertEquals("Zeeshan owed you ₹300.00 · Paid ₹300.00 · settled up", text)
    }

    @Test
    fun describe_overpaymentShowsCredit() {
        val text = SettlementEffectFormatter.describe(
            balanceBefore = 200.0,
            amount = 300.0,
            currency = "INR",
            fromUid = "me",
            toUid = "zeeshan",
            viewerUid = "me",
            fromName = "You",
            toName = "Zeeshan"
        )

        assertEquals("You owed Zeeshan ₹200.00 · Paid ₹300.00 · ₹100.00 now owed back to you", text)
    }

    @Test
    fun describe_reversePaymentKeepsRemaining() {
        val text = describe(
            balanceBefore = -200.0,
            amount = 50.0,
            viewerUid = payee
        )

        assertEquals("You owed Zeeshan ₹200.00 · Paid ₹50.00 · ₹250.00 remaining", text)
    }

    @Test
    fun describe_oldSettlementWithoutEffectReturnsNull() {
        val settlement = Settlement(
            id = "s1",
            groupId = "g",
            fromUid = payer,
            toUid = payee,
            amount = 100.0
        )

        assertNull(
            SettlementEffectFormatter.describe(
                settlement = settlement,
                viewerUid = payee,
                fromName = "Zeeshan",
                toName = "You"
            )
        )
    }
}
