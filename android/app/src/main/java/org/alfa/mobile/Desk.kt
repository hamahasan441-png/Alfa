package org.alfa.mobile

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.time.YearMonth
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** A file change or a delete that waits for the person. */
/** far: the tool of a server that is asked for, and always: the person no longer wants to be asked about it. */
internal class Permit(val call: Part.Call, val about: String, val before: String?, private val reply: CompletableFuture<Boolean>, val far: Far? = null, val offer: Gain? = null,
    /** A picture that would cost money, and the pictures that would be sent for it. */
    val quote: Quote? = null, /** It may have been done already, just before the app was closed. */ val twice: Boolean = false,
    /** What would be done with the phone, and the permissions that Android itself asks for first. */
    val deed: Deed? = null, val lacks: List<String> = emptyList(), val always: () -> Unit = {}) {
    val id: String = UUID.randomUUID().toString()
    fun answer(yes: Boolean) { reply.complete(yes) }
}

internal class Attached(val name: String, val text: String)

/** A chat at work. Several helpers may wait for the person at once; they are answered one by one. */
internal class Run(talk: Talk) {
    val halt = Halt()
    var talk by mutableStateOf(talk)
    var permits by mutableStateOf<List<Permit>>(emptyList())
    var job: Job? = null
}

/** What the phone is told while chats work: one began, one needs the person, one got its answer, one ended. */
internal enum class Moment { START, WAITS, ANSWERED, DONE }

/** A repository chat as it stands: its branch, what GitHub does not have yet, and how the checks are going. */
internal data class Standing(
    val work: Work, val pending: List<Change>, val pull: Pull? = null, val checks: List<Check>? = null, val closed: List<String> = emptyList(),
    /** The branch on GitHub has commits that this chat does not know. */
    val behind: Boolean = false
) {
    val red get() = checks.orEmpty().any { it.good == false }
    val waiting get() = checks.orEmpty().any { it.good == null }
    val green get() = !checks.isNullOrEmpty() && !red && !waiting
}
/** Following a pull request until its checks pass. how null: still going. */
internal data class Follow(val round: Int = 0, val how: How? = null) { enum class How { GREEN, TIRED, LATE, GUARDED, NOTHING, MOVED, UNCHECKED, FAILED, STOPPED } }

/**
 * The state of the app, above its screens: work goes on while the phone is turned,
 * another chat is read, or the screen is left. Each chat runs on its own, a few at once.
 * Everything here is read and changed on the main thread; work runs elsewhere.
 */
