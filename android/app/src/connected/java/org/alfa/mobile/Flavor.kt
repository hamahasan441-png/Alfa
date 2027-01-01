package org.alfa.mobile

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build

internal const val CONNECTED = true

private const val DOING = 1
private const val DONE = 2

/** Keeps a long turn alive while another app is open, and says when it is done. */
internal object Working {
    /** The app is on the screen, so nothing has to be announced. */
    @Volatile var visible = false
    @Volatile var title = ""

    fun set(app: Context, on: Boolean, title: String) {
        this.title = title
        val service = Intent(app, WorkService::class.java)
        if (on) {
            // Sent from the screen, so a plain start is allowed, and a turn that ends at once may stop it before it shows.
            runCatching { app.startService(service) }
        } else {
            app.stopService(service)
            if (visible || Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            runCatching { app.getSystemService(NotificationManager::class.java).notify(DONE, notice(app, done = true)) }
        }
    }

    fun notice(app: Context, done: Boolean): Notification {
        val l = Desk.of(app).lang
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("work", l.of("کار لە پشتەوە", "Background work"), NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel("done", l.of("کار تەواو بوو", "Work finished"), NotificationManager.IMPORTANCE_DEFAULT))
        val back = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(app, if (done) "done" else "work").setSmallIcon(R.drawable.alfa).setColor(0xFF006B5C.toInt())
            .setContentTitle(if (done) l.of("ئەلفا لە کارەکە بووەوە", "Alfa has finished") else l.of("ئەلفا کار دەکات", "Alfa is working"))
            .setContentText(title).setContentIntent(back).setAutoCancel(done).setOngoing(!done).build()
    }
}

class WorkService : Service() {
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        runCatching { startForeground(DOING, Working.notice(this, done = false), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }.onFailure { stopSelf() }
        // A turn cannot be picked up again by the service alone.
        return START_NOT_STICKY
    }
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()
}
