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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun said(e: Exception, l: Lang): String = when {
    e is Trouble && e.say == "address" -> l.of("ئەم ناونیشانە بەکارنایەت. https پێویستە، یان ناونیشانی ناو تۆڕی خۆت.", "This address cannot be used. It needs https, or to be inside your own network.")
    e is Trouble && e.kind == Trouble.Kind.KEY -> l.of("سێرڤەرەکە ڕێگەی نەدا: کلیلی پێویستە یان کلیلەکە هەڵەیە. چوونەژوورەوە بە پەڕەی وێب (OAuth) هێشتا پشتگیری ناکرێت.", "The server refused: it wants a key, or the key is wrong. Signing in through a web page (OAuth) is not supported yet.")
    e is Trouble && e.kind == Trouble.Kind.MODEL -> l.of("لەم ناونیشانەدا سێرڤەرێکی MCP وەڵامی نەدایەوە.", "No MCP server answered at this address.") + if (e.say.isNotEmpty()) " \u2068${e.say}\u2069" else ""
    e is Trouble && e.kind == Trouble.Kind.SERVER -> l.of("سێرڤەرەکە بە هەڵە وەڵامی دایەوە.", "The server answered with an error.") + " \u2068${e.say}\u2069"
    e is Trouble && (e.kind == Trouble.Kind.OFFLINE || e.kind == Trouble.Kind.SLOW) -> e.title(l)
    e is Trouble && e.kind == Trouble.Kind.BUSY -> l.of("سێرڤەرەکە ئێستا سەرقاڵە.", "The server is busy now.")
    else -> l.of("سێرڤەرەکە قبوڵی نەکرد.", "The server did not accept it.") + " \u2068${e.message.orEmpty().take(200)}\u2069"
}

