package org.alfa.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.Role as Kind

@Composable
internal fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(title, Modifier.padding(start = 6.dp).semantics { heading() }, palette.muted, style = MaterialTheme.typography.labelMedium)
    Card { Column(Modifier.padding(vertical = 4.dp), content = content) }
}

@Composable
internal fun Line(icon: ImageVector, name: String, value: String = "", danger: Boolean = false, onClick: () -> Unit) {
    val ink = if (danger) palette.error else palette.ink
    Row(Modifier.fillMaxWidth().clickable(role = Kind.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = ink)
        Column(Modifier.weight(1f)) {
            Text(name, color = ink, style = MaterialTheme.typography.bodyLarge)
            if (value.isNotEmpty()) Text(value, color = palette.muted, style = MaterialTheme.typography.bodySmall.said, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.next, null, Modifier.size(16.dp), tint = palette.muted)
    }
}

@Composable
internal fun Toggle(icon: ImageVector, name: String, say: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Kind.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp))
        Column(Modifier.weight(1f)) { Text(name, style = MaterialTheme.typography.bodyLarge); Small(say) }
        Switch(on, null, colors = SwitchDefaults.colors(uncheckedTrackColor = palette.tint, uncheckedBorderColor = palette.muted, uncheckedThumbColor = palette.muted))
    }
}
@Composable
internal fun SettingsScreen(desk: Desk, go: (Screen) -> Unit, onBack: () -> Unit) {
    val l = lang
    val c = desk.choices
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf("") }
    val close = { open = "" }
    Column(Modifier.fillMaxSize()) {
        TopBar(t("سێتینگ", "Settings"), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally), Arrangement.spacedBy(22.dp)) {
            Section(t("مۆدێل", "Model")) {
                Line(Icons.phone, t("زیرەکی ناوخۆیی", "On-device AI"), desk.phone?.label ?: t("هەڵبژاردنی مۆدێل", "Choose a model")) { go(Screen.LOCAL_AI) }
                if (desk.connected && !desk.local) {
                    val p = provider(c.provider)
                    Line(Icons.key, t("پرۆڤایدەر و مۆدێل", "Provider and model"), if (p != null && desk.ready) "${p.title(l)} · ${c.model}" else t("هیچ مۆدێلێک نەبەستراوەتەوە", "No model is connected")) { go(Screen.CONNECT) }
                    Line(Icons.share, t("ناردنی چات بۆ پرۆڤایدەر", "Sending chats to the provider"), c.outside.title(l)) { open = "outside" }
                    val used by produceState(Triple(0L, 0.0, 0L), desk.runs, desk.exam?.busy) { value = Triple(desk.month, desk.spent, desk.blind) }
                    Line(Icons.sum, t("سنووری مانگانە", "Monthly limit"), listOfNotNull(l.cap(c.limit * 1000).takeIf { c.limit > 0 || c.dollars == 0 }, l.money(c.dollars.toDouble()).takeIf { c.dollars > 0 }).joinToString(t("، ", ", ")) + t(" · بەکارهاتوو: ", " · used: ") + (l.short(used.first) + t(" تۆکن", " tokens")) + if (used.second > 0) t("، ", ", ") + l.money(used.second) + if (used.third > 0) "+" else "" else "") { open = "limit" }
                    if (p != null && desk.ready) Line(Icons.coin, t("نرخی مۆدێلەکە", "Price of the model"), priceLine(desk, p, l)) { open = "price" }
                    Line(Icons.image, t("دروستکردنی وێنە", "Making pictures"), if (c.painter == NOBODY) t("ناچالاکە", "Off") else desk.painting()?.let { (x, m) -> "${x.title(l)} · \u2068${m.substringAfterLast('/')}\u2069" } ?: t("کلیلی OpenRouter، OpenAI، Gemini یان xAI پێویستە", "Needs a key of OpenRouter, OpenAI, Gemini or xAI")) { open = "painter" }
                }
                if (desk.ready && desk.lab != null) Line(Icons.target, t("تاقیکردنەوەی مۆدێلەکە", "Try out the model"), t("دە ئەرکی ڕاستەقینە، ئەپەکە خۆی وەڵامەکان دەپشکنێت", "Ten real tasks, and the app itself checks the answers")) { go(Screen.EXAM) }
            }
            if (desk.connected) Section(t("پەیوەندییەکان", "Connections")) {
                Line(Icons.branch, "GitHub", desk.account?.let { t("بەستراوە بە ", "Connected as ") + "\u2068${it.login}\u2069" } ?: t("ڕیپۆکانت، لق و داواکاری تێکەڵکردن", "Your repositories, branches and pull requests")) { go(Screen.GITHUB) }
                Line(Icons.link, t("سێرڤەرەکانی MCP", "MCP servers"), if (desk.servers.isEmpty()) t("ئامرازی زیاتر لە سێرڤەری ترەوە", "More tools, from other servers") else desk.servers.joinToString(t("، ", ", ")) { "\u2068${it.name}\u2069" }) { go(Screen.SERVERS) }
            }
            Section(t("ئەجێنت", "Agent")) {
                Line(Icons.eye, t("پرسیار پێش گۆڕینی فایل", "Ask before changing files"), c.ask.title(l)) { open = "ask" }
                if (desk.connected && !desk.local) {
                    Toggle(Icons.spark, t("دۆزینەوەی سکێڵ و ئامراز", "Find skills and tools"), t("ئەلفا خۆی دەگەڕێت و دەیانپشکنێت. وشەی گەڕان بۆ GitHub و تۆماری MCP دەچێت. زیادکردن هەمیشە بە ڕەزامەندیی تۆیە", "Alfa searches and checks them by itself. Search words go to GitHub and the MCP registry. Adding always needs your yes"), c.finds) { desk.choose(c.copy(finds = it)) }
                    Toggle(Icons.globe, t("گەڕان لە وێب", "Web search"), t("وشەی گەڕان بۆ DuckDuckGo دەچێت", "Search words go to DuckDuckGo"), c.web) { desk.choose(c.copy(web = it)) }
                    Toggle(Icons.bell, t("کارکردن لە پشتەوە", "Work in the background"), t("کاتێک ئەپێکی تر دەکەیتەوە بەردەوام دەبێت", "Keeps going while another app is open"), c.background) { desk.choose(c.copy(background = it)) }
                }
                if (desk.connected && !desk.local) Line(Icons.hand, t("مۆبایل", "Phone"), if (c.phone) t("زەنگ، ڕۆژژمێر، نامە، پەیوەندی، ئەپەکان", "Alarms, calendar, messages, calls, apps") else t("ناچالاکە", "Off")) { go(Screen.PHONE) }
                Line(Icons.spark, t("سکێڵەکان", "Skills"), l.of("${l.num(desk.skills.count { it.on })} چالاکن", "${desk.skills.count { it.on }} are on")) { go(Screen.SKILLS) }
                Line(Icons.edit, t("ڕێنمایی تایبەت", "Custom instructions"), c.instructions.ifBlank { t("ئەلفا چۆن وەڵامت بداتەوە؟", "How should Alfa answer you?") }) { open = "instructions" }
                if (desk.connected && !desk.local) Toggle(Icons.chat, t("بینینی چاتەکانی پێشوو", "Earlier chats"), t("کاتێک پێویست بێت لە چاتەکانی هەمان پرۆژەدا دەگەڕێت", "Alfa may look into other chats of the same project when it helps"), c.recall) { desk.choose(c.copy(recall = it)) }
                Line(Icons.save, t("بیرگەی پرۆژەکان", "Project memory"), t("ئەو شتانەی ئەلفا لەبیری دەمێنێت", "What Alfa remembers")) { open = "memory" }
            }
            if (desk.connected || desk.local) Section(t("ئەڵترا و ئامانج", "Ultra and goals")) {
                Line(Icons.clock, t("سنوورەکان", "Limits"), l.span(c.minutes) + t(" بۆ هەر ئامانجێک، ", " for a goal, ") + l.cap(c.cap) + t(" بۆ هەر داواکارییەک", " for one request")) { open = "limits" }
                Toggle(Icons.branch, t("تاقیکردنەوەی چەند ڕێگایەک", "Try several ways"), t("بەشە سەختەکان بە دوو سێ شێوە دروست دەکات و باشترینیان دەهێڵێتەوە. تۆکنی زیاتری دەوێت", "Builds a hard part in two or three ways and keeps the best. It uses more tokens"), c.ways) { desk.choose(c.copy(ways = it)) }
                if (!desk.local) Sort.entries.forEach { s -> Line(when (s) { Sort.READ -> Icons.search; Sort.WRITE -> Icons.edit; Sort.CHECK -> Icons.eye }, l.of("مۆدێلی ${s.title(l)}", "Model for the ${s.title(l).lowercase()}"), c.helpers[s]?.let { h -> "${provider(h.substringBefore('|'))?.title(l)} · \u2068${h.substringAfter('|')}\u2069" } ?: t("هەمان مۆدێلی چات", "The model of the chat")) { open = "helper." + s.name } }
            }
            Section(t("ئەپ", "App")) {
                Line(Icons.globe, t("زمان", "Language"), l.title) { open = "lang" }
                Line(Icons.look, t("ڕووکار", "Appearance"), c.look.title(l)) { open = "look" }
            }
            Section(t("زانیارییەکانت", "Your data")) {
                Line(Icons.folder, t("پرۆژە و فایلەکان", "Projects and files")) { go(Screen.FILES) }
                BackupLines(desk)
                Line(Icons.trash, t("سڕینەوەی هەموو چاتەکان", "Delete all chats"), danger = true) { open = "clear" }
            }
            Section(t("دەربارە", "About")) {
                val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
                val rows = remember(l) { listOf(l.of("وەشان", "Version") to l.num(version)) + facts(context, l) }
                Line(Icons.warn, t("تۆماری هەڵەکان", "Error record"), t("تەنها ئەگەر خۆت بینێریت دەڕوات", "It leaves the phone only if you send it")) { open = "faults" }
                rows.forEach { (name, value) -> Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) { Text(name, Modifier.weight(0.4f), palette.muted, style = MaterialTheme.typography.bodyMedium); Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium) } }
                Small(if (desk.connected) t("چات، فایل و کلیلەکانت لەسەر ئەم مۆبایلە دەمێننەوە. پەیامەکانت تەنها بۆ ئەو پرۆڤایدەرە دەچن کە خۆت هەڵتبژاردووە.", "Your chats, files and keys stay on this phone. Messages go only to the provider you chose.") else t("ئەم وەشانە مۆڵەتی ئینتەرنێتی نییە. مۆدێلی ناوخۆیی یان نموونە بەکاربهێنە.", "This version has no internet permission. Use an imported model or try the sample."), Modifier.padding(16.dp))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    Sort.entries.find { open == "helper." + it.name }?.let { HelperSheet(desk, it, close) }
    when (open) {
        "painter" -> PainterSheet(desk, close)
        "faults" -> Sheet(t("تۆماری هەڵەکان", "Error record"), close) {
            var gone by remember { mutableStateOf(false) }
            val text by produceState<String?>(null, gone) { value = withContext(Dispatchers.IO) { Faults.read(context) } }
            val say = text
            Small(t("تەنها جۆری هەڵە و شوێنەکەی لە کۆدی ئەپەکەدا. هیچ چات، فایل یان کلیلێکی تێدا نییە.", "Only the kinds of errors and where in the app's code they happened. No chat, file or key is in it."), Modifier.padding(horizontal = 14.dp))
            if (say == null) Small(t("هیچ هەڵەیەک تۆمار نەکراوە.", "No error is on record."), Modifier.padding(14.dp))
            else {
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                    Text(say, Modifier.padding(14.dp).fillMaxWidth().background(palette.code, RoundedCornerShape(10.dp)).padding(10.dp).heightIn(max = 320.dp).verticalScroll(rememberScrollState()), palette.codeInk, style = Mono)
                }
                Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp)) {
                    Button({ share(context, say) }, shape = RoundedCornerShape(14.dp)) { Text(t("ناردن", "Share")) }
                    TextButton({ Faults.clear(); gone = !gone }) { Text(t("سڕینەوە", "Delete")) }
                }
            }
        }
        "limits" -> Limits(desk, close)
        "outside" -> Sheet(t("ناردنی چات بۆ پرۆڤایدەر", "Sending chats to the provider"), close) { Outside.entries.forEach { o -> Option(o.title(l), "", null, c.outside == o) { desk.choose(c.copy(outside = o)); close() } } }
        "limit" -> LimitSheet(desk, close)
        "price" -> provider(c.provider)?.let { PriceSheet(desk, it, c.model, close) } ?: close()
        "ask" -> Sheet(t("پرسیار پێش گۆڕینی فایل", "Ask before changing files"), close) { Ask.entries.forEach { a -> Option(a.title(l), a.say(l), null, c.ask == a) { desk.choose(c.copy(ask = a)); close() } } }
        "lang" -> Sheet(t("زمان", "Language"), close) { Lang.entries.forEach { x -> Option(x.title, "", null, l == x) { desk.choose(c.copy(lang = x)); close() } } }
        "look" -> Sheet(t("ڕووکار", "Appearance"), close) { Look.entries.forEach { x -> Option(x.title(l), "", null, c.look == x) { desk.choose(c.copy(look = x)); close() } } }
        "instructions" -> Ask(t("ڕێنمایی تایبەت", "Custom instructions"), c.instructions, close, 5, INSTRUCTIONS, t("لەگەڵ هەموو پەیامێک دەنێردرێت. نموونە: «کورت وەڵام بدەوە»", "Sent with every message. For example: \"Keep answers short\"."), empty = true) { desk.choose(c.copy(instructions = it.trim())) }
        "clear" -> Confirm(t("هەموو چاتەکان بسڕێنەوە؟", "Delete all chats?"), t("هەموو گفتوگۆکان و وێنەکانیان بۆ هەمیشە دەسڕێنەوە. فایلەکانی پرۆژە دەمێننەوە.", "Every conversation and its pictures are deleted for good. Project files stay."), t("هەمووی بسڕەوە", "Delete all"), true, close) { desk.clear() }
        "memory" -> Sheet(t("بیرگەی پرۆژەکان", "Project memory"), close) {
            Toggle(Icons.save, t("بەکارهێنانی بیرگەی پرۆژە", "Use project memory"),
                t("بۆ داواکاریی نوێ تێبینی دەخوێنێتەوە و هەڵدەگرێت. ناچالاککردن تێبینییەکان ناسڕێتەوە.",
                    "Read and save notes on new requests. Switching this off keeps existing notes."), c.projectMemory) {
                desk.choose(c.copy(projectMemory = it))
            }
            var version by remember { mutableIntStateOf(0) }
            val all by produceState<List<Triple<String, String, String>>?>(null, version) {
                value = withContext(Dispatchers.IO) { desk.names.flatMap { (id, name) -> runCatching { desk.memories.all(id) }.getOrDefault(emptyList()).map { Triple(id, if (id == DEFAULT_PROJECT.id) DEFAULT_PROJECT.title(l) else name, it) } } }
            }
            if (all?.isEmpty() == true) Small(t("هێشتا هیچ شتێک هەڵنەگیراوە. بە ئەلفا بڵێ «لەبیرت بێت…».", "Nothing is kept yet. Tell Alfa \"remember that…\"."), Modifier.padding(14.dp))
            all?.forEach { (id, name, line) ->
                Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) { Text(line, style = MaterialTheme.typography.bodyMedium.said); Small(name) }
                    Plain(Icons.trash, t("لەبیرکردن", "Forget"), color = palette.muted) { scope.launch { withContext(Dispatchers.IO) { runCatching { desk.memories.remove(id, line) } }; version++ } }
                }
            }
        }
    }
}
