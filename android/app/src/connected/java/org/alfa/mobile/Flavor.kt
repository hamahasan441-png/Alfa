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

/** Keeps work alive while another app is open, and says when a chat is done or needs an answer. */
internal object Working {
    /** The app is on the screen, so nothing has to be announced. */
    @Volatile var visible = false
    @Volatile private var title = ""
    @Volatile private var chat = ""
    @Volatile private var count = 0

    /** left: how many chats still work. */
    fun set(app: Context, moment: Moment, left: Int, chat: String, title: String) {
        count = left
        val service = Intent(app, WorkService::class.java)
        if (moment == Moment.START) {
            this.title = title
            this.chat = chat
            // Sent from the screen, so a plain start is allowed, and a turn that ends at once may stop it before it shows.
            runCatching { app.startService(service) }
        } else {
            if (moment == Moment.DONE && left == 0) app.stopService(service)
            if (visible || Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            runCatching { app.getSystemService(NotificationManager::class.java).notify(chat, DONE, notice(app, moment, chat, title)) }
        }
    }

    fun ongoing(app: Context) = notice(app, Moment.START, chat, if (count > 1) Desk.of(app).lang.let { it.of("${it.num(count)} چات پێکەوە", "$count chats at once") } else title)

    private fun notice(app: Context, moment: Moment, chat: String, title: String): Notification {
        val done = moment != Moment.START
        val l = Desk.of(app).lang
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("work", l.of("کار لە پشتەوە", "Background work"), NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel("done", l.of("کار تەواو بوو", "Work finished"), NotificationManager.IMPORTANCE_DEFAULT))
        val back = PendingIntent.getActivity(app, chat.hashCode(), Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("chat", chat), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(app, if (done) "done" else "work").setSmallIcon(R.drawable.alfa).setColor(0xFF006B5C.toInt())
            .setContentTitle(when (moment) {
                Moment.START -> l.of("ئەلفا کار دەکات", "Alfa is working")
                Moment.WAITS -> l.of("ئەلفا چاوەڕێی وەڵامتە", "Alfa needs your answer")
                Moment.DONE -> l.of("ئەلفا لە کارەکە بووەوە", "Alfa has finished")
            })
            .setContentText(title).setContentIntent(back).setAutoCancel(done).setOngoing(!done).build()
    }
}

class WorkService : Service() {
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        runCatching { startForeground(DOING, Working.ongoing(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }.onFailure { stopSelf() }
        // A turn cannot be picked up again by the service alone.
        return START_NOT_STICKY
    }
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()
}
