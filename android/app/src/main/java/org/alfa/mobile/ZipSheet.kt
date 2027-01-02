package org.alfa.mobile

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** All files of a chat's project in one ZIP, to keep on the phone or to send on. */
@Composable
internal fun ZipSheet(desk: Desk, talk: Talk, onClose: () -> Unit) {
    val l = lang
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var made by remember { mutableStateOf<Pair<File, Zipped>?>(null) }
    var said by remember { mutableStateOf("") }
    val name = remember(talk.project) { (desk.repo(talk.project)?.name?.substringAfterLast('/') ?: desk.names[talk.project].orEmpty().takeIf { talk.project != DEFAULT_PROJECT.id }.orEmpty()).replace(Regex("[^\\p{L}\\p{N}\\p{M}._ -]+"), " ").trim().trim('.').take(40).ifBlank { "Alfa" } + ".zip" }
    val halt = remember { Halt() }
    DisposableEffect(Unit) { onDispose { halt.stop() } }
    LaunchedEffect(talk.id, talk.project) {
        made = null
        val done = withContext(Dispatchers.IO) { runCatching {
            val all = File(context.cacheDir, "pictures")
            all.listFiles()?.filter { it.name.startsWith("zip-") && System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.deleteRecursively() }
            val to = File(File(all, "zip-" + System.currentTimeMillis()).apply { mkdirs() }, name)
            val shelf = desk.shelf(talk) ?: throw Refuse("")
            to to shelf.pack(to, desk.projects.papers, halt = halt)
        } }
        // The sheet may be drawing itself for the first time right now, and would miss a change from another thread.
        withContext(Dispatchers.Main) {
            done.onSuccess { made = it }.onFailure { said = if (it is Refuse) l.of("هێشتا هیچ فایلێک نییە.", "There are no files yet.") else l.of("ZIPەکە دروست نەکرا. بۆشایی مۆبایلەکەت بپشکنە.", "The ZIP was not made. Check the storage of your phone.") }
        }
    }
    val save = rememberLauncherForActivityResult(CreateDocument(Paper.ZIP.mime)) { uri ->
        val from = made?.first
        if (uri != null && from != null) scope.launch {
            said = if (runCatching { runInterruptible(Dispatchers.IO) { (context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException()).use { out -> from.inputStream().use { it.copyTo(out) } } } }.isSuccess) l.of("هەڵگیرا.", "Saved.") else l.of("هەڵنەگیرا.", "It was not saved.")
        }
    }
    Sheet(t("فایلەکان وەک ZIP", "Files as ZIP"), onClose) {
        val z = made
        if (z == null && said.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth().padding(14.dp))
        if (z != null) {
            Small("\u2068$name\u2069 · \u2068${size(z.first.length())}\u2069", Modifier.padding(horizontal = 14.dp))
            Text(z.second.title(l), Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            Option(t("هەڵگرتن لە مۆبایل", "Save to phone"), t("شوێنەکە خۆت هەڵدەبژێریت", "You choose where"), Icons.save) { runCatching { save.launch(name) }.onFailure { said = l.of("هەڵبژێری فایل نەکرایەوە.", "The file picker did not open.") } }
            Option(t("هاوبەشکردن", "Share"), t("بە ئەپێکی تری مۆبایلەکەت", "With another app on your phone"), Icons.share) {
                runCatching {
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".pictures", z.first)
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(Paper.ZIP.mime).putExtra(Intent.EXTRA_STREAM, uri).apply { clipData = ClipData.newRawUri(null, uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
                }.onFailure { said = l.of("هاوبەشکردن نەکرایەوە.", "Sharing did not open.") }
            }
        }
        if (said.isNotEmpty()) Small(said, Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
    }
}
