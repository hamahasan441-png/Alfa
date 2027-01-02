package org.alfa.mobile

/** Rank only metadata. No skill body, project files or remote service are needed. */
internal object SkillRouter {
    const val LIMIT = 3
    private const val BUDGET = 512
    private val names = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
    private val fields = listOf("title-ckb", "about-ckb", "title-en", "about-en")
    private val stop = setOf("to", "of", "and", "or", "in", "on", "for", "the", "it", "an", "is", "this",
        "that", "me", "my", "please", "use", "with", "you", "can", "when", "from", "how", "do", "help",
        "who", "what", "why", "where", "which", "would", "should", "turn", "set", "have", "are", "does",
        "make", "give", "want", "there", "your", "some", "other", "more",
        "بکەوە", "دووبارە", "جار", "چەند", "چەندە", "دروست", "بدە", "بنووسە", "بۆم", "کام", "دا",
        "لە", "بە", "بۆ", "یان", "کە", "ئەو", "ئەم", "من", "تکایە", "بکە", "بکەم", "دەکات", "پێ", "چی", "چۆن")

    // Keep the original token too. A short ending alone is ambiguous in Sorani.
    private val endings = listOf("ەکان", "ەکەی", "ەکە", "ێکی", "ێک", "ێکم", "ێکدا", "ەکانم", "ەی", "ە", "ی",
        "ەکەم", "ەکەمدا", "یەکەم", "یەکی", "یەک", "کەمدا", "کە", "کان")
    // These words in general-purpose descriptions are poor evidence on their own.
    private val incidental = setOf("phone", "time", "call", "دەنگ", "دەنگی")
    private fun terms(text: String): Set<String> = buildSet {
        for (word in WordVectors.terms(text)) {
            if (word in stop) continue
            add(word)
            if (word.first() !in '\u0600'..'\u06ff') continue
            // کۆدەکە → کۆد, دەقێکی → دەق. Match nominal forms like پوختەکردن to پوختە.
            val noun = word.removeSuffix("کردن")
            if (noun.length >= 3) add(noun)
            // Some nouns end in ە. Keep both readings of خشتەکە and کۆدەکە.
            for (ending in endings) {
                if (noun.length - ending.length >= 3 && noun.endsWith(ending)) add(noun.removeSuffix(ending))
            }
        }
        removeAll(stop)
    }

    fun select(skills: List<Skill>, ask: String): List<Skill> {
        val active = skills.filter { it.on && !it.quiet }
        if (active.size <= LIMIT && active.sumOf { it.cost } <= BUDGET) return active
        val request = ask.take(4096)
        val query = terms(request)
        val mentioned = names.findAll(request.lowercase()).map { it.value }.toSet()
        if (query.isEmpty() && mentioned.isEmpty()) return emptyList()
        val vectors = active.map { s ->
            terms(buildString {
                append(s.name).append(' ').append(s.say)
                for (field in fields) s.more[field]?.let { append(' ').append(it.take(256)) }
            }).let { if (s.own) it else it - incidental }
        }
        val lexical = WordVectors.scores(query, vectors)
        val semantic = SkillConcepts.scores(request, query, active, vectors)
        // Bound the lexical score so a shared concept can compete with literal matches.
        val scores = DoubleArray(active.size) { i -> lexical[i] / (1.0 + lexical[i]) + semantic[i] }
        // Exact skill names take priority, even for one-letter names. Stable ties keep catalog order.
        val ranked = active.indices.filter { scores[it] > 0.0 || active[it].name in mentioned }
            .sortedWith(compareByDescending<Int> { active[it].name in mentioned }.thenByDescending { scores[it] })
        var left = BUDGET
        return buildList {
            for (i in ranked) {
                val skill = active[i]
                if (skill.cost > left) continue
                add(skill)
                left -= skill.cost
                if (size == LIMIT) break
            }
        }
    }
}
