package org.alfa.mobile.trading

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import org.alfa.mobile.CONNECTED
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Read-only subset of FOT@8b5295ab core/p23/marketdata/live/BinanceSpotProvider.kt.
 * A single public snapshot, on explicit request. No account, orders, keys or feed.
 */
internal object SpotHistory {
    private const val HOUR = 3_600_000L
    private const val SETTLE_MS = 1_000L
    private const val LIMIT = 1_000
    private val decimal = Regex("[0-9]+(?:[.][0-9]+)?")

    fun csv(symbol: String): String {
        check(CONNECTED)
        require(symbol == "BTCUSDT" || symbol == "ETHUSDT")
        val url = URL("https://data-api.binance.vision/api/v3/klines?symbol=$symbol&interval=1h&limit=$LIMIT")
        val start = System.currentTimeMillis()
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != 200) throw IOException("Could not load market history")
            if (connection.contentLengthLong > CandleData.MAX_BYTES) throw CandleData.Invalid(CandleData.Problem.SIZE)
            // A fast device clock must not promote the current, still-changing candle.
            val asOf = minOf(start, connection.date)
            if (asOf <= 0) throw IOException("Missing response timestamp")
            return parse(connection.inputStream.use { CandleData.read(it) }, asOf)
        } finally {
            connection.disconnect()
        }
    }

    /** Binance spot kline times are in milliseconds. Close time is inclusive. */
    fun parse(body: String, asOf: Long): String {
        require(body.length <= CandleData.MAX_BYTES)
        val csv = StringBuilder(CandleData.HEADER)
        var previous: Long? = null
        var rows = 0
        JsonReader(body.reader()).use { reader ->
            reader.setStrictness(Strictness.STRICT)
            fun timestamp(): Long {
                require(reader.peek() == JsonToken.NUMBER)
                return reader.nextString().also { require(it.length == 13 && it.all { c -> c in '0'..'9' }) }.toLong()
            }
            // Reject separators and controls before interpolating source values into CSV.
            fun number() = reader.nextString().also { require(it.length <= 40 && decimal.matches(it)) }
            reader.beginArray()
            while (reader.hasNext()) {
                require(++rows <= LIMIT)
                reader.beginArray()
                val open = timestamp()
                require(open % HOUR == 0L && open <= asOf)
                previous?.let { require(open - it == HOUR) }
                previous = open
                val settled = open + HOUR + SETTLE_MS <= asOf
                if (settled) csv.append('\n').append(open)
                repeat(5) {
                    val value = number() // open, high, low, close, volume
                    if (settled) csv.append(',').append(value)
                }
                require(timestamp() == open + HOUR - 1)
                repeat(5) { number() } // quote volume, count, taker volumes, unused field
                reader.endArray()
            }
            reader.endArray()
            require(reader.peek() == JsonToken.END_DOCUMENT)
        }
        // Identical count, OHLC, volume, ordering and gap checks to local file imports.
        return csv.toString().also { CandleData.parse(it) }
    }
}
