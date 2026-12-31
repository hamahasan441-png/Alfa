package org.alfa.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = getSharedPreferences("private_draft", MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Color(0xFF006B5C), surface = Color(0xFFF5F8F7),
                secondaryContainer = Color(0xFFD8EEE8)
            )) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    var initial by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(Unit) {
                        initial = withContext(Dispatchers.IO) { store.getString("text", "").orEmpty() }
                    }
                    initial?.let { value ->
                        Notebook(value) { text ->
                            withContext(Dispatchers.IO) {
                                // Keep the durability result so the UI can report disk errors.
                                val edit = store.edit()
                                if (text.isEmpty()) edit.remove("text") else edit.putString("text", text)
                                edit.commit()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Notebook(initial: String, write: suspend (String) -> Boolean) {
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
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Alfa", style = MaterialTheme.typography.headlineLarge)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("وەشانی تاقیکاری • ئۆفلاین", style = MaterialTheme.typography.titleMedium)
                    Text("دەتوانیت یەک ڕەشنووس لەسەر ئەم ئامێرە هەڵبگریت. هێشتا مۆدێل پەیوەست نەکراوە و هیچ کارێک جێبەجێ ناکرێت.")
                }
            }
            Documents(text, pending != null) { text = it; tooLong = false; error = false }
            Text("دەتەوێت چی بکەیت؟", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = text,
                onValueChange = {
                    tooLong = it.length > LIMIT
                    if (!tooLong) {
                        text = it
                        error = false
                    }
                },
                isError = tooLong,
                modifier = Modifier.fillMaxWidth(),
                enabled = pending == null,
                placeholder = { Text("ئامانج، فایلەکان و سنوورەکانی کار بنووسە…") },
                minLines = 6, maxLines = 12,
                supportingText = { Text(if (tooLong) "دەقەکە زۆر درێژە. سنوورەکە $LIMIT ـە." else "${text.length} / $LIMIT") }
            )
            Button(
                onClick = { pending = text },
                modifier = Modifier.fillMaxWidth(),
                enabled = pending == null && canSave(text, saved)
            ) { Text("هەڵگرتنی ڕەشنووس") }
            Text(when {
                pending != null -> "چاوەڕێ بکە…"
                error -> "هەڵگرتن سەرکەوتوو نەبوو. دووبارە هەوڵ بدەوە."
                text != saved -> "گۆڕانکارییەکان هەڵنەگیراون."
                saved.isNotEmpty() -> "لەسەر ئەم ئامێرە هەڵگیرا."
                else -> "هیچ ڕەشنووسێک هەڵنەگیراوە."
            }, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            TextButton(
                enabled = pending == null && (text.isNotEmpty() || saved.isNotEmpty()),
                onClick = { confirm = true }
            ) { Text("سڕینەوەی ڕەشنووس") }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("ڕەشنووسەکە بسڕێتەوە؟") },
        text = { Text("دەقە هەڵگیراوەکە و گۆڕانکارییەکان دەسڕێنەوە.") },
        confirmButton = { TextButton(onClick = { confirm = false; pending = "" }) { Text("بسڕەوە") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("پاشگەزبوونەوە") } }
    )
}
