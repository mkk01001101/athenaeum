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
    /** When each tag was last added or edited, and when deleted: for each tag the latest action wins. */
    val tagAdded: Map<String, Long> = emptyMap(),
    val tagDeleted: Map<String, Long> = emptyMap(),
    /** When the tag order was last changed by hand: the newer order wins. */
    val tagOrderAt: Long = 0,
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
        // Tags: for each one, the most recent of "added/edited" and "deleted" across both devices wins. A tag the other
        // device never touched (a fresh install's defaults) only comes across if it was used in a session there, so
        // it can't bring back one you deleted before deletions were tracked.
        fun latest(x: Map<String, Long>, y: Map<String, Long>) = (x.keys + y.keys).associateWith { maxOf(x[it] ?: 0L, y[it] ?: 0L) }
        val added = latest(local.tagAdded, remote.tagAdded)
        val deleted = latest(local.tagDeleted, remote.tagDeleted)
        val used = remote.sessions.mapTo(HashSet()) { it.tag }
        val incoming = remote.tags.filter { it !in local.tags && ((remote.tagAdded[it] ?: 0L) > 0L || it in used) }
        // order: whoever reordered by hand more recently decides it; anything else keeps its place at the end
        // (if neither was reordered more recently, both devices pick the same one, so they still end up matching)
        val theirsWins = remote.tagOrderAt > local.tagOrderAt ||
            (remote.tagOrderAt == local.tagOrderAt && remote.tags.joinToString("\u0000") < local.tags.joinToString("\u0000"))
        // a fresh install's untouched, unused defaults give way once the other device has real tags of its own,
        // so both end up with the same list
        val localUsed = local.sessions.mapTo(HashSet()) { it.tag }
        val remoteHasReal = remote.tagAdded.values.any { it > 0L }
        val localTags = local.tags.filter { t ->
            !(remoteHasReal && (local.tagAdded[t] ?: 0L) == 0L && t !in localUsed && t !in remote.tags)
        }.ifEmpty { local.tags }
        val ordered = if (theirsWins)
            remote.tags.filter { it in localTags || it in incoming } + localTags + incoming
        else localTags + incoming
        val tags = ordered.distinct().filter { t -> deleted[t]?.let { d -> (added[t] ?: 0L) > d } ?: true }
        // colours: the side that edited the tag more recently wins
        val colors = tags.mapNotNull { t ->
            val mine = local.tagColors[t]; val theirs = remote.tagColors[t]
            val c = if (theirs != null && (mine == null || (remote.tagAdded[t] ?: 0L) > (local.tagAdded[t] ?: 0L))) theirs else mine
            c?.let { t to it }
        }.toMap()
        return SyncState(sessions, ledger, owned, local.milestones + remote.milestones, local.achPaid + remote.achPaid, tags, colors, added, deleted,
            maxOf(local.tagOrderAt, remote.tagOrderAt))
    }

    fun result(before: SyncState, after: SyncState) = SyncResult(
        newSessions = after.sessions.size - before.sessions.size,
        coinChange = after.ledger.values.sum() - before.ledger.values.sum(),
        newPlants = after.owned.size - before.owned.size,
    )

    // ---- JSON ----

    fun toJson(s: SyncState): String = JSONObject()
        .put("v", 1)
        .put("sessions", JSONArray(s.sessions.map(::sessionJson)))
        .put("ledger", JSONObject().apply { s.ledger.forEach { (k, v) -> put(k, v) } })
        .put("owned", JSONArray(s.owned))
        .put("milestones", JSONArray(s.milestones.toList()))
        .put("achPaid", JSONArray(s.achPaid.toList()))
        .put("tags", JSONArray(s.tags))
        .put("tagColors", JSONObject().apply { s.tagColors.forEach { (k, v) -> put(k, v) } })
        .put("tagAdded", JSONObject().apply { s.tagAdded.forEach { (k, v) -> put(k, v) } })
        .put("tagDeleted", JSONObject().apply { s.tagDeleted.forEach { (k, v) -> put(k, v) } })
        .put("tagOrderAt", s.tagOrderAt)
        .toString()

    fun sessionJson(x: Session): JSONObject = JSONObject().put("id", x.id).put("start", x.start).put("end", x.end)
        .put("plannedMin", x.plannedMin).put("speciesId", x.speciesId).put("tag", x.tag).put("success", x.success)
        .put("coins", x.coins).put("stopwatch", x.stopwatch).put("title", x.title)

    fun sessionFrom(x: JSONObject) = Session(
        x.getLong("id"), x.getLong("start"), x.getLong("end"), x.getInt("plannedMin"), x.getInt("speciesId"),
        x.getString("tag"), x.getBoolean("success"), x.getInt("coins"), x.optBoolean("stopwatch"), x.optString("title"),
    )

    fun fromJson(text: String): SyncState {
        val o = JSONObject(text)
        val ss = o.getJSONArray("sessions")
        val sessions = (0 until ss.length()).map { sessionFrom(ss.getJSONObject(it)) }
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
            o.optJSONObject("tagAdded")?.let { m -> m.keys().asSequence().associateWith { m.getLong(it) } } ?: emptyMap(),
            o.optJSONObject("tagDeleted")?.let { m -> m.keys().asSequence().associateWith { m.getLong(it) } } ?: emptyMap(),
            o.optLong("tagOrderAt", 0L),
        )
    }
}
