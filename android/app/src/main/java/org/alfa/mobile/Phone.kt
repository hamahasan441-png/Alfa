package org.alfa.mobile

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import java.util.Locale

/** What the system says about this phone. Nothing here identifies it or its owner. */
internal fun facts(context: Context, l: Lang): List<Pair<String, String>> {
    val ram = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    val disk = StatFs(context.filesDir.path)
    fun gb(bytes: Long) = l.num("%.1f".format(Locale.ROOT, bytes / 1073741824.0))
    fun free(a: Long, b: Long) = l.of("${gb(a)} بەردەستە لە ${gb(b)} گێگابایت", "${gb(a)} of ${gb(b)} GB free")
    return listOf(
        l.of("بیرگە", "Memory") to free(ram.availMem, ram.totalMem),
        l.of("شوێنی هەڵگرتن", "Storage") to free(disk.availableBytes, disk.totalBytes),
        l.of("پرۆسێسەر", "Processor") to l.of("${l.num(Runtime.getRuntime().availableProcessors())} ناوک، ", "${Runtime.getRuntime().availableProcessors()} cores, ") + Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
        l.of("ئەندرۆید", "Android") to l.num(Build.VERSION.RELEASE)
    )
}
