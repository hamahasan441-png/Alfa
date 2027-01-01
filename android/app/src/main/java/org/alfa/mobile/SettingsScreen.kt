package org.alfa.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.Switch as Toggle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun SettingsScreen(
    sample: Sample, onSample: (Sample) -> Unit, choices: Choices, onChoices: (Choices) -> Unit, onClear: () -> Unit, onBack: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TopBar("سێتینگ", onBack) {
            Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
                Tab.entries.forEach { tab ->
                    Choice(tab.title, tab == sample.tab, palette.sun, palette.onSun, palette.deep, Color.White, role = Role.Tab) { onSample(sample.copy(tab = tab)) }
                }
            }
        }
        key(sample.tab) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).wrapContentWidth().widthIn(max = WIDE).padding(16.dp),
                Arrangement.spacedBy(16.dp)
            ) {
                when (sample.tab) {
                    Tab.MODELS -> Models(sample, onSample)
                    Tab.PROVIDERS -> Providers(sample, onSample)
                    Tab.PHONE -> Phone(sample, onSample)
                    Tab.AGENTS -> Agents(sample, onSample)
                    Tab.MORE -> More(sample, onSample, choices, onChoices, onClear)
                }
            }
        }
        HorizontalDivider()
        Text(
            when (sample.tab) {
                Tab.PHONE -> "پێوانەکە ڕاستەقینەیە، بەڵام پێوانەی مۆدێل نییە"
                Tab.PROVIDERS -> "نموونەی دیزاینە، هیچ کلیلێک لێرە داوا ناکرێت"
                Tab.MORE -> "ڕووکار و چات ڕاستەقینەن، کلیلەکانی تر نموونەن"
                else -> "نموونەی دیزاینە، هێشتا هیچ مۆدێلێک دانەنراوە"
            },
            Modifier.fillMaxWidth().background(palette.sheet).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            palette.muted, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center
        )
    }
}

/** One of several choices: a filled button that screen readers announce as chosen or not. */
@Composable
private fun Choice(name: String, on: Boolean, color: Color, ink: Color, offColor: Color, offInk: Color, modifier: Modifier = Modifier, role: Role = Role.RadioButton, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(if (on) color else offColor).selectable(on, role = role, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        Alignment.Center
    ) { Text(name, color = if (on) ink else offInk, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) }
}

@Composable
private fun DarkCard(content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp), palette.night, Color.White) { Column(Modifier.padding(16.dp), content = content) }

@Composable
private fun Small(text: String, modifier: Modifier = Modifier, color: Color = palette.muted) = Text(text, modifier, color, style = MaterialTheme.typography.bodySmall)

@Composable
private fun Range(label: String, value: String, at: Float, range: ClosedFloatingPointRange<Float>, steps: Int, color: Color = palette.accent, onChange: (Float) -> Unit) {
    Column {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
        Slider(
            at, onChange, Modifier.semantics { contentDescription = label; stateDescription = value }, valueRange = range, steps = steps,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = palette.tint, activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent)
        )
    }
}

@Composable
private fun Models(s: Sample, set: (Sample) -> Unit) {
    DarkCard {
        Text("ئەلفا خۆی مۆدێل هەڵدەبژێرێت", style = MaterialTheme.typography.titleLarge)
        Column(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp)) {
            Work.entries.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(6.dp)) {
                    pair.forEach { w -> Choice(w.title, w == s.work, palette.sun, palette.onSun, palette.nightSoft, Color.White, Modifier.weight(1f).fillMaxHeight()) { set(s.copy(work = w)) } }
                }
            }
        }
        Text(s.why, Modifier.padding(top = 12.dp).heightIn(min = 48.dp), palette.sun, style = MaterialTheme.typography.titleSmall)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        s.have.forEach { m ->
            val on = m !in s.off
            val live = on && s.fits(m)
            val shape = RoundedCornerShape(18.dp)
            Row(
                Modifier.fillMaxWidth().clip(shape).background(if (live) palette.sheet else palette.soft)
                    .then(if (m == s.chosen) Modifier.border(3.dp, palette.sun, shape) else Modifier)
                    .toggleable(on, role = Role.Switch) { set(s.flip(m)) }.padding(horizontal = 16.dp, vertical = 11.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(m.title, fontWeight = Heavy, color = if (live) palette.ink else palette.muted)
                    Small("${m.say}، ${fa(m.gb)} گێگابایت")
                }
                Text(s.state(m), style = MaterialTheme.typography.labelMedium)
                Toggle(on, null)
            }
        }
    }
    val added = Model.SORANI in s.have
    OutlinedButton(
        { set(s.copy(have = s.have + Model.SORANI)) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !added,
        shape = RoundedCornerShape(18.dp), border = BorderStroke(2.dp, if (added) palette.edge else palette.accent)
    ) { Text(if (added) "مۆدێلی سۆرانی زیاد کرا" else "زیادکردنی مۆدێلی نموونە") }
    Range("سنووری بیرگە بۆ مۆدێل", "${fa(s.memory)} گێگابایت", s.memory, 2f..10f, 15) { set(s.copy(memory = (it * 2).roundToInt() / 2f)) }
}

