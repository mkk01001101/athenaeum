package com.stillwood.focus.guard

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.stillwood.focus.Notifs
import com.stillwood.focus.R
import com.stillwood.focus.data.Store
import com.stillwood.focus.focus.AppWatcher

/**
 * Time Guard: during scheduled windows, sends you back to a gentle "not now" screen when you open a blocked app.
 * Requires usage access (to see the foreground app) and "display over other apps" (to open the block screen).
 */
class GuardService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastBlocked = 0L

    private val loop = object : Runnable {
        override fun run() {
            val s = Store.settings.value
            if (!shouldRun(this@GuardService)) {
                stopSelf()
                return
            }
            if (s.guardWindows.any { it.isActive() }) {
                val fg = AppWatcher.foreground(this@GuardService)
                val now = System.currentTimeMillis()
                if (fg != null && fg in s.blockList && now - lastBlocked > 1_500L) {
                    lastBlocked = now
                    startActivity(
                        Intent(this@GuardService, BlockActivity::class.java)
                            .putExtra(BlockActivity.EXTRA_PKG, fg)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    )
                }
            }
            handler.postDelayed(this, 1_000L)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = NotificationCompat.Builder(this, Notifs.CH_GUARD)
            .setSmallIcon(R.drawable.ic_leaf)
            .setContentTitle("Time Guard is watching your schedule")
            .setContentText("${Store.settings.value.blockList.size} apps blocked during your windows")
            .setOngoing(true)
            .setContentIntent(Notifs.openApp(this))
            .build()
        ServiceCompat.startForeground(
            this, Notifs.ID_GUARD, n,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        handler.removeCallbacks(loop)
        handler.post(loop)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun shouldRun(ctx: Context): Boolean {
            val s = Store.settings.value
            return s.blockList.isNotEmpty() && s.guardWindows.any { it.enabled } && AppWatcher.hasUsageAccess(ctx)
        }

        /** Start or stop the guard to match the current settings. */
        fun sync(ctx: Context) {
            val i = Intent(ctx, GuardService::class.java)
            if (shouldRun(ctx)) runCatching { ContextCompat.startForegroundService(ctx, i) }
            else ctx.stopService(i)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Store.init(context)
            GuardService.sync(context)
        }
    }
}
