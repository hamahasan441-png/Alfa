package org.alfa.mobile

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Documents(draft: String, saving: Boolean, onLoad: (String) -> Unit) {
    val l = lang
    val context = LocalContext.current
    val store = remember { ProjectStore(context.noBackupFilesDir) }
    val scope = rememberCoroutineScope()
    var workspace by remember { mutableStateOf<Workspace?>(null) }
    val state = workspace?.files
    val library = store.library(workspace?.active ?: DEFAULT_PROJECT)
    var busy by remember { mutableStateOf(false) }
    var path by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("") }
    var preview by rememberSaveable { mutableStateOf<Document?>(null) }
    var suggested by rememberSaveable { mutableStateOf(DocumentFormat.TXT) }
    var review by rememberSaveable { mutableStateOf<Document?>(null) }
    var export by rememberSaveable { mutableStateOf<Document?>(null) }
    var deleting by remember { mutableStateOf<Entry?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }

    fun open(entry: Entry, answer: String? = null) =
        Document(library.open(entry, answer).also { if (it.isMark) throw NotText() }, DocumentFormat.fromName(entry.path) ?: DocumentFormat.TXT)

    fun run(message: String, writing: Boolean = false, action: () -> Document?) {
        if (busy) return
        busy = true
        // Preserve uncertainty across recreation without replaying provider writes.
        status = if (writing) l.of("هەناردەکردن پشتڕاست نەکرایەوە. پێش دووبارەکردنەوە شوێنی فایلەکە بپشکنە.", "The export was not confirmed. Check the file's location before you repeat it.") else ""
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { action() }
                workspace = withContext(Dispatchers.IO) { store.state() }
                preview = result
                status = message
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                workspace = withContext(Dispatchers.IO) { runCatching { store.state() }.getOrNull() }
                status = when {
                    e is DocumentError -> e.problem.message(l)
                    e is NotText -> l.of("ئەمە دەق نییە. لە پەڕەی «پرۆژە و فایلەکان» بیکەرەوە.", "This is not text. Open it on the screen \"Projects and files\".")
                    writing -> l.of("لەوانەیە فایلەکە ناتەواو بێت. پێش دووبارەکردنەوە شوێنی فایلەکە بپشکنە.", "The file may be incomplete. Check its location before you repeat it.")
                    else -> l.of("کارەکە سەرکەوتوو نەبوو. ناو، قەبارە و مۆڵەتی فایلەکە بپشکنە.", "That did not work. Check the file's name, size and permission.")
                }
            } finally { busy = false }
        }
    }

    LaunchedEffect(Unit) {
        workspace = withContext(Dispatchers.IO) { runCatching { store.state() }.getOrNull() }
        if (workspace == null) status = l.of("نەتوانرا فایلەکان بخوێندرێنەوە.", "The files could not be read.")
    }
    val importer = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            run("") { context.contentResolver.readDocument(uri) }
        } else status = l.of("هیچ فایلێک هاوردە نەکرا.", "No file was imported.")
    }
    val exporter = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val uri = result.data?.data
        val snapshot = export
        export = null
        if (result.resultCode == Activity.RESULT_OK && uri != null && snapshot != null) {
            run(l.of("فایلەکە هەناردە کرا و ناوەڕۆکەکەی پشتڕاست کرایەوە.", "The file was exported and its content confirmed."), writing = true) {
                context.contentResolver.writeDocument(uri, snapshot)
                null
            }
        } else status = l.of("هیچ دەقێک هەناردە نەکرا.", "Nothing was exported.")
    }
    review?.let { snapshot ->
        ExportDialog(snapshot, onDismiss = { review = null }) { approved ->
            review = null
            export = approved
            suggested = approved.format
            try {
                exporter.launch(createDocumentIntent(approved.format))
            } catch (_: Exception) {
                export = null
                status = l.of("هەڵبژێری فایل نەکرایەوە.", "The file picker did not open.")
            }
        }
    }
    val question = state?.pending
    val enabled = !saving && state != null && !busy && question == null && export == null
    FilledTonalButton({ expanded = !expanded }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy, shape = RoundedCornerShape(16.dp)) {
        Text(if (expanded) l.of("داخستنی فایلەکان", "Close files") else l.of("فایلەکان • هاوردە و هەناردە", "Files • import and export"))
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (!busy && status.isNotEmpty()) Text(status)
    ProjectPanel(
        store, workspace, expanded, enabled,
        onBusy = { busy = it },
        onStatus = { status = it },
        onRefresh = { updated ->
            if (updated.active != workspace?.active) path = ""
            workspace = updated
        }
    )
    if (expanded) {
        Text(l.of("فایلی دەقی UTF-8 • تا ${l.num(LIMIT)} یەکەی UTF-16", "UTF-8 text files • up to $LIMIT UTF-16 units"), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = enabled, onClick = {
                status = ""
                try { importer.launch(openDocumentIntent()) }
                catch (_: Exception) { status = l.of("فایل هەڵنەبژێردرا.", "No file was chosen.") }
            }) { Text(l.of("هاوردە", "Import")) }
            OutlinedButton(enabled = enabled && draft.isNotBlank(), onClick = {
                status = ""
                review = Document(draft, suggested)
            }) { Text(l.of("هەناردەکردن…", "Export…")) }
        }
        Text(l.of("تا ٦٤ کۆپی لە پرۆژەی ئێستا هەڵبگرە. سنووری ناو ١٥٠ بایتە. بۆ هەر کۆپییەک ناوێکی جیاواز بنووسە.", "Keep up to 64 copies in this project. A name may use 150 bytes, and each copy needs its own."))
        Text(DocumentFormat.entries.joinToString(" • ") { it.extension.uppercase() })
        OutlinedTextField(
            value = path, onValueChange = { if (it.length <= 150) path = it },
            label = { Text(l.of("ناو یان ڕێڕەوی فایل", "File name or path")) }, placeholder = { Text("work/notes.txt") },
            modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = enabled
        )
        Button(enabled = enabled && draft.isNotBlank() && path.isNotBlank(), onClick = {
            val name = path
            run(l.of("کۆپییەکە هەڵگیرا.", "The copy was saved.")) { library.save(name, draft); null }
        }) { Text(l.of("هەڵگرتنی کۆپی", "Save a copy")) }
        OutlinedButton(enabled = enabled && path.isNotBlank(), onClick = {
            val name = path
            run("") { library.find(name)?.let { open(it) } }
        }) { Text(l.of("کردنەوە بە ناو", "Open by name")) }
        state?.entries?.forEach { entry ->
            Row(Modifier.fillMaxWidth()) {
                TextButton(enabled = enabled, modifier = Modifier.weight(1f),
                    onClick = { run("") { open(entry) } }) { Text(entry.path) }
                TextButton(enabled = enabled, onClick = { deleting = entry }) { Text(l.of("سڕینەوە", "Delete")) }
            }
        }
    }
    question?.let { q ->
        AlertDialog(
            onDismissRequest = { run("") { library.cancel(q.id); null } },
            title = { Text(l.of("کام فایل مەبەستتە؟", "Which file do you mean?")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    q.choices.forEach { entry ->
                        TextButton(enabled = !busy, onClick = { run("") { open(entry, q.id) } }) {
                            Text(entry.path)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { run("") { library.cancel(q.id); null } }) { Text(l.of("پاشگەزبوونەوە", "Cancel")) }
            }
        )
    }
    deleting?.let { entry ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(l.of("ئەم کۆپییە بسڕێتەوە؟", "Delete this copy?")) },
            text = { Text(entry.path) },
            confirmButton = { TextButton(onClick = {
                deleting = null
                run(l.of("کۆپییەکە سڕایەوە.", "The copy was deleted.")) { library.remove(entry); null }
            }) { Text(l.of("بسڕەوە", "Delete")) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(l.of("پاشگەزبوونەوە", "Cancel")) } })
    }
    preview?.let { value ->
        AlertDialog(onDismissRequest = { preview = null },
            title = { Text(l.of("دەقی ڕەشنووس بگۆڕدرێت؟", "Replace the draft's text?")) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(if (value.text.length > DRAFT_LIMIT) l.of("ئەم فایلە بۆ ڕەشنووس زۆر درێژە. سنوورەکە ${l.num(DRAFT_LIMIT)} ـە.", "This file is too long for the draft. The limit is $DRAFT_LIMIT.")
                    else l.of("گۆڕانکارییە هەڵنەگیراوەکان لەدەست دەچن.", "Unsaved changes will be lost."))
                Text(l.of("${value.format} • UTF-8 • ${value.text.toByteArray().size} بایت", "${value.format} • UTF-8 • ${value.text.toByteArray().size} bytes"))
                Text(value.text, style = LocalTextStyle.current.said)
            } },
            confirmButton = { TextButton(enabled = !saving && value.text.isNotBlank() && value.text.length <= DRAFT_LIMIT, onClick = {
                suggested = value.format
                onLoad(value.text)
                preview = null
                expanded = false
            }) { Text(l.of("جێگرتنەوەی دەق", "Replace text")) } },
            dismissButton = { TextButton(onClick = { preview = null }) { Text(l.of("پاشگەزبوونەوە", "Cancel")) } })
    }
}

private class NotText : Exception()