@Composable
private fun Providers(s: Sample, set: (Sample) -> Unit) {
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp), palette.sun, palette.onSun) {
        Column(Modifier.padding(16.dp)) {
            Text("کەی لە دەرەوە یارمەتی وەربگرێت؟", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.padding(vertical = 10.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(6.dp)) {
                Outside.entries.forEach { o -> Choice(o.title, o == s.outside, palette.onSun, Color.White, Color(0xFFFFE3A0), palette.onSun, Modifier.weight(1f).fillMaxHeight()) { set(s.copy(outside = o)) } }
            }
            Small(s.outside.say, color = palette.onSun)
        }
    }
    Column(Modifier.alpha(if (s.outside == Outside.NEVER) 0.6f else 1f)) {
        PROVIDERS.forEachIndexed { i, (name, say) ->
            val at = s.providers.indexOf(i)
            Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).background(if (at >= 0) palette.teal else palette.tint, RoundedCornerShape(10.dp)), Alignment.Center) {
                    if (at >= 0) Text(fa(at + 1), color = Color.White, fontWeight = Heavy)
                }
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Small(say)
                }
                val colors = if (at >= 0) ButtonDefaults.buttonColors(palette.tint, palette.ink) else ButtonDefaults.buttonColors()
                Button({ set(s.provider(i)) }, Modifier.widthIn(min = 92.dp).heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp), colors = colors, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text(if (at >= 0) "لابردن" else "بەستنەوە")
                }
            }
            if (i < PROVIDERS.lastIndex) HorizontalDivider()
        }
    }
    Small("ژمارەکان ڕیزی یەدەگن: ئەگەر یەکەم وەڵامی نەدایەوە، دووەم هەوڵ دەدات. لە وەشانی تەواودا کلیلەکان لە شوێنی پارێزراوی مۆبایلەکەدا دەمێننەوە و لە چات و لۆگدا دەرناکەون.")
    Range("سنووری خەرجی مانگانە", if (s.cap == 0) "هیچ خەرجییەک" else "${fa(s.cap)} دۆلار", s.cap.toFloat(), 0f..50f, 9) { set(s.copy(cap = (it / 5).roundToInt() * 5)) }
}

