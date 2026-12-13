package com.stillwood.focus.sync

import com.stillwood.focus.data.ActiveSession
import com.stillwood.focus.data.Session
import org.json.JSONArray
import org.json.JSONObject

/**
 * The latest thing that happened to a focus session on either paired device, so the other can show the same running
 * session. [rev] is when it happened; the newest one wins. A session is known by its start time ([startId]).
 *
 * While it runs, [active] is the session (as it is now: paused or not, its end time). Once it's over, [active] is null
 * and [records] holds exactly what was saved to the forest (empty if it was cancelled), so both devices save the
 * same thing and nothing counts twice.
 */
data class LiveState(
    val rev: Long,
    val by: String,
    val startId: Long,
    val active: ActiveSession?,
    val records: List<Session> = emptyList(),
    val withered: Boolean = false,
    val reason: String = "",
) {
    companion object {
        val NONE = LiveState(0, "", 0, null)
    }
}

/** What to do with a session update from the other device. */
sealed interface LiveAction {
    object Ignore : LiveAction
    /** Show (or keep showing) this running session. */
    data class Show(val a: ActiveSession) : LiveAction
    /** The session we're showing ended on the other device. */
    data class End(val records: List<Session>, val withered: Boolean, val reason: String) : LiveAction
    /** It ended there and we never showed it: just save what it grew. */
    data class Save(val records: List<Session>) : LiveAction
}

object LiveRules {
    /**
     * Decides how to react to [remote], given the last update this device acted on ([localRev]) and the session
     * running here, if any ([runningStart]). Older or equal news is ignored. A different session already running here
     * is never replaced: you keep your own.
     */
    fun decide(localRev: Long, runningStart: Long?, remote: LiveState): LiveAction {
        if (remote.rev <= localRev || remote.startId == 0L) return LiveAction.Ignore
        val a = remote.active
        return when {
            a != null -> if (runningStart == null || runningStart == remote.startId) LiveAction.Show(a) else LiveAction.Ignore
            runningStart == remote.startId -> LiveAction.End(remote.records, remote.withered, remote.reason)
            else -> LiveAction.Save(remote.records)
        }
    }

    // ---- JSON ----

    fun toJson(l: LiveState): String = JSONObject()
        .put("rev", l.rev).put("by", l.by).put("startId", l.startId)
        .put("withered", l.withered).put("reason", l.reason)
        .apply { l.active?.let { put("active", activeJson(it)) } }
        .put("records", JSONArray(l.records.map { SyncMerge.sessionJson(it) }))
        .toString()

    fun fromJson(s: String): LiveState {
        val o = JSONObject(s)
        val r = o.optJSONArray("records") ?: JSONArray()
        return LiveState(
            o.getLong("rev"), o.getString("by"), o.getLong("startId"),
            o.optJSONObject("active")?.let(::activeFrom),
            (0 until r.length()).map { SyncMerge.sessionFrom(r.getJSONObject(it)) },
            o.optBoolean("withered"), o.optString("reason"),
        )
    }

    private fun activeJson(a: ActiveSession) = JSONObject()
        .put("start", a.start).put("endAt", a.endAt).put("plannedMin", a.plannedMin).put("speciesId", a.speciesId)
        .put("tag", a.tag).put("stopwatch", a.stopwatch).put("title", a.title)
        .put("pausedAt", a.pausedAt ?: -1L).put("pausedMs", a.pausedMs)

    private fun activeFrom(o: JSONObject) = ActiveSession(
        o.getLong("start"), o.getLong("endAt"), o.getInt("plannedMin"), o.getInt("speciesId"), o.getString("tag"),
        leftAt = null, stopwatch = o.optBoolean("stopwatch"), title = o.optString("title"),
        pausedAt = o.optLong("pausedAt", -1L).takeIf { it > 0 }, pausedMs = o.optLong("pausedMs", 0L),
    )
}
