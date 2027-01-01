package org.alfa.mobile

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import android.system.Os
import android.system.OsConstants
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/** Real measurements of this phone. They time the processor, memory and screen, not a model. */
internal class Measured(val cpu: Double, val memory: Double, val frames: Int) {
    val score = (min(1.0, cpu / 2) * 35 + min(1.0, memory / 20) * 50 + min(1.0, frames / 60.0) * 15).roundToInt()
    val advice = "پێشنیاری سەرەتایی: مۆدێلی " + (if (memory >= 12) "قووڵ و کۆدنووس" else if (memory >= 6) "کۆدنووس و بینەر" else "خێرا و سۆرانی") +
        ". خێرایی بیرگە زۆرترین کاریگەری لەسەر مۆدێلی زمان هەیە."
}

private const val SPAN = 350_000_000L
@Volatile private var sink = 0.0 // keeps the work from being optimised away

/** Billions of steps a second on one core. */
private fun processor(): Double {
    var x = 0.5
    var n = 0L
    val from = System.nanoTime()
    while (System.nanoTime() - from < SPAN) {
        repeat(200_000) { x = x * 1.0001 + 0.000001; if (x > 2) x -= 1.5 }
        n += 400_000
    }
    sink = x
    return n.toDouble() / (System.nanoTime() - from)
}

/** Gigabytes copied a second. */
private fun memory(): Double {
    val a = ByteArray(24 shl 20) { 7 }
    val b = ByteArray(a.size)
    a.copyInto(b)
    var n = 0L
    val from = System.nanoTime()
    while (System.nanoTime() - from < SPAN) { a.copyInto(b); n += a.size }
    sink += b[9]
    return n.toDouble() / (System.nanoTime() - from)
}

private suspend fun screen(): Int {
    val from = withFrameNanos { it }
    var now = from
    var n = 0
    while (now - from < 900_000_000L) { now = withFrameNanos { it }; n++ }
    return (n * 1e9 / (now - from)).roundToInt()
}

internal suspend fun measure(step: (Int) -> Unit): Measured {
    step(1)
    val cpu = withContext(Dispatchers.Default) { processor() }
    step(2)
    val memory = withContext(Dispatchers.Default) { memory() }
    step(3)
    return Measured(cpu, memory, screen())
}

/** What the system says about this phone. Nothing here identifies it or its owner. */
internal fun facts(context: Context): List<Pair<String, String>> {
    val ram = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    val disk = StatFs(context.filesDir.path)
    fun gb(bytes: Long) = fa("%.1f".format(java.util.Locale.ROOT, bytes / 1073741824.0))
    return listOf(
        "بیرگە" to "${gb(ram.availMem)} بەردەستە لە ${gb(ram.totalMem)} گێگابایت",
        "شوێنی هەڵگرتن" to "${gb(disk.availableBytes)} بەردەستە لە ${gb(disk.totalBytes)} گێگابایت",
        "پرۆسێسەر" to "${fa(java.lang.Runtime.getRuntime().availableProcessors())} ناوک، ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}",
        "ئەندرۆید" to "${fa(Build.VERSION.RELEASE)}، پەڕەی بیرگە ${fa(Os.sysconf(OsConstants._SC_PAGESIZE) / 1024)} کیلۆبایت"
    )
}
