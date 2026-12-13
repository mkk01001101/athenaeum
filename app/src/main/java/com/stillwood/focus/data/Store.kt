package com.stillwood.focus.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class Session(
    val id: Long,
    val start: Long,
    val end: Long,
    val plannedMin: Int,
    val speciesId: Int,
    val tag: String,
    val success: Boolean,
    val coins: Int,
    val stopwatch: Boolean = false,
    val title: String = "",
) {
    /** For a finished stopwatch session, plannedMin holds the minutes actually focused. */
    val focusedMin get() = if (success) plannedMin else ((end - start) / 60_000L).toInt()
    /** The growth stage this session reached (1–6): the one plant it leaves in the forest. */
    val stages get() = stagesFor(focusedMin)
    /** A long healthy stopwatch run grows one ancient plant per 3 hours plus one for the rest: the minutes of each. */
    val blocks: List<Int> get() = if (stopwatch && success) growthBlocks(focusedMin) else listOf(focusedMin)
}

/** Splits [minutes] into 3-hour ancient plants plus one for the rest; a rest under 10 minutes joins the last one. */
fun growthBlocks(minutes: Int): List<Int> {
    val full = minutes / MAX_MINUTES
    val rest = minutes % MAX_MINUTES
    return when {
        full == 0 -> listOf(minutes)
        rest >= 10 -> List(full) { MAX_MINUTES } + rest
        else -> List(full - 1) { MAX_MINUTES } + (MAX_MINUTES + rest)
    }
}

/**
 * Older versions saved a long stopwatch run as one record per 3-hour block. This joins those back into a single
 * record from start to stop (same plants and coins). Blocks are recognised by their ids (start + 0, 1, 2…) and by
 * following on from each other exactly.
 */
fun mergeSplitSessions(list: List<Session>): List<Session> {
    val out = mutableListOf<Session>()
    var count = 1
    for (x in list) {
        val g = out.lastOrNull()
        if (g != null && x.stopwatch && g.stopwatch && x.success && g.success && x.id == g.id + count && x.start == g.end &&
            x.tag == g.tag && x.speciesId == g.speciesId && x.title == g.title) {
            out[out.lastIndex] = g.copy(end = x.end, plannedMin = g.plannedMin + x.plannedMin, coins = g.coins + x.coins)
            count++
        } else { out += x; count = 1 }
    }
    return out
}

/** A Time Guard window: block the block-list apps between [startMin] and [endMin] (minutes after midnight) on [days]. */
data class GuardWindow(
    val id: Long,
    val startMin: Int,
    val endMin: Int,
    val days: Int, // bit 0 = Monday … bit 6 = Sunday
    val enabled: Boolean = true,
) {
    fun isActive(cal: Calendar = Calendar.getInstance()): Boolean {
        if (!enabled) return false
        val dow = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Mon=0
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (startMin <= endMin) {
            days and (1 shl dow) != 0 && now in startMin until endMin
        } else { // crosses midnight
            val prev = (dow + 6) % 7
            (days and (1 shl dow) != 0 && now >= startMin) || (days and (1 shl prev) != 0 && now < endMin)
        }
    }
}

data class Settings(
    val graceSeconds: Int = 10,
    val strictMode: Boolean = false,
    val allowList: Set<String> = emptySet(),
    val blockList: Set<String> = emptySet(),
    val guardWindows: List<GuardWindow> = emptyList(),
    val tags: List<String> = listOf("Study", "Work", "Reading", "Writing", "Exercise"),
    val lastMinutes: Int = 25,
    val lastSpecies: Int = SpeciesCatalog.STARTER,
    val lastTag: String = "Study",
    val breakMinutes: Int = 5,
    val lastStopwatch: Boolean = false,
    val weatherOn: Boolean = false,
    val tagColors: Map<String, Long> = DEFAULT_TAG_COLORS,
    /** Tags the forest shows; null = every tag ("Overview"). */
    val forestTags: Set<String>? = null,
    /** Whether leaving the app withers the plant on this device; null = the default (yes on phones, no on tablets). */
    val witherOnLeave: Boolean? = null,
    /** When each tag was last added or edited, and when deleted (for syncing: the latest action wins). */
    val tagAdded: Map<String, Long> = emptyMap(),
    val tagDeleted: Map<String, Long> = emptyMap(),
    /** When the tag order was last changed by hand (for syncing: the newer order wins). */
    val tagOrderAt: Long = 0,
    /** Look for new versions on GitHub when the app opens. */
    val updateCheck: Boolean = true,
)

