package com.stillwood.focus.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.stillwood.focus.Notifs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A newer release on GitHub. */
data class Release(val version: String, val apkUrl: String, val size: Long, val notes: String)

sealed interface UpdatePhase {
    data object Idle : UpdatePhase
    data class Downloading(val progress: Float) : UpdatePhase
    data object Installing : UpdatePhase
    /** Android needs "Install unknown apps" allowed for Athenaeum first. */
    data object NeedsPermission : UpdatePhase
    data class Failed(val message: String) : UpdatePhase
}

/**
 * Checks GitHub for a newer release of the app, downloads its APK and hands it to Android's installer. Only the public
 * releases page is contacted, and nothing about you is sent. Android checks the update is signed with the same key as
 * the installed app, and so do we before installing.
 */
object Updater {
    private const val TAG = "Updater"
    private const val LATEST = "https://api.github.com/repos/mkk01001101/athenaeum/releases/latest"
    private const val CHECK_EVERY = 12 * 60 * 60_000L
    private const val LATER_FOR = 3 * 24 * 60 * 60_000L

    private val _available = MutableStateFlow<Release?>(null)
    /** The newer release, if there is one and you haven't put it off. */
    val available: StateFlow<Release?> = _available
    private val _phase = MutableStateFlow<UpdatePhase>(UpdatePhase.Idle)
    val phase: StateFlow<UpdatePhase> = _phase
    private val _lastResult = MutableStateFlow<String?>(null)
    /** What the last check found, for the Settings screen. */
    val lastResult: StateFlow<String?> = _lastResult

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("updater", Context.MODE_PRIVATE)

