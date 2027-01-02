package org.alfa.mobile

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val CONNECTED = true

/** How the phone is connected, in the words of the model's tools. */
internal fun linked(app: Context): String {
    val manager = app.getSystemService(ConnectivityManager::class.java)
    val net = runCatching { manager.getNetworkCapabilities(manager.activeNetwork) }.getOrNull()
    return when { net == null -> "none"; net.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"; net.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"; else -> "another kind" }
}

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
        val manager = app.getSystemService(NotificationManager::class.java)
        // Nothing is begun again only to wait for the person: that happens when they come back.
        later(app, left > 0 && (moment != Moment.WAITS || left > 1))
        if (moment == Moment.START) {
            this.title = title
            this.chat = chat
            // Sent from the screen, so a plain start is allowed, and a turn that ends at once may stop it before it shows.
            runCatching { app.startService(service) }
        } else if (moment == Moment.ANSWERED) manager.cancel(chat, DONE)
        else {
            if (moment == Moment.DONE && left == 0) app.stopService(service)
            if (visible || Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            runCatching { manager.notify(chat, DONE, notice(app, moment, chat, title)) }
        }
    }

    /** When Android closes the app in the middle of work, it is started again once there is a connection. */
    private fun later(app: Context, on: Boolean) {
        val jobs = app.getSystemService(JobScheduler::class.java)
        if (!on) jobs.cancel(DOING)
        else if (jobs.getPendingJob(DOING) == null) runCatching { jobs.schedule(JobInfo.Builder(DOING, ComponentName(app, LaterService::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(60_000).build()) }.onFailure(Faults::note)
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
                else -> l.of("ئەلفا لە کارەکە بووەوە", "Alfa has finished")
            })
            .setContentText(title).setContentIntent(back).setAutoCancel(done).setOngoing(!done).apply {
                val permit = if (moment == Moment.WAITS) Desk.of(app).runs[chat]?.permits?.firstOrNull() else null
                question(l, permit)?.let { (say, simple) ->
                    setContentText(say.lineSequence().first()).setStyle(Notification.BigTextStyle().bigText(say)).setSubText(title)
                    fun answer(yes: Boolean) = Notification.Action.Builder(null as Icon?, if (yes) l.of("بەڵێ", "Yes") else l.of("نەخێر", "No"),
                        PendingIntent.getBroadcast(app, (permit!!.id + yes).hashCode(), Intent(app, AnswerReceiver::class.java).putExtra("chat", chat).putExtra("permit", permit.id).putExtra("yes", yes), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    ).apply { if (Build.VERSION.SDK_INT >= 31) setAuthenticationRequired(true) }.build()
                    if (simple) addAction(answer(true))
                    addAction(answer(false))
                }
            }.setVisibility(Notification.VISIBILITY_PRIVATE).build()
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

/** Yes or No, pressed on a notice. */
class AnswerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val chat = intent.getStringExtra("chat") ?: return
        // Android 12 asks for the unlocking by itself. Before that a Yes on a locked phone does nothing, and the question stays.
        if (intent.getBooleanExtra("yes", false) && context.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) return
        // After a restart of the app the question is asked anew: this one is about nothing any more.
        if (!Desk.of(context).answer(chat, intent.getStringExtra("permit").orEmpty(), intent.getBooleanExtra("yes", false))) context.getSystemService(NotificationManager::class.java).cancel(chat, DONE)
    }
}

/** Starting the app is enough: it finds what was cut off and goes on. This only keeps it awake meanwhile. */
class LaterService : JobService() {
    private var wait: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        val desk = Desk.of(this)
        wait = CoroutineScope(Dispatchers.Main.immediate).launch {
            while (!desk.loaded || desk.active) delay(1000)
            jobFinished(params, false)
        }
        return true
    }
    /** About ten minutes are given at a time. What is left goes on in the next. */
    override fun onStopJob(params: JobParameters): Boolean { wait?.cancel(); return Desk.of(this).active }
}