val TAG_PALETTE = listOf(
    0xFFF08A7EL, 0xFFE8C547L, 0xFFD6DB5CL, 0xFF7FCB8EL, 0xFF5FC7C0L, 0xFF6FA8F0L,
    0xFF8C7BF0L, 0xFFC98BE8L, 0xFFF29BC4L, 0xFFB98A6EL, 0xFF9AA3B2L, 0xFFFFB066L,
)
val DEFAULT_TAG_COLORS = mapOf(
    "Study" to 0xFFD6DB5CL, "Work" to 0xFFF08A7EL, "Reading" to 0xFF6FA8F0L,
    "Writing" to 0xFFC98BE8L, "Exercise" to 0xFFFFB066L,
)

/** A session in progress. [leftAt] is set while the user is outside the app and counts toward the grace period. */
data class ActiveSession(
    val start: Long,
    val endAt: Long,
    val plannedMin: Int,
    val speciesId: Int,
    val tag: String,
    val leftAt: Long? = null,
    val stopwatch: Boolean = false,
    val title: String = "",
    /** When the session was paused, or null while it runs. */
    val pausedAt: Long? = null,
    /** Total time spent paused so far (not counting a pause in progress). */
    val pausedMs: Long = 0,
) {
    /** Focused time so far: the clock stands still while paused. */
    fun elapsedMs(now: Long = System.currentTimeMillis()) = ((pausedAt ?: now) - start - pausedMs).coerceAtLeast(0)
    /** Time left on a countdown. */
    fun remainingMs(now: Long = System.currentTimeMillis()) = (endAt - (pausedAt ?: now)).coerceAtLeast(0)
}

object Store {
    private lateinit var prefs: SharedPreferences

    private val _sessions = MutableStateFlow<List<Session>>(emptyList())
    val sessions: StateFlow<List<Session>> = _sessions
    private val _coins = MutableStateFlow(0)
    val coins: StateFlow<Int> = _coins
    private val _owned = MutableStateFlow(SpeciesCatalog.STARTERS)
    val owned: StateFlow<Set<Int>> = _owned
    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.getSharedPreferences("stillwood", Context.MODE_PRIVATE)
        _sessions.value = runCatching { parseSessions(prefs.getString("sessions", "[]")!!) }.getOrDefault(emptyList())
        // one record per session, start to stop (older long runs were saved in 3-hour pieces)
        mergeSplitSessions(_sessions.value).let { merged ->
            if (merged.size != _sessions.value.size) {
                _sessions.value = merged
                prefs.edit().putString("sessions", JSONArray(merged.map { it.toJson() }).toString()).apply()
            }
        }
        deviceId = prefs.getString("deviceId", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString("deviceId", it).apply()
        }
        // Coins are a history of named entries (see [ledger]); older versions kept a single number, which becomes
        // this device's opening balance.
        _ledger.value = prefs.getString("ledger", null)?.let { parseLedger(it) } ?: run {
            val start = prefs.getInt("coins", 0)
            (if (start != 0) mapOf("base:$deviceId" to start) else emptyMap()).also { saveLedger(it) }
        }
        _coins.value = _ledger.value.values.sum()
        _paidAch.value = prefs.getStringSet("achPaid", emptySet())!!.toSet()
        // drop ids of plants that are no longer in the catalogue (e.g. after the collection was replaced)
        val known = SpeciesCatalog.all.map { it.id }.toSet()
        // owned plants keep the order you got them in (starters first)
        val ordered = prefs.getString("ownedOrder", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
            ?: (prefs.getStringSet("owned", null)?.mapNotNull { it.toIntOrNull() }?.sorted() ?: emptyList())
        _owned.value = LinkedHashSet<Int>().apply {
            addAll(SpeciesCatalog.STARTERS.filter { it !in ordered })
            addAll(ordered.filter { it in known })
            addAll(SpeciesCatalog.STARTERS)
        }
        _settings.value = runCatching { parseSettings(prefs.getString("settings", null)) }.getOrDefault(Settings())
        // tags from before sync knew about them count as added long ago: they sync, but any deletion beats them
        if (prefs.contains("settings") && !prefs.getBoolean("tagsStamped", false)) {
            updateSettings { s -> s.copy(tagAdded = s.tags.associateWith { 1L } + s.tagAdded) }
            prefs.edit().putBoolean("tagsStamped", true).apply()
        }
        _claimed.value = prefs.getStringSet("milestones", null)?.mapNotNull { it.toIntOrNull() }?.toSet() ?: emptySet()
        checkMilestones()
    }

