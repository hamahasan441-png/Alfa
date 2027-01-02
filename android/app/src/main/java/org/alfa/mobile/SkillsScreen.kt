package org.alfa.mobile

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal fun Skill.icon() = when (more["icon"]) {
    "globe" -> Icons.globe; "code" -> Icons.code; "list" -> Icons.list; "think" -> Icons.think; "spark" -> Icons.spark; "chat" -> Icons.chat; "search" -> Icons.search; "check" -> Icons.check
    "edit" -> Icons.edit; "file" -> Icons.file; "folder" -> Icons.folder; "share" -> Icons.share; "run" -> Icons.run; "image" -> Icons.image; "eye" -> Icons.eye; "sum" -> Icons.sum; "look" -> Icons.look
    "target" -> Icons.target; "chart" -> Icons.chart; "clock" -> Icons.clock; "phone" -> Icons.phone; "team" -> Icons.team; "branch" -> Icons.branch; "save" -> Icons.save; "warn" -> Icons.warn; "again" -> Icons.again; "merge" -> Icons.merge
    else -> if (kind == COMMAND) Icons.run else if (kind == EXPERT) Icons.team else if (own) Icons.save else Icons.spark
}

/** What went wrong while something was fetched, in the person's words. */
internal fun wrong(e: Exception, l: Lang): String = when {
    e is NotSkill -> l.of(e.ku, e.en)
    e is Trouble && e.kind == Trouble.Kind.GITHUB && e.say.startsWith("404") -> l.of("ئەمە نەدۆزرایەوە. ئەگەر ڕیپۆکە تایبەتە، لە سێتینگ GitHub ببەستەوە.", "This was not found. If the repository is private, connect GitHub in settings.")
    e is Trouble && e.kind == Trouble.Kind.GITHUB && e.say.startsWith("403") -> l.of("GitHub بۆ ئێستا ڕێگەی نەدا، زۆربەی کات لەبەر ژمارەی داواکارییەکان. دواتر هەوڵ بدەوە یان لە سێتینگ GitHub ببەستەوە.", "GitHub refused for now, usually because of too many requests. Try later, or connect GitHub in settings.")
    e is Trouble -> e.title(l)
    else -> l.of("نەتوانرا بخوێنرێتەوە.", "It could not be read.")
}

private fun kind(l: Lang, kind: String) = when (kind) { COMMAND -> l.of("فەرمان", "Command"); EXPERT -> l.of("شارەزا", "Expert"); else -> l.of("سکێڵ", "Skill") }

