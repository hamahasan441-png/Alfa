package org.alfa.mobile

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal fun projectIntent(create: Boolean) =
    Intent(if (create) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        type = "application/zip"
        if (create) putExtra(Intent.EXTRA_TITLE, "Alfa.zip")
        else {
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }
    }

internal fun ContentResolver.importProject(uri: Uri): List<ProjectFile> {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    return (openInputStream(uri) ?: throw IOException()).use { readProject(it) }
}

internal fun ContentResolver.writeProject(uri: Uri, bytes: ByteArray) {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    require(displayName(uri)?.endsWith(".zip", ignoreCase = true) == true)
    writeAndVerify(bytes,
        output = { openOutputStream(uri, "wt") ?: throw IOException() },
        reopen = { openInputStream(uri) ?: throw IOException() })
}

private data class ProjectReview(
    val origin: Project,
    val files: List<ProjectFile>,
    val approval: String? = null
)

@Composable
internal fun ProjectPanel(
    store: ProjectStore,
    workspace: Workspace?,
    visible: Boolean,
    enabled: Boolean,
    onBusy: (Boolean) -> Unit,
    onStatus: (String) -> Unit,
    onRefresh: (Workspace) -> Unit
) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Workspace?>(null) }
    // Never parcel a project. Recreation before approval cancels the preview.
    var review by remember { mutableStateOf<ProjectReview?>(null) }
    var approval by rememberSaveable { mutableStateOf<String?>(null) }

    fun run(message: String, writing: Boolean = false, action: suspend CoroutineScope.() -> ProjectReview?) {
        if (running) return
        running = true
        onBusy(true)
        val uncertain = "هەناردەکردنی ZIP پشتڕاست نەکرایەوە. پێش دووبارەکردنەوە شوێنی فایلەکە بپشکنە."
        onStatus(if (writing) uncertain else "")
        scope.launch {
            try {
                review = withContext(Dispatchers.IO, action)
                onRefresh(withContext(Dispatchers.IO) { store.state() })
                onStatus(message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onStatus(when {
                    e is DocumentError && e.problem == Problem.TYPE ->
                        "ZIP تەنها بۆ TXT، MD، JSON، CSV، KT، PY و JS ـە. هەموو پاشگرەکان بپشکنە."
                    e is DocumentError -> e.problem.message()
                    writing -> uncertain
                    else -> "کارەکە سەرکەوتوو نەبوو. ناو، جۆر، قەبارە و ڕێڕەوی فایلەکان بپشکنە."
                })
                withContext(Dispatchers.IO) { runCatching { store.state() }.getOrNull() }?.let(onRefresh)
            } finally {
                running = false
                onBusy(false)
            }
        }
    }

    val importer = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            run("") {
                ProjectReview(store.state().active, resolver.importProject(uri))
            }
        } else onStatus("هیچ پرۆژەیەک هاوردە نەکرا.")
    }
    val exporter = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val uri = result.data?.data
        val token = approval
        approval = null
        if (result.resultCode == Activity.RESULT_OK && uri != null && token != null) {
            run("فایلی ZIP هەناردە کرا و ناوەڕۆکەکەی پشتڕاست کرایەوە.", writing = true) {
                val snapshot = store.snapshot(store.state().active, token)
                ensureActive()
                resolver.writeProject(uri, snapshot.bytes)
                null
            }
        } else onStatus("هیچ پرۆژەیەک هەناردە نەکرا.")
    }
    if (!visible || workspace == null) return
    val active = workspace.active
    val ready = enabled && approval == null
    val canAdd = ready && workspace.projects.size <= MAX_PROJECTS
    Box {
        OutlinedButton(enabled = ready, onClick = { menu = true }) {
            Text("پرۆژە • ${active.name} ▾")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            workspace.projects.forEach { project ->
                DropdownMenuItem(text = { Text(project.name) }, onClick = {
                    menu = false
                    run("") { store.select(active, project); null }
                })
            }
            HorizontalDivider()
            DropdownMenuItem(enabled = canAdd, text = { Text("پرۆژەی نوێ") }, onClick = {
                menu = false
                review = ProjectReview(active, emptyList())
            })
            if (active != DEFAULT_PROJECT) {
                DropdownMenuItem(text = { Text("سڕینەوەی پرۆژە") }, onClick = {
                    menu = false
                    removing = workspace
                })
            }
        }
    }
    Text("ZIP • تا ١ MiB و ٣٢ فایلی دەقی • تا ١٢ پرۆژە")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = canAdd, onClick = {
            onStatus("")
            try { importer.launch(projectIntent(false)) }
            catch (_: Exception) { onStatus("هەڵبژێری فایل نەکرایەوە.") }
        }) { Text("هاوردەی ZIP") }
        TextButton(enabled = ready && workspace.files.entries.isNotEmpty(), onClick = {
            run("") {
                val snapshot = store.snapshot(active)
                ProjectReview(active, snapshot.files, snapshot.approval)
            }
        }) { Text("هەناردەی ZIP") }
    }
    review?.let { item ->
        ProjectDialog(item, workspace.projects, onDismiss = { review = null }) { name ->
            review = null
            if (item.approval == null) {
                run("پرۆژەکە هەڵگیرا.") {
                    store.create(item.origin, name, item.files) { ensureActive() }
                    null
                }
            } else {
                approval = item.approval
                try { exporter.launch(projectIntent(true)) }
                catch (_: Exception) {
                    approval = null
                    onStatus("هەڵبژێری فایل نەکرایەوە.")
                }
            }
        }
    }
    removing?.let { target ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("پرۆژەکە بسڕێتەوە؟") },
            text = { Text("${target.active.name} • ${target.files.entries.size} فایل\nهەموو کۆپییەکانی ئەم پرۆژەیە دەسڕێنەوە. ڕەشنووس و فایلە هەناردەکراوەکان دەمێننەوە.") },
            confirmButton = { TextButton(onClick = {
                removing = null
                run("پرۆژەکە سڕایەوە.") { store.remove(target); null }
            }) { Text("بسڕەوە") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("پاشگەزبوونەوە") } }
        )
    }
}

