package org.alfa.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The usual model of a provider, when its own list still has it. */
internal fun usual(p: Provider, offers: List<Offer>, before: String): String =
    (listOf(before) + p.usual).firstOrNull { id -> id.isNotEmpty() && offers.any { it.id == id } } ?: offers.first().id

/** Where a key goes in. It is tried first, then kept encrypted, and never shown again. */
@Composable
internal fun ConnectScreen(desk: Desk, onBack: () -> Unit) {
    val l = lang
    var chosen by rememberSaveable { mutableStateOf("") }
    val p = provider(chosen)
    androidx.activity.compose.BackHandler { if (p != null) chosen = "" else onBack() }
    Column(Modifier.fillMaxSize()) {
        TopBar(p?.title(l) ?: t("بەستنەوەی مۆدێل", "Connect a model"), { if (p != null) chosen = "" else onBack() })
        Column(Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally), Arrangement.spacedBy(14.dp)) {
            if (p == null) {
                Text(t("پرۆڤایدەرێک هەڵبژێرە و کلیلی هەژماری خۆتی تێدا دابنێ. ئەلفا تەنها کاتێک پەیامی بۆ دەنێرێت کە تۆ دەینێریت، و تێچووەکەی لەسەر هەژماری خۆتە.", "Choose a provider and enter the key of your own account. Alfa contacts it only when you send a message, and your account pays for the use."), color = palette.muted)
                val keyed by produceState(emptySet<String>(), desk.choices, desk.ready) { value = withContext(Dispatchers.IO) { PROVIDERS.filter { desk.vault.get(it.id) != null }.map { it.id }.toSet() } }
                Card { Column(Modifier.padding(6.dp)) {
                    PROVIDERS.forEach { x ->
                        val now = desk.choices.provider == x.id
                        Option(x.title(l), if (now) t("بەستراوە", "Connected") + " · \u2068${desk.choices.model}\u2069" else if (x.id in keyed) t("کلیلی هەیە", "Key saved") else x.say(l), if (x.own) Icons.phone else Icons.key, if (now) true else null) { chosen = x.id }
                    }
                } }
            } else One(desk, p, onBack)
        }
    }
}

@Composable
private fun One(desk: Desk, p: Provider, onDone: () -> Unit) {
    val l = lang
    val scope = rememberCoroutineScope()
    val links = LocalUriHandler.current
    // Not saveable: a key must not reach the state the system writes to disk.
    var key by remember { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf(desk.choices.server) }
    var has by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Trouble?>(null) }
    var offers by remember { mutableStateOf<List<Offer>?>(null) }
    LaunchedEffect(p) { has = withContext(Dispatchers.IO) { desk.vault.get(p.id) != null } }

    fun connect() {
        busy = true
        error = null
        scope.launch {
            try {
                val found = desk.connect(p, key.ifBlank { null }, server)
                key = ""
                has = true
                offers = found
                desk.choose(desk.choices.copy(provider = p.id, server = if (p.own) server.trim() else desk.choices.server, models = desk.choices.models + (p.id to usual(p, found, desk.choices.models[p.id].orEmpty())), outside = if (desk.choices.outside == Outside.NEVER) Outside.ASK else desk.choices.outside))
            } catch (e: CancellationException) { throw e
            } catch (e: Trouble) { error = e
            } catch (e: Exception) { error = Trouble(Trouble.Kind.OTHER, e.javaClass.simpleName) } finally { busy = false }
        }
    }
    val list = offers
    if (list != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.check, null, Modifier.size(22.dp), tint = palette.accent)
            Text(l.of("بەسترایەوە. ${l.num(list.size)} مۆدێل بەردەستە.", "Connected. ${list.size} models are available."), style = MaterialTheme.typography.titleMedium)
        }
        Button(onDone, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) { Text(t("دەست بکە بە چات", "Start chatting")) }
        Models(list, desk.choices.models[p.id], Modifier.heightIn(max = 460.dp)) { desk.model(p, it) }
        return
    }
    if (p.own) {
        OutlinedTextField(server, { server = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(t("ناونیشانی سێرڤەر", "Server address")) }, placeholder = { Text("http://192.168.1.10:11434/v1") }, singleLine = true, textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), shape = RoundedCornerShape(14.dp))
        Small(t("سێرڤەرەکە دەبێت وەک OpenAI قسە بکات. http تەنها لە ناو تۆڕی ماڵەکەتدا کار دەکات، بۆ دەرەوە https پێویستە.", "The server must speak OpenAI's format. Plain http works only inside your own network; anything else needs https."))
    } else {
        Text(p.say(l), color = palette.muted)
        OutlinedButton({ runCatching { links.openUri(p.keys) } }, Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, palette.line)) { Icon(Icons.globe, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("کلیلێک لە ${p.name} وەربگرە", "Get a key from ${p.name}")) }
    }
    OutlinedTextField(
        key, { key = it.take(500) }, Modifier.fillMaxWidth(), label = { Text(if (p.own) t("کلیل، ئەگەر هەیبێت", "Key, if it has one") else t("کلیلی API", "API key")) },
        placeholder = { if (has) Text(t("کلیلێک هەڵگیراوە", "A key is saved")) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password), shape = RoundedCornerShape(14.dp)
    )
    Small(t("کلیلەکە بە Keystoreی ئەندرۆید کۆد دەکرێت و لەسەر ئەم مۆبایلە دەمێنێتەوە. لە چات و فایلەکاندا دەرناکەوێت.", "The key is encrypted with Android's Keystore and stays on this phone. It never appears in chats or files."))
    Button({ connect() }, Modifier.fillMaxWidth().heightIn(min = 52.dp), !busy && (if (p.own) server.isNotBlank() else key.isNotBlank() || has), RoundedCornerShape(16.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), palette.accent, 2.dp) else Text(t("پشکنین و بەستنەوە", "Check and connect"))
    }
    error?.let { e ->
        Text(if (p.own && e.say == "address") t("ئەم ناونیشانە بەکارنایەت. https پێویستە، یان ناونیشانی ناو تۆڕی خۆت.", "This address cannot be used. It needs https, or to be inside your own network.") else e.title(l), color = palette.error)
        if (e.say.isNotBlank() && e.say != "address") Small(e.say)
    }
    if (has || desk.choices.provider == p.id) TextButton({ desk.disconnect(p); has = false; key = "" }, colors = ButtonDefaults.textButtonColors(contentColor = palette.error)) { Text(t("سڕینەوەی کلیل و پچڕاندن", "Delete the key and disconnect")) }
}

