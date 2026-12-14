package com.stillwood.focus.focus

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import com.stillwood.focus.Notifs
import com.stillwood.focus.data.ActiveSession
import com.stillwood.focus.data.MAX_MINUTES
import com.stillwood.focus.data.Milestone
import com.stillwood.focus.data.coinsFor
import com.stillwood.focus.data.threeHourBonus
import com.stillwood.focus.data.Session
import com.stillwood.focus.data.SpeciesCatalog
import com.stillwood.focus.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface FocusState {
    object Idle : FocusState
    data class Running(val a: ActiveSession, val inAllowedApp: Boolean = false) : FocusState
    /** [session] is the last plant grown; a long stopwatch run can grow several, all listed in [plants]. */
    data class Done(
        val session: Session, val reason: String, val prizes: List<Milestone> = emptyList(),
        val plants: List<Session> = listOf(session),
    ) : FocusState
}

object FocusEngine {
    /** You can back out of a session this soon after planting without it counting. */
    const val CANCEL_WINDOW_MS = 10_000L

    private val _state = MutableStateFlow<FocusState>(FocusState.Idle)
    val state: StateFlow<FocusState> = _state

    private val running get() = (_state.value as? FocusState.Running)?.a
    /** Start time of the session running here, if any (it identifies the session on both paired devices). */
    val runningStart: Long? get() = running?.start

    /** Told about everything you do to a session on this device, so a paired device can show the same (see Sync). */
    var onLocalChange: ((com.stillwood.focus.sync.LiveState) -> Unit)? = null

    private fun publish(startId: Long, a: ActiveSession?, records: List<Session> = emptyList(), withered: Boolean = false, reason: String = "") {
        onLocalChange?.invoke(com.stillwood.focus.sync.LiveState(
            System.currentTimeMillis(), Store.deviceId, startId, a?.copy(leftAt = null), records, withered, reason))
    }

    // ---- sessions shown from the paired device (these don't announce anything back) ----

    /** Shows the running session from the other device here, or brings ours up to date with it (paused, resumed…). */
    fun showRemote(ctx: Context, a: ActiveSession) {
        val cur = running
        val shown = if (cur != null && cur.start == a.start) a.copy(leftAt = cur.leftAt) else a
        Store.saveActive(shown)
        _state.value = FocusState.Running(shown)
        FocusService.start(ctx)
    }

    /** The session showing here ended on the other device: save exactly what it saved and show the result. */
    fun endRemote(ctx: Context, records: List<Session>, withered: Boolean, reason: String) {
        running ?: return
        val prizes = saveRemote(records)
        announceAchievements(ctx)
        Store.saveActive(null)
        val last = records.lastOrNull() ?: run { _state.value = FocusState.Idle; return }
        // the plants to show: each 3-hour block of a healthy record, then the withered one
        val shown = records.flatMap { r ->
            if (!r.success) listOf(r) else r.blocks.mapIndexed { i, m -> r.copy(id = r.id + i, plannedMin = m, coins = if (i == 0) r.coins else 0) }
        }
        _state.value = FocusState.Done(last, if (withered) "On your other device: $reason" else "", prizes, shown)
    }

    /** Saves sessions that ended on the other device (each once). */
    fun saveRemote(records: List<Session>): List<Milestone> =
        records.filter { r -> Store.sessions.value.none { it.id == r.id } }.flatMap { Store.addSession(it) }

    fun restore(ctx: Context) {
        val saved = Store.loadActive() ?: return
        val now = System.currentTimeMillis()
        // The phone restarted since you "left": shutting down closes the app, which isn't leaving it. The session
        // carries on, and the time the phone was off counts, like time with the screen off.
        val restarted = restartedSinceLeaving(saved.leftAt, now, SystemClock.elapsedRealtime())
        val a = if (restarted) saved.copy(leftAt = null).also { Store.saveActive(it) } else saved
        _state.value = FocusState.Running(a)
        if (restarted) {
            val sp = SpeciesCatalog.byId(a.speciesId)
            Notifs.alert(ctx, "Your ${sp.name} is still growing", "Your phone restarted, but your session kept going.")
        }
        // Process was killed while the user was away and the grace period has passed → withered.
        if (a.pausedAt != null) {
            FocusService.start(ctx)
        } else if (a.leftAt != null && now - a.leftAt > graceMs()) {
            wither(ctx, "You left before your plant finished growing.", end = a.leftAt + graceMs())
        } else if (now >= a.endAt) {
            complete(ctx)
        } else {
            FocusService.start(ctx)
        }
    }

