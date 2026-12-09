package com.opensplit.domain.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.PropertyName

enum class SettlementMethod { CASH, UPI, BANK_TRANSFER, OTHER }

fun SettlementMethod.toDisplayName(): String = when (this) {
    SettlementMethod.CASH -> "Cash"
    SettlementMethod.UPI -> "UPI"
    SettlementMethod.BANK_TRANSFER -> "Bank transfer"
    SettlementMethod.OTHER -> "Other"
}

data class Settlement(
    val id: String = "",
    val groupId: String = "",
    val fromUid: String = "",
    val toUid: String = "",
    val amount: Double = 0.0,
    val currency: String = "INR",
    val date: Timestamp = Timestamp.now(),
    val note: String? = null,
    val method: SettlementMethod = SettlementMethod.CASH,
    val createdBy: String = "",
    /** Signed net [fromUid] owed [toUid] just before this payment; null for older records. */
    val balanceBefore: Double? = null,
    /** When the settlement was recorded; [date] is the user-chosen payment date. */
    val createdAt: Timestamp = Timestamp.now(),
    /** Undone settlements stay stored but no longer count toward balances. */
    @get:PropertyName("isDeleted") @field:PropertyName("isDeleted")
    val isDeleted: Boolean = false,
    /** Set when this settlement is synced with Splitup. */
    val splitup: SplitupRef? = null
)