/** Ways of working that Alfa opens by itself when a task fits, or that are chosen for one message. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SkillsScreen(desk: Desk, go: (Screen) -> Unit, onBack: () -> Unit) {
    val l = lang
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var link by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<Found?>(null) }
    var seen by remember { mutableStateOf<Got?>(null) }
    /** Several that were read, before any is kept. */
    var batch by remember { mutableStateOf<List<Got>?>(null) }
    var lost by remember { mutableIntStateOf(0) }
    var step by remember { mutableStateOf("") }
    var pack by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var halt by remember { mutableStateOf<Halt?>(null) }
    var error by remember { mutableStateOf("") }
    DisposableEffect(Unit) { onDispose { halt?.stop() } }
    fun work(what: suspend (Halt) -> Unit) {
        val h = Halt()
        halt = h
        error = ""
        busy = true
        scope.launch {
            try { what(h) } catch (e: CancellationException) { throw e } catch (_: Stopped) { } catch (e: Exception) { error = wrong(e, l) } finally { busy = false; step = "" }
        }
    }
    suspend fun take(f: Found, all: List<Seen>, h: Halt, news: Boolean = false) {
        val got = desk.read(f, all, h, { lost = it }) { n -> if (all.size > 1) step = l.of("${l.num(n)} لە ${l.num(all.size)}", "$n of ${all.size}") }
        if (got.isEmpty()) throw NotSkill("هیچیان نەخوێندرایەوە.", "None of them could be read.")
        val new = if (news) got.filter { !it.same } else got
        if (new.isEmpty()) throw NotSkill("هەمان وەشانە، هیچ نەگۆڕاوە.", "It is the same version; nothing changed.")
        found = null
        if (new.size == 1) seen = new[0] else batch = new
    }
    /** What was found is taken as far as there is nothing to choose. */
    suspend fun show(first: Found, h: Halt) {
        val f = if (first.plugins.size == 1 && first.plugins[0].let { it.repo.isEmpty() }) desk.look(first, first.plugins[0], h) else first
        if (f.seen.size == 1 && f.plugins.isEmpty() && f.servers.isEmpty() && f.missing.isEmpty()) take(f, f.seen, h) else found = f
    }
    val context = LocalContext.current
    val file = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.data?.takeIf { r.resultCode == Activity.RESULT_OK }?.let { uri -> work { h -> show(withContext(Dispatchers.IO) {
            val at = context.contentResolver
            opened(runCatching { at.displayName(uri) }.getOrNull().orEmpty(), at.openInputStream(uri) ?: throw java.io.IOException())
        }, h) } }
    }
    val (own, builtIn) = desk.skills.partition { it.own }

    Column(Modifier.fillMaxSize()) {
        TopBar(t("سکێڵەکان", "Skills"), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally), Arrangement.spacedBy(16.dp)) {
            Text(t("سکێڵ ڕێنمایی شارەزایانەیە بۆ جۆرێکی کار. ئەلفا خۆی ئەوەی بۆ کارەکە دەگونجێت دەیکاتەوە، یان خۆت بۆ پەیامێک هەڵیدەبژێریت.", "A skill is expert advice for one kind of work. Alfa opens the one that fits by itself, or you choose one for a message."), color = palette.muted)
            val on = desk.skills.filter { it.on }
            Small(l.of("\u2068${l.num(on.size)}\u2069 چالاکن. لیستی ناوەکانیان نزیکەی ${l.short(on.filter { !it.quiet }.sumOf { it.cost }.toLong())} تۆکنە لە هەر داواکارییەکدا.", "${on.size} are on. The list of their names is about ${l.short(on.filter { !it.quiet }.sumOf { it.cost }.toLong())} tokens in every request."), Modifier.padding(horizontal = 6.dp))
            own.groupBy { it.pack }.toList().sortedBy { it.first }.forEach { (name, all) -> Section(if (name.isEmpty()) t("هی خۆت", "Yours") else t("پلەگین: ", "Plugin: ") + "\u2068$name\u2069") {
                all.forEach { s -> Way(s, l) { open = s.name } }
                if (name.isNotEmpty()) Line(Icons.gear, t("هەموو پلەگینەکە", "The whole plugin"), t("چالاککردن، نوێکردنەوە، ناردن، سڕینەوە", "Switch, update, send, delete")) { error = ""; pack = name }
            } }
            Section(t("لەگەڵ ئەپەکە هاتوون", "Came with the app")) { builtIn.forEach { s -> Way(s, l) { open = s.name } } }
            Section(t("هاوردەکردن", "Bring in more")) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp)) {
                    if (desk.connected) {
                        Small(t("بەستەری ڕیپۆیەک یان فۆڵدەرێک لە GitHub: یەک سکێڵ، چەند سکێڵ، پلەگین، یان کۆمەڵەیەکی پلەگین. تەنها لەو شوێنانەوە بیهێنە کە متمانەت پێیانە.", "The link of a repository or folder on GitHub: one skill, many, a plugin, or a collection of plugins. Only bring them from places you trust."))
                        OutlinedTextField(link, { link = it.take(300) }, Modifier.fillMaxWidth(), label = { Text(t("بەستەری GitHub", "GitHub link")) }, placeholder = { Text("github.com/anthropics/skills") }, singleLine = true,
                            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri), shape = RoundedCornerShape(14.dp))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (desk.connected) Button({ work { h -> show(desk.look(link, h), h) } }, enabled = !busy && link.isNotBlank(), shape = RoundedCornerShape(14.dp)) { Text(t("بیدۆزەرەوە", "Find")) }
                        OutlinedButton({ runCatching { file.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")) }.onFailure { error = l.of("هەڵبژێری فایل نەکرایەوە.", "The file picker did not open.") } }, enabled = !busy, shape = RoundedCornerShape(14.dp)) { Text(t("لە فایلەوە (ZIP یان SKILL.md)", "From a file (ZIP or SKILL.md)")) }
                        OutlinedButton({ work { h -> show(desk.look(), h) } }, enabled = !busy, shape = RoundedCornerShape(14.dp)) { Text(t("لە پرۆژەکەمەوە", "From my project")) }
                        if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterVertically).size(20.dp), palette.accent, 2.dp)
                        if (step.isNotEmpty()) Small(step, Modifier.align(Alignment.CenterVertically))
                    }
                    if (error.isNotEmpty()) Text(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, palette.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Small(t("دەتوانیت لە چاتدا بڵێیت «سکێڵێک بۆ … بدۆزەرەوە» یان «دروستی بکە». ئەلفا خۆی دەیدۆزێتەوە یان دەینووسێت، دەیپشکنێت و پێش زیادکردن لێت دەپرسێت.", "You can also say \"find a skill for …\" or \"make one\" in a chat. Alfa finds or writes it, checks it, and asks you before it is added."), Modifier.padding(horizontal = 6.dp))
        }
    }

    found?.let { f -> FoundSheet(desk, f, busy, step, error, go, { found = null }, { p -> work { h -> show(desk.look(f, p, h), h) } }, { found = f.flat() }) { all -> work { h -> take(f, all, h) } } }
    // Read, but not kept: the person decides with the whole text at hand.
    seen?.let { g ->
        val s = g.skill
        Sheet("\u2068${s.name}\u2069", { seen = null }) {
            Body(s, l, g.before)
            Column(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp)) {
                Checks(g.checks, l)
                Small(t("سەرەتا دەقەکە بخوێنەوە. سکێڵ دەبێتە بەشێک لەوەی بە مۆدێلەکە دەوترێت، بەڵام هیچ مۆڵەتێکی نوێی پێ نادات.", "Read the text first. A skill becomes part of what the model is told, but it gives it no new permission."))
                fun take(on: Boolean) = work { desk.take(listOf(s), on); seen = null }
                Button({ take(true) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), !busy, MaterialTheme.shapes.large) { Text(t("زیادی بکە و چالاکی بکە", "Add and switch on")) }
                TextButton({ take(false) }, Modifier.fillMaxWidth(), !busy) { Text(t("زیادی بکە، بەڵام ناچالاک", "Add, but leave it off")) }
                if (error.isNotEmpty()) Text(error, color = palette.error)
            }
        }
    }
    batch?.let { all -> Review(all, lost, busy, error, { batch = null }) { chosen, on -> work { desk.take(chosen.map { it.skill }, on); batch = null } } }
    own.filter { it.pack == pack && it.pack.isNotEmpty() }.takeIf { it.isNotEmpty() && seen == null && batch == null }?.let { all ->
        var deleting by remember { mutableStateOf(false) }
        Sheet("\u2068${all[0].pack}\u2069", { pack = null }) {
            Small(all[0].more["root"].orEmpty().let { r -> if (r.startsWith("project")) l.of("لە پرۆژەیەکی خۆتەوە", "From a project of yours") else if (r.startsWith("file/")) l.of("لە فایلی \u2068${r.drop(5)}\u2069ەوە", "From the file \u2068${r.drop(5)}\u2069") else "\u2068$r\u2069" } + l.of(" · ${l.num(all.count { it.on })} لە ${l.num(all.size)} چالاکە", " · ${all.count { it.on }} of ${all.size} on"), Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
            Toggle(Icons.spark, t("چالاک", "On"), t("هەموو بەشەکانی", "All of its parts"), all.all { it.on }) { desk.switch(all, it) }
            if (desk.connected && all[0].more["root"].orEmpty().startsWith("github.com/")) Option(t("گەڕان بەدوای وەشانی نوێ", "Look for a new version"), t("ئەوەی گۆڕاوە پیشانت دەدرێت پێش ئەوەی هیچ بگۆڕدرێت", "What changed is shown before anything is replaced"), Icons.again, enabled = !busy) { work { h -> val f = desk.again(all, h); take(f, f.seen, h, true) } }
            Option(t("ناردن وەک ZIP", "Send as a ZIP"), t("بۆ کەسێکی تر یان مۆبایلێکی تر", "To somebody else, or to another phone"), Icons.share) { hand(context, all, slug(all[0].pack).ifEmpty { "skills" }) }
            Option(t("سڕینەوە", "Delete"), "", Icons.trash, danger = true) { deleting = true }
            if (busy) Small(step.ifEmpty { t("سەیر دەکات…", "Looking…") }, Modifier.padding(14.dp))
            if (error.isNotEmpty()) Small(error, Modifier.padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite }, palette.ink)
        }
        if (deleting) Confirm(t("ئەم پلەگینە بسڕێتەوە؟", "Delete this plugin?"), l.of("\u2068${all[0].pack}\u2069 · ${l.num(all.size)} بەش", "${all[0].pack} · ${all.size} parts"), t("بسڕەوە", "Delete"), true, { deleting = false }) { desk.forget(all); pack = null }
    }
    desk.skills.find { it.name == open && seen == null }?.let { s ->
        var deleting by remember { mutableStateOf(false) }
        var news by remember { mutableStateOf("") }
        Sheet(s.title(l), { open = null }) {
            Body(s, l)
            Toggle(s.icon(), t("چالاک", "On"), if (s.quiet) t("تەنها خۆت دەستی پێ دەکەیت: لە چاتدا بنووسە ", "Only you begin it: in a chat, write ") + "\u2066/${s.name}\u2069" else t("ئەلفا خۆی کاتێک پێویست بوو بەکاری دەهێنێت", "Alfa uses it by itself when it fits"), s.on) { desk.switch(s, it) }
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
                Button({ desk.skill = s; open = null; go(Screen.CHAT) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.large) { Text(t("بۆ پەیامی داهاتوو بەکاری بهێنە", "Use it for my next message")) }
                if (s.own) FlowRow {
                    if (desk.connected && s.from.startsWith("github.com/")) TextButton({ news = ""; work { h ->
                        val w = s.from.split('/')
                        val path = w.drop(3).joinToString("/")
                        val f = desk.look(w[1] + "/" + w[2], h)
                        val now = desk.read(f, f.seen.find { it.path == path } ?: throw NotSkill("ئەم سکێڵە ئیتر لەو ڕیپۆیەدا نییە.", "This skill is no longer in that repository."), h)
                        val g = Got(now, examine(now, null, h), s)
                        if (g.same) news = l.of("هەمان وەشانە، هیچ نەگۆڕاوە.", "It is the same version; nothing changed.") else seen = g
                    } }, enabled = !busy) { Text(t("گەڕان بەدوای وەشانی نوێ", "Look for a new version")) }
                    TextButton({ hand(context, listOf(s), s.name) }) { Text(t("ناردن", "Send")) }
                    TextButton({ deleting = true }, colors = ButtonDefaults.textButtonColors(contentColor = palette.error)) { Text(t("سڕینەوە", "Delete")) }
                }
                (error.ifEmpty { news }).let { if (it.isNotEmpty()) Small(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, if (error.isNotEmpty()) palette.error else palette.muted) }
            }
        }
        if (deleting) Confirm(t("ئەم سکێڵە بسڕێتەوە؟", "Delete this skill?"), s.title(l), t("بسڕەوە", "Delete"), true, { deleting = false }) { desk.forget(s); open = null }
    }
}