    // ---- milestone prizes ----

    private val _claimed = MutableStateFlow<Set<Int>>(emptySet())
    val claimedMilestones: StateFlow<Set<Int>> = _claimed

    /** Grants every milestone reached but not yet given. Returns the newly granted ones. */
    fun checkMilestones(): List<Milestone> {
        val hours = totalFocusHours()
        val fresh = MILESTONES.filter { it.hours <= hours && it.hours !in _claimed.value }
        if (fresh.isEmpty()) return fresh
        fresh.forEach { m ->
            addCoins("ms:${m.hours}", m.coins)
            m.speciesId?.let { _owned.value = _owned.value + it }
        }
        _claimed.value = _claimed.value + fresh.map { it.hours }
        prefs.edit()
            .putStringSet("milestones", _claimed.value.map { it.toString() }.toSet())
            .putStringSet("owned", _owned.value.map { it.toString() }.toSet())
            .putString("ownedOrder", _owned.value.joinToString(","))
            .apply()
        return fresh
    }

    // ---- sessions & coins ----

    /** Records a session, pays its coins, and returns any milestone prizes it unlocked. */
    fun addSession(s: Session): List<Milestone> {
        _sessions.value = _sessions.value + s
        prefs.edit().putString("sessions", JSONArray(_sessions.value.map { it.toJson() }).toString()).apply()
        if (s.coins > 0) addCoins("s:${s.id}", s.coins)
        return checkMilestones()
    }

    /** This install's random id: names its opening coin balance and identifies it to a paired device. */
    lateinit var deviceId: String
        private set

    /**
     * Every coin change as a named entry: "s:<session>" earned, "buy:<plant>" spent, "ach:<id>", "ms:<hours>",
     * "base:<device>" opening balance. The balance is their sum. Because each entry has a fixed name, two devices can
     * merge their histories without paying anything twice.
     */
    private val _ledger = MutableStateFlow<Map<String, Int>>(emptyMap())
    val ledger: StateFlow<Map<String, Int>> = _ledger

    /** Adds a coin entry; an entry that already exists is left alone. */
    private fun addCoins(key: String, n: Int) {
        if (n == 0 || key in _ledger.value) return
        _ledger.value = _ledger.value + (key to n)
        saveLedger(_ledger.value)
        _coins.value = _ledger.value.values.sum()
    }

    private fun saveLedger(l: Map<String, Int>) {
        prefs.edit().putString("ledger", JSONObject().apply { l.forEach { (k, v) -> put(k, v) } }.toString())
            .putInt("coins", l.values.sum()).apply()
    }

    private fun parseLedger(s: String): Map<String, Int> =
        JSONObject(s).let { o -> o.keys().asSequence().associateWith { o.getInt(it) } }

    private val _paidAch = MutableStateFlow<Set<String>>(emptySet())
    /** Achievements whose coins have been paid out (each pays once). */
    val paidAchievements: StateFlow<Set<String>> = _paidAch

    /** Pays the reward for every achievement reached but not yet paid. Returns the ones just paid. */
    fun payAchievements(): List<Achievement> {
        val fresh = Achievements.all(_sessions.value, _owned.value).filter { it.done && it.id !in _paidAch.value }
        if (fresh.isEmpty()) return fresh
        _paidAch.value = _paidAch.value + fresh.map { it.id }
        prefs.edit().putStringSet("achPaid", _paidAch.value).apply()
        fresh.forEach { addCoins("ach:${it.id}", it.reward) }
        return fresh
    }

