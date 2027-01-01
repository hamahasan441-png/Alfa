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
        Document(library.open(entry, answer), DocumentFormat.fromName(entry.path) ?: DocumentFormat.TXT)

    fun run(message: String, writing: Boolean = false, action: () -> Document?) {
        if (busy) return
        busy = true
        // Preserve uncertainty across recreation without replaying provider writes.
        status = if (writing) "هەناردەکردن پشتڕاست نەکرایەوە. پێش دووبارەکردنەوە شوێنی فایلەکە بپشکنە." else ""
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
                    e is DocumentError -> e.problem.message()
                    writing -> "لەوانەیە فایلەکە ناتەواو بێت. پێش دووبارەکردنەوە شوێنی فایلەکە بپشکنە."
                    else -> "کارەکە سەرکەوتوو نەبوو. ناو، قەبارە و مۆڵەتی فایلەکە بپشکنە."
                }
            } finally { busy = false }
        }
    }

    LaunchedEffect(Unit) {
        workspace = withContext(Dispatchers.IO) { runCatching { store.state() }.getOrNull() }
        if (workspace == null) status = "نەتوانرا فایلەکان بخوێندرێنەوە."
    }
    val importer = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            run("") { context.contentResolver.readDocument(uri) }
        } else status = "هیچ فایلێک هاوردە نەکرا."
    }
    val exporter = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val uri = result.data?.data
        val snapshot = export
        export = null
        if (result.resultCode == Activity.RESULT_OK && uri != null && snapshot != null) {
            run("فایلەکە هەناردە کرا و ناوەڕۆکەکەی پشتڕاست کرایەوە.", writing = true) {
                context.contentResolver.writeDocument(uri, snapshot)
                null
            }
        } else status = "هیچ دەقێک هەناردە نەکرا."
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
                status = "هەڵبژێری فایل نەکرایەوە."
            }
        }
    }
    val question = state?.pending
    val enabled = !saving && state != null && !busy && question == null && export == null
    FilledTonalButton({ expanded = !expanded }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy, shape = RoundedCornerShape(16.dp)) {
        Text(if (expanded) "داخستنی فایلەکان" else "فایلەکان • هاوردە و هەناردە")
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
        Text("فایلی دەقی UTF-8 • تا ${fa(LIMIT)} یەکەی UTF-16", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = enabled, onClick = {
                status = ""
                try { importer.launch(openDocumentIntent()) }
                catch (_: Exception) { status = "فایل هەڵنەبژێردرا." }
            }) { Text("هاوردە") }
            OutlinedButton(enabled = enabled && draft.isNotBlank(), onClick = {
                status = ""
                review = Document(draft, suggested)
            }) { Text("هەناردەکردن…") }
        }
        Text("تا ٣٢ کۆپی لە پرۆژەی ئێستا هەڵبگرە. سنووری ناو ١٥٠ بایتە. بۆ هەر کۆپییەک ناوێکی جیاواز بنووسە.")
        Text("TXT • MD • JSON • CSV • KT • PY • JS")
        OutlinedTextField(
            value = path, onValueChange = { if (it.length <= 150) path = it },
            label = { Text("ناو یان ڕێڕەوی فایل") }, placeholder = { Text("work/notes.txt") },
            modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = enabled
        )
        Button(enabled = enabled && draft.isNotBlank() && path.isNotBlank(), onClick = {
            val name = path
            run("کۆپییەکە هەڵگیرا.") { library.save(name, draft); null }
        }) { Text("هەڵگرتنی کۆپی") }
        OutlinedButton(enabled = enabled && path.isNotBlank(), onClick = {
            val name = path
            run("") { library.find(name)?.let { open(it) } }
        }) { Text("کردنەوە بە ناو") }
        state?.entries?.forEach { entry ->
            Row(Modifier.fillMaxWidth()) {
                TextButton(enabled = enabled, modifier = Modifier.weight(1f),
                    onClick = { run("") { open(entry) } }) { Text(entry.path) }
                TextButton(enabled = enabled, onClick = { deleting = entry }) { Text("سڕینەوە") }
            }
        }
    }
    question?.let { q ->
        AlertDialog(
            onDismissRequest = { run("") { library.cancel(q.id); null } },
            title = { Text("کام فایل مەبەستتە؟") },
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
                TextButton(enabled = !busy, onClick = { run("") { library.cancel(q.id); null } }) { Text("پاشگەزبوونەوە") }
            }
        )
    }
    deleting?.let { entry ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("ئەم کۆپییە بسڕێتەوە؟") },
            text = { Text(entry.path) },
            confirmButton = { TextButton(onClick = {
                deleting = null
                run("کۆپییەکە سڕایەوە.") { library.remove(entry); null }
            }) { Text("بسڕەوە") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("پاشگەزبوونەوە") } })
    }
    preview?.let { value ->
        AlertDialog(onDismissRequest = { preview = null },
            title = { Text("دەقی ڕەشنووس بگۆڕدرێت؟") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("گۆڕانکارییە هەڵنەگیراوەکان لەدەست دەچن.")
                Text("${value.format} • UTF-8 • ${value.text.toByteArray().size} بایت")
                Text(value.text, style = LocalTextStyle.current.said)
            } },
            confirmButton = { TextButton(enabled = !saving && value.text.isNotBlank(), onClick = {
                suggested = value.format
                onLoad(value.text)
                preview = null
                expanded = false
            }) { Text("جێگرتنەوەی دەق") } },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("پاشگەزبوونەوە") } })
    }
}
