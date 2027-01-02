package org.alfa.mobile

/** Rank only metadata. No skill body, project files or remote service are needed. */
internal object SkillRouter {
    const val LIMIT = 3
    private const val BUDGET = 512
    private val names = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
    private val fields = listOf("title-ckb", "about-ckb", "title-en", "about-en")
    private val stop = setOf("to", "of", "and", "or", "in", "on", "for", "the", "it", "an", "is", "this",
        "that", "me", "my", "please", "use", "with", "you", "can", "when", "from", "how", "do", "help",
        "لە", "بە", "بۆ", "یان", "کە", "ئەو", "ئەم", "من", "تکایە", "بکە", "بکەم", "دەکات", "پێ", "چی", "چۆن")

    private fun terms(text: String) = WordVectors.terms(text) - stop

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
            })
        }
        val scores = WordVectors.scores(query, vectors)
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
