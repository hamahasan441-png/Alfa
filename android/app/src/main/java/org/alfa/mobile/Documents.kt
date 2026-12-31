package org.alfa.mobile

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import java.io.File

private fun picker(action: String) = Intent(action).apply {
    addCategory(Intent.CATEGORY_OPENABLE)
    type = "text/*"
    putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

@Composable
internal fun Documents(draft: String, saving: Boolean, onLoad: (String) -> Unit) {
    val context = LocalContext.current
    val library = remember { Library(File(context.noBackupFilesDir, "library")) }
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LibraryState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var path by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("") }
    var preview by rememberSaveable { mutableStateOf<String?>(null) }
    var export by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Entry?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }

    fun run(message: String, action: () -> String?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { action() }
                state = withContext(Dispatchers.IO) { library.state() }
                preview = result
                status = message
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state = withContext(Dispatchers.IO) { runCatching { library.state() }.getOrNull() }
                status = "کارەکە سەرکەوتوو نەبوو. ناو، قەبارە و مۆڵەتی فایلەکە بپشکنە."
            } finally { busy = false }
        }
    }

    LaunchedEffect(Unit) {
        state = withContext(Dispatchers.IO) { runCatching { library.state() }.getOrNull() }
        if (state == null) status = "نەتوانرا فایلەکان بخوێندرێنەوە."
    }
    val importer = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            run("") {
                require(uri.scheme == "content")
                checkNotNull(context.contentResolver.openInputStream(uri)).use { readTextFile(it) }
            }
        }
    }
    val exporter = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val uri = result.data?.data
        val snapshot = export
        export = null
        if (result.resultCode == Activity.RESULT_OK && uri != null && snapshot != null) {
            run("دەقەکە هەناردە کرا.") {
                require(uri.scheme == "content")
                checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                    it.write(snapshot.toByteArray())
                }
                null
            }
        }
    }
    val question = state?.pending
    val enabled = !saving && state != null && !busy && question == null
    TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "داخستنی فایلەکان" else "فایلەکان • هاوردە و هەناردە")
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (status.isNotEmpty()) Text(status)
    if (expanded) {
        Text("فایلی دەقی UTF-8 • تا $LIMIT یەکەی UTF-16", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = enabled, onClick = {
                try { importer.launch(picker(Intent.ACTION_OPEN_DOCUMENT)) }
                catch (_: Exception) { status = "فایل هەڵنەبژێردرا." }
            }) { Text("هاوردە") }
            OutlinedButton(enabled = enabled && draft.isNotBlank(), onClick = {
                export = draft
                try {
                    exporter.launch(picker(Intent.ACTION_CREATE_DOCUMENT).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TITLE, "Alfa.txt")
                    })
                } catch (_: Exception) { export = null; status = "هەناردەکردن سەرکەوتوو نەبوو." }
            }) { Text("هەناردەی TXT") }
        }
        Text("تا ٣٢ کۆپی لە ناو ئەپ هەڵبگرە. سنووری ناو ١٥٠ بایتە. بۆ هەر کۆپییەک ناوێکی جیاواز بنووسە.")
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
            run("") { library.find(name)?.let { library.open(it) } }
        }) { Text("کردنەوە بە ناو") }
        state?.entries?.forEach { entry ->
            Row(Modifier.fillMaxWidth()) {
                TextButton(enabled = enabled, modifier = Modifier.weight(1f),
                    onClick = { run("") { library.open(entry) } }) { Text(entry.path) }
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
                        TextButton(enabled = !busy, onClick = { run("") { library.open(entry, q.id) } }) {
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
                Text(value.ifEmpty { "فایلەکە بەتاڵە." })
            } },
            confirmButton = { TextButton(enabled = !saving && value.isNotBlank(), onClick = {
                onLoad(value)
                preview = null
                expanded = false
            }) { Text("جێگرتنەوەی دەق") } },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("پاشگەزبوونەوە") } })
    }
}