    /** Hours of healthy focus, used for prizes and the menu total. Sleep doesn't count. */
    fun totalFocusHours(): Double = _sessions.value.filter { it.success && !isSleep(it.tag) }.sumOf { it.plannedMin } / 60.0

    sealed interface Unlock {
        object Owned : Unlock
        data class Buy(val price: Int, val affordable: Boolean) : Unlock
        data class OutOfSeason(val label: String) : Unlock
        data class Milestone(val hoursNeeded: Int, val reached: Boolean) : Unlock
    }

    fun unlockState(sp: Species): Unlock = when {
        sp.id in _owned.value -> Unlock.Owned
        sp.palette.milestone -> Unlock.Milestone(sp.milestoneHours, totalFocusHours() >= sp.milestoneHours)
        !sp.inSeason() -> Unlock.OutOfSeason(sp.seasonLabel())
        else -> Unlock.Buy(sp.price, _coins.value >= sp.price)
    }

    /** Buys or claims a species. Returns true if it is now owned. */
    fun acquire(sp: Species): Boolean {
        when (val u = unlockState(sp)) {
            Unlock.Owned -> return true
            is Unlock.Buy -> if (!u.affordable) return false else addCoins("buy:${sp.id}", -u.price)
            is Unlock.Milestone -> if (!u.reached) return false
            is Unlock.OutOfSeason -> return false
        }
        _owned.value = _owned.value + sp.id
        prefs.edit().putStringSet("owned", _owned.value.map { it.toString() }.toSet())
            .putString("ownedOrder", _owned.value.joinToString(",")).apply()
        payAchievements()
        return true
    }

    // ---- sync with a paired device ----

    /** What this device shares with a paired device. */
    fun syncSnapshot() = com.stillwood.focus.sync.SyncState(
        _sessions.value, _ledger.value, _owned.value.toList(), _claimed.value, _paidAch.value,
        _settings.value.tags, _settings.value.tagColors, _settings.value.tagAdded, _settings.value.tagDeleted,
        _settings.value.tagOrderAt,
    )

    /** Merges a paired device's data into this one (nothing is removed) and returns what was new. */
    fun applySync(remote: com.stillwood.focus.sync.SyncState): com.stillwood.focus.sync.SyncResult {
        val before = syncSnapshot()
        val m = com.stillwood.focus.sync.SyncMerge.merge(before, remote)
        val known = SpeciesCatalog.all.map { it.id }.toSet()
        _sessions.value = m.sessions
        _ledger.value = m.ledger
        _coins.value = m.ledger.values.sum()
        _owned.value = LinkedHashSet<Int>().apply { addAll(m.owned.filter { it in known }); addAll(SpeciesCatalog.STARTERS) }
        _claimed.value = m.milestones
        _paidAch.value = m.achPaid
        prefs.edit()
            .putString("sessions", JSONArray(m.sessions.map { it.toJson() }).toString())
            .putStringSet("owned", _owned.value.map { it.toString() }.toSet())
            .putString("ownedOrder", _owned.value.joinToString(","))
            .putStringSet("milestones", _claimed.value.map { it.toString() }.toSet())
            .putStringSet("achPaid", _paidAch.value)
            .apply()
        saveLedger(m.ledger)
        if (m.tags != _settings.value.tags || m.tagColors != _settings.value.tagColors ||
            m.tagAdded != _settings.value.tagAdded || m.tagDeleted != _settings.value.tagDeleted || m.tagOrderAt != _settings.value.tagOrderAt)
            updateSettings {
                // never leave the list empty or the last-used tag pointing at a deleted one
                val tags = m.tags.ifEmpty { it.tags }
                it.copy(tags = tags, tagColors = m.tagColors, tagAdded = m.tagAdded, tagDeleted = m.tagDeleted, tagOrderAt = m.tagOrderAt,
                    lastTag = if (it.lastTag in tags) it.lastTag else tags.first())
            }
        // the combined history may have reached new prizes (each pays once, on either device)
        checkMilestones()
        payAchievements()
        return com.stillwood.focus.sync.SyncMerge.result(before, syncSnapshot())
    }

