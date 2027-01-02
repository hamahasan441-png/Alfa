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

internal fun currentBudget(context: Context, size: Long): Int {
    val ram = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(ram)
    return phoneBudget(ram.availMem, size, Runtime.getRuntime().availableProcessors(),
        context.getSystemService(PowerManager::class.java).isPowerSaveMode)
}

internal class PhoneRuntime(private val context: Context) {
    private val store = LocalModelStore(File(context.noBackupFilesDir, "local-model"))
    private val client = PhoneModelClient(context)
    private val memory = context.getSystemService(ActivityManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private fun ram() = ActivityManager.MemoryInfo().also { memory.getMemoryInfo(it) }

    fun brain(selection: PhoneSelection, lang: Lang): Brain {
        if (!PhoneModelClient.supported()) throw Trouble(Trouble.Kind.LOCAL)
        val model = runCatching { store.load() }.getOrNull()?.takeIf { it.sha == selection.sha }
            ?: throw Trouble(Trouble.Kind.LOCAL, lang.of("مۆدێلەکە دووبارە هەڵبژێرە.", "Select the imported model again."))
        val budget = currentBudget(context, model.size)
        val setup = ModelSetup(store.file(model).absolutePath, store.cache(model).absolutePath, selection.gpu)
        return LocalBrain(selection.label.removePrefix(LOCAL_PREFIX) + " · " + model.name, lang, budget) { q, halt ->
            store.using(model, halt) {
                halt.check()
                if (power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE)
                    throw Trouble(Trouble.Kind.LOCAL, lang.of("با مۆبایلەکەت سارد بێتەوە.", "Let the phone cool down before retrying."))
                if (ram().lowMemory)
                    throw Trouble(Trouble.Kind.LOCAL, lang.of("بیرگەی بەردەست کەمە.", "Android reports low memory. Close other apps and retry."))
                halt.closing(client::cancel) { client.ask(setup, q, {}, { halt.stopped }) }
            }
        }
    }
}
