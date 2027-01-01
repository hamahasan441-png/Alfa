package org.alfa.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Ways of working that can be used again. Choosing one returns to the chat, where the person says what it is for. */
@Composable
internal fun FlowsScreen(desk: Desk, go: (Screen) -> Unit, onBack: () -> Unit) {
    val l = lang
    var open by remember { mutableStateOf<Flow?>(null) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    fun say(f: Flow) = f.say.ifEmpty { f.phases.joinToString(" ← ".takeIf { l.rtl } ?: " → ") { it.title } }
    Column(Modifier.fillMaxSize()) {
        TopBar(t("کارە ئامادەکان", "Workflows"), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally), Arrangement.spacedBy(14.dp)) {
            Text(t("لە کاری ئامادەدا چەند یاریدەدەرێک بە قۆناغ کار دەکەن: تێدەگەن، دەگۆڕن و دەپشکنن. یەکێک هەڵبژێرە، پاشان لە چاتەکەدا بنووسە چیت دەوێت.", "In a workflow several helpers work in phases: they understand, change and check. Choose one, then write what you want in the chat."), color = palette.muted, style = MaterialTheme.typography.bodyMedium)
            if (desk.flows.isNotEmpty()) Card { Column(Modifier.padding(6.dp)) { desk.flows.forEach { f -> Option(f.name, say(f), Icons.save) { open = f } } } }
            Card { Column(Modifier.padding(6.dp)) { remember(l) { builtIn(l) }.forEach { f -> Option(f.name, say(f), Icons.team) { open = f } } } }
            Small(t("دوای کارێکی ئەڵترا دەتوانیت شێوازەکەی وەک کاری ئامادە هەڵبگریت.", "After a piece of work in Ultra you can save the way it was done as a workflow."), Modifier.padding(horizontal = 6.dp))
        }
    }
    open?.let { f ->
        Sheet(f.name, { open = null }) {
            Column(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(14.dp)) {
                f.phases.forEachIndexed { i, p ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${l.num(i + 1)}. ${p.title}", style = MaterialTheme.typography.titleSmall.said)
                        p.jobs.forEach { j -> Row(Modifier.padding(start = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            Icon(when (j.sort) { Sort.READ -> Icons.eye; Sort.WRITE -> Icons.edit; Sort.CHECK -> Icons.check }, null, Modifier.size(18.dp), tint = palette.accent)
                            Text(j.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.said)
                            Small(j.sort.title(l))
                        } }
                    }
                }
                val missing = f.repo && desk.repo(desk.shown.project) == null
                Small(if (missing) t("ئەم کارە لە چاتێکدا کار دەکات کە لەسەر ڕیپۆیەکی GitHub بێت.", "This one works in a chat on a GitHub repository.") else t("هەر یاریدەدەرێک تۆکنی خۆی بەکاردێنێت، بۆیە لە وەڵامێکی ئاسایی گرانترە.", "Each helper uses tokens of its own, so this costs more than an ordinary answer."))
                Button({ desk.flow = f; open = null; go(Screen.CHAT) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), !missing, MaterialTheme.shapes.large) { Text(t("بەکاری بهێنە", "Use it")) }
                if (f.own) Row { TextButton({ naming = true }) { Text(t("گۆڕینی ناو", "Rename")) }; TextButton({ deleting = true }, colors = ButtonDefaults.textButtonColors(contentColor = palette.error)) { Text(t("سڕینەوە", "Delete")) } }
            }
        }
        if (naming) Ask(t("ناوی کاری ئامادە", "Workflow name"), f.name, { naming = false }, limit = 60) { desk.keep(f.copy(name = it.trim())); open = null }
        if (deleting) Confirm(t("ئەم کارە ئامادەیە بسڕێتەوە؟", "Delete this workflow?"), f.name, t("بسڕەوە", "Delete"), true, { deleting = false }) { desk.forget(f); open = null }
    }
}