@Composable
internal fun Models(offers: List<Offer>, now: String?, modifier: Modifier = Modifier, also: Set<String> = emptySet(), onPick: (String) -> Unit) {
    val l = lang
    var query by rememberSaveable { mutableStateOf("") }
    // The order stays as it is while a person taps in it.
    val first = remember(offers) { also }
    val seen = remember(offers, query) {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        offers.filter { o -> words.all { it in o.id.lowercase() || it in o.name.lowercase() } }.sortedByDescending { it.id == now || it.id in first }
    }
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        if (offers.size > 8) SearchField(query, t("گەڕان لە مۆدێلەکان", "Search models")) { query = it }
        LazyColumn {
            items(seen, { it.id }) { o -> Option(o.name, listOfNotNull(o.id.takeIf { it != o.name }?.let { "\u2068$it\u2069" }, o.price?.say(l)).joinToString(" · "), null, o.id == now || o.id in also) { onPick(o.id) } }
            if (seen.isEmpty()) item { Small(t("هیچ مۆدێلێک نەدۆزرایەوە.", "No model was found."), Modifier.padding(14.dp)) }
        }
    }
}

/** Who answers: one model, and up to three others that answer the same message beside it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ModelSheet(desk: Desk, go: (Screen) -> Unit, onClose: () -> Unit) {
    val l = lang
    val c = desk.choices
    var more by rememberSaveable { mutableStateOf(false) }
    val keyed by produceState<List<Provider>>(emptyList(), desk) { if (desk.connected) value = desk.keyed() }
    // While the model of the chat is on the phone, nobody who is not may hear it.
    val all = if (more && desk.local) emptyList() else keyed
    var place by rememberSaveable { mutableStateOf(if (desk.local || !desk.connected) PHONE else c.provider) }
    val p = all.find { it.id == place }
    var offers by remember { mutableStateOf<Map<String, List<Offer>>>(emptyMap()) }
    var error by remember { mutableStateOf<Trouble?>(null) }
    LaunchedEffect(p?.id) { error = null; if (p != null && p.id !in offers) try { offers = offers + (p.id to desk.connect(p, null, c.server)) } catch (e: Trouble) { error = e } }
    val together = desk.together
    val full = together.size >= TOGETHER
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), sheetMaxWidth = WIDE, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = palette.sheet, contentColor = palette.ink) {
        Column(Modifier.fillMaxHeight(0.88f).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
            Text(t("مۆدێلەکان", "Models"), Modifier.padding(horizontal = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                val shade = SegmentedButtonDefaults.colors(activeContainerColor = palette.mint, activeContentColor = palette.ink, inactiveContainerColor = palette.sheet, inactiveContentColor = palette.muted, activeBorderColor = palette.line, inactiveBorderColor = palette.line)
                SegmentedButton(!more, { more = false }, SegmentedButtonDefaults.itemShape(0, 2), colors = shade) { Text(t("مۆدێلی سەرەکی", "Main model"), maxLines = 1) }
                SegmentedButton(more, { more = true }, SegmentedButtonDefaults.itemShape(1, 2), colors = shade) { Text(t("پێکەوە", "Together") + if (together.isEmpty()) "" else " · ${num(together.size)}", maxLines = 1) }
            }
            Small(if (!more) t("ئەمە وەڵامت دەداتەوە و کارەکان دەکات.", "This one answers you and does the work.")
                else if (desk.local) t("مۆدێلی سەرەکی لەناو مۆبایلەکەدایە، بۆیە تەنها مۆدێلەکانی مۆبایل یارمەتی دەدەن و هیچ شتێک ناچێتە دەرەوە.", "The main model is on the phone, so only models on the phone can help it, and nothing leaves.")
                else t("تا ${num(TOGETHER)} مۆدێلی تر لە هەمان کاتدا وەڵامی هەمان پەیام دەدەنەوە، و مۆدێلی سەرەکی باشترینی هەموویان کۆ دەکاتەوە. هەریەکەیان تۆکنی خۆی بەکاردێنێت.", "Up to $TOGETHER more models answer the same message at once, and the main one brings the best of them together. Each uses tokens of its own."), Modifier.padding(horizontal = 8.dp))
            if (more && together.isNotEmpty()) FlowRow(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(8.dp)) {
                together.forEach { k ->
                    val name = phoneSelection(k)?.name ?: k.substringAfter('|').substringAfterLast('/')
                    InputChip(true, { desk.together(k) }, { Text("\u2068$name\u2069", maxLines = 1, overflow = TextOverflow.Ellipsis) }, Modifier.widthIn(max = 260.dp), shape = CircleShape,
                        trailingIcon = { Icon(Icons.close, l.of("لابردنی $name", "Remove $name"), Modifier.size(16.dp)) }, colors = InputChipDefaults.inputChipColors(selectedContainerColor = palette.mint, selectedLabelColor = palette.ink, selectedTrailingIconColor = palette.muted))
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), Arrangement.spacedBy(8.dp)) {
                all.forEach { x -> Chip(place == x.id, x.title(l)) { place = x.id } }
                Chip(p == null, t("ناو مۆبایلەکە", "On this phone")) { place = PHONE }
            }
            val chosen = together.toSet()
            if (p == null) Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                desk.models.forEach { m ->
                    val now = desk.phone?.sha == m.sha
                    val key = together.find { phoneSelection(it)?.sha == m.sha }
                    if (!more || !now) Option("\u2068${m.title}\u2069", "\u2068${if (m.gguf) "GGUF" else "LiteRT-LM"} · ${size(m.size)}\u2069", null, if (more) key != null else now, enabled = !more || key != null || !full) {
                        if (more) desk.together(key ?: m.selection.key) else { if (!now) desk.selectPhone(m.selection); onClose() }
                    }
                }
                if (desk.models.isEmpty()) Small(t("هێشتا هیچ مۆدێلێکت نەهێناوەتە ناو مۆبایلەکە. فایلی GGUF یان LiteRT-LM دەتوانیت بهێنیت.", "You have not brought a model onto the phone yet. You can import a GGUF or LiteRT-LM file."), Modifier.padding(14.dp))
                Option(t("هێنان و بەڕێوەبردنی مۆدێلەکان", "Import and manage models"), "", Icons.plus) { onClose(); go(Screen.LOCAL_AI) }
            } else {
                val list = offers[p.id]
                if (list != null) Models(if (more) list.filter { p.id != c.provider || it.id != c.model } else list, if (more || desk.local || c.provider != p.id) null else c.model, Modifier.weight(1f), chosen.filter { more && it.startsWith(p.id + "|") }.map { it.substringAfter('|') }.toSet()) { id ->
                    if (!more) { desk.selectPhone(null); desk.model(p, id); onClose() }
                    else if ("${p.id}|$id" in chosen || !full && "${p.id}|$id" != "${c.provider}|${c.model}") desk.together("${p.id}|$id")
                }
                else if (error != null) Text(error!!.title(l), Modifier.padding(8.dp), palette.error)
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(8.dp))
            }
            if (desk.connected) TextButton({ onClose(); go(Screen.CONNECT) }, Modifier.navigationBarsPadding()) { Text(t("پرۆڤایدەرێکی تر ببەستەوە", "Connect another provider")) }
        }
    }
}
@Composable
private fun Chip(on: Boolean, name: String, onClick: () -> Unit) = FilterChip(on, onClick, { Text(name) }, shape = CircleShape,
    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.mint, selectedLabelColor = palette.ink), border = FilterChipDefaults.filterChipBorder(true, on, borderColor = palette.line))
