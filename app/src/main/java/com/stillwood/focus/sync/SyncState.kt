package com.stillwood.focus.sync

import com.stillwood.focus.data.Session
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything two paired devices share. Device-only things (the running session, the plant and tag you last picked,
 * Time Guard, the forest filter) stay on each device.
 */
data class SyncState(
    val sessions: List<Session>,
    /** Coin entries by name; the balance is their sum (see Store.ledger). */
    val ledger: Map<String, Int>,
    /** Owned plants, in the order they were got. */
    val owned: List<Int>,
    val milestones: Set<Int>,
    val achPaid: Set<String>,
    val tags: List<String>,
    val tagColors: Map<String, Long>,
)

/** What a merge brought in from the other device. */
data class SyncResult(val newSessions: Int, val coinChange: Int, val newPlants: Int) {
    val nothingNew get() = newSessions == 0 && coinChange == 0 && newPlants == 0
}

object SyncMerge {
    /**
     * Combines [local] with [remote]. Nothing is ever removed: sessions, coin entries, plants and prizes are added
     * by id, and where both sides have the same id the local copy is kept. Merging the same data again changes
     * nothing, and after both devices have merged each other's state they hold the same sessions, coins and plants.
     */
    fun merge(local: SyncState, remote: SyncState): SyncState {
        val ids = local.sessions.mapTo(HashSet()) { it.id }
        val sessions = (local.sessions + remote.sessions.filter { it.id !in ids }).sortedBy { it.start }
        val ledger = local.ledger + remote.ledger.filterKeys { it !in local.ledger }
        val owned = (local.owned + remote.owned.filter { it !in local.owned }).distinct()
        val tags = (local.tags + remote.tags.filter { it !in local.tags }).distinct()
        val colors = local.tagColors + remote.tagColors.filterKeys { it !in local.tagColors }
        return SyncState(sessions, ledger, owned, local.milestones + remote.milestones, local.achPaid + remote.achPaid, tags, colors)
    }

    fun result(before: SyncState, after: SyncState) = SyncResult(
        newSessions = after.sessions.size - before.sessions.size,
        coinChange = after.ledger.values.sum() - before.ledger.values.sum(),
        newPlants = after.owned.size - before.owned.size,
    )

    // ---- JSON ----

    fun toJson(s: SyncState): String = JSONObject()
        .put("v", 1)
        .put("sessions", JSONArray(s.sessions.map { x ->
            JSONObject().put("id", x.id).put("start", x.start).put("end", x.end).put("plannedMin", x.plannedMin)
                .put("speciesId", x.speciesId).put("tag", x.tag).put("success", x.success).put("coins", x.coins)
                .put("stopwatch", x.stopwatch).put("title", x.title)
        }))
        .put("ledger", JSONObject().apply { s.ledger.forEach { (k, v) -> put(k, v) } })
        .put("owned", JSONArray(s.owned))
        .put("milestones", JSONArray(s.milestones.toList()))
        .put("achPaid", JSONArray(s.achPaid.toList()))
        .put("tags", JSONArray(s.tags))
        .put("tagColors", JSONObject().apply { s.tagColors.forEach { (k, v) -> put(k, v) } })
        .toString()

    fun fromJson(text: String): SyncState {
        val o = JSONObject(text)
        val ss = o.getJSONArray("sessions")
        val sessions = (0 until ss.length()).map {
            val x = ss.getJSONObject(it)
            Session(
                x.getLong("id"), x.getLong("start"), x.getLong("end"), x.getInt("plannedMin"), x.getInt("speciesId"),
                x.getString("tag"), x.getBoolean("success"), x.getInt("coins"), x.optBoolean("stopwatch"), x.optString("title"),
            )
        }
        val l = o.getJSONObject("ledger")
        val c = o.getJSONObject("tagColors")
        fun JSONArray.ints() = (0 until length()).map { getInt(it) }
        fun JSONArray.strings() = (0 until length()).map { getString(it) }
        return SyncState(
            sessions,
            l.keys().asSequence().associateWith { l.getInt(it) },
            o.getJSONArray("owned").ints(),
            o.getJSONArray("milestones").ints().toSet(),
            o.getJSONArray("achPaid").strings().toSet(),
            o.getJSONArray("tags").strings(),
            c.keys().asSequence().associateWith { c.getLong(it) },
        )
    }
}
