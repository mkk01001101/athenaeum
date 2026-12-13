package com.stillwood.focus.focus

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings

/** Works out which app is in the foreground using usage-access events. Needs the user to grant usage access. */
object AppWatcher {
    private var lastQuery = 0L
    private var lastPkg: String? = null

    fun hasUsageAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun hasOverlay(ctx: Context) = Settings.canDrawOverlays(ctx)

    fun usageAccessIntent() = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
    fun overlayIntent(ctx: Context) =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))

    /** Package currently in front, or null if unknown (no permission). */
    @Synchronized
    fun foreground(ctx: Context): String? {
        if (!hasUsageAccess(ctx)) return null
        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val from = if (lastQuery == 0L || now - lastQuery > 3_600_000L) now - 3_600_000L else lastQuery - 2_000L
        val events = usm.queryEvents(from, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            @Suppress("DEPRECATION")
            val resumed = if (Build.VERSION.SDK_INT >= 29) e.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            else e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            if (resumed) lastPkg = e.packageName
        }
        lastQuery = now
        return lastPkg
    }

    /** Launchers and system UI count as "allowed" only via the allow list; our own app is always fine. */
    fun isOwn(ctx: Context, pkg: String?) = pkg == ctx.packageName
}
