package org.alfa.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a person's own runs happen, and copies of the files that lie beside them. */
internal class Bench(val lab: Lab, /** The program that runs by itself after Alfa's work in this project, and how to choose it. */ val after: () -> String? = { null }, val watch: (String?) -> Unit = {}, val files: (near: String) -> Map<String, String>)
internal val LocalBench = staticCompositionLocalOf<Bench?> { null }

/** The program will wait for somebody to type. */
private val ASKS = Regex("""\binput\s*\(|sys\.stdin|\bprompt\s*\(|process\.stdin|createInterface|readFileSync\(\s*(?:0|['"]/dev/stdin)""")

@Composable
internal fun RunSheet(bench: Bench, language: Language, code: String, path: String = "", onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val copy = rememberCopy()
    val asks = remember(code) { ASKS.containsMatchIn(code) }
    var input by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var end by remember { mutableStateOf<Ended?>(null) }
    var halt by remember { mutableStateOf<Halt?>(null) }
    var stopped by remember { mutableStateOf(false) }
    var look by remember { mutableStateOf<String?>(null) }
    fun start() {
        val mine = Halt()
        halt = mine; end = null; out = ""; stopped = false
        scope.launch {
            val done = withContext(Dispatchers.IO) {
                try {
                    val files = bench.files(path)
                    bench.lab.run(Program(language, if (path.isEmpty()) code else null, path, if (path.isEmpty()) files else files + (path to code), input), mine) { s -> scope.launch { if (halt === mine) out = s } }
                } catch (_: Stopped) { null } catch (e: Exception) { Ended(null, "", trouble = e.javaClass.simpleName) }
            }
            if (halt === mine) { halt = null; end = done; stopped = done == null; done?.let { out = it.out } }
        }
    }
    LaunchedEffect(Unit) { if (!asks) start() }
    DisposableEffect(Unit) { onDispose { halt?.stop() } }
    Sheet(path.substringAfterLast('/').ifEmpty { language.title }, onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp)) {
            if (asks) OutlinedTextField(input, { input = it.take(20_000) }, Modifier.fillMaxWidth(), halt == null, label = { Text(t("ئەوەی بەرنامەکە دەیخوێنێتەوە، هەر وەڵامێک لە دێڕێکدا", "What the program will read, one answer per line")) }, shape = RoundedCornerShape(14.dp), maxLines = 5)
            val e = end
            Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                when {
                    halt != null -> { CircularProgressIndicator(Modifier.size(18.dp), palette.accent, 2.dp); Text(t("کار دەکات", "Running"), color = palette.muted) }
                    stopped -> Text(t("وەستێنرا", "Stopped"), color = palette.muted)
                    e == null -> Text(t("ئامادەیە", "Ready"), color = palette.muted)
                    e.late -> Text(t("کاتەکەی تەواو بوو و وەستێنرا", "It ran out of time and was stopped"), color = palette.error)
                    e.trouble.isNotEmpty() -> Text(t("کار پێ نەکرا: \u2068${e.trouble}\u2069", "It could not be run: ${e.trouble}"), color = palette.error)
                    else -> {
                        val good = e.code == 0
                        Icon(if (good) Icons.check else Icons.close, null, Modifier.size(18.dp), tint = if (good) palette.accent else palette.error)
                        val time = lang.num("%.1f".format(java.util.Locale.ROOT, e.millis / 1000.0))
                        Text(if (good) t("تەواو بوو، $time چرکە", "Finished in $time s") else t("بە هەڵە کۆتایی هات، کۆدی ${lang.num(e.code ?: 0)}", "Ended with an error, code ${e.code}"), color = if (good) palette.ink else palette.error)
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val scroll = rememberScrollState()
                // While it runs, the newest line stays in view.
                LaunchedEffect(out) { if (halt != null) scroll.scrollTo(scroll.maxValue) }
                Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 380.dp).background(palette.code, RoundedCornerShape(14.dp)).verticalScroll(scroll)) {
                    val text = if (out.length > SHOWN) out.take(SHOWN / 2) + "\n…\n" + out.takeLast(SHOWN / 2) else out
                    if (text.isEmpty()) Text(if (e == null) "" else t("هیچی چاپ نەکرد", "It printed nothing"), Modifier.padding(14.dp), palette.muted, style = MaterialTheme.typography.bodySmall)
                    else SelectionContainer(Modifier.horizontalScroll(rememberScrollState())) { Text(text.trimEnd('\n'), Modifier.padding(14.dp), palette.codeInk, style = Mono, softWrap = false) }
                }
            }
            e?.pictures?.forEach { data ->
                val image = remember(data) { android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap() }
                if (image != null) androidx.compose.foundation.Image(image, t("وێنەی بەرنامەکە", "Picture from the program"), Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height).clip(RoundedCornerShape(14.dp)))
            }
            if (e != null && e.files.isNotEmpty()) Card {
                e.files.keys.take(20).forEach { name -> Option(name, t("بەرنامەکە نووسی، لە پرۆژەکەدا هەڵنەگیراوە", "Written by the program, not saved in the project"), Icons.file) { look = name } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (halt != null) Button({ halt?.stop() }, shape = RoundedCornerShape(14.dp)) { Icon(Icons.stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(t("بیوەستێنە", "Stop")) }
                else Button(::start, shape = RoundedCornerShape(14.dp)) { Icon(Icons.run, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if (e == null && !stopped) t("کارپێکردن", "Run") else t("دووبارە", "Run again")) }
                if (out.isNotEmpty()) TextButton({ copy(out) }) { Text(t("لەبەرگرتنەوەی دەرەنجام", "Copy output")) }
            }
            Small(t("لە مۆبایلەکەتدا و بەبێ ئینتەرنێت کار دەکات، لەسەر لەبەرگیراوەی فایلەکان.", "It runs on your phone with no network, on copies of the files."))
        }
    }
    look?.let { name -> FileView(name, end?.files?.get(name).orEmpty()) { look = null } }
}
private const val SHOWN = 30_000
