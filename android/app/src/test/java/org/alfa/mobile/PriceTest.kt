package org.alfa.mobile

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class PriceTest {
    private fun near(a: Double, b: Double?) = assertEquals(a, b!!, 1e-9)

    @Test fun onlyWhatAPageNamesHasAPrice() {
        near(0.004 + 0.02, listed("anthropic", "claude-opus-5-6")!!.of(Used(1000, 1000)))
        assertEquals(listed("anthropic", "claude-haiku-4-5"), listed("anthropic", "claude-haiku-4-5-20251001"))
        assertEquals(listed("openai", "gpt-5.1"), listed("openai", "gpt-5.1-2025-11-13"))
        assertNotNull(listed("gemini", "models/gemini-3.8-flash"))
        assertNull(listed("anthropic", "claude-opus-9"))
        assertNull(listed("openai", "gpt-5.5-pro"))
        assertNull(listed("mistral", "mistral-large-latest"))
        assertNull(listed("own", "claude-opus-5-6"))
    }

    @Test fun theCacheAndLongChatsCostWhatThePageSays() {
        // 1000 new, 8000 from the cache, 1000 into it, 100 answered.
        near((1000 * 4 + 8000 * 0.2 + 1000 * 5 + 100 * 20) / 1e6, listed("anthropic", "claude-opus-5-6")!!.of(Used(10_000, 100, read = 8000, written = 1000)))
        val haiku = listed("anthropic", "claude-haiku-5-5")!!
        near(0.01, haiku.of(Used(100_000, 0)))
        near(100_001 * 0.5 / 1e6, haiku.of(Used(100_001, 0)))
        near(0.4, listed("xai", "grok-4.6")!!.of(Used(199_999, 0)).let { it + 0.000002 })
        near(0.8, listed("xai", "grok-4.6")!!.of(Used(200_000, 0)))
    }

    @Test fun deepseekIsHalfOutsideItsBusyHours() {
        fun at(t: String) = listed("deepseek", "deepseek-flash", Instant.parse(t))!!.rate.input
        near(0.3, at("2027-01-04T02:00:00Z"))
        near(0.15, at("2027-01-04T05:00:00Z"))
        near(0.3, at("2027-01-04T09:59:00Z"))
        near(0.15, at("2027-01-03T02:00:00Z"))
    }

    @Test fun aSumSaysWhenAPartIsUnknown() {
        val known = Used(1, 1, cost = 0.25)
        assertEquals(Used(2, 2, cost = 0.5), known + known)
        assertEquals(Used(2, 2), Used(1, 1) + Used(1, 1))
        assertEquals(known, Used() + known)
        assertEquals(known, known + Used())
        assertTrue((known + Used(5, 5)).part)
        assertTrue((Used(5, 5) + known).part)
        assertEquals("$0.25+", (Used(5, 5) + known + known.copy(cost = 0.0)).price(Lang.EN))
        assertNull(Used(5, 5).price(Lang.EN))
    }

    @Test fun amountsAreReadable() {
        assertEquals(listOf("$0", "$3.5", "$12", "$0.012", "$0.0004", "under $0.0001"), listOf(0.0, 3.5, 12.0, 0.0123, 0.0004, 0.00001).map { Lang.EN.money(it) })
        assertEquals("٠٫٠١٢ دۆلار", Lang.KU.money(0.0123))
        assertEquals("1.5", plainNumber(" ١٫٥ "))
        near(1.5, ownPrice("1.5 6")!!.rate.input)
        assertNull(ownPrice("1.5"))
        assertNull(ownPrice("-1 2"))
        assertNull(ownPrice("a b"))
    }

    @Test fun openRoutersListHasPrices() {
        fun of(s: String) = offered(JsonParser.parseString(s).asJsonObject)
        val p = of("""{"prompt":"0.000002","completion":"0.000012","input_cache_read":"0.0000002","overrides":[{"min_prompt_tokens":272000,"prompt":"0.000004","completion":"0.000018"}]}""")!!
        near(2.0, p.rate.input); near(0.2, p.rate.read); near(4.0, p.long!!.input); assertEquals(272000, p.over)
        assertNull(of("""{"prompt":"-1","completion":"-1"}"""))
        assertEquals("Free", of("""{"prompt":"0","completion":"0"}""")!!.say(Lang.EN))
    }

    @Test fun pricesAndLimitsSurviveTheDisk() {
        val kept = HashMap<String, String>()
        val c = Choices(dollars = 10, prices = mapOf("own|a/b:c" to "1.5 6", "openai|x" to "0 0"))
        c.write { k, v -> kept[k] = v }
        assertEquals(c, Choices.read(kept::get))
        kept["prices"] = "own|m\tnonsense\nown|n"
        kept["dollars"] = "7"
        assertEquals(Choices(), Choices.read(kept::get))
    }
}
