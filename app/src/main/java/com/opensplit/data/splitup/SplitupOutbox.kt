package com.opensplit.data.splitup

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One local change waiting to be sent to Splitup. [key] doubles as Splitup's idempotency key. */
data class OutboxEntry(
    val key: String,
    val groupId: String,
    /** add | edit | delete | restore | pay | undo */
    val op: String,
    val docId: String,
    val attempts: Int = 0,
    /** Waiting for the user to resolve a conflict; not retried until then. */
    val parked: Boolean = false
)

/**
 * Durable FIFO of pushes, survives restarts and offline periods.
 * ponytail: one JSON file rewritten per change, fine for one user's queue; move to Room if it grows.
 */
class SplitupOutbox(private val file: File) {
    fun all(): List<OutboxEntry> = synchronized(LOCK) { read() }

    fun add(entry: OutboxEntry) = update { it + entry }
    fun remove(key: String) = update { list -> list.filterNot { it.key == key } }
    fun bump(key: String) = update { list -> list.map { if (it.key == key) it.copy(attempts = it.attempts + 1) else it } }
    fun park(key: String, parked: Boolean = true) = update { list -> list.map { if (it.key == key) it.copy(parked = parked) else it } }

    private fun update(change: (List<OutboxEntry>) -> List<OutboxEntry>) = synchronized(LOCK) {
        val json = JSONArray(change(read()).map {
            JSONObject().put("key", it.key).put("groupId", it.groupId).put("op", it.op).put("docId", it.docId)
                .put("attempts", it.attempts).put("parked", it.parked)
        })
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file)) { file.writeText(json.toString()); tmp.delete() }
    }

    private fun read(): List<OutboxEntry> {
        if (!file.exists()) return emptyList()
        val array = runCatching { JSONArray(file.readText()) }.getOrElse { return emptyList() }
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            OutboxEntry(o.getString("key"), o.getString("groupId"), o.getString("op"), o.getString("docId"),
                o.optInt("attempts"), o.optBoolean("parked"))
        }
    }

    private companion object { val LOCK = Any() }
}
