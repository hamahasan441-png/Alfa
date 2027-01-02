package org.alfa.mobile

import java.text.Normalizer
import kotlin.math.ln
import kotlin.math.sqrt

/** Local, per-request text matching shared by project notes and skill descriptions. */
internal object WordVectors {
    private val words = Regex("[\\p{L}\\p{N}]+")
    private val marks = Regex("[\\p{M}ـ\\u200c\\u200d]")
    fun terms(text: String): Set<String> {
        val folded = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
            .replace('ي', 'ی').replace('ك', 'ک').replace(marks, "")
        return words.findAll(folded).map { it.value }.filter { it.length > 1 }.toSet()
    }

    /** Binary term frequency and inverse document frequency. The query norm is constant. */
    fun scores(query: Set<String>, vectors: List<Set<String>>): List<Double> {
        val counts = vectors.flatten().groupingBy { it }.eachCount()
        val weights = counts.mapValues { (_, n) ->
            val idf = 1.0 + ln((vectors.size + 1.0) / (n + 1.0))
            idf * idf
        }
        // Query length is constant across the ranking.
        return vectors.map { terms ->
            val norm = sqrt(terms.sumOf { weights.getValue(it) })
            if (norm == 0.0) 0.0 else terms.filter { it in query }.sumOf { weights.getValue(it) } / norm
        }
    }
}