    /** True when the phone has been switched on again since [leftAt] (the boot came after it). */
    fun restartedSinceLeaving(leftAt: Long?, now: Long, sinceBoot: Long): Boolean = leftAt != null && leftAt <= now - sinceBoot

    /** Splits a stopwatch run into plants: 180 minutes each, then the rest (see [complete]). */
    fun stopwatchBlocks(minutes: Int): List<Int> = com.stillwood.focus.data.growthBlocks(minutes)

    /** Stopwatch sessions shorter than this plant nothing. */
    const val STOPWATCH_MIN_MINUTES = 10

    /** A stopwatch has no end of its own: it runs until you finish it. */
    private const val STOPWATCH_END_MS = 100L * 365 * 24 * 60 * 60 * 1000

    /** Starts a countdown of [minutes], or with [stopwatch] a count-up that runs until you finish it. */
    fun start(ctx: Context, minutes: Int, speciesId: Int, tag: String, stopwatch: Boolean = false, title: String = "") {
        val now = System.currentTimeMillis()
        val len = if (stopwatch) MAX_MINUTES else minutes
        val end = if (stopwatch) now + STOPWATCH_END_MS else now + len * 60_000L
        val a = ActiveSession(now, end, len, speciesId, tag, stopwatch = stopwatch, title = title.trim())
        Store.saveActive(a)
        Store.updateSettings {
            it.copy(lastMinutes = if (stopwatch) it.lastMinutes else minutes, lastSpecies = speciesId, lastTag = tag, lastStopwatch = stopwatch)
        }
        _state.value = FocusState.Running(a)
        FocusService.start(ctx)
        publish(a.start, a)
    }

    fun canCancel(): Boolean = running?.let { it.elapsedMs() < CANCEL_WINDOW_MS } ?: false

    /**
     * Pauses the clock. While paused nothing grows, nothing finishes, and stepping away from the app doesn't wither
     * the plant: it's a break.
     */
    fun pause() {
        val a = running ?: return
        if (a.pausedAt != null) return
        val p = a.copy(pausedAt = System.currentTimeMillis(), leftAt = null)
        update(p)
        publish(a.start, p)
    }

    /** Resumes a paused session; a countdown's end moves later by however long the pause lasted. */
    fun resume() {
        val a = running ?: return
        val p = a.pausedAt ?: return
        val d = System.currentTimeMillis() - p
        val r = a.copy(pausedAt = null, pausedMs = a.pausedMs + d, endAt = a.endAt + d, leftAt = null)
        update(r)
        publish(a.start, r)
    }

    fun cancel() {
        val a = running
        Store.saveActive(null)
        _state.value = FocusState.Idle
        a?.let { publish(it.start, null) }
    }

    fun giveUp(ctx: Context) = wither(ctx, "You gave up on this one.")

    fun elapsedMinutes(): Int = running?.let { (it.elapsedMs() / 60_000L).toInt() } ?: 0

    /** Ends a stopwatch session. Under [STOPWATCH_MIN_MINUTES] nothing is planted (and nothing withers). */
    fun finishStopwatch(ctx: Context) {
        val a = running ?: return
        if (!a.stopwatch) return
        if (elapsedMinutes() < STOPWATCH_MIN_MINUTES) cancel() else complete(ctx)
    }

    fun dismiss() {
        if (_state.value is FocusState.Done) _state.value = FocusState.Idle
    }

