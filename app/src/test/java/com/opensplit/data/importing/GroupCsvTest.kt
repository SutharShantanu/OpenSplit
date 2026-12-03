package com.opensplit.data.importing

import org.junit.Assert.*
import org.junit.Test

class GroupCsvTest {
    private val header = "Date,Description,Category,Cost,Currency,A,B,C\r\n"

    @Test fun quotedExpenseAndSettlementPreserveMemberBalances() {
        val csv = GroupCsv.parse("\uFEFF" + header +
            "2026-08-01,\"Bread, \"\"milk\"\"\nand eggs\",Groceries,10.00,INR,-3.33,6.66,-3.33\r\n" +
            "2026-08-02,Payment,Payment,3.33,INR,3.33,-3.33,0\r\n")
        assertEquals(listOf("A","B","C"), csv.members)
        val expense = csv.rows.first()
        assertEquals("Bread, \"milk\"\nand eggs", expense.description)
        assertEquals(1, expense.payer)
        assertEquals(listOf("3.33","3.34","3.33"), csv.members.indices.map { expense.share(it).toPlainString() })
        val settlement = csv.rows.last()
        assertTrue(settlement.payment)
        assertEquals(0, settlement.payer)
        assertEquals(1, settlement.net.indexOfFirst { it.signum() < 0 })
    }

    @Test fun invalidRowsFailBeforeImport() {
        listOf(
            "2026-02-30,x,Other,10,INR,-5,5,0",
            "2026-02-02,x,Other,10,INR,-4,5,0",
            "2026-02-02,x,Other,10,INR,-4,2,2",
            "2026-02-02,x,Payment,10,INR,-4,4,0",
            "2026-02-02,x,Other,10,INR,-4,4",
            "2026-02-02,x,Other,10,INR,-5,5,0\n2026-02-03,y,Other,10,USD,0,4,-4"
        ).forEach { rows ->
            val error = runCatching { GroupCsv.parse(header + rows) }.exceptionOrNull()
            assertTrue(error?.message, error?.message?.startsWith("CSV row") == true)
        }
    }
}