/** Servers whose tools Alfa may use. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ServersScreen(desk: Desk, onBack: () -> Unit) {
    val l = lang
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var url by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var header by rememberSaveable { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var halt by remember { mutableStateOf<Halt?>(null) }
    var error by remember { mutableStateOf("") }
    DisposableEffect(Unit) { onDispose { halt?.stop() } }
    // A plugin named it; the person enters the key here.
    LaunchedEffect(desk.address) { desk.address?.let { url = it.url; name = it.name; desk.address = null } }
    fun work(what: suspend (Halt) -> Unit) {
        val h = Halt()
        halt = h
        error = ""
        busy = true
        scope.launch { try { what(h) } catch (e: CancellationException) { throw e } catch (_: Stopped) { } catch (e: Exception) { error = said(e, l) } finally { busy = false } }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(t("سێرڤەرەکانی MCP", "MCP servers"), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally), Arrangement.spacedBy(18.dp)) {
            Text(t("سێرڤەری MCP ئامرازی نوێ بە ئەلفا دەدات، وەک گەڕان لە بەڵگەنامەی کتێبخانەکان. ئەوەی ئەلفا لە ئامرازێک دەپرسێت بۆ ئەو سێرڤەرە دەچێت، بۆیە پێش هەر بەکارهێنانێک لێت دەپرسێت.", "An MCP server gives Alfa new tools, such as searching the documentation of libraries. What Alfa asks a tool goes to that server, so it asks you before each use."), color = palette.muted)
            if (desk.servers.isNotEmpty()) Section(t("هی خۆت", "Yours")) {
                desk.servers.forEach { s -> Line(Icons.link, "\u2068${s.name}\u2069", if (!s.on) t("ناچالاک", "Off") else l.of("${l.num(s.abilities.count { it.on })} ئامراز لە ${l.num(s.abilities.size)} چالاکن", "${s.abilities.count { it.on }} of ${s.abilities.size} tools are on")) { error = ""; open = s.id } }
            }
            val left = KNOWN.filter { k -> desk.servers.none { it.host == java.net.URI(k.url).host } }
            if (left.isNotEmpty()) Section(t("ئامادە، بێ کلیل", "Ready, no key needed")) {
                left.forEach { k -> Line(Icons.plus, "\u2068${k.name}\u2069", l.of(k.ku, k.en)) { if (!busy) work { h -> open = desk.meet(k.url, "", "", k.name, null, h).id } } }
            }
            Section(t("سێرڤەرێکی تر", "Another server")) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp)) {
                    val ltr = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr)
                    val shape = RoundedCornerShape(14.dp)
                    OutlinedTextField(url, { url = it.take(1000) }, Modifier.fillMaxWidth(), label = { Text(t("ناونیشان", "Address")) }, placeholder = { Text("https://example.com/mcp") }, singleLine = true, textStyle = ltr, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri), shape = shape)
                    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text(t("ناو، ئەگەر ویستت", "Name, if you like")) }, singleLine = true, shape = shape)
                    OutlinedTextField(key, { key = it.take(2000) }, Modifier.fillMaxWidth(), label = { Text(t("کلیل، ئەگەر هەیبێت", "Key, if it has one")) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), textStyle = ltr, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password), shape = shape)
                    if (key.isNotEmpty()) OutlinedTextField(header, { v -> header = v.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }.take(60) }, Modifier.fillMaxWidth(), label = { Text(t("ناوی هێدەر، ئەگەر Authorization نییە", "Header name, if it is not Authorization")) }, singleLine = true, textStyle = ltr, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), shape = shape)
                    Small(t("ناونیشان و کلیلەکە بە Keystoreی ئەندرۆید کۆد دەکرێن و لە باکئەپدا نین.", "The address and key are encrypted with Android's Keystore and are not part of a backup."))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button({ work { h -> val s = desk.meet(url, key, header, name, null, h); url = ""; key = ""; name = ""; header = ""; open = s.id } }, enabled = !busy && url.isNotBlank(), shape = shape) { Text(t("پشکنین و بەستنەوە", "Check and connect")) }
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), palette.accent, 2.dp)
                    }
                    if (error.isNotEmpty()) Text(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, palette.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    desk.servers.find { it.id == open }?.let { s ->
        var deleting by remember { mutableStateOf(false) }
        var again by remember { mutableStateOf("") }
        val here = remember(s) { desk.reachable(s) }
        fun change(a: Ability) = desk.keep(s.copy(abilities = s.abilities.map { if (it.name == a.name) a else it }))
        Sheet("\u2068${s.name}\u2069", { open = null }) {
            Small("\u2068${s.host}\u2069", Modifier.padding(horizontal = 14.dp))
            if (!here) Text(t("ناونیشان و کلیلەکەی لەم مۆبایلەدا نییە. بیسڕەوە و دووبارە بیبەستەوە.", "Its address and key are not on this phone. Delete it and connect it again."), Modifier.padding(14.dp), palette.error)
            Toggle(Icons.link, t("چالاک", "On"), l.of("ناساندنی ئامرازەکانی نزیکەی ${l.short(s.abilities.filter { it.on }.sumOf { it.cost }.toLong())} تۆکنە لە هەر داواکارییەکدا", "Describing its tools takes about ${l.short(s.abilities.filter { it.on }.sumOf { it.cost }.toLong())} tokens in every request"), s.on) { desk.keep(s.copy(on = it)) }
            s.abilities.forEach { a ->
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = palette.line)
                Toggle(if (a.reads) Icons.eye else Icons.edit, "\u2068${a.title.ifEmpty { a.name }}\u2069", "\u2068${a.say.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(160)}\u2069", a.on) { change(a.copy(on = it)) }
                if (a.on) Toggle(Icons.bell, t("پێش بەکارهێنان بپرسە", "Ask before each use"), if (a.reads) t("سێرڤەرەکە دەڵێت ئەمە تەنها دەخوێنێتەوە", "The server says that this only reads") else t("سێرڤەرەکە ناڵێت کە ئەمە تەنها دەخوێنێتەوە", "The server does not say that this only reads"), !a.free) { change(a.copy(free = !it)) }
            }
            FlowRow(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                TextButton({ again = ""; work { h -> desk.renew(s, h); again = l.of("نوێکرایەوە.", "Up to date.") } }, enabled = !busy && here) { Text(t("نوێکردنەوەی لیستی ئامرازەکان", "Refresh the list of tools")) }
                TextButton({ deleting = true }, colors = ButtonDefaults.textButtonColors(contentColor = palette.error)) { Text(t("سڕینەوە", "Delete")) }
            }
            error.ifEmpty { again }.let { if (it.isNotEmpty()) Small(it, Modifier.padding(horizontal = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, if (error.isNotEmpty()) palette.error else palette.muted) }
        }
        if (deleting) Confirm(t("ئەم سێرڤەرە بسڕێتەوە؟", "Delete this server?"), t("کلیلەکەشی لەم مۆبایلە دەسڕێتەوە.", "Its key is deleted from this phone too."), t("بسڕەوە", "Delete"), true, { deleting = false }) { desk.forget(s); open = null }
    }
}
