package org.alfa.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role as Kind

/** In thousands of tokens. */
private val EXAM_CAPS = listOf(200, 500, 1000, 2000)

/** Real tasks for the connected model, and what the app itself found in the files it left. */
@Composable
internal fun ExamScreen(desk: Desk, onBack: () -> Unit) {
    val l = lang
    var cap by rememberSaveable { mutableIntStateOf(500) }
    var deep by rememberSaveable { mutableStateOf(false) }
    val now = desk.exam
    LaunchedEffect(Unit) { desk.marks() }
    Column(Modifier.fillMaxSize()) {
        TopBar(t("تاقیکردنەوەی مۆدێل", "Trying out the model"), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally), Arrangement.spacedBy(14.dp)) {
            if (now?.busy == true) Going(desk, now) else {
                Text(t("${l.num(desk.tasks.size)} ئەرکی ڕاستەقینە دەدات بە مۆدێلەکەت. دوای هەر یەکێکیان ئەپەکە خۆی بەرنامەیەک لەسەر فایلەکان کار پێ دەکات کە مۆدێلەکە نایبینێت، بۆیە قسەی مۆدێلەکە ژمێردراو نییە.",
                    "Gives your model ${desk.tasks.size} real tasks. After each, the app runs a check on the files that the model never sees, so what the model says does not count."), color = palette.muted)
                Card { Column(Modifier.padding(vertical = 8.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { Text(t("مۆدێل", "Model"), color = palette.muted, style = MaterialTheme.typography.labelMedium); Text("\u2068${desk.modelLabel}\u2069", style = MaterialTheme.typography.titleMedium) }
                    Toggle(Icons.team, t("بە ئەڵترا", "With Ultra"), t("چەند یارمەتیدەرێک بۆ هەر ئەرکێک، چەند هێندە تۆکن", "Several helpers for each task, and several times the tokens"), deep) { deep = it }
                    Text(t("لێرە بوەستە", "Stop at"), Modifier.padding(start = 16.dp, top = 6.dp), palette.muted, style = MaterialTheme.typography.labelMedium)
                    Picks(EXAM_CAPS, cap, { l.cap(it) }) { cap = it }
                } }
                Button({ desk.examine(deep, cap * 1000L) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), desk.ready && desk.tasks.isNotEmpty(), RoundedCornerShape(16.dp)) { Text(t("دەست پێ بکە", "Start")) }
                if (desk.local) Small(t("ئەرکەکان لەسەر مۆبایلەکەت جێبەجێ دەبن. پێویستیان بە کات و پاتری هەیە.", "Tasks run on the phone and can take time and battery power."))
                else Small(t("تێچووەکەی لەسەر هەژماری خۆتە. هیچ چات و فایلێکی تۆ نانێردرێت، تەنها ئەرکە ئامادەکان.", "It is charged to your own account. None of your chats or files are sent, only the built-in tasks."))
                if (now != null && now.trouble != null) Card { Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
                    Text(t("پێش کۆتایی وەستا", "Stopped before the end"), color = palette.error, style = MaterialTheme.typography.titleMedium)
                    Small(if (now.trouble.kind == Trouble.Kind.CAP) t("گەیشتە ئەو سنوورەی داتنابوو.", "It reached the limit you set.") else now.trouble.title(l))
                    if (now.trouble.say.isNotBlank()) Small(now.trouble.say)
                } }
            }
            val shown = desk.exams
            if (shown.isNotEmpty()) Text(t("ئەنجامەکان", "Results"), Modifier.padding(start = 6.dp, top = 6.dp), palette.muted, style = MaterialTheme.typography.labelMedium)
            shown.forEach { e -> key(e.id) { Result(desk, e, e.id == now?.id) } }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun Going(desk: Desk, e: Exam) {
    val l = lang
    Card { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text("\u2068${e.model}\u2069" + if (e.ultra) t(" · ئەڵترا", " · Ultra") else "", style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator({ e.marks.size.toFloat() / e.all.coerceAtLeast(1) }, Modifier.fillMaxWidth())
        Lines(desk, e)
        Small(totals(e, l))
        OutlinedButton(desk::endExam, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) { Icon(Icons.stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("وەستاندن", "Stop")) }
    } }
}

/** Every task in order, with what came of it. */
@Composable
private fun Lines(desk: Desk, e: Exam) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val l = lang
    desk.tasks.forEach { task ->
        val m = e.marks.find { it.id == task.id }
        if (m == null && !e.busy) return@forEach
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val (icon, say) = when { m?.ok == true -> Icons.check to l.of("دروستە", "Solved"); m != null -> Icons.close to l.of("هەڵەیە", "Not solved"); else -> Icons.target to "" }
            if (task.id == e.now) CircularProgressIndicator(Modifier.padding(top = 2.dp).size(18.dp), palette.accent, 2.dp)
            else Icon(icon, null, Modifier.padding(top = 2.dp).size(18.dp).semantics { if (say.isNotEmpty()) contentDescription = say }, tint = when { m?.ok == true -> palette.accent; m != null -> palette.error; else -> palette.muted.copy(alpha = 0.5f) })
            Column(Modifier.weight(1f)) {
                Text(task.title(l), color = if (m == null && task.id != e.now) palette.muted else palette.ink, style = MaterialTheme.typography.bodyMedium)
                if (task.id == e.now && e.step.isNotEmpty()) Small(e.step)
                if (m != null && !m.ok) {
                    Small(if (m.wrong) l.of("وتی تەواوە، بەڵام تاقیکردنەوەکە شکستی هێنا", "It said done, but the check failed") else l.of("خۆی وتی تەواو نەبوو", "It said itself that it was not done"), color = palette.error)
                    if (m.say.isNotEmpty()) Small("\u2068${m.say}\u2069")
                }
            }
        }
    }
}

