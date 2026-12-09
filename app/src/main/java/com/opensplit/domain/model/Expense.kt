package com.opensplit.domain.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.PropertyName

enum class SplitType { EQUAL, EXACT, PERCENTAGE, SHARES, ITEMIZED }

data class ExpenseSplit(
    val uid: String = "",
    val amount: Double = 0.0,
    val percentage: Double? = null,
    val shares: Int? = null
)

data class ExpenseItem(
    val id: String = "",
    val name: String = "",
    val price: Double = 0.0,
    val assignedUids: List<String> = emptyList()
) : java.io.Serializable

enum class RecurrenceFrequency { NONE, DAILY, WEEKLY, FORTNIGHTLY, MONTHLY, YEARLY }
data class RecurrenceRule(
    val frequency: RecurrenceFrequency = RecurrenceFrequency.NONE,
    val nextOccurrence: Timestamp = Timestamp.now(),
    /** Paused templates keep their schedule but create no occurrences until resumed. */
    val paused: Boolean = false
)

/** One edit on an expense: who, when, and a short human summary per changed field. */
data class ExpenseChange(
    val uid: String = "",
    val timestamp: Timestamp = Timestamp.now(),
    val changes: List<String> = emptyList()
)

data class Comment(
    val id: String = "",
    val uid: String = "",
    val text: String = "",
    val timestamp: Timestamp = Timestamp.now()
)

data class Expense(
    val id: String = "",
    val groupId: String = "",
    val description: String = "",
    val amount: Double = 0.0,
    val currency: String = "INR",
    val paidBy: String = "",
    val multiPayer: Map<String, Double>? = null, 
    val splitType: SplitType = SplitType.EQUAL,
    val splits: List<ExpenseSplit> = emptyList(),
    val items: List<ExpenseItem>? = null,
    val taxAmount: Double? = null,
    val tipAmount: Double? = null,
    val recurrence: RecurrenceRule? = null,
    val category: String = "Other",
    val date: Timestamp = Timestamp.now(),
    val notes: String? = null,
    val receiptImageUrl: String? = null,
    val createdBy: String = "",
    val createdAt: Timestamp = Timestamp.now(),
    // Without the annotations Firestore stores this as "deleted", while soft delete writes "isDeleted".
    @get:PropertyName("isDeleted") @field:PropertyName("isDeleted")
    val isDeleted: Boolean = false,
    /** Set on soft delete; "Recently deleted" keeps entries for 90 days after this. */
    val deletedAt: Timestamp? = null,
    val history: List<ExpenseChange> = emptyList(),
    /** Original receipt/attachment filename and MIME, so PDFs open as documents, not images. */
    val receiptName: String? = null,
    val receiptMimeType: String? = null,
    val handlingFee: Double? = null,
    val deliveryCharge: Double? = null,
    /** Set when this expense is synced with Splitup. */
    val splitup: SplitupRef? = null
)
