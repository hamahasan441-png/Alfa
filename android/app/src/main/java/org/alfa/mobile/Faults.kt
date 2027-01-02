package org.alfa.mobile

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.time.Instant

/**
 * What went wrong inside the app: kinds of errors and the places in its code, and never
 * their messages, which could hold a person's words. It stays on the phone until they share it.
 */
internal object Faults {
    @Volatile private var file: File? = null
    private const val MOST = 40_000

    fun watch(context: Context, to: File) {
        if (file != null) return
        file = to
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e -> note(e, true); before?.uncaughtException(thread, e) }
        version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    private var version = ""

    fun note(e: Throwable, closed: Boolean = false) {
        val to = file ?: return
        runCatching { synchronized(this) { to.parentFile?.mkdirs(); to.writeText((to.takeIf { it.isFile }?.readText().orEmpty() + describe(e, closed)).takeLast(MOST)) } }
    }

    internal fun describe(e: Throwable, closed: Boolean) = buildString {
        append("\n").append(Instant.now().toString().substringBefore('.').removeSuffix("Z")).append("Z · ").append(version).append(if (closed) " · the app closed" else "").append("\n")
        var at: Throwable? = e
        repeat(4) {
            val x = at ?: return@repeat
            append(if (it == 0) "" else "from ").append(x.javaClass.name).append("\n")
            x.stackTrace.take(if (it == 0) 24 else 8).forEach { f -> append("  ").append(f.className).append(".").append(f.methodName).append(":").append(f.lineNumber).append("\n") }
            at = x.cause.takeIf { c -> c !== x }
        }
    }

    /** All of it, with what Android says about why the app was last closed. null: nothing went wrong. */
    fun read(context: Context): String? {
        val own = synchronized(this) { file?.takeIf { it.isFile }?.readText()?.trim().orEmpty() }
        val ends = if (Build.VERSION.SDK_INT < 30) emptyList() else runCatching {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10).mapNotNull { i ->
                REASONS[i.reason]?.let { Instant.ofEpochMilli(i.timestamp).toString().substringBefore('.').removeSuffix("Z") + "Z · $it" }
            }
        }.getOrDefault(emptyList())
        if (own.isEmpty() && ends.isEmpty()) return null
        return "Alfa $version · Android ${Build.VERSION.RELEASE} · ${Build.MODEL}\n" + (if (ends.isEmpty()) "" else "\nAndroid closed the app:\n" + ends.joinToString("\n") + "\n") + (if (own.isEmpty()) "" else "\n$own")
    }
    fun clear() = synchronized(this) { file?.delete() }

    private val REASONS = if (Build.VERSION.SDK_INT < 30) emptyMap() else mapOf(
        ApplicationExitInfo.REASON_CRASH to "an error in the app", ApplicationExitInfo.REASON_CRASH_NATIVE to "an error below the app",
        ApplicationExitInfo.REASON_ANR to "it did not answer", ApplicationExitInfo.REASON_LOW_MEMORY to "the phone needed the memory",
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE to "it used too much", ApplicationExitInfo.REASON_INITIALIZATION_FAILURE to "it could not start"
    )
}
