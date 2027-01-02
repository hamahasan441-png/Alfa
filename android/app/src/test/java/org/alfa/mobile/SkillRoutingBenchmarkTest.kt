package org.alfa.mobile

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class SkillRoutingBenchmarkTest {
    private val catalog = File("src/main/assets/skills").listFiles()!!.sortedBy { it.name }.map {
        skill(File(it, "SKILL.md").readText(), it.name)
    }

    /** Fixed regression examples. Do not treat these as unseen production requests. */
    @Test fun bilingualRoutingAndAbstention() {
        val rows = javaClass.getResourceAsStream("/skill-routing.tsv")!!.bufferedReader().useLines { lines ->
            lines.map { line -> line.split('\t').also { check(it.size == 3 && it.none(String::isBlank)) } }.toList()
        }
        assertEquals(120, rows.count { it.first() != "-" })
        assertEquals(20, rows.count { it.first() == "-" })
        val targets = rows.map { it.first() }.toSet() - "-"
        assertEquals(28, targets.size)
        assertTrue(catalog.map { it.name }.containsAll(targets))
        val failures = mutableListOf<String>()
        for ((column, language) in listOf(1 to "en", 2 to "ckb")) {
            assertEquals(rows.size, rows.map { it[column] }.distinct().size)
            var first = 0
            var found = 0
            var abstained = 0
            val misses = mutableListOf<String>()
            for (row in rows) {
                val expected = row.first()
                val request = row[column]
                val result = SkillRouter.select(catalog, request)
                assertTrue(result.size <= 3 && result.sumOf { it.cost } <= 512)
                val names = result.map { it.name }
                if (expected == "-") {
                    if (names.isEmpty()) abstained++ else misses.add("$request -> $names")
                } else {
                    if (names.firstOrNull() == expected) first++
                    if (expected in names) found++ else misses.add("$request -> $names, expected $expected")
                }
            }
            println("$language first=$first/120 top3=$found/120 abstained=$abstained/20")
            if (found < 108 || abstained < 18) failures.add("$language $misses")
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun crossLanguageSynonymsReachImportedSkillsUsingMetadataAlone() {
        val custom = Skill("briefing", "Prepare a presentation", "ignored", from = "project/briefing")
        val unrelated = List(5) { Skill("other-$it", "Botany", "سلاید", from = "project/other-$it") }
        val available = unrelated + custom
        assertEquals(listOf(custom), SkillRouter.select(available, "سلاید"))
        assertTrue(SkillRouter.select(unrelated + custom.copy(on = false), "سلاید").isEmpty())
        assertTrue(SkillRouter.select(unrelated + custom.copy(more = mapOf("only" to "person")), "سلاید").isEmpty())
    }

    @Test fun pluginSkillsAreRelevantPerMessageAndCommandsStayManual() {
        val tidy = Skill("tidy", "Tidy up a text", "Sweep from left to right.", from = "project/tidy")
        val greet = Skill("greet", "Greets somebody", "Hello", more = mapOf("kind" to COMMAND), from = "project/greet")
        fun names(ask: String, on: Boolean = true) =
            SkillRouter.select(catalog + tidy.copy(on = on) + greet, ask).map { it.name }
        assertFalse("tidy" in names("Tidy this text", on = false))
        assertTrue("tidy" in names("Tidy this text"))
        assertFalse("tidy" in names("Two"))
        assertFalse("tidy" in names("Azad"))
        val related = names("Tidy up the text I use to greet people")
        assertTrue("tidy" in related)
        assertFalse("greet" in related)
    }

    @Test fun multiwordIntentAndExactNamesStayDistinct() {
        assertEquals("sql", SkillRouter.select(catalog, "GROUP   BY").first().name)
        assertFalse(SkillRouter.select(catalog, "group portrait").any { it.name == "sql" })
        assertEquals("article", SkillRouter.select(catalog, "article about chart design").first().name)
    }
}
