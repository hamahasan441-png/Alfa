package org.alfa.mobile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun Lang.day(at: Long): String {
    val d = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    return "\u2068" + num("${d.year}/${d.monthValue}/${d.dayOfMonth}") + "\u2069"
}
private fun Kept.say(l: Lang) = l.of(
    "${l.num(chats)} چات، ${l.num(projects + 1)} پرۆژە، ${l.num(files)} فایل", "$chats ${if (chats == 1) "chat" else "chats"}, ${projects + 1} ${if (projects == 0) "project" else "projects"}, $files ${if (files == 1) "file" else "files"}"
)

/** Two lines of the settings: one file with everything, and back from it. */
@Composable
internal fun BackupLines(desk: Desk) {
    val l = lang
    val files = LocalContext.current.contentResolver
    var about by rememberSaveable { mutableStateOf(false) }
    val out = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) desk.save({ files.openOutputStream(uri, "wt") ?: throw IOException() }, { files.openInputStream(uri) ?: throw IOException() })
    }
    // Some places do not know the type of a file they keep, so what it is shows only when it is read.
    val back = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) desk.bring { files.openInputStream(uri) ?: throw IOException() } }
    val at = remember(desk.moving) { desk.backed }
    Line(Icons.save, t("پاڵپشت", "Back up"), if (at == 0L) t("هەموو شتێک لە یەک فایلدا. هێشتا نەکراوە", "Everything in one file. Never done yet") else t("دواجار: ", "Last: ") + l.day(at)) { about = true }
    Line(Icons.undo, t("گەڕاندنەوە لە پاڵپشتێک", "Restore a backup"), t("هەموو ئەوەی ئێستا لێرەیە دەگۆڕدرێت", "Takes the place of everything here now")) { runCatching { back.launch(arrayOf("*/*")) } }

    if (about) AlertDialog(
        { about = false }, title = { Text(t("پاڵپشت", "Back up")) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            Text(t("چات، وێنە، پرۆژە، بیرگە، کارە ئامادەکان، کاری ڕیپۆکان و سێتینگ لە یەک فایلدا کۆ دەکرێنەوە. شوێنەکەی خۆت هەڵیدەبژێریت.", "Chats, pictures, projects, memory, workflows, repository work and settings go into one file. You choose where it is kept."))
            Text(t("کلیلەکانت تێیدا نین؛ لە مۆبایلێکی نوێدا دووبارە دایاندەنێیت.", "Your keys are not in it; on a new phone you enter them again."))
            Text(t("فایلەکە وشەی نهێنی نییە: هەرکەسێک هەیبێت دەتوانێت بیخوێنێتەوە.", "The file has no password: whoever has it can read it."))
        } },
        confirmButton = { TextButton({ about = false; runCatching { out.launch("Alfa-${LocalDate.now()}.zip") } }, enabled = desk.still) { Text(t("هەڵبژاردنی شوێن", "Choose a place")) } },
        dismissButton = { TextButton({ about = false }) { Text(t("پاشگەزبوونەوە", "Cancel")) } }
    )
}

/** What happens with a backup, above whatever screen is open. */
@Composable
internal fun BackupNews(desk: Desk) {
    val l = lang
    when (val m = desk.moving) {
        null -> Unit
        is Moving.Busy -> AlertDialog(
            {}, title = { Text(if (m.back) t("خوێندنەوەی پاڵپشتەکە", "Reading the backup") else t("پاڵپشت دەکرێت", "Backing up")) },
            text = { if (m.all > 0) LinearProgressIndicator({ (m.done.toFloat() / m.all).coerceIn(0f, 1f) }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = {}
        )
        is Moving.Ready -> Confirm(
            t("ئەم پاڵپشتە بگەڕێتەوە؟", "Restore this backup?"),
            t("لە ${l.day(m.kept.at)} کراوە: ${m.kept.say(l)}. هەموو چات و فایل و سێتینگێکی ئێستای ئەم مۆبایلە دەسڕێتەوە و ئەمەی لە جێگە دادەنرێت. کلیلەکانت وەک خۆیان دەمێننەوە.",
                "Made on ${l.day(m.kept.at)}: ${m.kept.say(l)}. Every chat, file and setting on this phone now is deleted and this takes its place. Your keys stay as they are."),
            t("بیگەڕێنەوە", "Restore"), true, { if (desk.moving is Moving.Ready) desk.replace(false) }
        ) { desk.replace(true) }
        is Moving.Done -> AlertDialog(
            desk::moved, title = { Text(if (m.back) t("گەڕێندرایەوە", "Restored") else t("پاڵپشت کرا", "Backed up")) },
            text = { Text(m.kept.say(l) + if (m.back) "." else t(". فایلەکە دووبارە خوێندرایەوە و تەواوە.", ". The file was read back and is whole.")) },
            confirmButton = { TextButton(desk::moved) { Text(t("باشە", "OK")) } }
        )
        is Moving.Failed -> AlertDialog(desk::moved, title = { Text(t("نەکرا", "Not done")) }, text = { Text(m.why.say(l)) }, confirmButton = { TextButton(desk::moved) { Text(t("باشە", "OK")) } })
    }
}