@Composable
private fun Way(s: Skill, l: Lang, onClick: () -> Unit) = Line(s.icon(), "\u2068${s.title(l)}\u2069", if (s.on) (if (s.quiet) "\u2066/${s.name}\u2069 · " else "") + s.about(l).let { if (it.length > 140) it.take(140) + "…" else it } else t("ناچالاک", "Off"), onClick = onClick)

/** What a skill is, where it came from, and its text. */
@Composable
private fun Body(s: Skill, l: Lang, before: Skill? = null) {
    var text by remember { mutableStateOf<Pair<String, String>?>(null) }
    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(10.dp)) {
        Text(s.about(l), style = MaterialTheme.typography.bodyMedium.said)
        if (s.own) Small(listOf(kind(l, s.kind), s.from.trimEnd('/'), s.at.take(7), s.license).filter { it.isNotEmpty() }.joinToString(" · ") { "\u2068$it\u2069" })
        if (s.how.isNotEmpty()) Small(t("تێبینیی ئەلفا لەسەر بەکارهێنانی: ", "Alfa's note on using it: ") + "\u2068${s.how}\u2069", color = palette.ink)
        if (s.foreign) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.warn, null, Modifier.size(18.dp), tint = palette.muted)
            Small(t("هەندێک بەشی بۆ کۆمپیوتەر نووسراوە و لە مۆبایلدا کار ناکات. ئەلفا ئەوەی دەکرێت دەیکات و باقییەکەی دەڵێت.", "Parts of it were written for a computer and do not work on a phone. Alfa does what it can and says so about the rest."))
        }
    }
    Option(t("هەموو دەقەکە بخوێنەوە", "Read the whole text"), l.of("نزیکەی ${l.short(s.body.length / 4L)} تۆکن، تەنها کاتێک دەکرێتەوە", "About ${l.short(s.body.length / 4L)} tokens, only when it is opened"), Icons.file) { text = "SKILL.md" to s.body }
    if (before != null) Small(t("جێگەی ئەو وەشانە دەگرێتەوە کە هەتە. گۆڕانکارییەکان لە دەقەکەدا دیارن.", "Takes the place of the version you have. The text shows what changed."), Modifier.padding(horizontal = 14.dp, vertical = 6.dp), palette.ink)
    s.files.forEach { (name, body) -> Option("\u2068$name\u2069", icon = Icons.code) { text = name to body } }
    text?.let { (name, body) -> FileView(name, body, before?.let { if (name == "SKILL.md") it.body else it.files[name] }) { text = null } }
}