    private fun graceMs(): Long = if (Store.settings.value.strictMode) 2_000L
    else Store.settings.value.graceSeconds * 1_000L

    private fun screenAway(ctx: Context): Boolean {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val km = ctx.getSystemService(KeyguardManager::class.java)
        return !pm.isInteractive || km.isKeyguardLocked
    }

    /** Tablets (smallest side 600dp or more) let you leave the app without the plant withering, unless you say so. */
    fun withersOnLeave(ctx: Context): Boolean =
        Store.settings.value.witherOnLeave ?: (ctx.resources.configuration.smallestScreenWidthDp < 600)

    fun onBackground(ctx: Context) {
        val a = running ?: return
        if (!withersOnLeave(ctx)) return
        if (a.leftAt != null || a.pausedAt != null) return
        // Turning the screen off is exactly what we want — it doesn't count as leaving.
        val leftAt = System.currentTimeMillis()
        update(a.copy(leftAt = leftAt))
        if (!screenAway(ctx)) {
            val sp = SpeciesCatalog.byId(a.speciesId)
            val secs = graceMs() / 1000
            Notifs.alert(ctx, "Come back to your ${sp.name}!", "It withers in $secs seconds unless you return.")
        }
    }

    fun onForeground(ctx: Context) {
        val a = running ?: return
        Notifs.cancelAlert(ctx)
        val left = a.leftAt ?: return
        if (System.currentTimeMillis() - left > graceMs()) tick(ctx) else update(a.copy(leftAt = null))
    }

    /** Called every second by [FocusService]. */
    fun tick(ctx: Context) {
        val a = running ?: return
        if (a.pausedAt != null) return
        val now = System.currentTimeMillis()
        var allowed = false
        if (a.leftAt != null) {
            val fg = AppWatcher.foreground(ctx)
            allowed = fg != null && fg in Store.settings.value.allowList
            when {
                screenAway(ctx) || allowed || AppWatcher.isOwn(ctx, fg) -> {
                    // Paused grace: screen off, locked, or in an approved app. Restart the clock.
                    update(a.copy(leftAt = now), allowed)
                    if (allowed || screenAway(ctx)) Notifs.cancelAlert(ctx)
                }
                now >= a.endAt && now - a.leftAt <= graceMs() -> Unit // finished during grace: be kind
                now - a.leftAt > graceMs() -> {
                    wither(ctx, "You left the app before your plant finished growing.")
                    return
                }
            }
        } else if ((_state.value as? FocusState.Running)?.inAllowedApp == true) {
            _state.value = FocusState.Running(a, false)
        }
        if (now >= a.endAt) complete(ctx)
    }

    private fun update(a: ActiveSession, allowed: Boolean = false) {
        Store.saveActive(a)
        _state.value = FocusState.Running(a, allowed)
    }

    /** Pays out any achievements just reached and lets you know. */
    fun announceAchievements(ctx: Context) {
        val fresh = Store.payAchievements()
        if (fresh.isEmpty()) return
        val title = if (fresh.size == 1) "🏆 ${fresh[0].title}" else "🏆 ${fresh.size} achievements"
        Notifs.alert(ctx, "$title unlocked!", "+${fresh.sumOf { it.reward }} coins · ${fresh.joinToString { it.title }}")
    }

