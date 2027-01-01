package org.alfa.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun Skill.icon() = when (more["icon"]) {
    "globe" -> Icons.globe; "code" -> Icons.code; "list" -> Icons.list; "think" -> Icons.think; "spark" -> Icons.spark; "chat" -> Icons.chat; "search" -> Icons.search; "check" -> Icons.check
    "edit" -> Icons.edit; "file" -> Icons.file; "folder" -> Icons.folder; "share" -> Icons.share; "run" -> Icons.run; "image" -> Icons.image; "eye" -> Icons.eye; "sum" -> Icons.sum; "look" -> Icons.look
    "target" -> Icons.target; "clock" -> Icons.clock; "phone" -> Icons.phone; "team" -> Icons.team; "branch" -> Icons.branch; "save" -> Icons.save; "warn" -> Icons.warn; "again" -> Icons.again; "merge" -> Icons.merge
    else -> if (own) Icons.save else Icons.spark
}

/** What went wrong while something was fetched, in the person's words. */
internal fun wrong(e: Exception, l: Lang): String = when {
    e is NotSkill -> l.of(e.ku, e.en)
    e is Trouble && e.kind == Trouble.Kind.GITHUB && e.say.startsWith("404") -> l.of("ئەمە نەدۆزرایەوە. ئەگەر ڕیپۆکە تایبەتە، لە سێتینگ GitHub ببەستەوە.", "This was not found. If the repository is private, connect GitHub in settings.")
    e is Trouble && e.kind == Trouble.Kind.GITHUB && e.say.startsWith("403") -> l.of("GitHub بۆ ئێستا ڕێگەی نەدا، زۆربەی کات لەبەر ژمارەی داواکارییەکان. دواتر هەوڵ بدەوە یان لە سێتینگ GitHub ببەستەوە.", "GitHub refused for now, usually because of too many requests. Try later, or connect GitHub in settings.")
    e is Trouble -> e.title(l)
    else -> l.of("نەتوانرا بخوێنرێتەوە.", "It could not be read.")
}

