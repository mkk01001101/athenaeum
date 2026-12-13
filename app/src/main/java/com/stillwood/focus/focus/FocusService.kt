package com.stillwood.focus.focus

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.stillwood.focus.Notifs
import com.stillwood.focus.R
import com.stillwood.focus.data.ActiveSession
import com.stillwood.focus.data.SpeciesCatalog
import com.stillwood.focus.data.liveStageFor

/**
 * Keeps the process alive during a session and drives [FocusEngine.tick]. Shows an ongoing notification with a ticking
 * clock, the plant at its current stage, a progress bar and a pause/resume button, requested as a Live Update so it
 * gets a status bar chip. Deliberately not a media session, so headphone buttons never reach the timer.
 */
class FocusService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var shownFor = ""
    private var artFor = ""
    private var art: Bitmap? = null

    private val loop = object : Runnable {
        override fun run() {
            FocusEngine.tick(this@FocusService)
            val st = FocusEngine.state.value
            if (st !is FocusState.Running) {
                stopSelf()
                return
            }
            refresh(st.a)
            handler.postDelayed(this, 1_000L)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> FocusEngine.pause()
            ACTION_RESUME -> resumeFromOutside()
        }
        val st = FocusEngine.state.value
        if (st !is FocusState.Running) {
            stopSelf()
            return START_NOT_STICKY
        }
        shownFor = ""
        refresh(st.a)
        handler.removeCallbacks(loop)
        handler.post(loop)
        return START_STICKY
    }

    /** Resuming from the lock screen or shade while you're outside the app counts as being away, as usual. */
    private fun resumeFromOutside() {
        FocusEngine.resume()
        val inApp = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (!inApp) FocusEngine.onBackground(this)
    }

    private fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }

    /** Rebuilds the notification when something it shows changes (the clock itself ticks on its own). */
    private fun refresh(a: ActiveSession) {
        val paused = a.pausedAt != null
        val sp = SpeciesCatalog.byId(a.speciesId)
        val stage = liveStageFor(a.elapsedMs() / 60_000f, if (a.stopwatch) null else a.plannedMin)
        val artKey = "${a.speciesId}_$stage"
        if (artKey != artFor) { art = artwork(a.speciesId, stage); artFor = artKey }
        val key = "${a.start}/${a.pausedAt}/${a.endAt}/$artKey/${a.elapsedMs() / 60_000L}"
        if (key == shownFor) return
        shownFor = key
        val detail = if (a.title.isNotBlank()) "${a.tag} · ${a.title}" else a.tag
        val toggle = PendingIntent.getService(
            this, 1, Intent(this, FocusService::class.java).setAction(if (paused) ACTION_RESUME else ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = Notification.Builder(this, Notifs.CH_TIMER)
            .setSmallIcon(R.drawable.ic_leaf)
            .setContentTitle(if (paused) "Paused at ${clock(if (a.stopwatch) a.elapsedMs() else a.remainingMs())}" else "Growing your ${sp.name}")
            .setContentText(detail)
            .setUsesChronometer(!paused)
            .setChronometerCountDown(!a.stopwatch)
            .setWhen(if (a.stopwatch) a.start + a.pausedMs else a.endAt)
            .setShowWhen(!paused)
            .apply { art?.let { setLargeIcon(Icon.createWithBitmap(it)) } }
            .addAction(Notification.Action.Builder(null as Icon?, if (paused) "Resume" else "Pause", toggle).build())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(if (a.stopwatch) Notification.CATEGORY_STOPWATCH else Notification.CATEGORY_PROGRESS)
            .setColor(0xFF7E5FCF.toInt())
            .setContentIntent(Notifs.openApp(this))
        if (Build.VERSION.SDK_INT >= 36) {
            val progress = if (a.stopwatch) (a.elapsedMs() / (3 * 3600_000f) * 1000).toInt()
            else (a.elapsedMs() / (a.plannedMin * 60_000f) * 1000).toInt()
            b.setStyle(
                Notification.ProgressStyle()
                    .setProgressSegments(listOf(Notification.ProgressStyle.Segment(1000).setColor(0xFF9B7FE0.toInt())))
                    .setProgress(progress.coerceIn(0, 1000))
            )
            b.setRequestPromotedOngoing(true)
            if (paused) b.setShortCriticalText("Paused")
        }
        ServiceCompat.startForeground(
            this, Notifs.ID_TIMER, b.build(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
    }

    /** The card's artwork: the plant at its current stage on a small lavender meadow with a soft disc under it. */
    private fun artwork(id: Int, stage: Int): Bitmap? = runCatching {
        val res = resources.getIdentifier("sp_${id}_${stage.coerceIn(1, 6)}", "drawable", packageName)
        val src = BitmapFactory.decodeResource(resources, res) ?: return null
        val side = 512
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, side.toFloat(), intArrayOf(0xFFC3B1EC.toInt(), 0xFFA690DE.toInt(), 0xFF9580D6.toInt()),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, side.toFloat(), side.toFloat(), p)
        val groundY = side * 0.78f
        p.shader = RadialGradient(side / 2f, groundY, side * 0.36f, intArrayOf(0x8C5E44AA.toInt(), 0x005E44AA), null, Shader.TileMode.CLAMP)
        c.save(); c.scale(1f, 0.4f, side / 2f, groundY); c.drawCircle(side / 2f, groundY, side * 0.36f, p); c.restore()
        p.shader = null
        val scale = minOf(side * 0.62f / src.width, side * 0.62f / src.height)
        val w = src.width * scale
        val h = src.height * scale
        c.drawBitmap(src, null, RectF((side - w) / 2, groundY - h * 0.95f, (side + w) / 2, groundY + h * 0.05f), Paint(Paint.FILTER_BITMAP_FLAG))
        out
    }.getOrNull()

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ACTION_PAUSE = "com.stillwood.focus.PAUSE"
        private const val ACTION_RESUME = "com.stillwood.focus.RESUME"

        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, FocusService::class.java)) }
        }
    }
}