internal class Desk(
    private val root: File, private val prefs: SharedPreferences, val vault: Vault,
    val connected: Boolean = CONNECTED, private val brainOf: (Link) -> Brain = ::Wire,
    val hub: GitHub = GitHub(vault), private val pause: Long = 30_000, val lab: Lab? = null,
    private val working: (Moment, Int, Talk) -> Unit = { _, _, _ -> }, private val notes: SharedPreferences? = null,
    /** The tasks of the trial, as the app's own file has them. */
    private val questions: () -> String = { "[]" },
    /** The skills that came with the app: folder name to SKILL.md. */
    private val shipped: () -> Map<String, String> = { emptyMap() },
    private val talkTo: (Gatepass) -> Mcp = { Mcp(it, ::jpeg) },
    private val registry: Registry = Registry(),
    val studio: Darkroom = Darkroom(), private val painterOf: (Link) -> Painter = ::Painter,
    /** How long a chat waits for a connection or a busy provider. */
    private val rest: Rest = PATIENT,
    /** Draws pages, and the app's own programs for PDF and Word. */
    press: Press? = null, asset: (String) -> String = { throw java.io.IOException(it) },
    /** What Alfa does with the phone around it. phone is the model that runs on it. */
    private val hand: Phone? = null,
    private val phoneBrain: (PhoneSelection, Lang) -> Brain = { _, _ -> throw Trouble(Trouble.Kind.LOCAL) },
    /** The models that the person imported. */
    private val phoneModels: () -> List<LocalModel> = { emptyList() },
    private val offersOf: (Link) -> List<Offer> = { models(it) },
    /** Public prices. Nothing can be bought there. */
    dealer: org.alfa.mobile.trading.Exchange? = null,
    /** Draws the diagrams and formulas of an answer. null: they stay text. */
    val pen: Pen? = null
) {
    /** What was tried as a strategy, and the accounts with pretend money. */
    val floor = File(root, "candles").let { old -> org.alfa.mobile.trading.Floor(File(root, "bench"), dealer ?: org.alfa.mobile.trading.Exchange(old)) }
    private val backup = Backup(root)
    // A restore that was cut off is finished before anything is read.
    init { runCatching { backup.mend(::settle) } }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val disk = Mutex()
    val chats = Chats(File(root, "chats"))
    val memories = Memories(File(root, "memory"))
    val projects = ProjectStore(root)
    val repos = Repos(File(root, "repos"), projects.papers)
    private val office = if (lab != null && press != null) Office(projects.papers, lab, press, asset) else null
    /** How the screen shows files that are not text. */
    val reading = Reading(projects.papers, { mark, halt -> checkNotNull(office).word(mark, 1, 200_000, halt).first.list("text").joinToString("\n\n") { it.asJsonObject.get("text").asString } }, { mark, halt -> office?.face(mark, halt) ?: mark })
    private val saved = Flows(File(root, "flows/own.json"))
    private val ways = Skills(File(root, "skills"), shipped)
    private val far = Servers(File(root, "servers/list.json"))
    private val marks = Exams(File(root, "exams/list.json"))

    var choices by mutableStateOf(Choices.read { prefs.getString(it, null) }); private set
    var heads by mutableStateOf<List<Head>>(emptyList()); private set
    var names by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var open by mutableStateOf(blank(DEFAULT_PROJECT.id)); private set
    var runs by mutableStateOf<Map<String, Run>>(emptyMap()); private set
    /** Finished while the person was reading something else. */
    var fresh by mutableStateOf<Set<String>>(emptySet()); private set
    var repoList by mutableStateOf<List<Repo>>(emptyList()); private set
    /** The branch a chat that has not begun will start from. */
    var bases by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var standing by mutableStateOf<Map<String, Standing>>(emptyMap()); private set
    var follows by mutableStateOf<Map<String, Follow>>(emptyMap()); private set
    /** Chats in which the person has switched on Ultra. It costs more, so a new chat begins without it. */
    var ultra by mutableStateOf<Set<String>>(emptySet()); private set
    var flows by mutableStateOf<List<Flow>>(emptyList()); private set
    /** Who is signed in to GitHub, or null. */
    var account by mutableStateOf<Badge?>(null); private set
    /** Waiting beside the message that is being written. */
    var files by mutableStateOf<List<Attached>>(emptyList())
    var photos by mutableStateOf<List<ByteArray>>(emptyList())
    /** The saved workflow that the next message goes through. */
    var flow by mutableStateOf<Flow?>(null)
    /** A skill that the person chose for the next message. */
    var skill by mutableStateOf<Skill?>(null)
    var skills by mutableStateOf<List<Skill>>(emptyList()); private set
    var servers by mutableStateOf<List<Server>>(emptyList()); private set
    private var providerReady by mutableStateOf(false)
    // Device-specific, excluded from portable choices and backups. Never fall back to a provider.
    var phone by mutableStateOf(prefs.getString("local.sha", null)?.let {
        PhoneSelection(it, prefs.getBoolean("local.gpu", false), prefs.getString("local.name", null).orEmpty())
    }); private set
    val local get() = phone != null
    val ready get() = local || providerReady
    val modelLabel get() = phone?.label ?: choices.model
    /** The models on the phone. */
    var models by mutableStateOf<List<LocalModel>>(emptyList()); private set
    fun know(all: List<LocalModel>) { models = all }
    /** Who answers together with the model of the chat. While that one is on the phone, nobody who is not. */
    val together get() = choices.together.filter { k ->
        val near = phoneSelection(k)
        if (near != null) near.sha != phone?.sha && models.any { it.sha == near.sha } else !local && connected && k != "${choices.provider}|${choices.model}"
    }
    /** Lets one more model answer, or one fewer. */
    fun together(key: String) {
        val now = choices.together
        if (key !in now && together.size >= TOGETHER) return
        // Chats that were allowed to leave for one provider were not allowed to leave for another.
        if (key !in now && phoneSelection(key) == null) allowed = emptySet()
        // What cannot answer now makes room.
        choose(choices.copy(together = if (key in now) now - key else (together + key)))
    }
    /** Where the words of a chat go. */
    val goes get() = (listOfNotNull(provider(choices.provider)) + together.mapNotNull { provider(it.substringBefore('|')) }).distinct()
    private fun voices(c: Choices, keys: List<String>) = keys.map { k ->
        val near = phoneSelection(k)
        if (near != null) Voice(near.name.ifEmpty { near.label }, true) { phoneBrain(near, c.lang) }
        else Voice(k.substringAfter('|').substringAfterLast('/'), false) { brainOf(provider(k.substringBefore('|'))?.let { link(it, k.substringAfter('|')) } ?: throw Trouble(Trouble.Kind.KEY)) }
    }
    fun selectPhone(selection: PhoneSelection?) {
        consent = null
        allowed = emptySet()
        // An existing GitHub watcher must not publish work from a new local turn.
        if (selection != null) following.keys.toList().forEach(::unfollow)
        prefs.edit().putString("local.sha", selection?.sha).putBoolean("local.gpu", selection?.gpu == true).putString("local.name", selection?.name).apply()
        phone = selection
    }
    var loaded by mutableStateOf(false); private set
    private var allowed = setOf<String>()

    val shown: Talk get() = runs[open.id]?.talk ?: open
    val permit: Permit? get() = runs[open.id]?.permits?.firstOrNull()
    fun busy(id: String) = id in runs
    /** Something goes on without the person. */
    val active get() = runs.values.any { it.permits.isEmpty() }
    /** As many chats work as may work at once. */
    val full get() = runs.size >= RUNS
    fun repo(project: String) = repoList.find { it.id == project }
    val lang get() = choices.lang
    val month get() = prefs.getLong("used." + YearMonth.now(), 0)
    /** Dollars of this month, and the tokens of it whose price nobody knows. */
    val spent get() = prefs.getLong("spent." + YearMonth.now(), 0) / 1_000_000.0
    val blind get() = prefs.getLong("blind." + YearMonth.now(), 0)

    init {
        scope.launch {
            refresh()
            // Back to where the person was, if that chat still exists.
            prefs.getString("open", null)?.let { id -> withContext(Dispatchers.IO) { runCatching { chats.open(id) }.getOrNull() }?.let { if (open.turns.isEmpty() && open.draft.isEmpty()) open = it } }
            check()
            val kept = heads.map { it.id }.toSet() + open.id
            withContext(Dispatchers.IO) { runCatching { repos.tidy(kept) } }
            look(open)
            runCatching { wake() }.onFailure(Faults::note)
            loaded = true
            withContext(Dispatchers.IO) { runCatching { backup.drop() }; runCatching { tidyPapers() } }
        }
    }

    /** Files that no chat, project or branch names any more are let go. */
    private fun tidyPapers() = projects.papers.tidy(sequenceOf("chats", "library", "projects", "repos/work").flatMap { File(root, it).walk() }.filter { it.isFile && it.extension !in setOf("jpg", "png") })

    private fun blank(project: String) = Talk(UUID.randomUUID().toString(), project, at = System.currentTimeMillis())

    suspend fun refresh() {
        val (h, n) = withContext(Dispatchers.IO) { chats.heads() to runCatching { projects.state().projects.associate { it.id to it.name } }.getOrDefault(emptyMap()) }
        repoList = withContext(Dispatchers.IO) { repos.all() }
        flows = withContext(Dispatchers.IO) { saved.all() }
        skills = withContext(Dispatchers.IO) { ways.all() }
        servers = withContext(Dispatchers.IO) { far.all() }
        models = withContext(Dispatchers.IO) { runCatching(phoneModels).getOrDefault(emptyList()) }
        heads = h; names = n + repoList.associate { it.id to it.name }
    }

    // ---- choices --------------------------------------------------------------

    fun choose(next: Choices) {
        choices = next
        prefs.edit().apply { next.write { k, v -> putString(k, v) } }.apply()
        scope.launch { check() }
    }

    private suspend fun check() {
        providerReady = withContext(Dispatchers.IO) { link() != null }
        account = withContext(Dispatchers.IO) { if (connected) hub.badge() else null }
    }

    /** null when nothing is connected, or chats may not leave the phone. */
    private fun link(): Link? = provider(choices.provider)?.let { link(it, choices.model) }
    private fun link(p: Provider, model: String): Link? {
        if (!connected || choices.outside == Outside.NEVER || model.isBlank()) return null
        val key = vault.get(p.id)
        if (key == null && !p.own) return null
        val base = address(if (p.own) choices.server else p.base) ?: return null
        return Link(p, base, key.orEmpty(), model, price(p, model))
    }

    /** What the person wrote goes before what the provider's page said. null: unknown, and then the app says so. */
    fun price(p: Provider, model: String): Price? = choices.prices["${p.id}|$model"]?.let(::ownPrice) ?: listed(p.id, model)
    fun price(p: Provider, model: String, own: String?) = choose(choices.copy(prices = if (own == null) choices.prices - "${p.id}|$model" else choices.prices + ("${p.id}|$model" to own)))

    /** The model chosen for helpers of one kind, while its provider still has a key. Otherwise the model of the chat. */
    private fun helper(c: Choices, sort: Sort): Link? = c.helpers[sort]?.let { h -> provider(h.substringBefore('|'))?.let { link(it, h.substringAfter('|')) } }
    fun model(p: Provider, id: String) = choose(choices.copy(provider = p.id, models = choices.models + (p.id to id)))
    fun helper(sort: Sort, model: String?) = choose(choices.copy(helpers = if (model == null) choices.helpers - sort else choices.helpers + (sort to model)))
    suspend fun keyed(): List<Provider> = withContext(Dispatchers.IO) { PROVIDERS.filter { if (it.own) choices.server.isNotBlank() else vault.get(it.id) != null } }

    /** Who makes pictures, and with which model. null: nobody can, or the person wants none made. */
    fun painting(c: Choices = choices): Pair<Provider, String>? {
        if (c.painter == NOBODY) return null
        fun of(id: String, model: String) = provider(id)?.takeIf { link(it, model) != null }?.let { it to model }
        return c.painter.takeIf { it.isNotEmpty() }?.let { of(it.substringBefore('|'), it.substringAfter('|')) }
            ?: (listOf(c.provider) + PAINTERS.keys).firstNotNullOfOrNull { id -> PAINTERS[id]?.let { of(id, it) } }
    }
    private fun painter(c: Choices) = painting(c)?.let { (p, model) -> link(p, model) }?.let(painterOf)
    fun paintWith(model: String) = choose(choices.copy(painter = model))
    /** The models of one provider that make pictures. */
    suspend fun painters(p: Provider): List<Offer> = withContext(Dispatchers.IO) { painterOf(link(p, PAINTERS[p.id]!!) ?: throw Trouble(Trouble.Kind.KEY)).models(Halt()) }

    /** Pictures as providers get them. The same few are asked for again with every step. */
    private val views = object : LinkedHashMap<String, ByteArray>(16, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ByteArray>) = size > 16 }
    private fun view(name: String): ByteArray? = synchronized(views) { views[name] } ?: runCatching { studio.view(chats.picture(name).readBytes()) }.getOrNull()?.also { synchronized(views) { views[name] = it } }

    /** Tries a key by asking for the list of models. Nothing is kept unless that works. */
    suspend fun connect(p: Provider, key: String?, server: String): List<Offer> = withContext(Dispatchers.IO) {
        val base = address(if (p.own) server else p.base) ?: throw Trouble(Trouble.Kind.OTHER, "address")
        val secret = key?.trim() ?: vault.get(p.id).orEmpty()
        // A header cannot carry a line break, and no real key has a space.
        if (secret.any { it.isWhitespace() || it.code !in 33..126 } || (secret.isEmpty() && !p.own)) throw Trouble(Trouble.Kind.KEY)
        val offers = offersOf(Link(p, base, secret, ""))
        if (offers.isEmpty()) throw Trouble(Trouble.Kind.MODEL)
        if (key != null && secret.isNotEmpty()) vault.put(p.id, secret)
        offers
    }

    fun disconnect(p: Provider) {
        scope.launch {
            withContext(Dispatchers.IO) { vault.remove(p.id) }
            choose(choices.copy(provider = if (choices.provider == p.id) "" else choices.provider, models = choices.models - p.id, helpers = choices.helpers.filterValues { it.substringBefore('|') != p.id }))
        }
    }

    // ---- chats ------------------------------------------------------------------

    /** text: what the message begins with, for the person to finish and send. */
    fun new(project: String? = null, text: String = "") {
        keepDraft()
        scope.launch {
            val p = project ?: withContext(Dispatchers.IO) { runCatching { projects.state().active.id }.getOrDefault(DEFAULT_PROJECT.id) }
            show(blank(p).copy(draft = text))
        }
    }

    /** Moves a chat that has not begun into another project, with what is already written. */
    fun place(project: String) { if (open.turns.isEmpty()) open = open.copy(project = project) }

    fun go(id: String) {
        if (id == open.id) return
        keepDraft()
        scope.launch { (runs[id]?.talk ?: withContext(Dispatchers.IO) { runCatching { chats.open(id) }.getOrNull() })?.let(::show) }
    }

    private fun show(talk: Talk) { files = emptyList(); photos = emptyList(); flow = null; skill = null; fresh = fresh - talk.id; open = talk; look(talk); prefs.edit().putString("open", talk.id).apply() }

    /** What another app shared waits in a new chat until the person sends it. */
    fun receive(context: Context, text: String, from: List<android.net.Uri>) { scope.launch { receive(text, withContext(Dispatchers.IO) { from.filter { !paper(context, it) }.mapNotNull { runCatching { studio.read(context, it) }.getOrNull() } }, withContext(Dispatchers.IO) { from.filter { paper(context, it) }.take(FILES_SENT).mapNotNull { runCatching { context.contentResolver.attach(it, projects.papers) }.getOrNull() } }) } }
    private fun paper(context: Context, uri: android.net.Uri) = runCatching { context.contentResolver.getType(uri).let { t -> t == Apk.MIME || Paper.typed(t)?.picture == false } }.getOrDefault(false)
    fun receive(text: String, pictures: List<ByteArray>, papers: List<Attached> = emptyList()) {
        if (shown.turns.isNotEmpty()) { keepDraft(); show(blank(open.project)) }
        if (text.length > ASK_LIMIT) files = files + Attached("text.txt", text.take(200_000)) else if (text.isNotEmpty()) draft(listOf(shown.draft, text).filter { it.isNotBlank() }.joinToString("\n").take(ASK_LIMIT))
        photos = (photos + pictures).take(PHOTOS)
        files = (files + papers).take(FILES_SENT)
    }

    fun draft(text: String) { open = open.copy(draft = text); runs[open.id]?.let { it.talk = it.talk.copy(draft = text) } }

    /** An unsent message waits in its chat. An empty new chat leaves no trace. */
    fun keepDraft() { val now = shown; if (now.turns.isNotEmpty()) store { chats.change(now.id) { it.copy(draft = now.draft) } } }

    private fun store(then: () -> Unit = {}, work: () -> Unit): Job = scope.launch {
        disk.withLock { withContext(Dispatchers.IO) { runCatching(work) } }
        refresh()
        then()
    }

    private fun edit(id: String, change: (Talk) -> Talk) {
        if (open.id == id) open = change(open)
        runs[id]?.let { it.talk = change(it.talk) }
        store { chats.change(id, change) }
    }
    fun rename(id: String, title: String) = edit(id) { it.copy(title = title.trim().take(80).ifBlank { it.title }, named = true) }
    fun pin(id: String, on: Boolean) = edit(id) { it.copy(pinned = on) }

    fun delete(id: String) {
        val run = runs[id]
        unfollow(id)
        halt(id)
        if (open.id == id) show(blank(open.project))
        scope.launch {
            run?.job?.join()
            standing = standing - id; fresh = fresh - id; ultra = ultra - id; follows = follows - id
            store { repos.drop(id); chats.delete(id) }
        }
    }
    fun clear() {
        val all = runs.values.toList()
        follows.keys.forEach(::unfollow)
        all.forEach { halt(it.talk.id) }
        show(blank(open.project))
        scope.launch { all.forEach { it.job?.join() }; standing = emptyMap(); fresh = emptySet(); follows = emptyMap(); store { chats.heads().forEach { repos.drop(it.id) }; chats.clear() } }
    }

    // ---- backup -------------------------------------------------------------------

    var moving by mutableStateOf<Moving?>(null); private set
    /** Grows when everything was replaced, so that no screen keeps what it showed before. */
    var epoch by mutableIntStateOf(0); private set
    /** When the last backup was made, or 0. */
    val backed get() = prefs.getLong("backup.at", 0)
    /** Nothing is at work that could change a file meanwhile. */
    val still get() = runs.isEmpty() && follows.values.none { it.how == null } && exam?.busy != true

    private fun move(back: Boolean, work: (seen: (Long, Long) -> Unit) -> Moving) {
        if (!still || moving is Moving.Busy) return
        keepDraft()
        moving = Moving.Busy(back)
        scope.launch {
            moving = disk.withLock { withContext(Dispatchers.IO) {
                var shown = 0L
                try { work { done, all -> if (done - shown > 2_000_000) { shown = done; scope.launch { if (moving is Moving.Busy) moving = Moving.Busy(back, done, all) } } } }
                catch (e: Unfitting) { Moving.Failed(e.why) }
                catch (_: Exception) { Moving.Failed(Unfit.IO) }
            } }
        }
    }

    /** Writes everything but the keys into one file, and reads it back to its end before calling it done. */
    fun save(out: () -> OutputStream, again: () -> InputStream) = move(false) { seen ->
        val at = System.currentTimeMillis()
        val all = mutableMapOf<String, String>()
        choices.write { k, v -> all[k] = v }
        prefs.all.forEach { (k, v) -> if (MONTH.matches(k) && v is Long) all[k] = "$v" }
        notes?.getString("text", null)?.let { all["draft"] = it }
        val kept = backup.write(out(), at, all, seen)
        if (backup.open(again(), keep = false) != kept) throw Unfitting(Unfit.DAMAGED)
        prefs.edit().putLong("backup.at", at).apply()
        Moving.Done(false, kept)
    }
    /** Unpacks a backup and checks it. What is on the phone stays until the person agrees. */
    fun bring(input: () -> InputStream) = move(true) { seen -> Moving.Ready(backup.open(input(), seen = seen)) }

    /** The person's answer to a backup that is ready. */
    fun replace(yes: Boolean) {
        val kept = (moving as? Moving.Ready)?.kept ?: return
        if (!yes || !still) { moving = null; scope.launch(Dispatchers.IO) { backup.drop() }; return }
        move(true) { repos.reset(); backup.swap(::settle); backup.drop(); Moving.Done(true, kept) }
        scope.launch {
            disk.withLock { }
            choices = Choices.read { prefs.getString(it, null) }
            standing = emptyMap(); fresh = emptySet(); follows = emptyMap(); ultra = emptySet(); bases = emptyMap(); allowed = emptySet()
            refresh()
            show(heads.firstOrNull()?.let { h -> withContext(Dispatchers.IO) { runCatching { chats.open(h.id) }.getOrNull() } } ?: blank(DEFAULT_PROJECT.id))
            check()
            epoch++
        }
    }
    fun moved() { if (moving !is Moving.Busy) moving = null }

    /** Choices of a backup, read the way this version writes them. What was used this month never becomes less. */
    private fun settle(all: Map<String, String>) {
        prefs.edit().apply {
            Choices.read(all::get).write { k, v -> putString(k, v) }
            all.forEach { (k, v) -> if (MONTH.matches(k)) v.toLongOrNull()?.let { putLong(k, maxOf(it, prefs.getLong(k, 0))) } }
        }.commit()
        notes?.edit()?.apply { all["draft"]?.take(DRAFT_LIMIT)?.let { putString("text", it) } ?: remove("text") }?.commit()
    }

    // ---- work that was cut off -----------------------------------------------------

    /** Chats at work, so that the next start of the app finds what the system cut off: id, tries, and when the last one began. */
    private fun going(): Map<String, Pair<Int, Long>> = prefs.getString("going", "").orEmpty().lines().mapNotNull { x -> x.split(' ').takeIf { it.size == 3 }?.let { it[0] to ((it[1].toIntOrNull() ?: 9) to (it[2].toLongOrNull() ?: 0)) } }.toMap()
    private fun going(id: String, tries: Int?) = prefs.edit().putString("going", (if (tries == null) going() - id else going() + (id to (tries to System.currentTimeMillis()))).entries.joinToString("\n") { "${it.key} ${it.value.first} ${it.value.second}" }).apply()

    /** Goes on with them. What closes the app again and again, or is long past, waits for the person instead. */
    private suspend fun wake() {
        for ((id, last) in going()) {
            val (tries, at) = last
            val now = System.currentTimeMillis()
            val talk = withContext(Dispatchers.IO) { runCatching { chats.open(id) }.getOrNull() }
            val turn = talk?.turns?.lastOrNull()
            val loops = if (now - at > 5 * 60_000) 0 else tries
            // What was said with the model of the phone does not go to a provider by itself.
            val stays = !local && talk?.turns.orEmpty().any { it.model.startsWith(LOCAL_PREFIX) }
            if (turn == null || !turn.cut || turn.sample || stays || !ready || loops >= 3 || now - at > 24 * 3_600_000L) { going(id, null); continue }
            allowed = allowed + id
            again(talk, turn, on = true, tries = loops + 1)
        }
    }
    /** Goes on with the last message of the chat from the step where it stopped. */
    fun goOn() { val t = shown.turns.lastOrNull()?.takeIf { it.end in Agent.BROKEN && !it.sample } ?: return; again(shown, t, on = true) }
    private fun again(talk: Talk, t: Turn, on: Boolean, tries: Int = 0, mode: Mode = t.mode) = send(t.ask, emptyList(), emptyList(), mode, t.sample, replace = true, flow = t.flow.takeIf { it.isNotEmpty() }?.let { name -> (flows + builtIn(Lang.KU) + builtIn(Lang.EN)).find { it.name == name } },
        into = talk, skill = skills.find { it.name == t.skill }, on = on, tries = tries)

    // ---- a turn -----------------------------------------------------------------

    /** The chat waits for a yes before its first words go to a provider. */
    var consent by mutableStateOf<(() -> Unit)?>(null); private set
    fun agree(yes: Boolean) { val go = consent; consent = null; if (yes) { allowed = allowed + open.id; go?.invoke() } }
    fun ultra(on: Boolean) { ultra = if (on) ultra + open.id else ultra - open.id }
    /** How many chats work or are being followed, which is what keeps the app awake. */
    private val awake get() = (runs.keys + follows.filterValues { it.how == null }.keys).size + if (exam?.busy == true) 1 else 0

    /** sample: run the built-in sample instead of a model. replace: answer the last message again. into: the chat it belongs to. */
    fun send(
        text: String, files: List<Attached> = this.files, pictures: List<ByteArray> = photos, mode: Mode = choices.mode, sample: Boolean = false, replace: Boolean = false,
        flow: Flow? = this.flow, into: Talk = shown, goal: Goal? = null, skill: Skill? = this.skill,
        /** Goes on with the last turn instead of beginning it again. */
        on: Boolean = false, tries: Int = 0
    ): Job? {
        val ask = text.trim().ifEmpty { if (replace) "" else skill?.let { "/" + it.name }.orEmpty() }.take(ASK_LIMIT)
        val id = into.id
        if (moving != null || id in runs || full || ask.isEmpty() && files.isEmpty() && pictures.isEmpty() && !replace) return null
        val device = phone.takeUnless { sample }
        if (device != null) allowed = allowed - id
        val hasLocalHistory = into.turns.any { it.model.startsWith(LOCAL_PREFIX) }
        if (!sample && device == null && (choices.outside == Outside.ASK || hasLocalHistory) && id !in allowed) { consent = { send(text, files, pictures, mode, false, replace, flow, into, goal, skill, on, tries) }; return null }
        // Another message may be half written while this one comes from a button.
        if (files === this.files && pictures === photos) { this.files = emptyList(); photos = emptyList(); this.flow = null; this.skill = null }
        val typed = !on && text.trim() == into.draft.trim()
        val now = System.currentTimeMillis()
        val last = into.turns.lastOrNull().takeIf { replace }
        val before = if (last != null) into.turns.dropLast(1) else into.turns
        // Only the person's own words, at the very beginning, switch it on for one message.
        val deep = !sample && flow == null && (id in ultra || Regex("^(ultra|ئە[ڵل]ترا)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(ask))
        // The answer to a question about a goal belongs to that goal.
        val asked = into.turns.lastOrNull()?.takeIf { goal == null && !replace && mode == Mode.GOAL && it.end == End.ASKED }?.let { t ->
            t.goal?.let { g -> g.copy(text = g.text + "\n\n" + (t.blocks.lastOrNull { it is Block.Question } as? Block.Question)?.text.orEmpty() + "\n" + ask) }
        }
        // Two different files of one name are told apart.
        val papers = last?.papers.orEmpty().toMutableMap()
        val had = before.fold(emptyMap<String, String>()) { all, t -> all + t.papers }
        val named = files.map { f -> if (!f.text.isMark || f.text.paper == Paper.ZIP) f else {
            val name = generateSequence(1) { it + 1 }.map { n -> if (n == 1) f.name else "${f.name.substringBeforeLast('.')} ($n).${f.name.substringAfterLast('.')}" }.first { n -> ((papers[n] ?: had[n]) ?: f.text) == f.text }
            papers[name] = f.text
            Attached(name, f.text)
        } }
        val first = if (on && last != null) last.copy(model = device?.label ?: last.model, end = End.RUNNING, trouble = null, cut = false, readBack = emptyMap(), changes = last.changes.filter { !it.undone }, goal = last.goal?.stale()) else Turn(UUID.randomUUID().toString(), ask, now, if (sample && mode == Mode.GOAL) Mode.AUTO else mode, choices.level, device?.label.orEmpty(), files = named.map { it.name } + last?.files.orEmpty(), papers = papers, pictures = last?.pictures.orEmpty(),
            // What the first try changed can still be undone after the second.
            changes = last?.changes?.filter { !it.undone }.orEmpty(), sample = sample, ultra = deep, flow = flow?.name.orEmpty(), skill = skill?.name.orEmpty(), goal = if (mode == Mode.GOAL && flow == null && !sample) goal ?: asked ?: last?.goal?.takeIf { it.proofs.isNotEmpty() && !it.confirmed }?.stale() else null)
        if (id == open.id && typed) open = open.copy(draft = "")
        val run = Run(into.copy(turns = before + first, at = now, draft = if (typed) "" else into.draft, title = into.title.ifBlank { titleOf(ask.ifEmpty { files.firstOrNull()?.name ?: lang.of("وێنە", "Picture") }) }))
        // Earlier messages are read from the running chat: a file of theirs may have been put back meanwhile.
        fun talk(t: Turn) = run.talk.let { it.copy(turns = it.turns.dropLast(1) + t) }
        runs = runs + (id to run)
        if (!sample) going(id, tries)
        if (id == open.id) prefs.edit().putString("open", id).apply()
        if (choices.background && !sample) working(Moment.START, awake, run.talk)
        val chosen = choices
        val others = if (sample) emptyList() else voices(chosen, together)
        val base = bases[id]
        run.job = scope.launch {
            val done = withContext(Dispatchers.IO) {
                fun update(t: Turn) { scope.launch { if (runs[id] === run && run.talk.turns.last().busy) run.talk = talk(t) } }
                var start = first
                try {
                    val brain = when {
                        sample -> Demo(chosen.lang)
                        device != null -> phoneBrain(device, chosen.lang)
                        else -> brainOf(link() ?: throw Trouble(Trouble.Kind.KEY))
                    }
                    start = first.copy(model = brain.name, pictures = first.pictures + pictures.map(chats::keep))
                    disk.withLock { chats.save(talk(start)) }
                    if (!on) last?.shots?.forEach { runCatching { chats.picture(it).delete() } }
                    val repo = repos.find(into.project)
                    val project = projects.find(into.project)
                    val shelf = if (repo == null) projects.library(project)
                    else if (device != null) shelf(into) ?: throw Trouble(Trouble.Kind.LOCAL, chosen.lang.of("پرۆژەیەکی ناوخۆیی هەڵبژێرە.", "Choose a local project or an already downloaded repository."))
                    else start.blocks.let { was -> patiently(rest, run.halt, { p -> start = start.copy(pause = p); update(start) }) { prepare(repo, id, base, run.halt) { b -> start = start.copy(blocks = was + b); update(start) } } }
                    val place = repo?.let { "Your tools work on the files of the GitHub repository ${it.name}, on a branch that belongs to this chat and began at ${(shelf as Branch).work.from}. Nothing reaches GitHub until the person sends it with a button, so never say that something was pushed or that a pull request was opened. Keep to the repository's own ways; an AGENTS.md, CLAUDE.md or CONTRIBUTING.md tells how it is built and tested." }.orEmpty()
                    val network = connected && !sample && device == null
                    val web = if (chosen.web && network) PublicWeb(run.halt) else null
                    // The pictures of a try that is now made again are gone.
                    val gallery = Gallery(before.flatMap { it.pictures + it.shots } + start.pictures + start.shots, studio, { name -> runCatching { chats.picture(name).readBytes() }.getOrNull() }, chats::keep, if (sample || device != null) null else painter(chosen))
                    // A phone model reads text only and little at a time, so it gets the tools of the project alone.
                    val memory = memories.takeIf { chosen.projectMemory }
                    val box = Toolbox(shelf, memory, into.project, web, if (repo != null && network && hub.badge() != null) forge(repo, shelf as Branch, run.halt) else null, lab.takeIf { !sample },
                        if (sample) emptyList() else ways.all().filter { it.on || it.name == skill?.name }, if (network) reach() else emptyList(), if (!network || !chosen.finds) null else market(shelf), gallery,
                        if (sample || device != null || !chosen.recall) null else Archive(chats, into.project, id), office.takeIf { !sample }, had + papers, hand.takeIf { network && chosen.phone }, blind = device != null, floor = floor.takeIf { !sample })
                    // A message sent again keeps exactly what the model was given the first time.
                    val old = last?.given.orEmpty().ifEmpty { last?.notes?.firstOrNull { !it.mine }?.parts.orEmpty() }.filter { it is Part.Picture || it is Part.Text && it.text.startsWith(FILE) }
                    // A ZIP that the person sends is unpacked first, so that every tool finds its files.
                    val zips = named.filter { it.text.paper == Paper.ZIP }.associateWith { f ->
                        try { shelf.unpack(f.name, projects.papers.file(f.text), projects.papers, run.halt).also { z ->
                            start = start.copy(blocks = start.blocks + Block.Did("zip", "open_zip", f.name, z.title(chosen.lang) + "\n\n" + z.files.take(200).joinToString("\n"), State.DONE)); update(start)
                        } } catch (e: DocumentError) { throw Trouble(Trouble.Kind.OTHER, "\u2068${f.name}\u2069: " + e.problem.message(chosen.lang)) }
                    }
                    val input = if (on && last?.given?.isNotEmpty() == true) last.given else old +
                        named.map { f -> Part.Text("$FILE${f.name}\n" + (zips[f]?.let { z -> "(ZIP. The app unpacked it into the folder ${z.folder} of the project, where your tools can read and change its files:)\n" + z.say(if (device != null) 30 else 200) } ?: if (f.text.isMark) about(f) else f.text)) } + (start.pictures - first.pictures.toSet()).map { Part.Picture(it) } + listOfNotNull(skill?.let { Part.Text(it.given(ask.takeIf { a -> a != "/" + it.name }.orEmpty())) }) + Part.Text(ask.ifEmpty { "(See what is attached.)" })
                    val guide = Guide(chosen.lang, repo?.name ?: if (project == DEFAULT_PROJECT) "" else project.name, chosen.instructions, memory?.all(into.project).orEmpty(), place, chosen.ways)
                    start = start.copy(given = input)
                    var saved = System.nanoTime()
                    val agent = Agent(brain, box, gate(chosen, shelf, run, sample, box, device != null), guide, ::view, flow, keep = gallery::keep,
                        team = { sort -> if (sample || device != null) brain else helper(chosen, sort)?.let(brainOf) ?: brain.another() },
                        also = others, rest = if (sample) HASTY else rest, digest = into.digest, digested = { d -> scope.launch { if (runs[id] === run) run.talk = run.talk.copy(digest = d) } },
                        after = if (sample || device != null) null else chosen.after[into.project],
                        firm = { t -> if (!sample) runCatching { chats.save(talk(t)) } }) { t ->
                        update(t)
                        // Little is lost if the system closes the app during long work.
                        if (System.nanoTime() - saved > 4_000_000_000L) { saved = System.nanoTime(); runCatching { chats.save(talk(t)) } }
                    }
                    // Helpers that finished before a stop are not asked again.
                    if (last != null && last.end in Agent.BROKEN) { agent.reuse(last); start = start.copy(sent = last.sent) }
                    agent.run(start, before, input, run.halt, on)
                } catch (e: Stopped) { start.copy(end = End.STOPPED)
                } catch (e: Trouble) { start.copy(end = End.FAILED, trouble = e)
                } catch (e: Exception) { start.copy(end = End.FAILED, trouble = Trouble(Trouble.Kind.OTHER, e.javaClass.simpleName)).also { Faults.note(e) } }
            }.let { t -> t.copy(pause = null, cut = false) }.let { t -> t.copy(blocks = t.blocks.map { if (it is Block.Did && it.state == State.RUNNING) it.copy(state = State.FAILED) else it }) }
            run.talk = talk(done)
            disk.withLock { val end = run.talk; withContext(Dispatchers.IO) { runCatching { chats.save(end) } } }
            val end = run.talk
            if (open.id == id) open = end else fresh = fresh + id
            runs = runs - id
            going(id, null)
            if (chosen.background && !sample) working(Moment.DONE, awake, end)
            look(end)
            refresh()
        }
        return run.job
    }

    /** Brings the repository to the phone when it is not there yet, and gives the chat its branch. */
    private fun prepare(repo: Repo, chat: String, from: String?, halt: Halt, show: (Block) -> Unit): Branch {
        val name = "\u2068${repo.name}\u2069"
        fun bring(sha: String) {
            if (repos.has(sha)) return
            var shown = 0L
            show(Block.Did("repo", "open_repo", name))
            repos.fetch(hub, repo, sha, halt) { n -> if (n - shown > 300_000) { shown = n; show(Block.Did("repo", "open_repo", "$name · ${lang.num("${n / 100_000 / 10.0}")} MB")) } }
            show(Block.Did("repo", "open_repo", name, state = State.DONE))
        }
        repos.base(chat)?.let { bring(it); return repos.branch(chat)!! }
        val branch = from ?: repo.branch
        val sha = hub.head(repo.name, branch, halt) ?: throw Trouble(Trouble.Kind.GITHUB, "There is no branch named $branch.")
        bring(sha)
        return repos.begin(chat, repo, branch, sha)
    }

    /** Ends the chat's work, wherever it is, and with it the following of its checks. */
    fun stop(id: String = open.id) { unfollow(id); halt(id) }
    private fun halt(id: String) { runs[id]?.let { r -> r.halt.stop(); r.permits.forEach { it.answer(false) }; r.permits = emptyList() } }

    /** Answers the last message again, in the mode and level chosen now. */
    fun again(mode: Mode = choices.mode) { val t = shown.turns.lastOrNull() ?: return; again(shown, t, false, mode = mode) }

    /** Goes on with a goal that was not proven, with its conditions and what is known, and with new limits. */
    fun further(turn: Turn) { turn.goal?.let { send(lang.of("لەسەر ئامانجەکە بەردەوام بە.", "Go on with the goal."), emptyList(), emptyList(), Mode.GOAL, flow = null, skill = null, goal = it.stale()) } }

    /** A copy of the chat up to before one message, to go another way without losing the first. */
    fun branch(turn: Turn) {
        val from = shown
        val at = from.turns.indexOfFirst { it.id == turn.id }
        if (at < 0) return
        if (at == 0) { scope.launch { show(blank(from.project).copy(draft = turn.ask)) }; return }
        // Each chat deletes its own pictures, so the copy gets copies of them.
        val copy = blank(from.project).copy(title = from.title, draft = turn.ask)
        store(then = { go(copy.id) }) {
            val names = HashMap<String, String>()
            fun mine(old: String) = names.getOrPut(old) { runCatching { chats.keep(chats.picture(old).readBytes()) }.getOrDefault("") }
            fun mine(all: List<String>) = all.map(::mine).filter { it.isNotEmpty() }
            repos.copy(from.id, copy.id)
            chats.save(copy.copy(digest = from.digest?.takeIf { d -> from.turns.indexOfFirst { it.id == d.upto } in 0 until at }, turns = from.turns.take(at).map { t ->
                t.copy(given = emptyList(), pictures = mine(t.pictures), blocks = t.blocks.map { if (it is Block.Shots) it.copy(files = mine(it.files)) else it },
                    notes = t.notes.map { n -> n.copy(parts = n.parts.mapNotNull { p -> if (p is Part.Picture) mine(p.file).takeIf { it.isNotEmpty() }?.let { Part.Picture(it) } else p }) })
            }))
        }
    }

    /** One of the month's limits is reached. */
    private fun capped() = choices.limit > 0 && month >= choices.limit * 1_000_000L || choices.dollars > 0 && spent >= choices.dollars

    /** Several chats and helpers count at the same time. */
    private fun count(used: Used) = synchronized(prefs) {
        val now = YearMonth.now()
        prefs.edit().apply {
            fun add(key: String, n: Long) { if (n > 0) putLong("$key.$now", prefs.getLong("$key.$now", 0) + n) }
            add("used", used.all)
            val cost = used.cost
            if (cost == null) add("blind", used.all) else add("spent", kotlin.math.ceil(cost * 1_000_000).toLong())
        }.apply()
    }

    private fun gate(c: Choices, shelf: Shelf, run: Run, sample: Boolean, box: Toolbox, onPhone: Boolean) = object : Gate {
        private val here = java.util.concurrent.atomic.AtomicLong()
        private val until = if (c.minutes > 0 && run.talk.turns.last().mode == Mode.GOAL) System.nanoTime() + c.minutes * 60_000_000_000L else 0
        override fun allow(call: Part.Call, about: String, halt: Halt) = allow(call, about, halt, false)
        override fun again(call: Part.Call, about: String, halt: Halt) = allow(call, about, halt, box.far(call.name)?.ability?.reads != true)
        private fun allow(call: Part.Call, about: String, halt: Halt, twice: Boolean): Boolean {
            val away = box.far(call.name)
            val offer = if (call.name == Toolbox.ADDER.name) box.offer(call) ?: return false else null
            val quote = if (call.name == Toolbox.PAINT.name) box.gallery?.quotes?.get(call.id) ?: return false else null
            val deed = runCatching { box.deed(call) }.getOrNull()
            if (deed == null && (call.name == Toolbox.SEE.name || call.name == Toolbox.DO.name)) return false
            val lacks = deed?.let(box::lacks).orEmpty()
            if (deed != null) { if (!twice && (deed == Deed.Status || deed.ease in choices.eased && lacks.isEmpty())) return true }
            else if (offer != null || quote != null) { /* whatever is chosen for files, this is always asked */ }
            else if (away != null) { if (!twice && free(away)) return true }
            else if (call.name == Toolbox.REMEMBER.name || c.ask == Ask.NEVER || c.ask == Ask.DELETE && call.name != Toolbox.DELETE.name) return true
            val reply = CompletableFuture<Boolean>()
            val before = if (deed != null || away != null || offer != null || quote != null) null else runCatching { shelf.at(about)?.let(shelf::open) }.getOrNull()
            val permit = Permit(call, about, before, reply, away, offer, quote, twice, deed, lacks) { away?.let(::trust); deed?.ease?.let { e -> scope.launch { choose(choices.copy(eased = choices.eased + e)) } } }
            scope.launch { run.permits = run.permits + permit; if (c.background && run.permits.size == 1) working(Moment.WAITS, awake, run.talk) }
            try {
                while (true) { halt.check(); try { return reply.get(200, TimeUnit.MILLISECONDS) } catch (_: TimeoutException) { } }
            } finally { scope.launch { run.permits = run.permits - permit; if (c.background) working(if (run.permits.isEmpty()) Moment.ANSWERED else Moment.WAITS, awake, run.talk) } }
        }
        override fun spend(used: Used) {
            if (sample) return
            // Checked before every request, so the last answer may go a little past a limit.
            val so = here.addAndGet(used.all)
            val asks = used.all == 0L && used.cost == null
            if (asks && c.cap > 0 && so >= c.cap * 1000L) throw Trouble(Trouble.Kind.CAP)
            if (asks && until != 0L && System.nanoTime() > until) throw Trouble(Trouble.Kind.TIME)
            if (onPhone) return
            if (!asks) count(used)
            else if (capped()) throw Trouble(Trouble.Kind.LIMIT)
        }
    }

    // ---- files a turn changed -----------------------------------------------------

    /** Puts one file back. False when it has been changed since, and then nothing is touched. */
    suspend fun undo(talk: Talk, turn: Turn, change: Change): Boolean {
        val ok = withContext(Dispatchers.IO) { runCatching { undo(shelf(talk)!!, change) }.getOrDefault(false) }
        if (ok) edit(talk.id) { t -> t.copy(turns = t.turns.map { x -> if (x.id != turn.id) x else x.copy(changes = x.changes.map { if (it == change) it.copy(undone = true) else it }, goal = x.goal?.stale(), readBack = x.readBack - change.path, tried = if (x.tried == true) false else x.tried) }) }
        look(talk)
        return ok
    }

    /** The files a chat works on, or null while a repository chat has not begun. */
    /** What the person runs in a chat may use the files of its project. */
    fun bench(talk: Talk) = lab?.let { Bench(it, { choices.after[talk.project] }, { p -> choose(choices.copy(after = if (p == null) choices.after - talk.project else choices.after + (talk.project to p))) }) { near -> runCatching { shelf(talk) }.getOrNull()?.let { s -> copies(s, near).first }.orEmpty() } }
    fun shelf(talk: Talk): Shelf? = if (repos.find(talk.project) != null) repos.base(talk.id)?.takeIf(repos::has)?.let { repos.branch(talk.id) } else projects.library(projects.find(talk.project))

    // ---- skills ---------------------------------------------------------------------

    fun switch(skill: Skill, on: Boolean) = store { ways.switch(skill.name, on) }
    fun forget(skill: Skill) { if (this.skill?.name == skill.name) this.skill = null; store { ways.remove(skill.name) } }

    fun forget(pack: List<Skill>) { if (skill in pack) skill = null; store { pack.forEach { ways.remove(it.name) } } }
    fun switch(pack: List<Skill>, on: Boolean) = store { pack.forEach { ways.switch(it.name, on) } }

    /** What a link on GitHub leads to: the repository, its commit, and what lies there. */
    suspend fun look(link: String, halt: Halt): Found = withContext(Dispatchers.IO) {
        lookInto(hub, spot(link) ?: throw NotSkill("ئەمە بەستەری ڕیپۆیەکی GitHub نییە.", "This is not a link to a GitHub repository."), halt)
    }
    /** One plugin of a collection. */
    suspend fun look(found: Found, plug: Plug, halt: Halt): Found = withContext(Dispatchers.IO) { narrowed(hub, found, plug, halt, if (found.repo.isEmpty() && found.zip == null) shelf(open) else null) }
    /** What a plugin that the phone has looks like today, where it came from. */
    suspend fun again(pack: List<Skill>, halt: Halt): Found = withContext(Dispatchers.IO) {
        val root = pack.firstNotNullOf { it.more["root"] }
        val f = lookInto(hub, spot(root) ?: root.removePrefix("github.com/").split('/').let { Spot(it[0] + "/" + it[1], "HEAD/" + it.drop(2).joinToString("/")) }, halt, pack = pack[0].pack, many = false)
        val mine = pack.map { it.from.removePrefix(f.place + "/") }.toSet()
        // Only a plugin says by itself what belongs to it; from any other folder just the chosen ones are looked at.
        if (f.paths.any { it == (f.under + "/.claude-plugin/plugin.json").trimStart('/') }) f
        else Found(f.repo, f.sha, f.seen.filter { it.path in mine }, pack = pack[0].pack, under = f.under, paths = f.paths).also { it.check() }
    }
    /** Reads one of them in full. Nothing is kept yet. */
    suspend fun read(found: Found, seen: Seen, halt: Halt): Skill = withContext(Dispatchers.IO) { fetch(hub, if (found.repo.isEmpty() && found.zip == null) shelf(open) else null, found, seen, halt) }
    /** Reads several at once and says what the app saw in each. What cannot be read is left out and counted in lost. */
    suspend fun read(found: Found, all: List<Seen>, halt: Halt, lost: (Int) -> Unit = {}, step: (Int) -> Unit = {}): List<Got> {
        val mine = skills.filter { it.own }.associateBy { it.from }
        var done = 0
        val few = Semaphore(6)
        val got = coroutineScope { all.map { s -> async {
            val one = few.withPermit { try { read(found, s, halt) } catch (_: NotSkill) { null } catch (_: java.io.IOException) { null } }
            step(++done)
            // Its programs are tried when there is only one; for many that would take minutes.
            one?.let { withContext(Dispatchers.IO) { Got(it, examine(it, lab.takeIf { all.size == 1 }, halt), mine[it.from]) } }
        } }.awaitAll() }
        lost(got.count { it == null })
        return got.filterNotNull()
    }
    /** The same for skills that lie among the files of the chat that is open. */
    suspend fun look(): Found = withContext(Dispatchers.IO) {
        val from = shelf(open)
        val paths = from?.entries().orEmpty().map { it.path }
        val c = contents(paths, "") { p -> from!!.at(p)?.let(from::open) ?: throw java.io.IOException(p) }
        Found("", "", c.seen, plugins = c.plugins, servers = c.servers, missing = c.missing, pack = c.pack, say = c.say, paths = paths).also { it.check() }
    }
    suspend fun take(skill: Skill): Skill = take(listOf(skill)).single()
    suspend fun take(all: List<Skill>, on: Boolean = false): List<Skill> {
        val kept = withContext(Dispatchers.IO) { all.map { s -> ways.put(s).let { if (on) ways.switch(it.name, true); it.copy(on = on) } } }
        refresh()
        return kept
    }
    /** An address that the servers screen is opened with. */
    var address by mutableStateOf<Live?>(null)

    // ---- servers ----------------------------------------------------------------------

    /** The tools of every server that is switched on. A server is called only when one of them is used. */
    private fun reach(): List<Far> {
        if (!connected) return emptyList()
        val taken = Toolbox.ALL.map { it.name }.toMutableSet()
        return far.all().filter { it.on }.flatMap { reach(it, taken) }
    }
    private fun reach(s: Server, taken: MutableSet<String>): List<Far> {
        val line by lazy { talkTo(pass(s) ?: throw Trouble(Trouble.Kind.KEY, "Its address is missing. The person can enter it again in settings.")) }
        return fars(s, taken) { name, args, halt -> line.call(name, args, halt) }
    }
    /** Lets Alfa look for skills and servers by itself. What it adds has passed the gate. */
    private fun market(shelf: Shelf) = Market(hub, registry, shelf, lab, { ways.all() }, { far.all() },
        keep = { s -> ways.put(s).let { ways.switch(it.name, true); scope.launch { refresh() }; it.copy(on = true) } },
        join = { url, name, stop ->
            val s = link(url, "", "", name, null, stop)
            scope.launch { refresh() }
            reach(s, (Toolbox.ALL.map { it.name } + reach().filter { it.server != s.name }.map { it.tool.name }).toMutableSet())
        })
    private fun pass(s: Server) = vault.get("mcp." + s.id)?.let(Gatepass::decode) ?: KNOWN.find { URI(it.url).host == s.host }?.let { Gatepass(it.url) }
    /** False after a restore on another phone: keys and addresses were not in the backup. */
    fun reachable(s: Server) = pass(s) != null
    private fun free(a: Far) = far.all().find { it.name == a.server }?.abilities?.any { it.name == a.ability.name && it.free } == true
    private fun trust(a: Far) { far.all().find { it.name == a.server }?.let { s -> store { far.put(s.copy(abilities = s.abilities.map { if (it.name == a.ability.name) it.copy(free = true) else it })) } } }
    fun keep(server: Server) = store { far.put(server) }
    fun forget(server: Server) = store { far.remove(server.id); runCatching { vault.remove("mcp." + server.id) } }

    /** Asks a server what it offers, and keeps it only when it answers. was: the one this takes the place of. */
    suspend fun meet(url: String, key: String, header: String, name: String, was: Server?, halt: Halt): Server = withContext(Dispatchers.IO) { link(url, key, header, name, was, halt) }.also { refresh() }
    private fun link(url: String, key: String, header: String, name: String, was: Server?, halt: Halt): Server {
        val at = endpoint(url) ?: throw Trouble(Trouble.Kind.MODEL, "address")
        val pass = Gatepass(at, key.trim(), header.trim())
        val (its, tools) = talkTo(pass).tools(halt)
        val host = URI(at).host
        val others = far.all().filter { it.id != was?.id }.map { it.name }.toSet()
        val title = name.ifBlank { its }.ifBlank { host }.trim().take(40)
        val one = Server(was?.id ?: UUID.randomUUID().toString(), (sequenceOf(title) + generateSequence(2) { it + 1 }.map { "$title $it" }).first { it !in others }, host, was?.on ?: true, merged(tools, was?.abilities.orEmpty()))
        vault.put("mcp." + one.id, pass.encode())
        far.put(one)
        return one
    }
    /** Asks again what a server offers. */
    suspend fun renew(s: Server, halt: Halt): Server { val p = withContext(Dispatchers.IO) { pass(s) } ?: throw Trouble(Trouble.Kind.KEY); return meet(p.url, p.key, p.header, s.name, s, halt) }

    // ---- workflows ------------------------------------------------------------------

    fun keep(flow: Flow) = store { saved.put(flow) }
    fun forget(flow: Flow) = store { saved.remove(flow.id) }

    // ---- the trial ------------------------------------------------------------------

    /** The one that is going on, or that has just ended. */
    var exam by mutableStateOf<Exam?>(null); private set
    var exams by mutableStateOf<List<Exam>>(emptyList()); private set
    val tasks by lazy { runCatching { tasks(questions()) }.getOrDefault(emptyList()) }
    private var examHalt: Halt? = null
    fun marks() { scope.launch { exams = withContext(Dispatchers.IO) { marks.all() } } }
    fun forget(exam: Exam) { scope.launch { withContext(Dispatchers.IO) { runCatching { marks.remove(exam.id) } }; if (this@Desk.exam?.id == exam.id) this@Desk.exam = null; marks() } }
    fun endExam() { examHalt?.stop() }

    /** Gives the connected model every task. cap: tokens after which it stops. Only the person's tap starts it. */
    fun examine(deep: Boolean, cap: Long) {
        val engine = lab ?: return
        val device = phone
        val providerId = if (device != null) "local" else provider(choices.provider)?.id ?: return
        if (!ready || exam?.busy == true || moving != null) return
        val c = choices
        val first = Exam(UUID.randomUUID().toString(), System.currentTimeMillis(), modelLabel, providerId, c.level, deep, all = tasks.size, now = "")
        val h = Halt()
        examHalt = h
        exam = first
        val card = Talk("exam", "", lang.of("تاقیکردنەوەی مۆدێل", "Trying out the model"))
        if (c.background) working(Moment.START, awake, card)
        scope.launch {
            val done = withContext(Dispatchers.IO) {
                try {
                    val remote = if (device == null) link() ?: throw Trouble(Trouble.Kind.KEY) else null
                    Examiner(tasks, File(root, "exam"), engine, c.lang, cap,
                        { if (device != null) phoneBrain(device, c.lang) else brainOf(requireNotNull(remote)) },
                        { if (device != null) null else helper(c, it)?.let(brainOf) }, { used ->
                            if (device == null) {
                                if (used.all > 0) count(used) else if (capped()) throw Trouble(Trouble.Kind.LIMIT)
                            }
                    }).run(first, h) { e -> scope.launch { if (exam?.busy == true && exam?.id == e.id) exam = e } }
                } catch (e: Trouble) { first.copy(now = null, trouble = e)
                } catch (e: Exception) { first.copy(now = null, trouble = Trouble(Trouble.Kind.OTHER, e.javaClass.simpleName)) }
            }
            if (done.marks.isNotEmpty()) withContext(Dispatchers.IO) { runCatching { marks.put(done) } }
            exam = done
            if (c.background) working(Moment.DONE, awake, card)
            marks()
        }
    }

    // ---- GitHub ---------------------------------------------------------------------

    var signing by mutableStateOf<Code?>(null); private set
    var signTrouble by mutableStateOf<Trouble?>(null); private set
    private var signHalt: Halt? = null

    suspend fun token(text: String) { withContext(Dispatchers.IO) { hub.token(text) }; check() }

    /** Asks GitHub for a code, shows it, and waits until the person has typed it there. */
    fun signIn(client: String) {
        cancelSign()
        signTrouble = null
        val h = Halt()
        signHalt = h
        scope.launch {
            try {
                val code = withContext(Dispatchers.IO) { hub.code(client, h) }
                if (signHalt !== h) return@launch
                signing = code
                val done = withContext(Dispatchers.IO) { hub.wait(client, code, h) }
                if (signHalt === h && done == null) signTrouble = Trouble(Trouble.Kind.GITHUB, lang.of("کۆدەکە بەسەرچوو یان ڕەت کرایەوە.", "The code ran out or was declined."))
                check()
            } catch (_: Stopped) {
            } catch (e: Trouble) { if (signHalt === h) signTrouble = e
            } catch (e: Exception) { if (signHalt === h) signTrouble = Trouble(Trouble.Kind.OTHER, e.javaClass.simpleName)
            } finally { if (signHalt === h) { signing = null; signHalt = null } }
        }
    }
    fun cancelSign() { signHalt?.stop(); signHalt = null; signing = null }
    fun signOut() { cancelSign(); follows.keys.forEach(::unfollow); scope.launch { withContext(Dispatchers.IO) { hub.forget() }; check() } }

    /** A chat that begins in this repository, or the chat being written moved into it. */
    fun enter(repo: Repo) { scope.launch { withContext(Dispatchers.IO) { repos.add(repo) }; refresh(); if (open.turns.isEmpty()) place(repo.id) else { keepDraft(); show(blank(repo.id)) } } }
    fun base(branch: String) { bases = bases + (open.id to branch) }

    private fun forge(repo: Repo, branch: Branch, halt: Halt) = object : Forge {
        override fun issues(number: Int) = if (number > 0) hub.issue(repo.name, number, halt) else hub.issues(repo.name, halt)
        override fun reviews() = branch.work.pull.let { if (it > 0) hub.reviews(repo.name, it, halt) else "This chat has no pull request yet." }
        override fun checks(): String {
            val sha = branch.work.head.ifEmpty { return "This chat's branch is not on GitHub yet, so nothing has checked it." }
            val (all, closed) = hub.checks(repo.name, sha, halt)
            val red = all.filter { it.good == false }
            return buildString {
                append("Checks of commit ").append(sha.take(7)).append(":\n")
                if (all.isEmpty()) append("none\n")
                all.forEach { append("- ").append(it.name).append(": ").append(when (it.good) { null -> "running"; true -> "passed"; false -> "FAILED" + if (it.step.isEmpty()) "" else " at step \"${it.step}\"" }).append('\n') }
                if (closed.isNotEmpty()) append("(The connection may not read: ${closed.joinToString()}.)\n")
                red.filter { it.job > 0 }.take(3).forEach { append("\n## Log of ").append(it.name).append("\n").append(try { hub.log(repo.name, it.job, halt) } catch (e: Trouble) { "(could not be read: ${e.say})" }).append('\n') }
            }
        }
    }

    /** Looks at the phone's own copy of a chat's branch. Nothing is asked of GitHub. */
    private fun look(talk: Talk) {
        if (talk.project !in repoList.map { it.id }) return
        scope.launch { withContext(Dispatchers.IO) { runCatching { near(talk) }.getOrNull() }?.let { s -> standing = standing + (talk.id to s.keep(standing[talk.id])) } }
    }
    private fun near(talk: Talk): Standing? = (shelf(talk) as? Branch)?.let { b -> synchronized(b.lock) { Standing(b.work, b.pending()) } }
    private fun Standing.keep(old: Standing?) = if (old?.work?.head != work.head) this else copy(pull = old.pull, checks = old.checks, closed = old.closed, behind = old.behind)

    /** Asks GitHub how the pull request and its checks are doing. */
    suspend fun ask(talk: Talk, halt: Halt = Halt()) {
        val repo = repo(talk.project) ?: return
        val s = withContext(Dispatchers.IO) {
            val here = near(talk) ?: return@withContext null
            if (here.work.branch.isEmpty()) return@withContext here
            val pull = if (here.work.pull > 0) hub.pull(repo.name, here.work.pull, halt) else null
            val head = hub.head(repo.name, here.work.branch, halt)
            val (checks, closed) = hub.checks(repo.name, here.work.head, halt)
            here.copy(pull = pull, checks = checks, closed = closed, behind = head != null && head != here.work.head)
        } ?: return
        standing = standing + (talk.id to s)
    }

    /** One commit with everything that GitHub does not have yet, and the pull request when there is none. Only a tap leads here. */
    suspend fun deliver(talk: Talk, title: String, body: String, halt: Halt = Halt()) {
        val repo = repo(talk.project) ?: return
        withContext(Dispatchers.IO) {
            val b = shelf(talk) as Branch
            val (at, changes) = synchronized(b.lock) { b.work to b.pending() }
            val branch = at.branch.ifEmpty { branchName(title, talk.id) }
            if (changes.isNotEmpty()) {
                val head = hub.commit(repo.name, branch, at.head.ifEmpty { at.base }, changes.associate { it.path to it.after }, title, fresh = at.head.isEmpty(), halt, projects.papers::bytes)
                // Kept at once: whatever fails next, the same commit is not made twice.
                b.change { it.copy(branch = branch) }
                b.sent(at, head)
            }
            if (b.work.pull == 0 && b.work.head.isNotEmpty()) {
                val pull = hub.propose(repo.name, branch, at.from, title, body, halt)
                b.change { it.copy(pull = pull.number, url = pull.url) }
            }
        }
        seen(talk)
        ask(talk, halt)
    }
    private suspend fun seen(talk: Talk) { withContext(Dispatchers.IO) { near(talk) }?.let { standing = standing + (talk.id to it.keep(standing[talk.id])) } }

    /** Takes in what others added to the branch. mine null: with a clash nothing is done and its paths come back. */
    suspend fun pull(talk: Talk, mine: Boolean?): List<String> {
        val repo = repo(talk.project) ?: return emptyList()
        val clash = withContext(Dispatchers.IO) {
            val b = shelf(talk) as Branch
            val sha = hub.head(repo.name, b.work.branch, Halt()) ?: throw Trouble(Trouble.Kind.GITHUB, "404")
            repos.fetch(hub, repo, sha, Halt())
            b.follow(sha, mine)
        }
        if (clash.isEmpty() || mine != null) ask(talk)
        return clash
    }

    private val following = HashMap<String, Pair<Job, Halt>>()

    /**
     * Waits for the checks without spending a token, lets the agent repair what failed, and sends
     * the repair to the same branch. At most three repairs and about forty minutes. It never merges,
     * and it stops when a repair touches what runs on GitHub.
     */
    fun follow(talk: Talk) {
        val id = talk.id
        if (local || follows[id]?.let { it.how == null } == true) return
        if (id !in allowed && talk.turns.any { it.model.startsWith(LOCAL_PREFIX) }) {
            consent = { if (open.id == id) follow(talk) }
            return
        }
        allowed = allowed + id
        val h = Halt()
        fun end(how: Follow.How) { follows = follows + (id to follows.getValue(id).copy(how = how)) }
        follows = follows + (id to Follow())
        if (choices.background) working(Moment.START, awake, talk)
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val until = System.currentTimeMillis() + 40 * 60_000
            var silent = 0
            var lost = 0
            try {
                while (true) {
                    try { ask(talk, h); lost = 0 } catch (e: Trouble) { if (!e.again || ++lost > 10) throw e }
                    val s = standing[id] ?: return@launch end(Follow.How.FAILED)
                    if (s.behind || s.pull?.open == false) return@launch end(Follow.How.MOVED)
                    val round = follows.getValue(id).round
                    when {
                        lost > 0 || s.waiting -> Unit
                        s.checks.isNullOrEmpty() -> if (++silent > 8) return@launch end(Follow.How.UNCHECKED)
                        s.green -> return@launch end(Follow.How.GREEN)
                        round == 3 -> return@launch end(Follow.How.TIRED)
                        else -> {
                            follows = follows + (id to Follow(round + 1))
                            val now = runs[id]?.let { it.job?.join(); null } ?: withContext(Dispatchers.IO) { chats.open(id) } ?: return@launch end(Follow.How.FAILED)
                            while (full) { h.check(); kotlinx.coroutines.delay(1000) }
                            h.check()
                            if (local) return@launch end(Follow.How.STOPPED)
                            val work = send(repairWords(lang), emptyList(), emptyList(), Mode.AGENT, flow = null, skill = null, into = if (open.id == id) open else now) ?: return@launch end(Follow.How.FAILED)
                            work.join()
                            h.check()
                            val last = withContext(Dispatchers.IO) { chats.open(id) }?.turns?.lastOrNull()
                            if (last?.end != End.DONE) return@launch end(Follow.How.FAILED)
                            seen(talk)
                            val open = standing[id]?.pending.orEmpty()
                            if (open.isEmpty()) return@launch end(Follow.How.NOTHING)
                            if (open.any { guarded(it.path) }) return@launch end(Follow.How.GUARDED)
                            h.check()
                            if (local) return@launch end(Follow.How.STOPPED)
                            deliver(talk, "Fix failing checks", "", h)
                            silent = 0
                        }
                    }
                    if (System.currentTimeMillis() > until) return@launch end(Follow.How.LATE)
                    withContext(Dispatchers.IO) { h.sleep(pause) }
                }
            } catch (_: Stopped) { end(Follow.How.STOPPED)
            } catch (_: Trouble) { end(Follow.How.FAILED)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (_: Exception) { end(Follow.How.FAILED)
            } finally {
                following.remove(id)
                if (choices.background) working(Moment.DONE, awake, talk)
            }
        }
        following[id] = job to h
        job.start()
    }
    private fun about(f: Attached) = "(${f.text.paper!!.ending.uppercase()}, ${size(f.text.weight)}. " + (if (office == null) "It cannot be read here.)" else "It is not in the project. Read it with read_file under this name${if (f.text.paper == Paper.PDF) ", and look at its pages with see_pages when they are scans, tables or forms" else ""}. When you change it, the new file is saved in the project.)")
    /** From a notice. False when nothing waits under that name any more. */
    fun answer(chat: String, permit: String, yes: Boolean): Boolean = runs[chat]?.permits?.find { it.id == permit }?.let { it.answer(yes); true } ?: false
    fun unfollow(id: String) { following[id]?.second?.stop() }

    companion object {
        /** More at once would only make each of them slower, and most providers refuse it. */
        const val RUNS = 4
        const val FILE = "Attached file: "
        private val MONTH = Regex("(used|spent|blind)\\.\\d{4}-\\d{2}")
        @Volatile private var one: Desk? = null
        fun of(context: Context): Desk = one ?: synchronized(this) {
            one ?: context.applicationContext.let { app ->
                val near = PhoneRuntime(app)
                Desk(app.noBackupFilesDir, app.getSharedPreferences("choices", Context.MODE_PRIVATE), Keystore(app), lab = Engine(app).also { Faults.watch(app, File(app.noBackupFilesDir, "faults.txt")) }, working = { moment, left, talk -> Working.set(app, moment, left, talk.id, talk.title) }, notes = app.getSharedPreferences("private_draft", Context.MODE_PRIVATE), questions = { app.assets.open("exam/tasks.json").use { it.readBytes().decodeToString() } },
                    shipped = { shipped(app.assets) }, studio = Darkroom(app), press = AndroidPress(app), asset = { name -> app.assets.open(name).use { it.readBytes().decodeToString() } },
                    hand = AndroidPhone(app) { Working.visible }, phoneBrain = near::brain, phoneModels = near.store::all, pen = PagePen(app, ::paletteOf))
            }.also { one = it }
        }
    }
}

internal const val ASK_LIMIT = 20_000

/** What decides how the repository itself is checked and released is changed only by the person. */
internal fun guarded(path: String) = path.startsWith(".github/") || path in setOf(".gitlab-ci.yml", ".travis.yml")

internal fun repairWords(l: Lang) = l.of("پشکنینەکانی GitHub شکستیان هێنا. لۆگەکان بخوێنەوە و هۆکارەکە چاک بکە. هیچ پشکنین یان تێستێک لامەبە و لاواز مەکە.", "The checks on GitHub failed. Read their logs and repair the cause. Do not skip or weaken any check or test.")

internal fun undo(library: Shelf, change: Change): Boolean = synchronized(library.lock) {
    val entry = library.at(change.path)
    val now = entry?.let { library.open(it) }
    if (now != change.after) return false
    if (change.before == null) library.remove(entry!!) else library.put(change.path, change.before)
    return true
}
