package org.alfa.mobile

import com.google.gson.JsonObject
import org.alfa.mobile.trading.Bar
import org.alfa.mobile.trading.Fill
import org.junit.Assert.*
import org.junit.Test

class CandlesTest {
    private fun bars(n: Int, price: Double) = List(n) { Bar(1_700_000_000_000 + it * 14_400_000L, price, price * 1.01, price * 0.99, price, 5.0) }

    @Test fun marksStandInTheOrderOfTimeWithTheirResult() {
        // The short one began before the long one ended, as no real run does, so that the order is seen.
        val o = candles(bars(60, 100.0), listOf(Fill(3, 20, 1, 100.0, 110.0, 1.0, ""), Fill(10, 15, -1, 100.0, 104.0, -1.0, "")), setOf(20, 200), JsonObject())
        val marks = o.getAsJsonArray("marks").map { it.asJsonArray }
        assertEquals(listOf("long", "short", "out", "out"), marks.map { it[1].asString })
        assertEquals(listOf("", "", "-4.0%", "+10.0%"), marks.map { it[2].asString })
        assertEquals(1_700_000_000L + 3 * 14_400, marks[0][0].asLong)
        assertEquals(marks.map { it[0].asLong }.sorted(), marks.map { it[0].asLong })
        assertEquals(14_400, o.get("step").asInt); assertEquals(60, o.getAsJsonArray("bars").size())
        assertEquals(listOf(20, 200), o.getAsJsonArray("lines").map { it.asJsonArray[0].asInt })
    }

    @Test fun cheapAndDearPricesKeepTheirDigits() {
        fun digits(price: Double) = candles(bars(30, price), emptyList(), emptySet(), JsonObject()).get("digits").asInt
        assertEquals(2, digits(60_000.0)); assertEquals(9, digits(0.00002)); assertTrue(digits(0.5) in 4..6)
        assertEquals(1, candles(bars(1, 0.0), emptyList(), emptySet(), JsonObject()).getAsJsonArray("bars").size())
    }
}