    // ---- settings ----

    fun updateSettings(f: (Settings) -> Settings) {
        _settings.value = f(_settings.value)
        prefs.edit().putString("settings", _settings.value.toJson().toString()).apply()
    }

    // ---- tags ----
    /** Sessions under a "Sleep" tag live in their own tab, apart from the focus forest and stats. */
    fun isSleep(tag: String) = tag.trim().equals("sleep", ignoreCase = true)


    fun tagColor(tag: String): Long =
        _settings.value.tagColors[tag] ?: TAG_PALETTE[tag.hashCode().mod(TAG_PALETTE.size)]

    /** Called after you change tags by hand, so a paired device gets the change straight away (see Sync). */
    var onTagsChanged: (() -> Unit)? = null

    fun addTag(name: String, color: Long) = updateSettings {
        if (name in it.tags) it else it.copy(tags = it.tags + name, tagColors = it.tagColors + (name to color),
            tagAdded = it.tagAdded + (name to System.currentTimeMillis()))
    }.also { onTagsChanged?.invoke() }

    /** Renames/recolours a tag. Past sessions with the old name move to the new one so history stays together. */
    fun editTag(old: String, name: String, color: Long) {
        updateSettings {
            it.copy(
                tags = it.tags.map { t -> if (t == old) name else t }.distinct(),
                tagColors = it.tagColors - old + (name to color),
                lastTag = if (it.lastTag == old) name else it.lastTag,
                tagAdded = it.tagAdded - old + (name to System.currentTimeMillis()),
                tagDeleted = if (old != name) it.tagDeleted + (old to System.currentTimeMillis()) else it.tagDeleted,
            )
        }
        if (old != name && _sessions.value.any { it.tag == old }) {
            _sessions.value = _sessions.value.map { if (it.tag == old) it.copy(tag = name) else it }
            prefs.edit().putString("sessions", JSONArray(_sessions.value.map { it.toJson() }).toString()).apply()
        }
        onTagsChanged?.invoke()
    }

    /** Puts the tags in a new order (dragged by hand). */
    fun reorderTags(order: List<String>) = updateSettings {
        // only reorder: keep exactly the same tags even if one was added or removed mid-drag
        val same = order.filter { t -> t in it.tags } + it.tags.filter { t -> t !in order }
        it.copy(tags = same, tagOrderAt = System.currentTimeMillis())
    }.also { onTagsChanged?.invoke() }

    /** Removes a tag from the list. Past sessions keep their label. */
    fun deleteTag(name: String) = updateSettings {
        val tags = it.tags - name
        it.copy(tags = tags, tagColors = it.tagColors - name, lastTag = if (it.lastTag == name) tags.first() else it.lastTag,
            tagDeleted = it.tagDeleted + (name to System.currentTimeMillis()))
    }.also { onTagsChanged?.invoke() }

    // ---- active session (survives process death) ----

    fun saveActive(a: ActiveSession?) {
        val e = prefs.edit()
        if (a == null) e.remove("active") else e.putString(
            "active", JSONObject()
                .put("start", a.start).put("endAt", a.endAt).put("plannedMin", a.plannedMin)
                .put("speciesId", a.speciesId).put("tag", a.tag).put("leftAt", a.leftAt ?: -1L).put("stopwatch", a.stopwatch).put("title", a.title)
                .put("pausedAt", a.pausedAt ?: -1L).put("pausedMs", a.pausedMs)
                .toString()
        )
        e.commit() // synchronous: this must survive the process being killed right after
    }

    fun loadActive(): ActiveSession? = runCatching {
        val o = JSONObject(prefs.getString("active", null) ?: return null)
        ActiveSession(
            o.getLong("start"), o.getLong("endAt"), o.getInt("plannedMin"), o.getInt("speciesId"),
            o.getString("tag"), o.getLong("leftAt").takeIf { it > 0 }, o.optBoolean("stopwatch"), o.optString("title"),
            o.optLong("pausedAt", -1L).takeIf { it > 0 }, o.optLong("pausedMs", 0L),
        )
    }.getOrNull()

    // ---- JSON ----

