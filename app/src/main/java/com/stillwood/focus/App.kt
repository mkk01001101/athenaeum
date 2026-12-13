package com.stillwood.focus

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.stillwood.focus.data.Store
import com.stillwood.focus.focus.FocusEngine
import com.stillwood.focus.guard.GuardService
import com.stillwood.focus.ui.MainActivity

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Notifs.createChannels(this)
        FocusEngine.restore(this)
        // achievements already reached before they paid coins are paid out now
        FocusEngine.announceAchievements(this)
        GuardService.sync(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = FocusEngine.onForeground(this@App)
            override fun onStop(owner: LifecycleOwner) = FocusEngine.onBackground(this@App)
        })
    }
}

object Notifs {
    const val CH_TIMER = "timer"
    const val CH_ALERT = "alert"
    const val CH_GUARD = "guard"
    const val ID_TIMER = 1
    const val ID_ALERT = 2
    const val ID_GUARD = 3

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_TIMER, "Focus timer", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALERT, "Plant alerts", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_GUARD, "Time Guard", NotificationManager.IMPORTANCE_MIN))
    }

    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun alert(ctx: Context, title: String, text: String) {
        val n = NotificationCompat.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_leaf)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx))
            .build()
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID_ALERT, n) }
    }

    fun cancelAlert(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(ID_ALERT)
}
