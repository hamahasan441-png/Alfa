package dev.alfa.prime.core

/** What the app measured on the phone it is running on. Nothing is looked up by name. */
data class Device(
    val totalRam: Long, val availableRam: Long, val lowRamThreshold: Long, val lowRamDevice: Boolean, val lowMemoryNow: Boolean,
    val coreMaxKHz: List<Long>, val abis: List<String>, val pageSize: Long, val freeStorage: Long,
    val thermal: Int = 0, val batteryPercent: Int = 100, val charging: Boolean = false, val powerSave: Boolean = false,
    val model: String = "", val soc: String = "", val sdk: Int = 0,
)

/** How a model will be run here, or why it will not. [refusal] is a code; [notes] say what was reduced. */
data class RunPlan(val context: Int, val threads: Int, val batch: Int, val needBytes: Long, val roomBytes: Long, val refusal: String? = null, val notes: List<String> = emptyList())

/**
 * Turns the measurements into settings. Everything is an estimate until the
 * phone has run the model once: [measuredPeak] replaces the guess afterwards.
 */
object Fit {
    private const val MB = 1024L * 1024
    /** Android reports thermal status 0..6; from "severe" on, no new work starts. */
    const val THERMAL_MODERATE = 2
    const val THERMAL_SEVERE = 3

    /** The cores worth using: the fast ones, leaving one for the screen. */
    fun threads(d: Device): Int {
        val khz = d.coreMaxKHz.filter { it > 0 }
        if (khz.isEmpty()) return 2
        val top = khz.max()
        val fast = khz.count { it >= top * 6 / 10 }
        return minOf(fast, khz.size - 1, 6).coerceAtLeast(1)
    }

    /** Memory a model may take now: what is free, less what Android needs before
     *  it starts closing apps, less room for this app's own screens. */
    fun room(d: Device): Long = minOf(d.availableRam - d.lowRamThreshold, d.totalRam * 6 / 10) - 200 * MB

    fun need(g: GgufInfo, context: Int, batch: Int): Long =
        g.tensorBytes + g.kvBytesPerToken * context + batch * g.embedding * 4 * 6 + 120 * MB + g.tensorBytes / 50

    fun plan(g: GgufInfo, d: Device, measuredPeak: Pair<Int, Long>? = null): RunPlan {
        val notes = ArrayList<String>()
        var threads = threads(d)
        val batch = if (d.lowRamDevice || d.totalRam < 4096 * MB) 128 else 256
        val room = room(d)
        fun refuse(code: String, need: Long = 0) = RunPlan(0, threads, batch, need, room, code, notes)
        if ("arm64-v8a" !in d.abis && "x86_64" !in d.abis) return refuse("ABI")
        if (d.thermal >= THERMAL_SEVERE) return refuse("TOO_HOT")
        if (d.lowMemoryNow) return refuse("LOW_MEMORY")
        if (!d.charging && d.batteryPercent <= 5) return refuse("BATTERY")
        if (d.thermal >= THERMAL_MODERATE) { threads = maxOf(1, threads / 2); notes += "WARM" }
        if (d.powerSave || (!d.charging && d.batteryPercent <= 15)) { threads = maxOf(1, threads / 2); notes += "POWER" }
        fun cost(c: Int): Long = measuredPeak?.let { (at, peak) -> peak + g.kvBytesPerToken * (c - at) + 100 * MB } ?: need(g, c, batch)
        val wanted = listOf(8192, 6144, 4096, 3072, 2048).filter { it <= g.contextTrain }
        if (wanted.isEmpty()) return refuse("CONTEXT_TOO_SMALL")
        // below 2048 the page and its repair no longer fit: say no instead
        val c = wanted.firstOrNull { cost(it) <= room } ?: return refuse("NOT_ENOUGH_MEMORY", cost(wanted.last()))
        if (c < wanted.first()) notes += "SHORTER_CONTEXT"
        return RunPlan(c, threads, batch, cost(c), room, null, notes)
    }

    /** Enough space for the copy, and as much again that Android wants to keep free. */
    fun canImport(size: Long, d: Device): Boolean = d.freeStorage - size >= maxOf(500 * MB, size / 10)

    /** The largest file worth importing on this phone, to say before a download. */
    fun largestModel(d: Device): Long = ((minOf(d.totalRam * 6 / 10, d.totalRam - d.lowRamThreshold - 900 * MB) - 200 * MB - 420 * MB) * 100 / 102).coerceAtLeast(0)
}