@Composable
private fun Checks(all: List<Seal>, l: Lang) = all.sortedBy { it.ok != false }.forEach { c -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Icon(when (c.ok) { true -> Icons.check; false -> Icons.warn; null -> Icons.eye }, when (c.ok) { true -> t("باشە", "Fine"); false -> t("ئاگاداربە", "Take care"); null -> t("تاقی نەکراوەتەوە", "Not tried") }, Modifier.size(16.dp), tint = if (c.ok == true) palette.accent else if (c.ok == false) palette.error else palette.muted)
    Small(l.of(c.ku, c.en), color = if (c.ok == false) palette.error else palette.muted)
} }

/** One of several that may all be chosen. */
@Composable
private fun Tick(name: String, say: String, icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean, warn: Boolean = false, onRead: (() -> Unit)? = null, onChange: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).toggleable(on, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Checkbox(on, null)
        Icon(icon, null, Modifier.size(20.dp), tint = palette.muted)
        Column(Modifier.weight(1f)) { Text(name, style = MaterialTheme.typography.titleSmall.said); if (say.isNotEmpty()) Small(say, color = if (warn) palette.error else palette.muted) }
    }
    if (onRead != null) Plain(Icons.eye, t("بیخوێنەرەوە", "Read it") + " " + name, color = palette.muted, onClick = onRead)
}