    private fun complete(ctx: Context) {
        val a = running ?: return
        // stopped while paused: the session ended when the pause began, and the pause isn't focus time
        val end = a.pausedAt ?: minOf(System.currentTimeMillis(), a.endAt)
        val minutes = if (a.stopwatch) (a.elapsedMs(end) / 60_000L).toInt() else a.plannedMin
        // A stopwatch grows one ancient plant per full 3 hours, plus one for whatever's left over (at the stage those
        // extra minutes reach on their own). Leftovers under STOPWATCH_MIN_MINUTES join the last ancient one.
        val blocks = if (a.stopwatch) stopwatchBlocks(minutes) else listOf(minutes)
        val sessions = blocks.mapIndexed { i, m ->
            val from = a.start + blocks.take(i).sum() * 60_000L
            val to = if (i == blocks.lastIndex) end else minOf(end, from + m * 60_000L)
            // every full 3 hours also earns the 3-hour bonus (10, 20, 30… for each mark reached)
            val bonus = if (m >= MAX_MINUTES) threeHourBonus(i) else 0
            // sleep is tracked, not paid: it grows plants but earns no coins
            Session(a.start + i, from, to, m, a.speciesId, a.tag, true, if (Store.isSleep(a.tag)) 0 else coinsFor(m) + bonus, a.stopwatch, a.title)
        }
        // saved as one record, start to stop; the forest still grows one plant set per 3-hour block
        val record = Session(a.start, a.start, end, minutes, a.speciesId, a.tag, true, sessions.sumOf { it.coins }, a.stopwatch, a.title)
        val prizes = Store.addSession(record)
        announceAchievements(ctx)
        Store.saveActive(null)
        _state.value = FocusState.Done(record, "", prizes, sessions)
        publish(a.start, null, listOf(record))
        val sp = SpeciesCatalog.byId(a.speciesId)
        val coins = sessions.sumOf { it.coins }
        val what = if (sessions.size == 1) "Your ${sp.name} grew to stage ${sessions[0].stages} 🌳" else "You grew ${sessions.size} ${sp.name} plants 🌳"
        Notifs.alert(ctx, what, if (Store.isSleep(a.tag)) "$minutes min of sleep" else "+$coins coins · $minutes min of focus")
        prizes.lastOrNull()?.let { Notifs.alert(ctx, "🏆 ${it.hours} hours of focus!", "You unlocked ${it.title} and +${it.coins} coins") }
    }

    private fun wither(ctx: Context, reason: String, end: Long = System.currentTimeMillis()) {
        val a = running ?: return
        val stop = a.pausedAt ?: end.coerceAtMost(a.endAt)
        // a withered stopwatch counts the time you actually got through (a pause in progress isn't part of it)
        val mins = if (a.stopwatch) (a.elapsedMs(stop) / 60_000L).toInt().coerceAtLeast(1) else a.plannedMin
        // A long stopwatch keeps the ancient plants it already finished (one per full 3 hours, with their coins);
        // only the one still growing withers.
        val full = if (a.stopwatch) mins / MAX_MINUTES else 0
        val kept = List(full) { i ->
            val from = a.start + i * MAX_MINUTES * 60_000L
            Session(a.start + i, from, from + MAX_MINUTES * 60_000L, MAX_MINUTES, a.speciesId, a.tag, true,
                if (Store.isSleep(a.tag)) 0 else coinsFor(MAX_MINUTES) + threeHourBonus(i), true, a.title)
        }
        val witherFrom = a.start + full * MAX_MINUTES * 60_000L
        val lost = Session(a.start + full, witherFrom, stop.coerceAtLeast(witherFrom + 60_000L),
            if (a.stopwatch) (mins - full * MAX_MINUTES).coerceAtLeast(1) else mins, a.speciesId, a.tag, false, 0, a.stopwatch, a.title)
        // the ancients you keep are saved as one healthy record, then the withered remainder
        val keptRecord = if (kept.isEmpty()) null else Session(a.start, a.start, witherFrom, full * MAX_MINUTES, a.speciesId, a.tag, true,
            kept.sumOf { it.coins }, true, a.title)
        val prizes = (keptRecord?.let { Store.addSession(it) } ?: emptyList()) + Store.addSession(lost)
        announceAchievements(ctx)
        Store.saveActive(null)
        _state.value = FocusState.Done(lost, reason, prizes, kept + lost)
        publish(a.start, null, listOfNotNull(keptRecord, lost), withered = true, reason = reason)
        val sp = SpeciesCatalog.byId(a.speciesId)
        Notifs.alert(ctx, "Your ${sp.name} withered", if (full > 0) "$reason You keep the $full ancient one${if (full == 1) "" else "s"} you'd already grown." else reason)
    }
}
