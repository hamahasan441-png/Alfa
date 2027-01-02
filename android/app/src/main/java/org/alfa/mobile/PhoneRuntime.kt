package org.alfa.mobile

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import com.fot.core.phonemodel.ModelSetup
import com.fot.core.phonemodel.PhoneModelClient
import java.io.File

internal data class PhoneSelection(val sha: String, val gpu: Boolean) {
    val label get() = LOCAL_PREFIX + if (gpu) "GPU" else "CPU"
}

/** Limits total model loads across all workers. The user's own token and goal limits still apply. */
internal fun phoneBudget(free: Long, size: Long, cores: Int, saving: Boolean): Int = when {
    saving || free < size + 768_000_000L || cores < 4 -> 6
    free < size + 2_000_000_000L || cores < 8 -> 12
    else -> 24
}

/** Helpers share this ceiling. Cooling down cannot refill an active turn. */
internal class PhoneAllowance(private var limit: Int) {
    private var used = 0

    @Synchronized fun take(current: Int) {
        limit = minOf(limit, current)
        if (used >= limit) throw Trouble(Trouble.Kind.LOCAL_LIMIT)
        used++
    }
}

internal data class PhoneLoad(
    val free: Long, val low: Boolean, val cores: Int, val saving: Boolean, val thermal: Int
) {
    val hot get() = thermal >= PowerManager.THERMAL_STATUS_SEVERE
    fun limit(size: Long) = when {
        low || hot -> 0
        thermal >= PowerManager.THERMAL_STATUS_MODERATE -> 6
        else -> phoneBudget(free, size, cores, saving)
    }

    fun available(lang: Lang): PhoneLoad {
        if (hot) throw Trouble(Trouble.Kind.LOCAL, lang.of("با مۆبایلەکەت سارد بێتەوە.", "Let the phone cool down before retrying."))
        if (low) throw Trouble(Trouble.Kind.LOCAL, lang.of("بیرگەی بەردەست کەمە.", "Android reports low memory. Close other apps and retry."))
        return this
    }
}

internal fun phoneLoad(context: Context): PhoneLoad {
    val ram = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(ram)
    val power = context.getSystemService(PowerManager::class.java)
    return PhoneLoad(ram.availMem, ram.lowMemory, Runtime.getRuntime().availableProcessors(),
        power.isPowerSaveMode, power.currentThermalStatus)
}

internal class PhoneRuntime(private val context: Context) {
    private val store = LocalModelStore(File(context.noBackupFilesDir, "local-model"))
    private val client = PhoneModelClient(context)

    fun brain(selection: PhoneSelection, lang: Lang): Brain {
        if (!PhoneModelClient.supported()) throw Trouble(Trouble.Kind.LOCAL)
        val model = runCatching { store.load() }.getOrNull()?.takeIf { it.sha == selection.sha }
            ?: throw Trouble(Trouble.Kind.LOCAL, lang.of("مۆدێلەکە دووبارە هەڵبژێرە.", "Select the imported model again."))
        fun limit() = phoneLoad(context).available(lang).limit(model.size)
        val setup = ModelSetup(store.file(model).absolutePath, store.cache(model).absolutePath, selection.gpu)
        return LocalBrain(selection.label.removePrefix(LOCAL_PREFIX) + " · " + model.name, lang, limit(), ::limit) { q, halt ->
            store.using(model, halt) {
                halt.check()
                // Another worker may have occupied the model since admission.
                phoneLoad(context).available(lang)
                halt.closing(client::cancel) { client.ask(setup, q, {}, { halt.stopped }) }
            }
        }
    }
}
