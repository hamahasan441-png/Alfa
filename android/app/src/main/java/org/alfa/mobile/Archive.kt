package org.alfa.mobile

import java.time.Instant
import java.time.ZoneId

/** Earlier chats of one project, for a model that is asked about them. The chat that asks is not among them. */
internal class Archive(private val chats: Chats, private val project: String, private val now: String) {
    private fun day(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    private fun mine() = chats.heads().filter { it.project == project && it.id != now && it.turns > 0 }
    /** A chat that the model of the phone took part in stays there. Nothing of it, not even its title, goes to a provider. */
    private fun kept(h: Head) = chats.open(h.id)?.takeIf { t -> t.turns.none { it.model.startsWith(LOCAL_PREFIX) } }

    private class Line(val turn: Int, val who: String, val text: String)
    private fun lines(t: Talk) = t.turns.withIndex().filter { !it.value.sample }.flatMap { (i, x) ->
        listOf(Line(i, "Person", x.ask)) + x.blocks.mapNotNull { b -> when (b) { is Block.Said -> Line(i, "Alfa", b.text); is Block.Question -> Line(i, "Alfa", b.text); else -> null } } +
            listOfNotNull(x.changes.filter { !it.undone }.takeIf { it.isNotEmpty() }?.let { c -> Line(i, "Files changed", c.joinToString { it.path }) })
    }.filter { it.text.isNotBlank() }

    /** Chats in which every word stands come first, then those with the most of them. */
    fun search(query: String): String {
        val words = query.lowercase().split(Regex("[\\s\\p{P}]+")).filter { it.length > 1 }.distinct().take(12)
        if (words.isEmpty()) return latest()
        class Hit(val head: Head, val found: Int, val lines: List<Line>)
        val hits = mine().mapNotNull { h ->
            val all = lines(kept(h) ?: return@mapNotNull null)
            val whole = (h.title + "\n" + all.joinToString("\n") { it.text }).lowercase()
            val found = words.count { it in whole }
            if (found == 0) null else Hit(h, found, all.map { l -> l to words.count { it in l.text.lowercase() } }.filter { it.second > 0 }.sortedByDescending { it.second }.take(3).map { it.first }.sortedBy { it.turn })
        }.sortedWith(compareByDescending<Hit> { it.found }.thenByDescending { it.head.at }).take(8)
        if (hits.isEmpty()) return "No earlier chat of this project has any of these words. " + latest()
        return hits.joinToString("\n\n") { h -> title(h.head) + "\n" + h.lines.joinToString("\n") { l -> "- ${l.who}: ${around(l.text, words)}" } } + "\n\nTo read one, call search_chats with chat set to its name."
    }
    private fun title(h: Head) = "[${h.id.take(8)}] ${h.title.ifBlank { "(no title)" }} · ${day(h.at)} · ${h.turns} messages"
    private fun latest() = mine().sortedByDescending { it.at }.asSequence().filter { kept(it) != null }.take(10).toList().let { all -> if (all.isEmpty()) "There are no earlier chats in this project." else "The latest chats are:\n" + all.joinToString("\n") { title(it) } }

    private fun around(text: String, words: List<String>): String {
        val flat = text.replace(Regex("\\s+"), " ")
        // Where most of the words stand together.
        val low = flat.lowercase()
        val at = words.flatMap { w -> generateSequence(low.indexOf(w)) { low.indexOf(w, it + 1) }.takeWhile { it >= 0 }.take(50) + low.lastIndexOf(w).let { if (it < 0) emptySequence() else sequenceOf(it) } }.maxByOrNull { p ->
            val near = low.substring((p - 80).coerceAtLeast(0), minOf(low.length, p + 240))
            words.count { it in near }
        } ?: 0
        val from = (at - 80).coerceAtLeast(0)
        return (if (from > 0) "…" else "") + flat.substring(from, minOf(flat.length, from + 320)) + if (from + 320 < flat.length) "…" else ""
    }

    fun read(label: String, page: Int): String {
        val h = mine().filter { it.id.startsWith(label.trim('[', ']', ' ')) }.takeIf { label.length >= 6 }?.singleOrNull() ?: throw Refuse("There is no earlier chat named $label in this project. Use search_chats with a query first.")
        val parts = chunks(lines(kept(h) ?: throw Refuse("That chat cannot be read.")).map { "${it.who}: ${it.text}" }, 12_000)
        if (page !in 1..parts.size) throw Refuse("That chat has ${parts.size} pages.")
        return title(h) + (if (parts.size > 1) " · page $page of ${parts.size}" else "") + "\n\n" + parts[page - 1].trim()
    }
}
