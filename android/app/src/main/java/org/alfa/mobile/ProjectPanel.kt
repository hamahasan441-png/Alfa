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

internal fun ContentResolver.importProject(uri: Uri, papers: Papers): List<ProjectFile> {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    return (openInputStream(uri) ?: throw IOException()).use { readProject(it, papers::keep) }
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
    val l = lang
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
        val uncertain = l.of("هەناردەکردنی ZIP پشتڕاست نەکرایەوە. پێش دووبارەکردنەوە شوێنی فایلەکە بپشکنە.", "The ZIP export was not confirmed. Check the file's location before you repeat it.")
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
                        l.of("ZIP تەنها دەق، کۆد، PDF، Word و وێنە لەخۆ دەگرێت. هەموو پاشگرەکان بپشکنە.", "A ZIP may hold only text, code, PDF, Word and picture files. Check every file type.")
                    e is DocumentError -> e.problem.message(l)
                    writing -> uncertain
                    else -> l.of("کارەکە سەرکەوتوو نەبوو. ناو، جۆر، قەبارە و ڕێڕەوی فایلەکان بپشکنە.", "That did not work. Check the names, types, sizes and paths of the files.")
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
                ProjectReview(store.state().active, resolver.importProject(uri, store.papers))
            }
        } else onStatus(l.of("هیچ پرۆژەیەک هاوردە نەکرا.", "No project was imported."))
    }
    val exporter = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val uri = result.data?.data
        val token = approval
        approval = null
        if (result.resultCode == Activity.RESULT_OK && uri != null && token != null) {
            run(l.of("فایلی ZIP هەناردە کرا و ناوەڕۆکەکەی پشتڕاست کرایەوە.", "The ZIP was exported and its content confirmed."), writing = true) {
                val snapshot = store.snapshot(store.state().active, token)
                ensureActive()
                resolver.writeProject(uri, snapshot.bytes)
                null
            }
        } else onStatus(l.of("هیچ پرۆژەیەک هەناردە نەکرا.", "No project was exported."))
    }
    if (!visible || workspace == null) return
    val active = workspace.active
    val ready = enabled && approval == null
    val canAdd = ready && workspace.projects.size <= MAX_PROJECTS
    Box {
        OutlinedButton(enabled = ready, onClick = { menu = true }) {
            Text(l.of("پرۆژە • ${active.title(l)} ▾", "Project • ${active.title(l)} ▾"))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            workspace.projects.forEach { project ->
                DropdownMenuItem(text = { Text(project.title(l)) }, onClick = {
                    menu = false
                    run("") { store.select(active, project); null }
                })
            }
            HorizontalDivider()
            DropdownMenuItem(enabled = canAdd, text = { Text(l.of("پرۆژەی نوێ", "New project")) }, onClick = {
                menu = false
                review = ProjectReview(active, emptyList())
            })
            if (active != DEFAULT_PROJECT) {
                DropdownMenuItem(text = { Text(l.of("سڕینەوەی پرۆژە", "Delete project")) }, onClick = {
                    menu = false
                    removing = workspace
                })
            }
        }
    }
    Text(l.of("ZIP • تا ٦٤ MiB و ${l.num(MAX_FILES)} فایل • تا ${l.num(MAX_PROJECTS)} پرۆژە", "ZIP • up to 64 MiB and $MAX_FILES files • up to $MAX_PROJECTS projects"))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = canAdd, onClick = {
            onStatus("")
            try { importer.launch(projectIntent(false)) }
            catch (_: Exception) { onStatus(l.of("هەڵبژێری فایل نەکرایەوە.", "The file picker did not open.")) }
        }) { Text(l.of("هاوردەی ZIP", "Import ZIP")) }
        TextButton(enabled = ready && workspace.files.entries.isNotEmpty(), onClick = {
            run("") {
                val snapshot = store.snapshot(active)
                ProjectReview(active, snapshot.files, snapshot.approval)
            }
        }) { Text(l.of("هەناردەی ZIP", "Export ZIP")) }
    }
    review?.let { item ->
        ProjectDialog(item, workspace.projects, onDismiss = { review = null }) { name ->
            review = null
            if (item.approval == null) {
                run(l.of("پرۆژەکە هەڵگیرا.", "The project was saved.")) {
                    store.create(item.origin, name, item.files) { ensureActive() }
                    null
                }
            } else {
                approval = item.approval
                try { exporter.launch(projectIntent(true)) }
                catch (_: Exception) {
                    approval = null
                    onStatus(l.of("هەڵبژێری فایل نەکرایەوە.", "The file picker did not open."))
                }
            }
        }
    }
    removing?.let { target ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(l.of("پرۆژەکە بسڕێتەوە؟", "Delete the project?")) },
            text = { Text(l.of("${target.active.name} • ${target.files.entries.size} فایل\nهەموو کۆپییەکانی ئەم پرۆژەیە دەسڕێنەوە. ڕەشنووس و فایلە هەناردەکراوەکان دەمێننەوە.", "${target.active.name} • ${target.files.entries.size} files\nEvery file of this project will be deleted. The draft and exported files stay.")) },
            confirmButton = { TextButton(onClick = {
                removing = null
                run(l.of("پرۆژەکە سڕایەوە.", "The project was deleted.")) { store.remove(target); null }
            }) { Text(l.of("بسڕەوە", "Delete")) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(l.of("پاشگەزبوونەوە", "Cancel")) } }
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
    val l = lang
    val exporting = item.approval != null
    var name by remember { mutableStateOf("") }
    var inspected by remember { mutableStateOf<ProjectFile?>(null) }
    val duplicate = projects.any { pathKey(it.name) == pathKey(name) }
    val valid = !duplicate && name.toByteArray().size <= 80 && runCatching { checkSegment(name) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exporting) l.of("هەناردەی پرۆژە", "Export project") else l.of("پرۆژەی نوێ", "New project")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (exporting) {
                    Text(item.origin.title(l))
                    Text(l.of("تەنها ئەم کۆپییانە هەناردە دەکرێن. ڕەشنووسی ئێستا لەخۆ ناگرێت.", "Only these files are exported, not the current draft."))
                } else {
                    OutlinedTextField(value = name, onValueChange = { if (it.length <= 80) name = it },
                        singleLine = true, label = { Text(l.of("ناوی پرۆژە", "Project name")) }, isError = name.isNotEmpty() && !valid)
                    Text(if (duplicate) l.of("ئەم ناوە پێشتر بەکارهاتووە.", "This name is already used.") else l.of("ناوێکی تایبەت بنووسە، تا ٨٠ بایت.", "Choose a name of its own, up to 80 bytes."))
                }
                if (!exporting && item.files.isNotEmpty()) {
                    Text(l.of("تەنها فایلەکان و ڕێڕەوەکانیان هەڵدەگیرێن. فۆڵدەری بەتاڵ هەڵناگیرێت.", "Only files and their paths are kept, not empty folders."))
                }
                if (item.files.isNotEmpty()) {
                    Text(l.of("${item.files.size} فایل • بۆ بینینی دەق لە ناوی فایلەکە بدە.", "${item.files.size} files • tap a name to see its text."))
                    item.files.forEach { file ->
                        TextButton(onClick = { inspected = if (inspected == file) null else file }) {
                            Text(l.of("${file.path} • ${if (file.text.isMark) file.text.weight else file.text.toByteArray().size} بایت", "${file.path} • ${if (file.text.isMark) file.text.weight else file.text.toByteArray().size} bytes"))
                        }
                        if (inspected == file && !file.text.isMark) Text(file.text, style = LocalTextStyle.current.said)
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = exporting || valid, onClick = { onConfirm(name) }) {
            Text(if (exporting) l.of("هەڵبژاردنی شوێن", "Choose location") else l.of("هەڵگرتنی پرۆژە", "Save project"))
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(l.of("پاشگەزبوونەوە", "Cancel")) } }
    )
}
