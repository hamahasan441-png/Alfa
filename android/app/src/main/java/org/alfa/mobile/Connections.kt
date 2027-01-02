package org.alfa.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** What Alfa is connected with, without leaving the chat: GitHub and its repositories, servers and models. */
@Composable
internal fun Connections(desk: Desk, go: (Screen) -> Unit, onClose: () -> Unit) {
    val l = lang
    val scope = rememberCoroutineScope()
    var picking by rememberSaveable { mutableStateOf(false) }
    var models by rememberSaveable { mutableStateOf(false) }
    var meeting by remember { mutableStateOf("") }
    var trouble by remember { mutableStateOf<Trouble?>(null) }
    val halt = remember { Halt() }
    DisposableEffect(Unit) { onDispose { halt.stop() } }
    fun away(to: Screen) { onClose(); go(to) }
    if (picking) return RepoSheet(desk, { picking = false; away(Screen.GITHUB) }) { done -> picking = false; if (done) onClose() }
    if (models) return ModelSheet(desk, go) { models = false }
    Sheet(t("بەستنەوەکان", "Connections"), onClose) {
        val me = desk.account
        Part("GitHub")
        if (me != null) {
            val here = desk.repo(desk.shown.project)
            Option(t("ڕیپۆیەک هەڵبژێرە", "Choose a repository"), "\u2068@${me.login}\u2069" + t(" · لیستی ڕیپۆکانت دەهێنێت", " · brings the list of your repositories"), Icons.branch) { picking = true }
            desk.repoList.take(4).forEach { r -> Option("\u2068${r.name}\u2069", if (r.id == here?.id) t("ئەم چاتە لەسەر ئەمەیە", "This chat is on it") else t("دوایین جار بەکارت هێناوە", "Used before"), if (r.private) Icons.key else Icons.branch, r.id == here?.id) { if (r.id != here?.id) desk.enter(r); onClose() } }
            if (here != null) Small(t("ئەلفا لەسەر لقێکی جیا کار دەکات، و تا دوگمەی ناردن دانەگریت هیچ شتێک ناچێتە GitHub.", "Alfa works on a branch of its own, and nothing goes to GitHub until you press send."), Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
        } else Column(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp)) {
            if (desk.signing != null) Waiting(desk) else {
                Small(t("ببەستەوە و ڕیپۆکانی خۆت هەر لێرە هەڵبژێرە.", "Connect it and choose your repositories right here."))
                val app = desk.choices.client.ifBlank { GITHUB_CLIENT }
                if (app.isNotBlank()) Big(t("چوونەژوورەوە بە GitHub", "Sign in with GitHub")) { desk.signIn(app) }
                Failed(desk.signTrouble)
                TextButton({ away(Screen.GITHUB) }) { Text(t("بە تۆکنێک بیبەستەوە", "Connect with a token")) }
            }
        }
        // The list opens by itself right after the person has signed in here.
        var out by remember { mutableStateOf(me == null) }
        LaunchedEffect(me) { if (me != null && out) { out = false; picking = true } }

        Part(t("سێرڤەر و ئامرازەکان", "Servers and tools"))
        desk.servers.forEach { s -> Toggle(Icons.link, "\u2068${s.name}\u2069", l.of("${l.num(s.abilities.count { it.on })} ئامراز", "${s.abilities.count { it.on }} tools"), s.on) { desk.keep(s.copy(on = it)) } }
        KNOWN.filter { k -> desk.servers.none { it.host == java.net.URI(k.url).host } }.take(3).forEach { k ->
            Option("\u2068${k.name}\u2069", if (meeting == k.url) t("دەیبەستێتەوە…", "Connecting…") else l.of(k.ku, k.en), Icons.plus, enabled = meeting.isEmpty()) { scope.launch { meeting = k.url; tried({ trouble = it }) { desk.meet(k.url, "", "", k.name, null, halt) }; meeting = "" } }
        }
        Failed(trouble)
        Option(t("سێرڤەرێکی تر زیاد بکە یان ڕێکی بخە", "Add another server, or manage them"), "MCP", Icons.gear) { away(Screen.SERVERS) }

        Part(t("مۆدێلەکان", "Models"))
        Option("\u2068${desk.modelLabel.substringAfterLast('/')}\u2069" + desk.together.size.let { if (it == 0) "" else " + ${num(it)}" }, t("گۆڕین، یان چەند مۆدێلێک پێکەوە", "Change it, or use several together"), Icons.spark) { if (desk.ready) models = true else away(Screen.CONNECT) }
        Option(t("پرۆڤایدەرێک ببەستەوە", "Connect a provider"), "", Icons.key) { away(Screen.CONNECT) }
    }
}

@Composable
private fun Part(name: String) = Text(name, Modifier.padding(start = 14.dp, top = 14.dp, bottom = 2.dp), palette.muted, style = MaterialTheme.typography.labelMedium)
