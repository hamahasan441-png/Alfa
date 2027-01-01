package org.alfa.mobile

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The private draft and the files around it. Everything here is real and stays on the phone. */
@Composable
internal fun Notebook(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { context.getSharedPreferences("private_draft", Context.MODE_PRIVATE) }
    var initial by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        initial = withContext(Dispatchers.IO) { store.getString("text", "").orEmpty() }
    }
    initial?.let { value ->
        Draft(value, onBack) { text ->
            withContext(Dispatchers.IO) {
                // Keep the durability result so the UI can report disk errors.
                val edit = store.edit()
                if (text.isEmpty()) edit.remove("text") else edit.putString("text", text)
                edit.commit()
            }
        }
    }
}

@Composable
private fun Draft(initial: String, onBack: () -> Unit, write: suspend (String) -> Boolean) {
    val l = lang
    var saved by remember { mutableStateOf(initial) }
    var text by rememberSaveable { mutableStateOf(initial) }
    var tooLong by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf(false) }
    // Replaying the same replacement after recreation is idempotent.
    LaunchedEffect(pending) {
        val value = pending ?: return@LaunchedEffect
        error = !write(value)
        if (!error) {
            tooLong = false
            saved = value
            text = value
        }
        pending = null
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(l.of("فایل و ڕەشنووس", "Files and draft"), onBack)
        Column(
            Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 16.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(l.of("ئەم بەشە ڕاستەقینەیە: دەق و فایلەکان تەنها لەسەر ئەم ئامێرە هەڵدەگیرێن.", "The draft and the files are kept only on this phone."), color = palette.muted)
            Documents(text, pending != null) { text = it; tooLong = false; error = false }
            Text(l.of("ڕەشنووس", "Draft"), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = text,
                onValueChange = {
                    tooLong = it.length > DRAFT_LIMIT
                    if (!tooLong) {
                        text = it
                        error = false
                    }
                },
                isError = tooLong,
                modifier = Modifier.fillMaxWidth(),
                enabled = pending == null,
                placeholder = { Text(l.of("ئامانج، فایلەکان و سنوورەکانی کار بنووسە…", "Write the goal, the files and the limits of the work…")) },
                shape = RoundedCornerShape(18.dp),
                textStyle = LocalTextStyle.current.said,
                minLines = 6, maxLines = 12,
                supportingText = { Text(if (tooLong) l.of("دەقەکە زۆر درێژە. سنوورەکە ${l.num(DRAFT_LIMIT)} ـە.", "The text is too long. The limit is $DRAFT_LIMIT.") else l.num("${text.length} / $DRAFT_LIMIT")) }
            )
            Button(
                onClick = { pending = text },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
                enabled = pending == null && canSave(text, saved)
            ) { Text(l.of("هەڵگرتنی ڕەشنووس", "Save draft")) }
            Text(when {
                pending != null -> l.of("چاوەڕێ بکە…", "Please wait…")
                error -> l.of("هەڵگرتن سەرکەوتوو نەبوو. دووبارە هەوڵ بدەوە.", "Saving failed. Try again.")
                text != saved -> l.of("گۆڕانکارییەکان هەڵنەگیراون.", "Changes are not saved.")
                saved.isNotEmpty() -> l.of("لەسەر ئەم ئامێرە هەڵگیرا.", "Saved on this phone.")
                else -> l.of("هیچ ڕەشنووسێک هەڵنەگیراوە.", "No draft is saved.")
            }, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            TextButton(
                enabled = pending == null && (text.isNotEmpty() || saved.isNotEmpty()),
                onClick = { confirm = true }
            ) { Text(l.of("سڕینەوەی ڕەشنووس", "Delete draft")) }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(l.of("ڕەشنووسەکە بسڕێتەوە؟", "Delete the draft?")) },
        text = { Text(l.of("دەقە هەڵگیراوەکە و گۆڕانکارییەکان دەسڕێنەوە.", "The saved text and your changes will be deleted.")) },
        confirmButton = { TextButton(onClick = { confirm = false; pending = "" }) { Text(l.of("بسڕەوە", "Delete")) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(l.of("پاشگەزبوونەوە", "Cancel")) } }
    )
}
