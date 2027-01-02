package org.alfa.mobile

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

internal fun openDocumentIntent(papers: Boolean = false, pictures: Boolean = false) = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
    addCategory(Intent.CATEGORY_OPENABLE)
    type = "*/*"
    putExtra(Intent.EXTRA_MIME_TYPES, DocumentFormat.inputTypes + Paper.entries.filter { if (it.picture) pictures else papers }.map { it.mime } + if (papers) listOf(Apk.MIME) else emptyList())
    putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

internal fun createDocumentIntent(format: DocumentFormat) = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
    addCategory(Intent.CATEGORY_OPENABLE)
    type = format.mime
    putExtra(Intent.EXTRA_TITLE, "Alfa.${format.extension}")
    putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

internal fun ContentResolver.displayName(uri: Uri): String? =
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && it.moveToFirst()) it.getString(index) else null
    }

internal fun ContentResolver.readDocument(uri: Uri): Document {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    val name = displayName(uri)
    val type = getType(uri)
    return (openInputStream(uri) ?: throw IOException()).use { Document.read(it, name, type) }
}

internal fun ContentResolver.writeDocument(uri: Uri, snapshot: Document) {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    // Reject a changed extension before writing, including a TXT export
    // renamed as CSV after its preview.
    val name = displayName(uri)
    if (DocumentFormat.fromName(name) != snapshot.format) throw DocumentError(Problem.TYPE)
    snapshot.writeVerified(
        output = { openOutputStream(uri, "wt") ?: throw IOException() },
        reopen = { openInputStream(uri) ?: throw IOException() }
    )
}

internal fun Problem.message(l: Lang = Lang.KU) = when (this) {
    Problem.TYPE -> l.of("جۆری فایل و پاشگرەکەی بپشکنە. پاشگری فۆرماتە هەڵبژێردراوەکە بپارێزە.", "Check the file's type and extension. Keep the extension of the chosen format.")
    Problem.TEXT -> l.of("دەقی UTF-8 پێویستە. نابێت بەتاڵ بێت، NUL لەخۆ بگرێت یان لە $LIMIT یەکەی UTF-16 زیاتر بێت.", "UTF-8 text is needed. It may not be empty, contain NUL or exceed $LIMIT UTF-16 units.")
    Problem.JSON -> l.of("JSON دروست نییە. کلیلەکان نابێت دووبارە بنەوە و قووڵایی نابێت لە ٣٢ ئاست زیاتر بێت.", "This is not valid JSON. Keys may not repeat, and it may be at most 32 levels deep.")
    Problem.CSV -> l.of("CSV دروست نییە. کۆما، نیشانەکانی وتە و ژمارەی خانەکانی هەر ڕیزێک بپشکنە.", "This is not valid CSV. Check commas, quotes and the number of cells in each row.")
    Problem.FORMULA -> l.of("خانەیەک لە فۆرمولا دەچێت. دەقەکە دەستکاری بکە یان وەک TXT هەناردەی بکە.", "A cell looks like a formula. Edit the text or export it as TXT.")
    Problem.ZIP -> l.of("ZIPەکە بەتاڵە، تێکچووە یان زۆر گەورەیە.", "This ZIP is empty, damaged or too large.")
    Problem.VERIFY -> l.of("فایلەکە نووسرا، بەڵام یەکسانی ناوەڕۆکەکە پشتڕاست نەکرایەوە. پێش دووبارەکردنەوە فایلەکە بپشکنە.", "The file was written, but its content could not be confirmed. Check the file before you repeat it.")
}

@Composable
internal fun ExportDialog(
    snapshot: Document,
    onDismiss: () -> Unit,
    onConfirm: (Document) -> Unit
) {
    val l = lang
    var format by rememberSaveable { mutableStateOf(snapshot.format) }
    var menu by remember { mutableStateOf(false) }
    val document = snapshot.copy(format = format)
    // Reset validation with the choice so an old result cannot enable a new format.
    val validation = key(document) {
        produceState<Result<Unit>?>(null) {
            value = withContext(Dispatchers.Default) { runCatching { document.validate(export = true) } }
        }
    }.value
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(l.of("هەناردەکردنی کۆپی", "Export a copy")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { menu = true }) { Text(l.of("فۆرمات • $format ▾", "Format • $format ▾")) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DocumentFormat.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("$option (.${option.extension})") },
                                onClick = { format = option; menu = false }
                            )
                        }
                    }
                }
                Text(l.of("Alfa.${format.extension} • UTF-8 • ${snapshot.text.toByteArray().size} بایت", "Alfa.${format.extension} • UTF-8 • ${snapshot.text.toByteArray().size} bytes"))
                Text(l.of("دەقەکە وەک خۆی هەناردە دەکرێت. لە هەڵبژێری فایلدا دەتوانیت ناوەکە بگۆڕیت.", "The text is exported as it is. You can rename it in the file picker."))
                if (validation == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (validation?.isFailure == true) {
                    val issue = (validation.exceptionOrNull() as? DocumentError)?.problem ?: Problem.TEXT
                    Text(issue.message(l), color = MaterialTheme.colorScheme.error)
                }
                HorizontalDivider()
                Text(snapshot.text, style = LocalTextStyle.current.said)
            }
        },
        confirmButton = {
            TextButton(enabled = validation?.isSuccess == true, onClick = { onConfirm(document) }) {
                Text(l.of("هەڵبژاردنی شوێن", "Choose location"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(l.of("پاشگەزبوونەوە", "Cancel")) } }
    )
}
