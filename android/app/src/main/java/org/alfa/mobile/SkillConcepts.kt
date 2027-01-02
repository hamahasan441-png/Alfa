package org.alfa.mobile

import kotlin.math.sqrt

/**
 * A sparse concept vector for task routing. Each dimension is one kind of work.
 * Synonyms in either language share that dimension. The words are local search
 * hints only, never instructions, skill bodies or extra prompt text.
 */
internal object SkillConcepts {
    private val vocabulary = mapOf(
        "article" to "article essay blog newsletter post story editorial magazine وتار بابەت گۆڤار بلۆگ هەواڵنامە چیرۆک پۆست",
        "charts" to "chart charts dashboard graph plot plotting visualize visualise visualization diagram histogram چارت گراف هێڵکاری داشبۆرد وێناکردن ستوونی",
        "data-analysis" to "csv json dataset spreadsheet rows table outliers median medians statistics survey averages داتا خشتە ئامار ڕاپرسی تۆمار خانە",
        "design-critique" to "critique layout typography screenshot contrast readability spacing alignment poster usability ڕەخنە ڕووکار دیزاین سکرینشۆت پۆستەر کۆنتراست خوێندنەوە",
        "design-data" to "schema database api endpoints http tables relationships entities سکیما بنکەدراوە داتابەیس پەیوەندییەکان",
        "edit-text" to "proofread proofreading polish rewrite typos grammar tone rephrase shorten paragraph sentences تایپ دەستکاری ڕەشنووس ڕستە دابڕێژەوە پەرەگراف کورتتر نووسین",
        "find-the-cause" to "debug debugging diagnose crash crashes failure root cause freeze stuck exception trace stacktrace timeout هۆکار دیباگ کرەش گیرکردن دادەخرێت دەوەستێت شکست",
        "letters-and-cv" to "letter email mail cv résumé resume complaint application correspondence نامە ئیمەیل سکاڵا فەرمی ژیاننامە سیڤی",
        "make-a-skill" to "skill skills workflow reusable plugin سکێڵ سکیل پلەگین",
        "plan-a-project" to "roadmap milestones milestone specification project dependencies requirements scope پڕۆژە پرۆژە نەخشەڕێ قۆناغ پێداویستی وابەستەیی",
        "quiz" to "quiz exam flashcards flashcard questions knowledge trivia کویز تاقیکردنەوە فلاشکارت پرسیار فرەبژاردە",
        "refactor" to "refactor restructure split simplify duplicate duplication cleanup modularize maintainability ڕێکخستنەوە ڕێکبخەرەوە سادەتر دابەش لۆژیک",
        "research" to "research investigate sources references studies literature citations websites bibliography توێژینەوە ژێدەر سەرچاوە بکۆڵەرەوە ماڵپەڕ بەڵگە",
        "review-code" to "review inspect audit diff patch pr merge merging faults bugs regression پێداچوونەوە بپشکنە یەکخستن گۆڕانکاری",
        "second-look" to "challenge disprove assumptions counterexample opinion claim critique falsify skeptical counterargument گریمانە بانگەشە پێچەوانە بۆچوون ئەنجامگیری دڵنیابوونەوە",
        "slides" to "presentation slides slideshow deck powerpoint pptx پێشکەشکردن سلاید سلایدشۆ پاوەرپۆینت",
        "small-app" to "calculator tracker game interactive widget utility offline یاری ژمێرەر حاسیبە چاودێری ئەپ",
        "sorani" to "sorani kurdish punctuation spelling orthography سۆرانی کوردی ڕێنووس رێنووس خاڵبەندی پیت",
        "speed" to "speed performance faster optimize optimise slow bottleneck latency profiling profile memory fps rendering خێرایی خێراتر خاو خاوێتی باربوون کارایی ڕام فڕەیم ڕەندەر",
        "sql" to "sql sqlite postgresql mysql query queries select join joins having کوێری",
        "strategy-research" to "backtest backtesting breakout trading strategies simulation candles walkforward crossover باکتێست ترەیدینگ ستراتیژی مەجازی پێشڕەو شەم",
        "summarise" to "summarise summarize summary tldr gist takeaways condense transcript meeting پوخت پوختە کورتە کرۆک کۆبوونەوە گفتوگۆ",
        "teach-me" to "teach explain learn lesson tutorial beginner homework understand فێر فێرم وانە سەرەتایی تێبگەم ڕوون مامۆستا",
        "tests-first" to "tests test tdd unit regression failing assertions coverage تێست یەکە",
        "think-it-through" to "decide decision choose options alternatives tradeoffs brainstorm pros cons بڕیار بڕیاردان بژاردە هەڵبژێرم جێگرەوە زیان",
        "trade-plan" to "trade entry exit position sizing risk stoploss invalidation پۆزیشن ترەید مەترسی ستۆپ لۆس مامەڵە",
        "translate" to "translate translation localize localise subtitles interpreter languages german french arabic spanish turkish وەرگێڕان وەربگێڕە بگوازەوە ژێرنووس زمان ئینگلیزی عەرەبی فارسی تورکی ئەڵمانی فەرەنسی",
        "web-page" to "website webpage homepage landing portfolio responsive html css frontend ماڵپەڕ وێب وێبسایت پۆرتفۆلیۆ"
    )

    // A phrase is stronger than its parts. "Group" alone also occurs in data analysis.
    private val spaces = Regex("""[\s-]+""")
    private val phrases = mapOf(
        "sql" to Regex("""\b(group by|order by|left join|inner join|primary key)\b"""),
        "speed" to Regex("""\b(frame rate|load time|memory leak|cpu usage)\b"""),
        "strategy-research" to Regex("""\b(paper trading|walk forward|moving average)\b"""),
        "trade-plan" to Regex("""\b(stop loss|take profit|position size)\b"""),
        "summarise" to Regex("""\b(action items|key points|executive summary)\b""")
    )

    private val index = buildMap<String, MutableSet<String>> {
        for ((topic, words) in vocabulary) {
            for (term in WordVectors.terms(words)) getOrPut(term) { mutableSetOf() }.add(topic)
        }
    }

    private fun topics(words: Set<String>) = buildSet {
        for (word in words) index[word]?.let { addAll(it) }
    }

    /** Binary cosine. A skill spanning many fields has less weight for each one. */
    fun scores(request: String, query: Set<String>, skills: List<Skill>, documents: List<Set<String>>): DoubleArray {
        val text = request.lowercase().replace(spaces, " ")
        val wanted = topics(query) + phrases.filterValues { it.containsMatchIn(text) }.keys
        if (wanted.isEmpty()) return DoubleArray(skills.size)
        return DoubleArray(skills.size) { i ->
            val skill = skills[i]
            val offered = if (!skill.own && skill.name in vocabulary) setOf(skill.name) else topics(documents[i])
            if (offered.isEmpty()) 0.0 else offered.count { it in wanted } / sqrt(wanted.size.toDouble() * offered.size)
        }
    }
}