    fun installedVersion(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"

    /** "v1.10" > "1.9": compares the numbers in turn. */
    fun isNewer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        val a = parts(remote); val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Looks for a newer release. Without [force], at most every 12 hours, and a release put off with Later stays quiet for 3 days. */
    suspend fun check(ctx: Context, force: Boolean = false) {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        if (!force && now - p.getLong("lastCheck", 0) < CHECK_EVERY) {
            // still show a release found earlier, unless it was put off
            p.getString("found", null)?.let { restore(ctx, it) }
            return
        }
        val r = withContext(Dispatchers.IO) { runCatching { fetchLatest() } }
        p.edit().putLong("lastCheck", now).apply()
        val rel = r.getOrElse {
            _lastResult.value = "Couldn't reach GitHub. Check your connection and try again."
            return
        }
        val local = installedVersion(ctx)
        if (rel == null || !isNewer(rel.version, local)) {
            p.edit().remove("found").apply()
            _available.value = null
            _lastResult.value = "You have the latest version ($local)."
            return
        }
        p.edit().putString("found", JSONObject().put("v", rel.version).put("url", rel.apkUrl).put("size", rel.size).put("notes", rel.notes).toString()).apply()
        _lastResult.value = "Version ${rel.version.trimStart('v')} is available."
        if (force) p.edit().remove("later:${rel.version}").apply()
        restore(ctx, p.getString("found", null)!!)
    }

    private fun restore(ctx: Context, json: String) {
        val o = JSONObject(json)
        val rel = Release(o.getString("v"), o.getString("url"), o.optLong("size"), o.optString("notes"))
        if (!isNewer(rel.version, installedVersion(ctx))) { _available.value = null; return }
        val later = prefs(ctx).getLong("later:${rel.version}", 0)
        _available.value = if (System.currentTimeMillis() - later < LATER_FOR) null else rel
    }

    private fun fetchLatest(): Release? {
        val c = (URL(LATEST).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Athenaeum-app")
        }
        try {
            if (c.responseCode == 404) return null
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            val assets = o.optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) {
                    return Release(o.getString("tag_name"), a.getString("browser_download_url"), a.optLong("size"), o.optString("body"))
                }
            }
            return null
        } finally {
            c.disconnect()
        }
    }

    /** Put this release off for a few days. */
    fun later(ctx: Context) {
        val rel = _available.value ?: return
        prefs(ctx).edit().putLong("later:${rel.version}", System.currentTimeMillis()).apply()
        _available.value = null
        _phase.value = UpdatePhase.Idle
    }

    fun clearError() { if (_phase.value !is UpdatePhase.Downloading && _phase.value !is UpdatePhase.Installing) _phase.value = UpdatePhase.Idle }

    /** Opens Android's "Install unknown apps" page for Athenaeum. */
    fun openPermission(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Downloads [rel] and starts installing it. Android shows its own Install screen unless it lets the app update itself. */
    suspend fun install(ctx: Context, rel: Release) {
        try {
            installSteps(ctx, rel)
        } catch (e: kotlinx.coroutines.CancellationException) {
            Log.w(TAG, "update cancelled", e); _phase.value = UpdatePhase.Idle; throw e
        } catch (e: Throwable) {
            Log.e(TAG, "update failed", e)
            _phase.value = UpdatePhase.Failed("Something went wrong while updating (${e.javaClass.simpleName}: ${e.message}).")
        }
    }

    private suspend fun installSteps(ctx: Context, rel: Release) {
        if (!ctx.packageManager.canRequestPackageInstalls()) { _phase.value = UpdatePhase.NeedsPermission; return }
        _phase.value = UpdatePhase.Downloading(0f)
        val file = File(ctx.cacheDir, "update/athenaeum.apk")
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                val c = (URL(rel.apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000; readTimeout = 30_000
                    setRequestProperty("User-Agent", "Athenaeum-app")
                }
                try {
                    val total = c.contentLengthLong.takeIf { it > 0 } ?: rel.size
                    c.inputStream.use { input ->
                        file.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024); var done = 0L
                            while (true) {
                                val n = input.read(buf); if (n < 0) break
                                out.write(buf, 0, n); done += n
                                if (total > 0) _phase.value = UpdatePhase.Downloading((done.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                } finally {
                    c.disconnect()
                }
            }.isSuccess
        }
        Log.i(TAG, "downloaded ${file.length()} bytes, ok=$ok")
        if (!ok) { _phase.value = UpdatePhase.Failed("The download didn't finish. Check your connection and try again."); return }
        val problem = withContext(Dispatchers.IO) { problemWith(ctx, file) }
        Log.i(TAG, "checked download: ${problem ?: "fine"}")
        problem?.let { _phase.value = UpdatePhase.Failed(it); file.delete(); return }
        _phase.value = UpdatePhase.Installing
        val err = withContext(Dispatchers.IO) { runCatching { commit(ctx, file) }.exceptionOrNull() }
        Log.i(TAG, "handed to the installer, error=$err")
        if (err != null) _phase.value = UpdatePhase.Failed("Android couldn't start the update (${err.message}).")
    }

    /** Refuses a download that isn't this app, isn't newer, or is signed with a different key. */
    private fun problemWith(ctx: Context, file: File): String? {
        val pm = ctx.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val apk = pm.getPackageArchiveInfo(file.path, flags) ?: return "The downloaded file isn't a valid app."
        if (apk.packageName != ctx.packageName) return "The download isn't Athenaeum."
        val mine = pm.getPackageInfo(ctx.packageName, flags)
        if (apk.longVersionCode <= mine.longVersionCode) return "The download isn't newer than this version."
        val theirs = apk.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        val ours = mine.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        if (theirs == null || theirs != ours) {
            return "This copy of Athenaeum was installed from a test build, so Android won't update it from GitHub. " +
                "Install the release from GitHub once (after backing up), and updates work from then on."
        }
        return null
    }

    private fun commit(ctx: Context, file: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(file.length())
            // Android 12+: an app may update itself without asking again
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        prefs(ctx).edit().putBoolean("pending", true).apply()
        installer.openSession(id).use { s ->
            s.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                s.fsync(out)
            }
            val pi = PendingIntent.getBroadcast(
                ctx, id, Intent(ctx, InstallResultReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            s.commit(pi.intentSender)
        }
    }

    internal fun onResult(ctx: Context, intent: Intent) {
        Log.i(TAG, "installer status ${intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -99)}: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                _phase.value = UpdatePhase.Idle
            }
            PackageInstaller.STATUS_SUCCESS -> _phase.value = UpdatePhase.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> {   // you tapped Cancel
                prefs(ctx).edit().remove("pending").apply(); _phase.value = UpdatePhase.Idle
            }
            else -> _phase.value = UpdatePhase.Failed(
                "The update wasn't installed" + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { " ($it)." } ?: ".")
            )
        }
    }

    /** After an update installs, a notification to open the new version. */
    internal fun onUpdated(ctx: Context) {
        File(ctx.cacheDir, "update").deleteRecursively()
        val p = prefs(ctx)
        val ours = p.getBoolean("pending", false)   // only for updates started here, not other installs
        p.edit().remove("found").remove("pending").apply()
        if (!ours) return
        Notifs.createChannels(ctx)
        Notifs.alert(ctx, "Athenaeum updated", "Version ${installedVersion(ctx)} is installed. Tap to open it.")
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onResult(context, intent)
}

class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Updater.onUpdated(context)
    }
}
