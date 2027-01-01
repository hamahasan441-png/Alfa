package org.alfa.mobile

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.YearMonth
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** A file change or a delete that waits for the person. */
internal class Permit(val call: Part.Call, val about: String, val before: String?, private val reply: CompletableFuture<Boolean>) {
    fun answer(yes: Boolean) { reply.complete(yes) }
}

internal class Attached(val name: String, val text: String)

/**
 * The state of the app, above its screens: a turn goes on while the phone is
 * turned, another chat is read, or the screen is left. One turn runs at a time.
 * Everything here is read and changed on the main thread; work runs elsewhere.
 */
internal class Desk(
    private val root: File, private val prefs: SharedPreferences, val vault: Vault,
    val connected: Boolean = CONNECTED, private val brainOf: (Link) -> Brain = ::Wire,
    private val working: (Boolean, String) -> Unit = { _, _ -> }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val disk = Mutex()
    val chats = Chats(File(root, "chats"))
    val memories = Memories(File(root, "memory"))
    val projects = ProjectStore(root)

    var choices by mutableStateOf(Choices.read { prefs.getString(it, null) }); private set
    var heads by mutableStateOf<List<Head>>(emptyList()); private set
    var names by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var open by mutableStateOf(blank(DEFAULT_PROJECT.id)); private set
    var live by mutableStateOf<Talk?>(null); private set
    var permit by mutableStateOf<Permit?>(null); private set
    /** Waiting beside the message that is being written. */
    var files by mutableStateOf<List<Attached>>(emptyList())
    var photos by mutableStateOf<List<ByteArray>>(emptyList())
    /** The provider has a key, or needs none. */
    var ready by mutableStateOf(false); private set
    var loaded by mutableStateOf(false); private set
    private var halt: Halt? = null
    private var allowed = setOf<String>()

    val shown: Talk get() = live?.takeIf { it.id == open.id } ?: open
    val lang get() = choices.lang
    val month get() = prefs.getLong("used." + YearMonth.now(), 0)

    init {
        scope.launch {
            refresh()
            // Back to where the person was, if that chat still exists.
            prefs.getString("open", null)?.let { id -> withContext(Dispatchers.IO) { runCatching { chats.open(id) }.getOrNull() }?.let { if (open.turns.isEmpty() && open.draft.isEmpty()) open = it } }
            check()
            loaded = true
        }
    }

    private fun blank(project: String) = Talk(UUID.randomUUID().toString(), project, at = System.currentTimeMillis())

    suspend fun refresh() {
        val (h, n) = withContext(Dispatchers.IO) { chats.heads() to runCatching { projects.state().projects.associate { it.id to it.name } }.getOrDefault(emptyMap()) }
        heads = h; names = n
    }

    // ---- choices --------------------------------------------------------------

    fun choose(next: Choices) {
        choices = next
        prefs.edit().apply { next.write { k, v -> putString(k, v) } }.apply()
        scope.launch { check() }
    }

    private suspend fun check() { ready = withContext(Dispatchers.IO) { link() != null } }

    /** null when nothing is connected, or chats may not leave the phone. */
    private fun link(): Link? {
        if (!connected || choices.outside == Outside.NEVER) return null
        val p = provider(choices.provider) ?: return null
        val model = choices.model.ifBlank { return null }
        val key = vault.get(p.id)
        if (key == null && !p.own) return null
        val base = address(if (p.own) choices.server else p.base) ?: return null
        return Link(p, base, key.orEmpty(), model)
    }

    /** Tries a key by asking for the list of models. Nothing is kept unless that works. */
    suspend fun connect(p: Provider, key: String?, server: String): List<Offer> = withContext(Dispatchers.IO) {
        val base = address(if (p.own) server else p.base) ?: throw Trouble(Trouble.Kind.OTHER, "address")
        val secret = key?.trim() ?: vault.get(p.id).orEmpty()
        // A header cannot carry a line break, and no real key has a space.
        if (secret.any { it.isWhitespace() || it.code !in 33..126 } || (secret.isEmpty() && !p.own)) throw Trouble(Trouble.Kind.KEY)
        val offers = models(Link(p, base, secret, ""))
        if (offers.isEmpty()) throw Trouble(Trouble.Kind.MODEL)
        if (key != null && secret.isNotEmpty()) vault.put(p.id, secret)
        offers
    }

    fun disconnect(p: Provider) {
        scope.launch {
            withContext(Dispatchers.IO) { vault.remove(p.id) }
            choose(choices.copy(provider = if (choices.provider == p.id) "" else choices.provider, models = choices.models - p.id))
        }
    }

    // ---- chats ------------------------------------------------------------------

    fun new(project: String? = null) {
        keepDraft()
        scope.launch {
            val p = project ?: withContext(Dispatchers.IO) { runCatching { projects.state().active.id }.getOrDefault(DEFAULT_PROJECT.id) }
            show(blank(p))
        }
    }

    /** Moves a chat that has not begun into another project, with what is already written. */
    fun place(project: String) { if (open.turns.isEmpty()) open = open.copy(project = project) }

    fun go(id: String) {
        if (id == open.id) return
        keepDraft()
        scope.launch { (live?.takeIf { it.id == id } ?: withContext(Dispatchers.IO) { runCatching { chats.open(id) }.getOrNull() })?.let(::show) }
    }

    private fun show(talk: Talk) { files = emptyList(); photos = emptyList(); open = talk; prefs.edit().putString("open", talk.id).apply() }

    fun draft(text: String) { open = open.copy(draft = text); live?.let { if (it.id == open.id) live = it.copy(draft = text) } }

    /** An unsent message waits in its chat. An empty new chat leaves no trace. */
    fun keepDraft() { val now = shown; if (now.turns.isNotEmpty()) store { chats.change(now.id) { it.copy(draft = now.draft) } } }

    private fun store(then: () -> Unit = {}, work: () -> Unit): Job = scope.launch {
        disk.withLock { withContext(Dispatchers.IO) { runCatching(work) } }
        refresh()
        then()
    }

    private fun edit(id: String, change: (Talk) -> Talk) {
        if (open.id == id) open = change(open)
        live?.let { if (it.id == id) live = change(it) }
        store { chats.change(id, change) }
    }
    fun rename(id: String, title: String) = edit(id) { it.copy(title = title.trim().take(80).ifBlank { it.title }, named = true) }
    fun pin(id: String, on: Boolean) = edit(id) { it.copy(pinned = on) }

    fun delete(id: String) {
        if (live?.id == id) stop()
        val last = live?.takeIf { it.id == id } != null
        if (open.id == id) show(blank(open.project))
        scope.launch {
            if (last) turn?.join()
            store { chats.delete(id) }
        }
    }
    fun clear() {
        stop()
        show(blank(open.project))
        scope.launch { turn?.join(); store { chats.clear() } }
    }

    // ---- a turn -----------------------------------------------------------------

    private var turn: Job? = null
    /** The chat waits for a yes before its first words go to a provider. */
    var consent by mutableStateOf<(() -> Unit)?>(null); private set
    fun agree(yes: Boolean) { val go = consent; consent = null; if (yes) { allowed = allowed + open.id; go?.invoke() } }

    /** sample: run the built-in sample instead of a model. replace: answer the last message again. */
    fun send(text: String, files: List<Attached> = this.files, pictures: List<ByteArray> = photos, mode: Mode = choices.mode, sample: Boolean = false, replace: Boolean = false) {
        val ask = text.trim().take(ASK_LIMIT)
        if (live != null || ask.isEmpty() && files.isEmpty() && pictures.isEmpty() && !replace) return
        if (!sample && choices.outside == Outside.ASK && open.id !in allowed) { consent = { send(text, files, pictures, mode, false, replace) }; return }
        this.files = emptyList()
        photos = emptyList()
        val stop = Halt()
        halt = stop
        val now = System.currentTimeMillis()
        val old = open
        val last = old.turns.lastOrNull().takeIf { replace }
        val before = if (last != null) old.turns.dropLast(1) else old.turns
        val level = choices.level
        val first = Turn(UUID.randomUUID().toString(), ask, now, mode, level, "", files = files.map { it.name } + last?.files.orEmpty(), pictures = last?.pictures.orEmpty(),
            // What the first try changed can still be undone after the second.
            changes = last?.changes?.filter { !it.undone }.orEmpty(), sample = sample)
        // Earlier messages are read from the running chat: a file of theirs may have been put back meanwhile.
        fun talk(t: Turn) = (live ?: old).let { it.copy(turns = (live?.turns?.dropLast(1) ?: before) + t, at = now, draft = "", title = it.title.ifBlank { titleOf(ask.ifEmpty { files.firstOrNull()?.name ?: lang.of("وێنە", "Picture") }) }) }
        open = open.copy(draft = "")
        live = talk(first)
        prefs.edit().putString("open", old.id).apply()
        if (choices.background && !sample) working(true, live!!.title)
        val chosen = choices
        turn = scope.launch {
            val done = withContext(Dispatchers.IO) {
                fun update(t: Turn) { scope.launch { if (halt === stop) live = live?.let { it.copy(turns = it.turns.dropLast(1) + t) } } }
                var start = first
                try {
                    val brain = if (sample) Demo(chosen.lang) else brainOf(link() ?: throw Trouble(Trouble.Kind.KEY))
                    start = first.copy(model = brain.name, pictures = first.pictures + pictures.map(chats::keep))
                    disk.withLock { chats.save(talk(start)) }
                    val project = projects.find(old.project)
                    val web = if (chosen.web && !sample) PublicWeb(stop) else null
                    val box = Toolbox(projects.library(project), memories, project.id, web)
                    // A message sent again keeps exactly what the model was given the first time.
                    val input = last?.notes?.firstOrNull { !it.mine }?.parts?.filter { it is Part.Picture || it is Part.Text && it.text.startsWith(FILE) }.orEmpty() +
                        files.map { Part.Text("$FILE${it.name}\n${it.text}") } + (start.pictures - first.pictures.toSet()).map { Part.Picture(it) } + Part.Text(ask.ifEmpty { "(See what is attached.)" })
                    val guide = Guide(chosen.lang, if (project == DEFAULT_PROJECT) "" else project.name, chosen.instructions, memories.all(project.id))
                    var saved = System.nanoTime()
                    val agent = Agent(brain, box, gate(chosen, box, projects.library(project), sample), guide, { name -> runCatching { chats.picture(name).readBytes() }.getOrNull() }) { t ->
                        update(t)
                        // Little is lost if the system closes the app during long work.
                        if (System.nanoTime() - saved > 4_000_000_000L) { saved = System.nanoTime(); runCatching { chats.save(talk(t)) } }
                    }
                    agent.run(start, before, input, stop)
                } catch (e: Trouble) { start.copy(end = End.FAILED, trouble = e)
                } catch (e: Exception) { start.copy(end = End.FAILED, trouble = Trouble(Trouble.Kind.OTHER, e.javaClass.simpleName)) }
            }
            val end = talk(done).copy(draft = shown.takeIf { it.id == old.id }?.draft.orEmpty())
            disk.withLock { withContext(Dispatchers.IO) { runCatching { chats.save(end) } } }
            if (open.id == old.id) open = end
            live = null
            halt = null
            permit = null
            if (chosen.background && !sample) working(false, end.title)
            refresh()
        }
    }

    fun stop() { halt?.stop(); permit?.answer(false); permit = null }

    /** Answers the last message again, in the mode and level chosen now. */
    fun again(mode: Mode = choices.mode) { val t = shown.turns.lastOrNull() ?: return; send(t.ask, emptyList(), emptyList(), mode, t.sample, replace = true) }

    /** A copy of the chat up to before one message, to go another way without losing the first. */
    fun branch(turn: Turn) {
        val from = shown
        val at = from.turns.indexOfFirst { it.id == turn.id }
        if (at < 0) return
        if (at == 0) { scope.launch { show(blank(from.project).copy(draft = turn.ask)) }; return }
        // Pictures belong to one chat's files, so the copy keeps only the words.
        val copy = blank(from.project).copy(title = from.title, draft = turn.ask, turns = from.turns.take(at).map { it.copy(pictures = emptyList(), notes = it.notes.map { n -> n.copy(parts = n.parts.filter { p -> p !is Part.Picture }) }) })
        store(then = { show(copy) }) { chats.save(copy) }
    }

    private fun gate(c: Choices, box: Toolbox, library: Library, sample: Boolean) = object : Gate {
        override fun allow(call: Part.Call, about: String, halt: Halt): Boolean {
            if (call.name == Toolbox.REMEMBER.name || c.ask == Ask.NEVER || c.ask == Ask.DELETE && call.name != Toolbox.DELETE.name) return true
            val reply = CompletableFuture<Boolean>()
            val before = runCatching { library.at(about)?.let(library::open) }.getOrNull()
            scope.launch { permit = Permit(call, about, before, reply) }
            try {
                while (true) { halt.check(); try { return reply.get(200, TimeUnit.MILLISECONDS) } catch (_: TimeoutException) { } }
            } finally { scope.launch { permit = null } }
        }
        override fun spend(used: Used) {
            if (sample) return
            val key = "used." + YearMonth.now()
            val now = prefs.getLong(key, 0) + used.all
            if (used.all > 0) prefs.edit().putLong(key, now).apply()
            else if (c.limit > 0 && now >= c.limit * 1_000_000L) throw Trouble(Trouble.Kind.LIMIT)
        }
    }

    // ---- files a turn changed -----------------------------------------------------

    /** Puts one file back. False when it has been changed since, and then nothing is touched. */
    suspend fun undo(talk: Talk, turn: Turn, change: Change): Boolean {
        val ok = withContext(Dispatchers.IO) { runCatching { undo(projects.library(projects.find(talk.project)), change) }.getOrDefault(false) }
        if (ok) edit(talk.id) { t -> t.copy(turns = t.turns.map { x -> if (x.id != turn.id) x else x.copy(changes = x.changes.map { if (it == change) it.copy(undone = true) else it }) }) }
        return ok
    }

    companion object {
        const val FILE = "Attached file: "
        @Volatile private var one: Desk? = null
        fun of(context: Context): Desk = one ?: synchronized(this) {
            one ?: context.applicationContext.let { app ->
                Desk(app.noBackupFilesDir, app.getSharedPreferences("choices", Context.MODE_PRIVATE), Keystore(app), working = { on, title -> Working.set(app, on, title) })
            }.also { one = it }
        }
    }
}

internal const val ASK_LIMIT = 20_000

internal fun undo(library: Library, change: Change): Boolean {
    val entry = library.at(change.path)
    val now = entry?.let { library.open(it) }
    if (now != change.after) return false
    if (change.before == null) library.remove(entry!!) else library.put(change.path, change.before)
    return true
}
