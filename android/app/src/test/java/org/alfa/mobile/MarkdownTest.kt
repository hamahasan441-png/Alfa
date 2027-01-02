package org.alfa.mobile

import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test

class MarkdownTest {
    @Test fun blocks() {
        val text = "# ناو\nوشە یەک\nوشە دوو\n\n- a\n  more\n  1. b\n> q1\n> q2\n\n| x | y |\n|---|:-:|\n| 1 | a\\|b |\n\n---\n```kotlin\n# not a heading\n- x\n```\nend"
        assertEquals(listOf(
            Md.Head(1, "ناو"), Md.Words("وشە یەک\nوشە دوو"), Md.Item(0, "•", "a\nmore"), Md.Item(1, "1.", "b"), Md.Quote("q1\nq2"),
            Md.Table(listOf(listOf("x", "y"), listOf("1", "a|b"))), Md.Rule, Md.Code("kotlin", "# not a heading\n- x"), Md.Words("end")
        ), markdown(text))
    }

    @Test fun halfWrittenTextIsFine() {
        assertEquals(listOf(Md.Code("py", "x = 1", closed = false)), markdown("```py\nx = 1"))
        for (i in 0..60) markdown("| a | b |\n|--|--|\n| 1 | 2 |\n```\n**x".take(i))
    }

    @Test fun inlineStyles() {
        fun plain(s: String) = inline(s, Color.Gray, Color.Blue).text.replace(Regex("[\u2068\u2069]"), "")
        assertEquals("a b c d", plain("a **b** *c* `d`"))
        assertEquals("2*3*4 snake_case_name", plain("2*3*4 snake_case_name"))
        assertEquals("site https://a.org/x.", plain("[site](https://b.org) https://a.org/x."))
        assertEquals("[x](javascript:alert)", plain("[x](javascript:alert)"))
        assertTrue(rtl("1. سڵاو x", false))
        assertFalse(rtl("hello سڵاو", true))
    }

    @Test fun formulasOnTheirOwnLines() {
        fun parts(s: String) = markdown(s, sums = true)
        assertEquals(listOf(Md.Words("a"), Md.Code("math", "x^2\ny"), Md.Words("b")), parts("a\n$$\nx^2\ny\n$$\nb"))
        assertEquals(listOf(Md.Code("math", "x")), parts("\\[x\\]"))
        assertEquals(listOf(Md.Code("math", "x")), parts("$$ x $$"))
        // Only what is whole and alone: a half-written one, one with words behind it, and money stay words.
        for (s in listOf("$$\nx^2", "$\$x$$ and more", "$$\nx\n\n$$", "$$", "$$$$")) assertTrue(s, parts(s).none { it is Md.Code })
        assertTrue(markdown("$$\nx\n$$").none { it is Md.Code })
        for (i in 0..30) parts("a\n$$\nx^2\n$$\n\\[y\\]".take(i))
        assertFalse((parts("```mermaid\ngraph TD").single() as Md.Code).closed)
    }

    @Test fun formulasAreNotPrices() {
        fun tex(s: String) = sums(s).map { it.tex }
        assertEquals(listOf("x^2", "E", "a+b", "f(x)"), tex("\\(x^2\\) and \$E$ and $\$a+b$$ then \$f(x)$."))
        for (s in listOf("It costs $5 and $10.", "from $5-$10", "$5 to $6", "US$ 5 and US$ 6", "`\$x^2$`", "$ x^2 $", "$100 + $200", "a$", "{\$x}")) assertEquals(s, emptyList<String>(), tex(s))
        fun show(s: String, drawn: Set<String>) = inline(s, Color.Gray, Color.Blue, drawn)
        // Stars and underscores of a formula are not Markdown, and what was not drawn is shown as it was written.
        assertEquals("so \$a_1*b_2*c_3$ b", show("so \$a_1*b_2*c_3$ **b**", emptySet()).text)
        val t = show("**so \$a_1*b_2*c$** end", setOf("a_1*b_2*c"))
        assertEquals("so a_1*b_2*c end", t.text)
        assertEquals(1, t.getStringAnnotations("androidx.compose.foundation.text.inlineContent", 0, t.length).size)
        assertEquals(1, t.spanStyles.size)
    }

    @Test fun differences() {
        assertEquals(listOf(' ' to "a", '-' to "b", '+' to "x", ' ' to "c"), difference("a\nb\nc", "a\nx\nc"))
        assertEquals(listOf('+' to "a"), difference("", "a"))
    }

    @Test fun workBetweenWordsIsOneGroup() {
        val did = Block.Did("1", "now", "")
        assertEquals(listOf(Group.Work(listOf(Block.Thought("a"), did)), Group.One(Block.Said("x")), Group.Work(listOf(did))), groups(listOf(Block.Thought("a"), did, Block.Said("x"), Block.Said(" "), did)))
    }
}

class PreviewTest {
    @Test fun thePolicyComesBeforeAnythingThePageSays() {
        for (html in listOf("<h1>x", "<!DOCTYPE html>\n<html><script>1</script>", "<!-- a --> <!doctype html><p>"))
            assertTrue(html, closed(html).startsWith("<!doctype html>$CLOSED") && closed(html).endsWith(html.substringAfter("html>").substringAfter("-->")))
    }
}
