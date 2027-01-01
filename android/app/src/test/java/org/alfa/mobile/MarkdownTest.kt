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
        assertEquals(listOf(Md.Code("py", "x = 1")), markdown("```py\nx = 1"))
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