private fun totals(e: Exam, l: Lang) = listOfNotNull(
    took(l, e.millis / 1000).takeIf { e.millis >= 1000 }, ((if (e.used.guessed) "~" else "") + l.short(e.used.all) + l.of(" تۆکن", " tokens")).takeIf { e.used.all > 0 }, e.used.price(l)
).joinToString(" · ")

@Composable
private fun Result(desk: Desk, e: Exam, fresh: Boolean) {
    val l = lang
    var open by rememberSaveable { mutableStateOf(fresh) }
    Card { Column(Modifier.clickable(role = Kind.Button) { open = !open }.padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("\u2068${e.model.substringAfterLast('/')}\u2069" + if (e.ultra) l.of(" · ئەڵترا", " · Ultra") else "", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Small(listOfNotNull(provider(e.provider)?.title(l), e.level.title(l).takeIf { e.level != Level.AUTO }, l.day(e.at)).joinToString(" · "))
            }
            Text(l.of("${l.num(e.good)} لە ${l.num(e.marks.size)}", "${e.good} of ${e.marks.size}"), color = if (e.good == e.marks.size) palette.accent else palette.ink, style = MaterialTheme.typography.titleLarge)
        }
        if (e.marks.size < e.all) Small(l.of("پێش کۆتایی وەستاوە: ${l.num(e.all - e.marks.size)} ئەرک نەکراون.", "It stopped early: ${e.all - e.marks.size} tasks were not tried."))
        if (e.wrong > 0) Small(l.of("${l.num(e.wrong)} جار وتی تەواوە، کەچی تەواو نەبوو.", "${e.wrong} ${if (e.wrong == 1) "time" else "times"} it said done when it was not."), color = palette.error)
        Small(totals(e, l))
        if (open) {
            HorizontalDivider(color = palette.line)
            Lines(desk, e)
            TextButton({ desk.forget(e) }, colors = ButtonDefaults.textButtonColors(contentColor = palette.error), contentPadding = PaddingValues(0.dp)) { Text(l.of("سڕینەوەی ئەم ئەنجامە", "Delete this result")) }
        }
    } }
}
