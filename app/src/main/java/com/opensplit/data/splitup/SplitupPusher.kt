package com.opensplit.data.splitup

import com.opensplit.domain.model.Expense
import com.opensplit.domain.model.Settlement
import com.opensplit.domain.model.SplitupLink
import com.opensplit.domain.model.SplitupRef
import org.json.JSONObject

/** Sends queued local changes to Splitup, oldest first, and writes Splitup's result back. */
class SplitupPusher(
    private val call: SplitupCall,
    val store: SplitupStore,
    val outbox: SplitupOutbox,
    private val linkOf: suspend (groupId: String) -> SplitupLink?,
    private val nameOf: suspend (uid: String) -> String
) {
    /** Returns how many entries still wait to be retried (parked conflicts not counted). */
    suspend fun drain(): Int {
        for (entry in outbox.all().filterNot { it.parked }) {
            try {
                if (process(entry)) outbox.remove(entry.key)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: SplitupError.Network) {
                outbox.bump(entry.key)
                break // offline or server down: keep order, try again later
            } catch (e: SplitupError.Unauthorized) {
                throw e
            } catch (e: SplitupError) {
                markError(entry, e.message ?: "Splitup rejected this change")
                outbox.remove(entry.key)
            } catch (e: Exception) {
                // Unexpected response or storage error: retry a few times, then stop blocking the queue.
                if (entry.attempts + 1 >= MAX_ATTEMPTS) {
                    markError(entry, e.message ?: "Couldn't sync this change")
                    outbox.remove(entry.key)
                } else {
                    outbox.bump(entry.key)
                }
            }
        }
        return outbox.all().count { !it.parked }
    }

    /** Conflict resolution from the review list: send the user's version, or take Splitup's. */
    suspend fun resolveConflict(groupId: String, docId: String, keepMine: Boolean) {
        val doc = store.expenses(groupId).firstOrNull { it.id == docId } ?: return
        val ref = doc.splitup ?: return
        val link = linkOf(groupId) ?: return
        val json = call("get_expense", JSONObject().put("expense_id", ref.id.toString()))
        // Every queued edit of this doc is replaced by one decision (a second edit may have parked too).
        outbox.all().filter { it.groupId == groupId && it.docId == docId && it.op == "edit" }.forEach { outbox.remove(it.key) }
        if (keepMine) {
            val key = java.util.UUID.randomUUID().toString().replace("-", "")
            store.write(groupId, listOf(doc.copy(splitup = ref.copy(updatedAt = json.optString("updatedAt"), conflict = false, pending = key))), emptyList())
            outbox.add(OutboxEntry(key, groupId, "edit", docId))
        } else {
            val mapped = SplitupPuller.mergeLocal(SplitupMapper.toExpense(json, groupId, link.people), doc)
            store.write(groupId, listOf(mapped.copy(splitup = mapped.splitup?.copy(pending = null, conflict = false))), emptyList())
        }
    }

    /** True when the entry is finished (sent, or nothing left to send). */
    private suspend fun process(entry: OutboxEntry): Boolean {
        // Link missing (unlinked, or wiped by an older app version): keep the change for later.
        val link = linkOf(entry.groupId) ?: return false
        val toPerson = { uid: String ->
            link.people.entries.firstOrNull { it.value == uid }?.key
                ?: throw SplitupError.Validation("Someone in this item isn't matched to a Splitup member. Match them in Splitup sync.")
        }
        val g = entry.groupId
        when (entry.op) {
            "add" -> {
                val doc = expense(g, entry.docId) ?: return true
                if (doc.isDeleted || doc.splitup?.localOnly == true || (doc.splitup?.id ?: 0) > 0) return true
                val id = idOf(call("add_expense", SplitupMapper.addExpenseArgs(doc, link.groupId, toPerson, entry.key)))
                // Keeps the local doc id, so comments and open screens stay attached.
                store.write(g, listOf(refresh(g, link, id, doc)), emptyList())
            }
            "edit" -> {
                val doc = expense(g, entry.docId) ?: return true
                val ref = doc.splitup?.takeIf { it.id > 0 } ?: return true
                try {
                    call("edit_expense", SplitupMapper.fullEditArgs(doc, ref.id, ref.updatedAt, toPerson))
                } catch (e: SplitupError.Conflict) {
                    store.write(g, listOf(doc.copy(splitup = ref.copy(conflict = true))), emptyList())
                    outbox.park(entry.key)
                    return false
                }
                store.write(g, listOf(refresh(g, link, ref.id, doc)), emptyList())
            }
            "delete", "restore" -> {
                val doc = expense(g, entry.docId) ?: return true
                val ref = doc.splitup?.takeIf { it.id > 0 && !it.localOnly } ?: return true
                val args = JSONObject().put("expense_id", ref.id.toString())
                if (entry.op == "delete") call("delete_expense", args.put("confirm", true)) else call("restore_expense", args)
                store.write(g, listOf(refresh(g, link, ref.id, doc)), emptyList())
            }
            "pay" -> {
                val s = settlement(g, entry.docId) ?: return true
                if (s.isDeleted || s.splitup?.localOnly == true || (s.splitup?.id ?: 0) > 0) return true
                val names = mapOf(s.fromUid to nameOf(s.fromUid), s.toUid to nameOf(s.toUid))
                val (tool, args) = SplitupMapper.paymentArgs(s, link.linkedBy, link.groupId, toPerson, names::getValue, entry.key)
                val ref = if (tool == "add_expense") {
                    val id = idOf(call(tool, args))
                    val json = call("get_expense", JSONObject().put("expense_id", id.toString()))
                    SplitupRef(id = id, updatedAt = json.optString("updatedAt"), kind = SplitupPuller.STAND_IN)
                } else {
                    call(tool, args)
                    findPayment(g, link, s, toPerson)
                }
                store.write(g, emptyList(), listOf(s.copy(splitup = ref)))
            }
            "undo" -> {
                val s = settlement(g, entry.docId) ?: return true
                val ref = s.splitup?.takeIf { it.id > 0 && !it.localOnly } ?: return true
                if (ref.kind == SplitupPuller.STAND_IN) {
                    call("delete_expense", JSONObject().put("expense_id", ref.id.toString()).put("confirm", true))
                } else {
                    call("undo_payment", JSONObject().put("expense_id", ref.id).put("confirm", true))
                }
                store.write(g, emptyList(), listOf(s.copy(isDeleted = true, splitup = ref.copy(pending = null))))
            }
        }
        return true
    }

    private suspend fun expense(g: String, id: String) = store.expenses(g).firstOrNull { it.id == id }
    private suspend fun settlement(g: String, id: String) = store.settlements(g).firstOrNull { it.id == id }

    /** Splitup's current version of expense [id], merged with the local doc, with push flags cleared. */
    private suspend fun refresh(g: String, link: SplitupLink, id: Long, local: Expense): Expense {
        val json = call("get_expense", JSONObject().put("expense_id", id.toString()))
        val merged = SplitupPuller.mergeLocal(SplitupMapper.toExpense(json, g, link.people), local)
        return merged.copy(splitup = merged.splitup?.copy(pending = null, conflict = false, error = null))
    }

    /**
     * `record_payment` does not document what it returns, so find the new payment row: the newest
     * Splitup payment between the same two people and amount that no local settlement holds yet.
     */
    private suspend fun findPayment(g: String, link: SplitupLink, s: Settlement, toPerson: (String) -> String): SplitupRef {
        val taken = store.settlements(g).mapNotNull { it.splitup?.id?.takeIf { id -> id > 0 } }.toSet()
        val from = toPerson(s.fromUid)
        val to = toPerson(s.toUid)
        val date = SplitupMapper.formatDate(s.date)
        val page = call("search_expenses", JSONObject().put("group", link.groupId.toString()).put("type", "payments")
            .put("from", date).put("to", date).put("limit", 100))
            .optJSONArray("expenses")
        for (i in 0 until (page?.length() ?: 0)) {
            val item = page!!.getJSONObject(i)
            if (item.optString("type", "payment") != "payment" || item.getLong("id") in taken) continue
            val json = if (item.has("settlement")) item else call("get_expense", JSONObject().put("expense_id", item.getLong("id").toString()))
            val st = json.optJSONObject("settlement") ?: continue
            val mapped = SplitupMapper.toSettlement(json, g, link.people) ?: continue
            val amountMatches = SplitupMapper.decimal(s.amount, s.currency) ==
                SplitupMapper.decimal(mapped.amount, s.currency)
            if (amountMatches && st.getJSONObject("payer").get("id").toString() == from && st.getJSONObject("payee").get("id").toString() == to) {
                return SplitupRef(id = json.getLong("id"), updatedAt = json.optString("updatedAt"))
            }
        }
        // Recorded in Splitup but not identifiable yet: the next pull adopts it instead of importing a copy.
        return SplitupRef(kind = SplitupPuller.RECORDED)
    }

    private suspend fun markError(entry: OutboxEntry, message: String) {
        val g = entry.groupId
        expense(g, entry.docId)?.let { e ->
            store.write(g, listOf(e.copy(splitup = (e.splitup ?: SplitupRef()).copy(error = message))), emptyList())
        }
        settlement(g, entry.docId)?.let { s ->
            store.write(g, emptyList(), listOf(s.copy(splitup = (s.splitup ?: SplitupRef()).copy(error = message))))
        }
    }

    private companion object { const val MAX_ATTEMPTS = 3 }

    private fun idOf(result: JSONObject): Long =
        result.optLong("id").takeIf { it > 0 }
            ?: result.optJSONObject("expense")?.optLong("id")?.takeIf { it > 0 }
            ?: throw SplitupError.Validation("Splitup did not return the new expense id.")
}