/** Ways of working that Alfa opens by itself when a task fits, or that are chosen for one message. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SkillsScreen(desk: Desk, go: (Screen) -> Unit, onBack: () -> Unit) {
    val l = lang
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var link by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<Found?>(null) }
    var seen by remember { mutableStateOf<Skill?>(null) }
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
            try { what(h) } catch (e: CancellationException) { throw e } catch (_: Stopped) { } catch (e: Exception) { error = wrong(e, l) } finally { busy = false }
        }
    }
    fun pick(f: Found, s: Seen) = work { h -> seen = desk.read(f, s, h); found = null }
    fun look(what: suspend (Halt) -> Found) = work { h -> val f = what(h); if (f.seen.size == 1) { seen = desk.read(f, f.seen[0], h); found = null } else found = f }
    val (own, builtIn) = desk.skills.partition { it.own }

    Column(Modifier.fillMaxSize()) {
        TopBar(t("سکێڵەکان", "Skills"), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally), Arrangement.spacedBy(16.dp)) {
            Text(t("سکێڵ ڕێنمایی شارەزایانەیە بۆ جۆرێکی کار. ئەلفا خۆی ئەوەی بۆ کارەکە دەگونجێت دەیکاتەوە، یان خۆت بۆ پەیامێک هەڵیدەبژێریت.", "A skill is expert advice for one kind of work. Alfa opens the one that fits by itself, or you choose one for a message."), color = palette.muted)
            val on = desk.skills.filter { it.on }
            Small(l.of("\u2068${l.num(on.size)}\u2069 چالاکن. لیستی ناوەکانیان نزیکەی ${l.short(on.sumOf { it.cost }.toLong())} تۆکنە لە هەر داواکارییەکدا.", "${on.size} are on. The list of their names is about ${l.short(on.sumOf { it.cost }.toLong())} tokens in every request."), Modifier.padding(horizontal = 6.dp))
            if (own.isNotEmpty()) Section(t("هی خۆت", "Yours")) { own.forEach { s -> Way(s, l) { open = s.name } } }
            Section(t("لەگەڵ ئەپەکە هاتوون", "Came with the app")) { builtIn.forEach { s -> Way(s, l) { open = s.name } } }
            Section(t("هێنانی سکێڵێکی تر", "Bring in another")) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp)) {
                    if (desk.connected) {
                        Small(t("بەستەری ڕیپۆیەک یان فۆڵدەرێک لە GitHub کە فایلی SKILL.md ی تێدایە. تەنها لەو ڕیپۆیانەوە بیهێنە کە متمانەت پێیانە.", "The link of a repository or folder on GitHub that has a SKILL.md file. Only bring skills from places you trust."))
                        OutlinedTextField(link, { link = it.take(300) }, Modifier.fillMaxWidth(), label = { Text(t("بەستەری GitHub", "GitHub link")) }, placeholder = { Text("github.com/anthropics/skills") }, singleLine = true,
                            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri), shape = RoundedCornerShape(14.dp))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (desk.connected) Button({ look { desk.look(link, it) } }, enabled = !busy && link.isNotBlank(), shape = RoundedCornerShape(14.dp)) { Text(t("بیدۆزەرەوە", "Find")) }
                        OutlinedButton({ look { desk.look().also { f -> if (f.seen.isEmpty()) throw NotSkill("لە فایلەکانی ئەم چاتەدا هیچ SKILL.md ێک نییە.", "There is no SKILL.md among the files of this chat.") } } }, enabled = !busy, shape = RoundedCornerShape(14.dp)) { Text(t("لە پرۆژەکەمەوە", "From my project")) }
                        if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterVertically).size(20.dp), palette.accent, 2.dp)
                    }
                    if (error.isNotEmpty()) Text(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, palette.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Small(t("دەتوانیت لە چاتدا بڵێیت «سکێڵێک بۆ … بدۆزەرەوە» یان «دروستی بکە». ئەلفا خۆی دەیدۆزێتەوە یان دەینووسێت، دەیپشکنێت و پێش زیادکردن لێت دەپرسێت.", "You can also say \"find a skill for …\" or \"make one\" in a chat. Alfa finds or writes it, checks it, and asks you before it is added."), Modifier.padding(horizontal = 6.dp))
        }
    }

    found?.let { f ->
        Sheet(l.of("\u2068${l.num(f.seen.size)}\u2069 سکێڵ دۆزرانەوە", "${f.seen.size} skills found"), { found = null }) {
            Small(f.repo.ifEmpty { t("لە فایلەکانی ئەم چاتەدا", "Among the files of this chat") }, Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
            var query by remember(f) { mutableStateOf("") }
            if (f.seen.size > 8) SearchField(query, t("گەڕان", "Search"), Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) { query = it }
            val fit = f.seen.filter { query.trim().lowercase() in it.path.lowercase() }
            fit.take(60).forEach { s -> Option("\u2068${s.name}\u2069", "\u2068${s.path}\u2069", Icons.spark, enabled = !busy) { pick(f, s) } }
            if (fit.size > 60) Small(l.of("${l.num(fit.size - 60)}ی تریش هەن. بگەڕێ بۆ ئەوەی دەتەوێت.", "${fit.size - 60} more. Search for the one you want."), Modifier.padding(14.dp))
            if (fit.isEmpty()) Small(t("هیچ نەدۆزرایەوە.", "Nothing was found."), Modifier.padding(14.dp))
            if (error.isNotEmpty()) Text(error, Modifier.padding(14.dp), palette.error)
        }
    }
    // Read, but not kept: the person decides with the whole text at hand.
    seen?.let { s ->
        Sheet("\u2068${s.name}\u2069", { seen = null }) {
            Body(s, l)
            Column(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp)) {
                Small(t("سەرەتا دەقەکە بخوێنەوە. سکێڵ دەبێتە بەشێک لەوەی بە مۆدێلەکە دەوترێت، بەڵام هیچ مۆڵەتێکی نوێی پێ نادات.", "Read the text first. A skill becomes part of what the model is told, but it gives it no new permission."))
                fun take(on: Boolean) = work { val kept = desk.take(s); if (on) desk.switch(kept, true); seen = null }
                Button({ take(true) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), !busy, MaterialTheme.shapes.large) { Text(t("زیادی بکە و چالاکی بکە", "Add and switch on")) }
                TextButton({ take(false) }, Modifier.fillMaxWidth(), !busy) { Text(t("زیادی بکە، بەڵام ناچالاک", "Add, but leave it off")) }
            }
        }
    }
    desk.skills.find { it.name == open && seen == null }?.let { s ->
        var deleting by remember { mutableStateOf(false) }
        var news by remember { mutableStateOf("") }
        Sheet(s.title(l), { open = null }) {
            Body(s, l)
            Toggle(s.icon(), t("چالاک", "On"), t("ئەلفا خۆی کاتێک پێویست بوو بەکاری دەهێنێت", "Alfa uses it by itself when it fits"), s.on) { desk.switch(s, it) }
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
                Button({ desk.skill = s; open = null; go(Screen.CHAT) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.large) { Text(t("بۆ پەیامی داهاتوو بەکاری بهێنە", "Use it for my next message")) }
                if (s.own) FlowRow {
                    if (desk.connected && s.from.startsWith("github.com/")) TextButton({ news = ""; work { h ->
                        val w = s.from.split('/')
                        val path = w.drop(3).joinToString("/")
                        val f = desk.look(w[1] + "/" + w[2], h)
                        val now = desk.read(f, f.seen.find { it.path == path } ?: throw NotSkill("ئەم سکێڵە ئیتر لەو ڕیپۆیەدا نییە.", "This skill is no longer in that repository."), h)
                        if (now.body == s.body && now.files == s.files && now.say == s.say) news = l.of("هەمان وەشانە، هیچ نەگۆڕاوە.", "It is the same version; nothing changed.") else seen = now
                    } }, enabled = !busy) { Text(t("گەڕان بەدوای وەشانی نوێ", "Look for a new version")) }
                    TextButton({ deleting = true }, colors = ButtonDefaults.textButtonColors(contentColor = palette.error)) { Text(t("سڕینەوە", "Delete")) }
                }
                (error.ifEmpty { news }).let { if (it.isNotEmpty()) Small(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, if (error.isNotEmpty()) palette.error else palette.muted) }
            }
        }
        if (deleting) Confirm(t("ئەم سکێڵە بسڕێتەوە؟", "Delete this skill?"), s.title(l), t("بسڕەوە", "Delete"), true, { deleting = false }) { desk.forget(s); open = null }
    }
}

@Composable
private fun Way(s: Skill, l: Lang, onClick: () -> Unit) = Line(s.icon(), "\u2068${s.title(l)}\u2069", if (s.on) s.about(l).let { if (it.length > 140) it.take(140) + "…" else it } else t("ناچالاک", "Off"), onClick = onClick)

/** What a skill is, where it came from, and its text. */
@Composable
private fun Body(s: Skill, l: Lang) {
    var text by remember { mutableStateOf<Pair<String, String>?>(null) }
    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(10.dp)) {
        Text(s.about(l), style = MaterialTheme.typography.bodyMedium.said)
        if (s.own) Small(listOf(s.from.trimEnd('/'), s.at.take(7), s.license).filter { it.isNotEmpty() }.joinToString(" · ") { "\u2068$it\u2069" })
        if (s.how.isNotEmpty()) Small(t("تێبینیی ئەلفا لەسەر بەکارهێنانی: ", "Alfa's note on using it: ") + "\u2068${s.how}\u2069", color = palette.ink)
        if (s.foreign) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.warn, null, Modifier.size(18.dp), tint = palette.muted)
            Small(t("هەندێک بەشی بۆ کۆمپیوتەر نووسراوە و لە مۆبایلدا کار ناکات. ئەلفا ئەوەی دەکرێت دەیکات و باقییەکەی دەڵێت.", "Parts of it were written for a computer and do not work on a phone. Alfa does what it can and says so about the rest."))
        }
    }
    Option(t("هەموو دەقەکە بخوێنەوە", "Read the whole text"), l.of("نزیکەی ${l.short(s.body.length / 4L)} تۆکن، تەنها کاتێک دەکرێتەوە", "About ${l.short(s.body.length / 4L)} tokens, only when it is opened"), Icons.file) { text = "SKILL.md" to s.body }
    s.files.forEach { (name, body) -> Option("\u2068$name\u2069", icon = Icons.code) { text = name to body } }
    text?.let { (name, body) -> FileView(name, body) { text = null } }
}
