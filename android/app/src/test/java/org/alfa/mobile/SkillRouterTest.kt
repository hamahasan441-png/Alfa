package org.alfa.mobile

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class SkillRouterTest {
    private val catalog = File("src/main/assets/skills").listFiles()!!.sortedBy { it.name }.map {
        skill(File(it, "SKILL.md").readText(), it.name)
    }

    @Test fun findsShippedSkillsInBothLanguages() {
        // A regression set, not a held-out accuracy estimate.
        val pairs = listOf(
            Triple("review-code", "Check this code for bugs", "کۆدەکە بۆ هەڵە بپشکنە"),
            Triple("translate", "Translate my email to Arabic", "وەرگێڕان بۆ عەرەبی"),
            Triple("data-analysis", "Which month had the most sales in this CSV", "کام مانگ زۆرترین فرۆشتنی لەم CSV دا هەیە"),
            Triple("charts", "Draw a line chart for the numbers", "بۆ ئەم ژمارانە چارت دروست بکە"),
            Triple("sql", "Find slow SQL queries", "پرسیاری SQL بنووسە"),
            Triple("tests-first", "Write tests for this function", "تێست بۆ ئەم فانکشنە بنووسە"),
            Triple("refactor", "Refactor this module", "ئەم کۆدە ڕێکبخەرەوە"),
            Triple("letters-and-cv", "Build a CV for me", "ژیاننامە بۆ داواکاری کار بنووسە"),
            Triple("web-page", "Design a web page", "پەڕەی وێبی جوان دروست بکە"),
            Triple("slides", "Create slides for this meeting", "سلاید بۆ ئەو کۆبوونەوەیە دروست بکە"),
            Triple("summarise", "Summarise this long text", "ئەم دەقە پوخت بکەرەوە"),
            Triple("quiz", "Make me a quiz", "تاقیکردنەوە لە بابەتەکەدا دروست بکە")
        )
        for ((expected, en, ku) in pairs) {
            for (request in listOf(en, ku)) {
                val names = SkillRouter.select(catalog, request).map { it.name }
                assertTrue("$request -> $names", expected in names)
                assertTrue(names.size <= 3)
            }
        }
    }

    @Test fun matchesKeyboardVariantsAndSoraniEndings() {
        for ((request, expected) in listOf(
            "پێداچوونەوەی كـۆد" to "review-code",
            "شیکردنەوەی داتا لە CSV" to "data-analysis",
            "دروستکردنی سکێڵ" to "make-a-skill"
        )) {
            assertTrue(SkillRouter.select(catalog, request).any { it.name == expected })
        }
    }

    @Test fun noMatchDoesNotFillThePromptWithArbitrarySuggestions() {
        val privateText = Skill("extra", "brief", "rhododendron", files = mapOf("more.md" to "rhododendron"))
        for (request in listOf("", "تکایە بکە", "can you help me", "rhododendron")) {
            assertTrue(SkillRouter.select(catalog + privateText, request).isEmpty())
        }
    }

    @Test fun disabledManualAndCommandSkillsNeverEnterAutomaticSuggestions() {
        val target = Skill("garden", "rhododendron", "body")
        val hidden = listOf(target.copy(on = false), target.copy(more = mapOf("only" to "person")),
            target.copy(more = mapOf("kind" to COMMAND)))
        assertTrue(SkillRouter.select(hidden, "rhododendron").isEmpty())
        assertTrue(SkillRouter.select(catalog + hidden, "rhododendron").isEmpty())
        assertEquals(listOf(target), SkillRouter.select(catalog + target, "rhododendron"))
    }

    @Test fun budgetSkipsLongEntriesAndKeepsShortOnesWithoutSplittingDescriptions() {
        val long = List(3) { Skill("candidate-$it", "mango ".repeat(170), "unused") }
        val short = Skill("short", "mango pineapple apple plum orange", "body")
        val selected = SkillRouter.select(long + short, "mango")
        assertEquals(listOf(long.first(), short), selected)
        assertTrue(selected.sumOf { it.cost } <= 512)
        assertTrue(SkillRouter.select(long, "mango").sumOf { it.cost } <= 512)
    }

    @Test fun exactSlugBeatsSimilarDescriptions() {
        val named = Skill("test-code", "very detailed " + "words ".repeat(100), "body")
        val many = List(12) { Skill("other-$it", "test code", "body") }
        assertEquals(named, SkillRouter.select(many + named, "use TEST-CODE").first())
    }

    @Test fun aLargeCatalogStaysBoundedAndDeterministic() {
        val many = List(1000) { Skill("entry-$it", "orchards", "body") }
        assertEquals(many.take(3), SkillRouter.select(many, "orchards"))
        val rare = Skill("rare", "orchards quince", "body")
        assertEquals(rare, SkillRouter.select(many + rare, "quince orchards").first())
        assertTrue(SkillRouter.select(many, "quince").isEmpty())
    }
}
