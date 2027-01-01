package org.alfa.mobile

import androidx.compose.runtime.saveable.Saver

/**
 * The settings before a model is connected. Only the look and clearing the chat
 * act; the rest is the agreed design over sample data, and the screen says so.
 */
internal enum class Tab(val title: String) { MODELS("مۆدێل"), PROVIDERS("پرۆڤایدەر"), PHONE("مۆبایل"), AGENTS("ئەجێنت"), MORE("زیاتر") }

internal enum class Model(val title: String, val gb: Float, val say: String) {
    FAST("خێرا", 1.2f, "وەڵامی کورت و پۆلێنکردن"),
    CODE("کۆدنووس", 4.5f, "نووسین و چاککردنی کۆد"),
    SEE("بینەر", 3f, "خوێندنەوەی وێنە و سکرینشۆت"),
    DEEP("قووڵ", 6f, "پلان و بیرکردنەوەی قورس"),
    SORANI("سۆرانی", 2.5f, "نووسین و وەرگێڕانی کوردی")
}

/** Which models suit a task, best first, and why. */
internal enum class Work(val title: String, val order: List<Model>, val why: String) {
    QUESTION("پرسیارێکی کورت", listOf(Model.FAST, Model.SORANI, Model.CODE, Model.DEEP), "پرسیارەکە ئاسانە"),
    FIX("چاککردنی کۆد", listOf(Model.CODE, Model.DEEP, Model.FAST), "کارەکە کۆدی تێدایە"),
    PICTURE("خوێندنەوەی وێنە", listOf(Model.SEE), "وێنەیەک هاوپێچ کراوە"),
    PROJECT("پلانی پڕۆژەیەک", listOf(Model.DEEP, Model.CODE, Model.FAST), "پێویستی بە بیرکردنەوەی زۆرە")
}

internal val PROVIDERS = listOf(
    "OpenRouter" to "سەدان مۆدێل بە یەک کلیل", "Anthropic" to "مۆدێلەکانی Claude", "OpenAI" to "مۆدێلەکانی GPT",
    "Google" to "مۆدێلەکانی Gemini", "DeepSeek" to "کۆد و بیرکردنەوە", "سێرڤەری خۆت" to "Ollama یان هەر API ـێکی گونجاو لەگەڵ OpenAI"
)

internal enum class Outside(val title: String, val say: String) {
    NEVER("هەرگیز", "هەموو شتێک لەسەر مۆبایلەکەت دەمێنێتەوە."),
    ASK("بە پرسیار", "ئەگەر مۆدێلی ناوخۆیی بەس نەبوو، سەرەتا لێت دەپرسێت."),
    AUTO("خۆکار", "بەبێ پرسیار، هەتا سنووری خەرجییەکەت.")
}

internal enum class Power(val title: String, val say: String) {
    BATTERY("پاتری", "مۆدێلی بچووک، یەک ئەجێنت، کەمترین گەرمی."),
    BALANCED("هاوسەنگ", "مۆدێلی گونجاو بۆ هەر ئەرکێک."),
    FULL("توانای تەواو", "گەورەترین مۆدێل کە جێی ببێتەوە، باشترە شەحن بکرێت.")
}

internal val ROLES = listOf(
    "پلاندانەر" to "کارەکە دابەش دەکات", "جێبەجێکار" to "فایل و کۆد دەنووسێت", "پشکنەر" to "تەنها دەخوێنێتەوە و دەپشکنێت",
    "توێژەر" to "لە فایل و وێبدا دەگەڕێت", "وەرگێڕ" to "کوردی ڕێکدەخات"
)

