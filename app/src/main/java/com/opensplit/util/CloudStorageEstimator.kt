package com.opensplit.util

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Group

data class CloudStorageEstimate(
    val bytes: Long,
    val documentCount: Int
)

object CloudStorageEstimator {
    private const val DOCUMENT_OVERHEAD_BYTES = 128L

    fun estimate(groups: List<Group>, expenses: List<Expense>): CloudStorageEstimate {
        val groupBytes = groups.sumOf { it.toString().toByteArray(Charsets.UTF_8).size.toLong() + DOCUMENT_OVERHEAD_BYTES }
        val expenseBytes = expenses.sumOf { it.toString().toByteArray(Charsets.UTF_8).size.toLong() + DOCUMENT_OVERHEAD_BYTES }
        return CloudStorageEstimate(
            bytes = groupBytes + expenseBytes,
            documentCount = groups.size + expenses.size
        )
    }
}