    private fun Session.toJson() = JSONObject()
        .put("id", id).put("start", start).put("end", end).put("plannedMin", plannedMin)
        .put("speciesId", speciesId).put("tag", tag).put("success", success).put("coins", coins).put("stopwatch", stopwatch).put("title", title)

    private fun parseSessions(s: String): List<Session> {
        val a = JSONArray(s)
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Session(
                o.getLong("id"), o.getLong("start"), o.getLong("end"), o.getInt("plannedMin"),
                o.getInt("speciesId"), o.getString("tag"), o.getBoolean("success"), o.getInt("coins"), o.optBoolean("stopwatch"),
                o.optString("title"),
            )
        }
    }

    private fun Settings.toJson() = JSONObject()
        .put("graceSeconds", graceSeconds).put("strictMode", strictMode)
        .put("allowList", JSONArray(allowList.toList())).put("blockList", JSONArray(blockList.toList()))
        .put("guardWindows", JSONArray(guardWindows.map {
            JSONObject().put("id", it.id).put("startMin", it.startMin).put("endMin", it.endMin)
                .put("days", it.days).put("enabled", it.enabled)
        }))
        .put("tags", JSONArray(tags)).put("lastMinutes", lastMinutes).put("lastSpecies", lastSpecies)
        .put("lastTag", lastTag).put("breakMinutes", breakMinutes).put("lastStopwatch", lastStopwatch).put("weatherOn", weatherOn)
        .put("tagColors", JSONObject().apply { tagColors.forEach { (k, v) -> put(k, v) } })
        .apply { forestTags?.let { put("forestTags", JSONArray(it.toList())) } }
        .apply { witherOnLeave?.let { put("witherOnLeave", it) } }
        .put("tagAdded", JSONObject().apply { tagAdded.forEach { (k, v) -> put(k, v) } })
        .put("tagDeleted", JSONObject().apply { tagDeleted.forEach { (k, v) -> put(k, v) } })
        .put("tagOrderAt", tagOrderAt)
        .put("updateCheck", updateCheck)

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    private fun parseSettings(s: String?): Settings {
        if (s == null) return Settings()
        val o = JSONObject(s)
        val d = Settings()
        val gw = o.optJSONArray("guardWindows") ?: JSONArray()
        return Settings(
            graceSeconds = o.optInt("graceSeconds", d.graceSeconds),
            strictMode = o.optBoolean("strictMode", d.strictMode),
            allowList = (o.optJSONArray("allowList") ?: JSONArray()).strings().toSet(),
            blockList = (o.optJSONArray("blockList") ?: JSONArray()).strings().toSet(),
            guardWindows = (0 until gw.length()).map {
                val w = gw.getJSONObject(it)
                GuardWindow(w.getLong("id"), w.getInt("startMin"), w.getInt("endMin"), w.getInt("days"), w.optBoolean("enabled", true))
            },
            tags = o.optJSONArray("tags")?.strings() ?: d.tags,
            lastMinutes = o.optInt("lastMinutes", d.lastMinutes),
            lastSpecies = o.optInt("lastSpecies", d.lastSpecies),
            lastTag = o.optString("lastTag", d.lastTag),
            breakMinutes = o.optInt("breakMinutes", d.breakMinutes),
            lastStopwatch = o.optBoolean("lastStopwatch", d.lastStopwatch),
            weatherOn = o.optBoolean("weatherOn", d.weatherOn),
            tagColors = o.optJSONObject("tagColors")?.let { tc -> tc.keys().asSequence().associateWith { tc.getLong(it) } } ?: d.tagColors,
            forestTags = o.optJSONArray("forestTags")?.strings()?.toSet(),
            witherOnLeave = if (o.has("witherOnLeave")) o.getBoolean("witherOnLeave") else null,
            tagAdded = o.optJSONObject("tagAdded")?.let { m -> m.keys().asSequence().associateWith { m.getLong(it) } } ?: emptyMap(),
            tagDeleted = o.optJSONObject("tagDeleted")?.let { m -> m.keys().asSequence().associateWith { m.getLong(it) } } ?: emptyMap(),
            tagOrderAt = o.optLong("tagOrderAt", 0L),
            updateCheck = o.optBoolean("updateCheck", d.updateCheck),
        )
    }
}
