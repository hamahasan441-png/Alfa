package org.alfa.mobile.trading

import org.junit.Assert.*
import org.junit.Test

class SpotHistoryTest {
    private val hour = 3_600_000L
    private val first = 1_735_689_600_000L

    private fun row(i: Int, high: String = "12.00", endOffset: Long = hour - 1): String {
        val time = first + i * hour
        return """[$time,"10.0","$high","9.0","11.0","6.0",${time + endOffset},"65.0",6,"3.0","32.0","0"]"""
    }
    private fun rows(n: Int = 33) = List(n) { row(it) }.joinToString(",", "[", "]")

    @Test fun incompleteOrJustClosedCandleIsNotPublished() {
        val end = first + 33 * hour
        for (now in listOf(end - 1, end, end + 999)) {
            val bars = CandleData.parse(SpotHistory.parse(rows(), now))
            assertEquals(32, bars.size)
            assertEquals(Bar(first + 31 * hour, 10.0, 12.0, 9.0, 11.0, 6.0), bars.last())
        }
        assertEquals(33, CandleData.parse(SpotHistory.parse(rows(), end + 1_000)).size)
    }

    @Test fun wrongIntervalMissingCandleOrForgedCloseIsRejected() {
        val now = first + 100 * hour
        for (bad in listOf(row(31), row(33), row(32, endOffset = hour))) {
            val json = rows().replace(row(32), bad)
            assertThrows(IllegalArgumentException::class.java) { SpotHistory.parse(json, now) }
        }
        val twoHourly = List(32) { row(2 * it) }.joinToString(",", "[", "]")
        assertThrows(IllegalArgumentException::class.java) { SpotHistory.parse(twoHourly, now) }
    }

    @Test fun validatesPricesAndPreventsCsvInjection() {
        val now = first + 40 * hour
        for (bad in listOf("8.0", "11,12", "12\\n11", "NaN", "1e999", "=4+8")) {
            val json = rows().replace(row(1), row(1, high = bad))
            assertThrows(IllegalArgumentException::class.java) { SpotHistory.parse(json, now) }
        }
        assertThrows(CandleData.Invalid::class.java) { SpotHistory.parse(rows(31), now) }
    }

    @Test fun limitedToOneThousandRows() {
        val now = first + 1_002 * hour
        assertEquals(1000, CandleData.parse(SpotHistory.parse(rows(1000), now)).size)
        assertThrows(IllegalArgumentException::class.java) { SpotHistory.parse(rows(1001), now) }
    }
}