internal class Switch(val title: String, val say: String, val on: Boolean)
internal val SWITCHES = listOf(
    Switch("پێش گۆڕینی فایل بپرسە", "جیاوازییەکەت پیشان دەدات", true),
    Switch("بیرگەی پڕۆژە", "هەر پڕۆژەیەک بیرگەی خۆی هەیە", true),
    Switch("پاشەکەوتی خۆکار", "دوای داخران لە هەمان شوێنەوە بەردەوام دەبێت", true),
    Switch("وەستان کاتێک پاتری کەمە", "لە ٢٠٪ کەمتر کارە قورسەکان ڕادەگرێت", true),
    Switch("دروستکردنی ئامرازی نوێ", "تەنها دوای تاقیکردنەوە و پەسەندی تۆ", true),
    Switch("کار لە پشتەوە", "کاتێک ئەپەکە داخراوە بەردەوام بێت", false),
    Switch("قسەکردن بە سۆرانی", "دەنگ لەسەر مۆبایلەکە دەکرێت بە دەق", false),
    Switch("پاشەکەوتی پارێزراو", "چات و بیرگە بۆ فایلێکی کۆدکراو", false)
)

internal const val MAX_AGENTS = 5

internal data class Sample(
    val tab: Tab = Tab.MODELS, val have: List<Model> = Model.entries - Model.SORANI, val off: Set<Model> = emptySet(),
    val memory: Float = 6f, val work: Work? = null, val outside: Outside = Outside.ASK,
    val providers: List<Int> = emptyList(), val cap: Int = 10, val power: Power = Power.BALANCED, val heat: Int = 42,
    val agents: Int = 3, val parallel: Boolean = false, val roles: List<Model?> = ROLES.map { null },
    val switches: List<Boolean> = SWITCHES.map { it.on }
) {
    fun fits(m: Model) = m.gb <= memory
    fun usable(m: Model) = m in have && m !in off && fits(m)
    val chosen: Model? get() = work?.order?.firstOrNull(::usable)
    val why: String get() {
        val w = work ?: return "ئەرکێک دابگرە و ببینە کامیان کار دەکات."
        val m = chosen ?: return "هیچ مۆدێلێکی گونجاو چالاک نییە. ئەلفا دەپرسێت پێش بەکارهێنانی پرۆڤایدەر."
        return "${w.why}، بۆیە «${m.title}» هەڵدەبژێرێت." + if (m != w.order.first()) " یەکەم هەڵبژاردە ئێستا بەردەست نییە." else ""
    }
    fun state(m: Model) = when {
        m in off -> "ناچالاک"
        !fits(m) -> "جێی نابێتەوە"
        m == chosen -> "هەڵبژێردرا"
        else -> "خەوتوو"
    }
    fun flip(m: Model) = copy(off = if (m in off) off - m else off + m)
    /** Order is the fallback order: the first is tried first. */
    fun provider(i: Int) = copy(providers = if (i in providers) providers - i else providers + i)
    fun role(i: Int): Sample {
        val all = listOf<Model?>(null) + have
        return copy(roles = roles.mapIndexed { j, m -> if (j == i) all[(all.indexOf(m) + 1) % all.size] else m })
    }
    fun switch(i: Int) = copy(switches = switches.mapIndexed { j, on -> on != (j == i) })
    fun more(n: Int) = copy(agents = (agents + n).coerceIn(1, MAX_AGENTS))
}

internal fun Sample.encode(): ArrayList<String> = arrayListOf(
    tab.name, have.joinToString(",") { it.name }, off.joinToString(",") { it.name }, "$memory", work?.name.orEmpty(), outside.name,
    providers.joinToString(","), "$cap", power.name, "$heat", "$agents", "$parallel", roles.joinToString(",") { it?.name ?: "-" }, switches.joinToString(",")
)
internal fun decodeSample(s: List<String>): Sample? = runCatching {
    fun list(v: String) = if (v.isEmpty()) emptyList() else v.split(",")
    Sample(
        Tab.valueOf(s[0]), list(s[1]).map(Model::valueOf), list(s[2]).map(Model::valueOf).toSet(), s[3].toFloat(), Work.entries.find { it.name == s[4] },
        Outside.valueOf(s[5]), list(s[6]).map(String::toInt), s[7].toInt(), Power.valueOf(s[8]), s[9].toInt(), s[10].toInt(), s[11].toBooleanStrict(),
        list(s[12]).map { v -> Model.entries.find { it.name == v } }, list(s[13]).map(String::toBooleanStrict)
    )
}.getOrNull()
internal val SampleSaver = Saver<Sample, ArrayList<String>>(save = { it.encode() }, restore = { decodeSample(it) })