/** What lies at a link or in a file: plugins to choose from, or the parts of one. */
@Composable
private fun FoundSheet(desk: Desk, f: Found, busy: Boolean, step: String, error: String, go: (Screen) -> Unit, onClose: () -> Unit, onPlugin: (Plug) -> Unit, onAll: () -> Unit, onRead: (List<Seen>) -> Unit) {
    val l = lang
    var query by remember(f) { mutableStateOf("") }
    fun fits(s: String) = query.trim().lowercase() in s.lowercase()
    val where = if (f.repo.isNotEmpty()) f.repo else if (f.zip != null) f.place.removePrefix("file/") else t("لە فایلەکانی ئەم چاتەدا", "Among the files of this chat")
    Sheet(if (f.plugins.isNotEmpty()) l.of("\u2068${l.num(f.plugins.size)}\u2069 پلەگین دۆزرانەوە", "${f.plugins.size} plugins found") else if (f.pack.isNotEmpty()) "\u2068${f.pack}\u2069" else l.of("\u2068${l.num(f.seen.size)}\u2069 سکێڵ دۆزرانەوە", "${f.seen.size} skills found"), onClose) {
        Small("\u2068$where\u2069", Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
        if (f.say.isNotEmpty()) Text(f.say, Modifier.padding(horizontal = 14.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium.said)
        if (maxOf(f.seen.size, f.plugins.size) > 8) SearchField(query, t("گەڕان", "Search"), Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) { query = it }
        if (f.plugins.isNotEmpty()) {
            val fit = f.plugins.filter { fits(it.name + " " + it.say) }
            fit.take(60).forEach { p -> Option("\u2068${p.name}\u2069", p.say.let { if (it.length > 160) it.take(160) + "…" else it }, Icons.folder, enabled = !busy) { onPlugin(p) } }
            if (fit.size > 60) Small(l.of("${l.num(fit.size - 60)}ی تریش هەن. بگەڕێ بۆ ئەوەی دەتەوێت.", "${fit.size - 60} more. Search for the one you want."), Modifier.padding(14.dp))
            if (fit.isEmpty()) Small(t("هیچ نەدۆزرایەوە.", "Nothing was found."), Modifier.padding(14.dp))
            if (f.seen.isNotEmpty()) Option(t("هەمووی یەک یەک ببینە", "See everything one by one"), l.of("${l.num(f.seen.size)} بەش", "${f.seen.size} parts"), Icons.list, enabled = !busy, onClick = onAll)
            if (busy) Small(t("سەیر دەکات…", "Looking…"), Modifier.padding(14.dp))
        } else {
            val few = f.pack.isNotEmpty() || f.seen.size <= 12
            var chosen by remember(f) { mutableStateOf(if (few) f.seen.map { it.path }.toSet() else emptySet()) }
            val fit = f.seen.filter { fits(it.path) }
            if (f.seen.size > 1) TextButton({ chosen = if (chosen.containsAll(fit.map { it.path })) chosen - fit.map { it.path }.toSet() else chosen + fit.map { it.path } }) { Text(if (chosen.containsAll(fit.map { it.path })) t("هیچیان هەڵمەبژێرە", "Choose none") else t("هەموویان هەڵبژێرە", "Choose all")) }
            fit.take(150).forEach { s -> Tick("\u2068${s.name}\u2069", kind(l, s.kind) + " · \u2068${s.path}\u2069", if (s.kind == COMMAND) Icons.run else if (s.kind == EXPERT) Icons.team else Icons.spark, s.path in chosen) { chosen = if (it) chosen + s.path else chosen - s.path } }
            if (fit.size > 150) Small(l.of("${l.num(fit.size - 150)}ی تریش هەن. بگەڕێ بۆ ئەوەی دەتەوێت.", "${fit.size - 150} more. Search for the one you want."), Modifier.padding(14.dp))
            if (fit.isEmpty() && f.seen.isNotEmpty()) Small(t("هیچ نەدۆزرایەوە.", "Nothing was found."), Modifier.padding(14.dp))
            if (desk.connected) f.servers.forEach { s ->
                val joined = desk.servers.any { it.host == runCatching { java.net.URI(s.url).host }.getOrNull() }
                Option("\u2068${s.name}\u2069", if (joined) t("بەستراوەتەوە", "Connected") else t("سێرڤەری ئامراز. لە پەڕەی سێرڤەرەکان دەیبەستیتەوە", "A server of tools. You connect it on the servers screen") + (if (s.key) t("، و کلیلی پێویستە", ", and it needs a key") else "") + " · \u2068${s.url}\u2069", Icons.link, enabled = !joined && !busy) { desk.address = s; onClose(); go(Screen.SERVERS) }
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                Checks(f.missing, l)
                val n = f.seen.count { it.path in chosen }
                if (f.seen.isNotEmpty()) Button({ onRead(f.seen.filter { it.path in chosen }) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), !busy && n in 1..100, MaterialTheme.shapes.large) { Text(if (busy) step.ifEmpty { t("دەیخوێنێتەوە…", "Reading…") } else l.of("${l.num(n)} بخوێنەوە و بپشکنە", "Read and check $n")) }
                if (n > 100) Small(t("لە یەک جاردا زۆرترین ١٠٠.", "At most 100 at a time."))
            }
        }
        if (error.isNotEmpty()) Text(error, Modifier.padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite }, palette.error)
    }
}

/** Several that were read and checked. What is hidden or sly in one leaves it out until the person chooses it. */
@Composable
private fun Review(all: List<Got>, lost: Int, busy: Boolean, error: String, onClose: () -> Unit, onTake: (List<Got>, Boolean) -> Unit) {
    val l = lang
    var chosen by remember(all) { mutableStateOf(all.filter { !it.sly && !it.same }.map { it.skill.from }.toSet()) }
    var look by remember { mutableStateOf<Got?>(null) }
    Sheet(t("خوێندرانەوە و پشکنران", "Read and checked"), onClose) {
        Small(t("هێشتا هیچیان هەڵنەگیراوە. بە چاوەکە دەقی هەر یەکێکیان بخوێنەوە.", "None of them is kept yet. Read the text of any with the eye."), Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
        if (lost > 0) Small(l.of("${l.num(lost)}یان نەخوێندرانەوە.", "$lost could not be read."), Modifier.padding(horizontal = 14.dp, vertical = 4.dp), palette.error)
        all.sortedBy { if (it.sly) 0 else 1 }.forEach { g ->
            val bad = g.checks.filter { it.ok == false }
            Tick("\u2068${g.skill.name}\u2069" + if (g.same) t(" · هەتە", " · you have it") else if (g.before != null) t(" · گۆڕاوە", " · changed") else "", if (bad.isNotEmpty()) bad.joinToString("\n") { l.of(it.ku, it.en) } else g.skill.say.let { if (it.length > 120) it.take(120) + "…" else it }, g.skill.icon(), g.skill.from in chosen, bad.isNotEmpty(), { look = g }) { chosen = if (it) chosen + g.skill.from else chosen - g.skill.from }
        }
        Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            val take = all.filter { it.skill.from in chosen }
            val cost = take.filter { !it.skill.quiet }.sumOf { it.skill.cost }
            Small(t("دەبنە بەشێک لەوەی بە مۆدێلەکە دەوترێت، بەڵام هیچ مۆڵەتێکی نوێی پێ نادەن.", "They become part of what the model is told, but give it no new permission.") + if (cost > 0) l.of(" لە هەر داواکارییەکدا نزیکەی ${l.short(cost.toLong())} تۆکنی زیاتر.", " About ${l.short(cost.toLong())} more tokens in every request.") else "")
            Button({ onTake(take, true) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), !busy && take.isNotEmpty(), MaterialTheme.shapes.large) { Text(l.of("${l.num(take.size)} زیاد بکە و چالاکیان بکە", "Add ${take.size} and switch on")) }
            TextButton({ onTake(take, false) }, Modifier.fillMaxWidth(), !busy && take.isNotEmpty()) { Text(t("زیادیان بکە، بەڵام ناچالاک", "Add, but leave them off")) }
            if (error.isNotEmpty()) Text(error, color = palette.error)
        }
    }
    look?.let { g -> FileView(g.skill.name, (listOf("SKILL.md" to g.skill.body) + g.skill.files.toList()).joinToString("\n\n") { (n, t) -> if (g.skill.files.isEmpty()) t else "===== $n =====\n\n$t" }, g.before?.body?.takeIf { g.skill.files.isEmpty() }) { look = null } }
}

/** Gives them to another app as one archive. */
private fun hand(context: Context, all: List<Skill>, name: String) { runCatching {
    val dir = File(context.cacheDir, "pictures/skills").apply { mkdirs() }
    val file = File(dir, "$name.zip").apply { writeBytes(packed(all, name)) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".pictures", file)
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).apply { clipData = ClipData.newRawUri(null, uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}.onFailure(Faults::note) }