@Composable
private fun Phone(s: Sample, set: (Sample) -> Unit) {
    var stage by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Measured?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val facts = remember { facts(context) }
    DarkCard {
        Dial(result, stage)
        Row(Modifier.padding(top = 10.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(6.dp)) {
            val r = result
            listOf(
                (r?.let { fa("%.2f".format(java.util.Locale.ROOT, it.cpu)) } ?: "—") to "ملیار کردار/چرکە",
                (r?.let { fa("%.1f".format(java.util.Locale.ROOT, it.memory)) } ?: "—") to "گێگابایت/چرکە",
                (r?.let { fa(it.frames) } ?: "—") to "وێنە/چرکە"
            ).forEach { (value, name) ->
                Column(Modifier.weight(1f).fillMaxHeight().background(palette.nightSoft, RoundedCornerShape(14.dp)).padding(6.dp, 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(value, style = MaterialTheme.typography.titleLarge)
                    Text(name, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                }
            }
        }
        Button(
            {
                result = null
                scope.launch { try { result = measure { stage = it } } finally { stage = 0 } }
            },
            Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp), enabled = stage == 0, shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(palette.sun, palette.onSun, palette.nightSoft, Color.White)
        ) { Text(if (stage > 0) "هەڵدەسەنگێنرێت…" else if (result != null) "دووبارە هەڵسەنگێنە" else "مۆبایلەکەم هەڵسەنگێنە") }
    }
    Text(result?.advice ?: "خێرایی پرۆسێسەر، بیرگە و شاشەی ئەم ئامێرە بەڕاستی دەپێوێت. نزیکەی دوو چرکە دەخایەنێت.")
    Column {
        facts.forEachIndexed { i, (name, value) ->
            if (i > 0) HorizontalDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(value, Modifier.weight(1f), palette.muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("شێوازی کارکردن (نموونە)", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.background(palette.mint, RoundedCornerShape(18.dp)).padding(4.dp).height(IntrinsicSize.Min)) {
            Power.entries.forEach { p -> Choice(p.title, p == s.power, palette.sheet, palette.ink, Color.Transparent, palette.ink, Modifier.weight(1f).fillMaxHeight()) { set(s.copy(power = p)) } }
        }
        Small(s.power.say)
    }
    Range("لە چ گەرمییەکدا خاو ببێتەوە؟", "${fa(s.heat)}°", s.heat.toFloat(), 36f..46f, 9, palette.error) { set(s.copy(heat = it.roundToInt())) }
}

@Composable
private fun Dial(r: Measured?, stage: Int) {
    val part = r?.let { it.score / 100f } ?: listOf(0f, 0.25f, 0.55f, 0.85f)[stage]
    val track = palette.nightSoft
    val sun = palette.sun
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Canvas(Modifier.size(210.dp, 118.dp)) {
            val width = 18.dp.toPx()
            val arc = Size(size.width - width, (size.height - width) * 2)
            val at = Offset(width / 2, width / 2)
            val line = Stroke(width, cap = StrokeCap.Round)
            drawArc(track, 180f, 180f, false, at, arc, style = line)
            // Right to left, like the numbers around it are read.
            if (part > 0) drawArc(sun, 0f, -180f * part, false, at, arc, style = line)
        }
        Column(Modifier.padding(top = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (r != null) fa(r.score) else if (stage > 0) fa((part * 100).roundToInt()) + "٪" else "؟", fontSize = 32.sp, fontWeight = Heavy)
            Text(if (r != null) "لە ١٠٠" else listOf("هێشتا نەپێوراوە", "پرۆسێسەر", "بیرگە", "شاشە")[stage], style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Agents(s: Sample, set: (Sample) -> Unit) {
    DarkCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("ئەجێنتی لاوەکی", style = MaterialTheme.typography.titleLarge)
                Small("زۆرترین ژمارە بۆ هەر ئەرکێک", color = Color(0xFFCDE5DF))
            }
            Step(Icons.minus, "کەمتر", s.agents > 1) { set(s.more(-1)) }
            Text(fa(s.agents), Modifier.widthIn(min = 30.dp), palette.sun, 28.sp, fontWeight = Heavy, textAlign = TextAlign.Center)
            Step(Icons.plus, "زیاتر", s.agents < MAX_AGENTS) { set(s.more(1)) }
        }
        val colors = listOf(0xFFFFC94A, 0xFF6FD3BF, 0xFFFF9A76, 0xFF8FB2FF, 0xFFF2C6FF).map { Color(it) }
        // Who works when: one after another, or all at once.
        Column(Modifier.padding(vertical = 14.dp), Arrangement.spacedBy(5.dp)) {
            repeat(s.agents) { i ->
                Box(Modifier.fillMaxWidth().height(14.dp).background(palette.nightSoft, RoundedCornerShape(7.dp))) {
                    Row(Modifier.fillMaxSize()) {
                        if (!s.parallel && i > 0) Spacer(Modifier.weight(i.toFloat()))
                        Box(Modifier.weight(if (s.parallel) 1f - i * 0.08f else 1f).fillMaxHeight().background(colors[i], RoundedCornerShape(7.dp)))
                        val rest = if (s.parallel) i * 0.08f else (s.agents - 1 - i).toFloat()
                        if (rest > 0) Spacer(Modifier.weight(rest))
                    }
                }
            }
        }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(6.dp)) {
            listOf(false to "بە نۆرە", true to "هاوتەریب").forEach { (value, name) ->
                Choice(name, s.parallel == value, palette.sun, palette.onSun, palette.nightSoft, Color.White, Modifier.weight(1f).fillMaxHeight()) { set(s.copy(parallel = value)) }
            }
        }
        Small(
            if (s.parallel) "زیاتر بیرگە و گەرمی دەوێت. تەنها کاتێک هەموویان هەمان مۆدێل بەکاردێنن." else "یەک مۆدێل لە هەر کاتێکدا. بۆ مۆبایل ئەمە پارێزراوترە.",
            Modifier.padding(top = 10.dp), Color.White
        )
    }
    Column {
        Text("هەر ڕۆڵێک بە کام مۆدێل؟", style = MaterialTheme.typography.titleMedium)
        Small("لە ناوی مۆدێلەکە بدە بۆ گۆڕینی.", Modifier.padding(bottom = 6.dp))
        ROLES.forEachIndexed { i, (name, say) ->
            if (i > 0) HorizontalDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Small(say)
                }
                val m = s.roles[i]
                Button(
                    { set(s.role(i)) }, Modifier.widthIn(min = 116.dp).heightIn(min = 48.dp).semantics { contentDescription = "مۆدێلی $name" ; stateDescription = m?.title ?: "خۆکار" },
                    shape = RoundedCornerShape(14.dp), colors = if (m == null) ButtonDefaults.buttonColors(palette.mint, palette.ink) else ButtonDefaults.buttonColors(palette.sun, palette.onSun)
                ) { Text(m?.title ?: "خۆکار") }
            }
        }
    }
}

@Composable
private fun Step(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    FilledIconButton(
        onClick, Modifier.size(48.dp), enabled, RoundedCornerShape(15.dp),
        IconButtonDefaults.filledIconButtonColors(palette.nightSoft, Color.White, palette.nightSoft, Color(0xFF8FA8A1))
    ) { Icon(icon, label) }
}

@Composable
private fun More(s: Sample, set: (Sample) -> Unit, choices: Choices, onChoices: (Choices) -> Unit, onClear: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    var cleared by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("ڕووکار", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(6.dp)) {
            Look.entries.forEach { l -> Choice(l.title, l == choices.look, palette.sun, palette.onSun, palette.tint, palette.ink, Modifier.weight(1f).fillMaxHeight()) { onChoices(choices.copy(look = l)) } }
        }
    }
    OutlinedButton({ asking = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !cleared, shape = RoundedCornerShape(16.dp), border = BorderStroke(2.dp, palette.edge)) {
        Text(if (cleared) "چاتەکە پاک کرایەوە" else "چاتەکە پاک بکەرەوە", color = if (cleared) palette.muted else palette.error)
    }
    Column {
        Text("ڕەفتاری ئەلفا (نموونە)", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
        SWITCHES.forEachIndexed { i, item ->
            if (i > 0) HorizontalDivider()
            Row(Modifier.fillMaxWidth().toggleable(s.switches[i], role = Role.Switch) { set(s.switch(i)) }.heightIn(min = 70.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                    Small(item.say)
                }
                Toggle(s.switches[i], null)
            }
        }
    }
    if (asking) AlertDialog(
        { asking = false }, title = { Text("چاتەکە پاک بکرێتەوە؟") }, text = { Text("گفتوگۆی ئێستا دەسڕێتەوە. فایل و ڕەشنووسەکان دەمێننەوە.") },
        confirmButton = { TextButton({ asking = false; cleared = true; onClear() }) { Text("پاکی بکەرەوە") } },
        dismissButton = { TextButton({ asking = false }) { Text("پاشگەزبوونەوە") } }
    )
}

@Composable
private fun Show(tab: Tab, dark: Boolean = false, sample: Sample = Sample(tab)) =
    AlfaTheme(dark) { Box(Modifier.background(palette.ground)) { SettingsScreen(sample, {}, Choices(), {}, {}) {} } }

@Preview(name = "Models", locale = "ckb", widthDp = 390, heightDp = 1000)
@Composable
private fun ModelsPreview() = Show(Tab.MODELS, sample = Sample(Tab.MODELS, work = Work.FIX))

@Preview(name = "Providers", locale = "ckb", widthDp = 390, heightDp = 1000)
@Composable
private fun ProvidersPreview() = Show(Tab.PROVIDERS, sample = Sample(Tab.PROVIDERS, providers = listOf(5, 0)))

@Preview(name = "Agents", locale = "ckb", widthDp = 390, heightDp = 1000)
@Composable
private fun AgentsPreview() = Show(Tab.AGENTS)

@Preview(name = "More, dark", locale = "ckb", widthDp = 390, heightDp = 1000)
@Composable
private fun MorePreview() = Show(Tab.MORE, dark = true)
