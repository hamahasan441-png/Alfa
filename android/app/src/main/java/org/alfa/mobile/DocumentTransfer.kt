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

internal fun openDocumentIntent() = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
    addCategory(Intent.CATEGORY_OPENABLE)
    type = "*/*"
    putExtra(Intent.EXTRA_MIME_TYPES, DocumentFormat.inputTypes)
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

internal fun Problem.message() = when (this) {
    Problem.TYPE -> "جۆری فایل و پاشگرەکەی بپشکنە. پاشگری فۆرماتە هەڵبژێردراوەکە بپارێزە."
    Problem.TEXT -> "دەقی UTF-8 پێویستە. نابێت بەتاڵ بێت، NUL لەخۆ بگرێت یان لە $LIMIT یەکەی UTF-16 زیاتر بێت."
    Problem.JSON -> "JSON دروست نییە. کلیلەکان نابێت دووبارە بنەوە و قووڵایی نابێت لە ٣٢ ئاست زیاتر بێت."
    Problem.CSV -> "CSV دروست نییە. کۆما، نیشانەکانی وتە و ژمارەی خانەکانی هەر ڕیزێک بپشکنە."
    Problem.FORMULA -> "خانەیەک لە فۆرمولا دەچێت. دەقەکە دەستکاری بکە یان وەک TXT هەناردەی بکە."
    Problem.VERIFY -> "فایلەکە نووسرا، بەڵام یەکسانی ناوەڕۆکەکە پشتڕاست نەکرایەوە. پێش دووبارەکردنەوە فایلەکە بپشکنە."
}

@Composable
internal fun ExportDialog(
    snapshot: Document,
    onDismiss: () -> Unit,
    onConfirm: (Document) -> Unit
) {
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
        title = { Text("هەناردەکردنی کۆپی") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { menu = true }) { Text("فۆرمات • $format ▾") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DocumentFormat.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("$option (.${option.extension})") },
                                onClick = { format = option; menu = false }
                            )
                        }
                    }
                }
                Text("Alfa.${format.extension} • UTF-8 • ${snapshot.text.toByteArray().size} بایت")
                Text("دەقەکە وەک خۆی هەناردە دەکرێت. لە هەڵبژێری فایلدا دەتوانیت ناوەکە بگۆڕیت.")
                if (validation == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (validation?.isFailure == true) {
                    val issue = (validation.exceptionOrNull() as? DocumentError)?.problem ?: Problem.TEXT
                    Text(issue.message(), color = MaterialTheme.colorScheme.error)
                }
                HorizontalDivider()
                Text(snapshot.text, style = LocalTextStyle.current.said)
            }
        },
        confirmButton = {
            TextButton(enabled = validation?.isSuccess == true, onClick = { onConfirm(document) }) {
                Text("هەڵبژاردنی شوێن")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("پاشگەزبوونەوە") } }
    )
}