@Composable
private fun ProjectDialog(
    item: ProjectReview,
    projects: List<Project>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val exporting = item.approval != null
    var name by remember { mutableStateOf("") }
    var inspected by remember { mutableStateOf<ProjectFile?>(null) }
    val duplicate = projects.any { pathKey(it.name) == pathKey(name) }
    val valid = !duplicate && name.toByteArray().size <= 80 && runCatching { checkSegment(name) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exporting) "هەناردەی پرۆژە" else "پرۆژەی نوێ") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (exporting) {
                    Text(item.origin.name)
                    Text("تەنها ئەم کۆپییانە هەناردە دەکرێن. ڕەشنووسی ئێستا لەخۆ ناگرێت.")
                } else {
                    OutlinedTextField(value = name, onValueChange = { if (it.length <= 80) name = it },
                        singleLine = true, label = { Text("ناوی پرۆژە") }, isError = name.isNotEmpty() && !valid)
                    Text(if (duplicate) "ئەم ناوە پێشتر بەکارهاتووە." else "ناوێکی تایبەت بنووسە، تا ٨٠ بایت.")
                }
                if (!exporting && item.files.isNotEmpty()) {
                    Text("تەنها فایلەکان و ڕێڕەوەکانیان هەڵدەگیرێن. فۆڵدەری بەتاڵ هەڵناگیرێت.")
                }
                if (item.files.isNotEmpty()) {
                    Text("${item.files.size} فایل • بۆ بینینی دەق لە ناوی فایلەکە بدە.")
                    item.files.forEach { file ->
                        TextButton(onClick = { inspected = if (inspected == file) null else file }) {
                            Text("${file.path} • ${file.text.toByteArray().size} بایت")
                        }
                        if (inspected == file) Text(file.text, style = LocalTextStyle.current.said)
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = exporting || valid, onClick = { onConfirm(name) }) {
            Text(if (exporting) "هەڵبژاردنی شوێن" else "هەڵگرتنی پرۆژە")
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("پاشگەزبوونەوە") } }
    )
}
