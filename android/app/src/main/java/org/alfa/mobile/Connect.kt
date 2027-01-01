package org.alfa.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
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
internal fun Models(offers: List<Offer>, now: String?, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val l = lang
    var query by rememberSaveable { mutableStateOf("") }
    val seen = remember(offers, query) {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        offers.filter { o -> words.all { it in o.id.lowercase() || it in o.name.lowercase() } }.sortedByDescending { it.id == now }
    }
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        if (offers.size > 8) SearchField(query, t("گەڕان لە مۆدێلەکان", "Search models")) { query = it }
        LazyColumn {
            items(seen, { it.id }) { o -> Option(o.name, listOfNotNull(o.id.takeIf { it != o.name }?.let { "\u2068$it\u2069" }, o.price?.say(l)).joinToString(" · "), null, o.id == now) { onPick(o.id) } }
            if (seen.isEmpty()) item { Small(t("هیچ مۆدێلێک نەدۆزرایەوە.", "No model was found."), Modifier.padding(14.dp)) }
        }
    }
}

/** The models of the connected provider, asked for when the sheet opens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelSheet(desk: Desk, onConnect: () -> Unit, onClose: () -> Unit) {
    val l = lang
    val p = provider(desk.choices.provider) ?: return onClose()
    var offers by remember { mutableStateOf<List<Offer>?>(null) }
    var error by remember { mutableStateOf<Trouble?>(null) }
    LaunchedEffect(p) { try { offers = desk.connect(p, null, desk.choices.server) } catch (e: Trouble) { error = e } }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), sheetMaxWidth = WIDE, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = palette.sheet, contentColor = palette.ink) {
        Column(Modifier.fillMaxHeight(0.85f).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(t("مۆدێل", "Model"), style = MaterialTheme.typography.titleLarge); Small(p.title(l)) }
                TextButton({ onClose(); onConnect() }) { Text(t("گۆڕینی پرۆڤایدەر", "Change provider")) }
            }
            val list = offers
            if (list != null) Models(list, desk.choices.models[p.id], Modifier.weight(1f)) { desk.model(p, it); onClose() }
            else if (error != null) Text(error!!.title(l), Modifier.padding(8.dp), palette.error)
            else LinearProgressIndicator(Modifier.fillMaxWidth().padding(8.dp))
        }
    }
}
