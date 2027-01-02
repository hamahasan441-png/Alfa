package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** What may be allowed once and for all. Writing to somebody, calling, and adding to the calendar or contacts are not among them. */
internal enum class Ease {
    CLOCK, APPS, SOUND, SEE_APPS, SEE_CONTACTS, SEE_CALENDAR;
    val key get() = name.lowercase()
    fun title(l: Lang) = when (this) {
        CLOCK -> l.of("دانانی زەنگ و کاتژمێر", "Setting alarms and timers")
        APPS -> l.of("کردنەوەی ئەپ و ڕێکخستنەکان", "Opening apps and settings")
        SOUND -> l.of("دەنگ، مۆسیقا و لایت", "Sound, music and torch")
        SEE_APPS -> l.of("بینینی ناوی ئەپەکان", "Seeing the names of apps")
        SEE_CONTACTS -> l.of("گەڕان لە ناوەکاندا", "Searching the contacts")
        SEE_CALENDAR -> l.of("بینینی ڕۆژژمێر", "Seeing the calendar")
    }
}

internal class Meeting(val title: String, val start: LocalDateTime, val end: LocalDateTime, val whole: Boolean, val place: String, val note: String, val remind: Int?)

/** One thing to be done with the phone, or looked up in it, exactly as the person is shown it. */
internal sealed class Deed(val ease: Ease? = null) {
    /** Nothing private is seen and nothing is changed. */
    object Status : Deed()
    data class Apps(val query: String) : Deed(Ease.SEE_APPS)
    data class Contacts(val query: String) : Deed(Ease.SEE_CONTACTS)
    data class Calendar(val from: LocalDate, val to: LocalDate) : Deed(Ease.SEE_CALENDAR)
    data class Alarm(val at: LocalTime, val days: List<DayOfWeek>, val label: String) : Deed(Ease.CLOCK)
    data class Timer(val seconds: Int, val label: String) : Deed(Ease.CLOCK)
    class Events(val all: List<Meeting>) : Deed()
    data class OpenEvent(val id: Long) : Deed(Ease.APPS)
    data class Person(val name: String, val number: String, val mail: String) : Deed()
    data class Call(val name: String, val number: String) : Deed()
    data class Message(val name: String, val number: String, val text: String, val whatsapp: Boolean) : Deed()
    data class Mail(val to: List<String>, val subject: String, val text: String) : Deed()
    data class Share(val text: String) : Deed()
    data class Place(val query: String) : Deed()
    data class Link(val url: String) : Deed()
    data class App(val name: String, val id: String) : Deed(Ease.APPS)
    data class Page(val name: String) : Deed(Ease.APPS)
    data class Copy(val text: String) : Deed()
    data class Torch(val on: Boolean) : Deed(Ease.SOUND)
    data class Volume(val stream: String, val percent: Int) : Deed(Ease.SOUND)
    data class Media(val key: String) : Deed(Ease.SOUND)

    fun title(l: Lang): String = when (this) {
        Status -> l.of("باری مۆبایلەکە ببینێت", "see how the phone is doing")
        is Apps -> l.of("ناوی ئەپەکانت ببینێت", "see the names of your apps")
        is Contacts -> l.of("لە ناوەکانتدا بگەڕێت", "search your contacts")
        is Calendar -> l.of("ڕۆژژمێرەکەت ببینێت", "see your calendar")
        is Alarm -> l.of("زەنگێک دابنێت", "set an alarm")
        is Timer -> l.of("کاتژمێرێک دەست پێ بکات", "start a timer")
        is Events -> if (all.size == 1) l.of("ئەمە بخاتە ڕۆژژمێرەکەت", "put this in your calendar") else l.of("${l.num(all.size)} شت بخاتە ڕۆژژمێرەکەت", "put ${all.size} entries in your calendar")
        is OpenEvent -> l.of("ئەم وادەیە لە ڕۆژژمێردا بکاتەوە", "open this entry in the calendar")
        is Person -> l.of("ئەم ناوە ئامادە بکات، خۆت هەڵیدەگریت", "prepare this contact, which you then save")
        is Call -> l.of("ئەم ژمارەیە ئامادە بکات، خۆت پەیوەندی دەکەیت", "prepare this number, which you then call")
        is Message -> if (whatsapp) l.of("ئەم نامەیە لە \u2068WhatsApp\u2069 ئامادە بکات، خۆت دەینێریت", "prepare this message in WhatsApp, which you then send") else l.of("ئەم نامەیە ئامادە بکات، خۆت دەینێریت", "prepare this message, which you then send")
        is Mail -> l.of("ئەم ئیمەیڵە ئامادە بکات، خۆت دەینێریت", "prepare this mail, which you then send")
        is Share -> l.of("ئەم دەقە بداتە ئەپێک کە خۆت هەڵیدەبژێریت", "hand this text to an app that you choose")
        is Place -> l.of("ئەم شوێنە لە نەخشەدا بکاتەوە", "open this place on the map")
        is Link -> l.of("ئەم بەستەرە لە وێبگەڕدا بکاتەوە", "open this link in the browser")
        is App -> l.of("ئەم ئەپە بکاتەوە", "open this app")
        is Page -> l.of("ئەم پەڕەیەی ڕێکخستنەکان بکاتەوە", "open this page of the settings")
        is Copy -> l.of("ئەم دەقە کۆپی بکات", "copy this text")
        is Torch -> if (on) l.of("لایتەکە دابگیرسێنێت", "switch the torch on") else l.of("لایتەکە بکوژێنێتەوە", "switch the torch off")
        is Volume -> l.of("دەنگەکە بگۆڕێت", "change the volume")
        is Media -> l.of("مۆسیقاکە کۆنترۆڵ بکات", "control the music")
    }

    /** What is shown in full before a yes. Nothing that will happen is missing here. */
    fun lines(l: Lang): List<String> = when (this) {
        Status -> emptyList()
        is Apps -> listOf(query)
        is Contacts -> listOf(query)
        is Calendar -> listOf("${l.date(from)} – ${l.date(to)}")
        is Alarm -> listOf(l.num(at.format(CLOCK)), days.joinToString(l.of("، ", ", ")) { l.day(it) }, label)
        is Timer -> listOf(listOfNotNull((seconds / 3600).takeIf { it > 0 }?.let { l.of("${l.num(it)} کاتژمێر", "$it h") }, (seconds % 3600 / 60).takeIf { it > 0 }?.let { l.of("${l.num(it)} خولەک", "$it min") }, (seconds % 60).takeIf { it > 0 }?.let { l.of("${l.num(it)} چرکە", "$it s") }).joinToString(" "), label)
        is Events -> all.flatMap { e -> listOf(
            (if (all.size > 1) "• " else "") + e.title,
            l.date(e.start.toLocalDate()) + (if (e.whole) e.end.toLocalDate().minusDays(1).let { if (it > e.start.toLocalDate()) " – " + l.date(it) else "" } else " · " + l.num(e.start.format(CLOCK)) + " – " + (if (e.end.toLocalDate() == e.start.toLocalDate()) "" else l.date(e.end.toLocalDate()) + " ") + l.num(e.end.format(CLOCK))) + (e.remind?.let { l.of(" · بیرخستنەوە ${l.num(it)} خولەک پێشتر", " · reminder $it min before") } ?: ""),
            e.place, e.note) }
        is OpenEvent -> emptyList()
        is Person -> listOf(name, number, mail)
        is Call -> listOf(name, number)
        is Message -> listOf(listOf(name, "\u2066$number\u2069").filter { it.length > 2 }.joinToString(" · "), text)
        is Mail -> listOf(to.joinToString(), subject, text)
        is Share -> listOf(text)
        is Place -> listOf(query)
        is Link -> listOf(url)
        is App -> listOf(name)
        is Page -> listOf(PAGES.getValue(name).let { l.of(it.first, it.second) })
        is Copy -> listOf(text)
        is Torch -> emptyList()
        is Volume -> listOf(STREAMS.getValue(stream).let { l.of(it.first, it.second) } + " · " + l.num(percent) + l.of("٪", "%"))
        is Media -> listOf(KEYS.getValue(key).let { l.of(it.first, it.second) })
    }.filter { it.isNotBlank() }

    /** One line for the timeline of the chat. */
    fun short(l: Lang) = lines(l).joinToString(" · ") { it.lineSequence().first() }.take(120)

    companion object {
        val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val PAGES = linkedMapOf(
            "main" to ("ڕێکخستنەکان" to "Settings"), "internet" to ("ئینتەرنێت" to "Internet"), "wifi" to ("وایفای" to "Wi-Fi"), "bluetooth" to ("بلوتوس" to "Bluetooth"), "mobile_data" to ("داتای مۆبایل" to "Mobile data"), "airplane" to ("دۆخی فڕۆکە" to "Airplane mode"),
            "sound" to ("دەنگ" to "Sound"), "display" to ("شاشە" to "Display"), "battery" to ("پاتری" to "Battery"), "storage" to ("بیرگە" to "Storage"), "location" to ("شوێن" to "Location"), "apps" to ("ئەپەکان" to "Apps"),
            "language" to ("زمان" to "Language"), "date" to ("کات و بەروار" to "Date and time"), "security" to ("پاراستن" to "Security"), "accessibility" to ("دەستپێگەیشتن" to "Accessibility"), "notifications" to ("ئاگادارکردنەوەکان" to "Notifications"), "nfc" to ("NFC" to "NFC")
        )
        val STREAMS = linkedMapOf("media" to ("دەنگی مۆسیقا و ڤیدیۆ" to "Music and video"), "ring" to ("دەنگی زەنگی پەیوەندی" to "Ringtone"), "alarm" to ("دەنگی زەنگی کاتژمێر" to "Alarm"), "call" to ("دەنگی پەیوەندی" to "Calls"))
        val KEYS = linkedMapOf("play" to ("لێدان" to "Play"), "pause" to ("وەستاندن" to "Pause"), "next" to ("دواتر" to "Next"), "previous" to ("پێشوو" to "Previous"))
    }
}

internal fun Lang.day(d: DayOfWeek) = if (this == Lang.KU) listOf("دووشەممە", "سێشەممە", "چوارشەممە", "پێنجشەممە", "هەینی", "شەممە", "یەکشەممە")[d.ordinal] else d.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
internal fun Lang.date(d: LocalDate) = of("${day(d.dayOfWeek)} ${num("${d.year}/${d.monthValue}/${d.dayOfMonth}")}", day(d.dayOfWeek) + d.format(DateTimeFormatter.ofPattern(", d MMM yyyy", java.util.Locale.ENGLISH)))

/** An app that the person can open: the name under its picture, and its own name. */
internal class Opened(val name: String, val id: String)

/** The phone around Alfa. Nothing is asked here: that is settled before. */
internal interface Phone {
    fun apps(): List<Opened>
    /** The permissions of Android that this needs and does not have. */
    fun lacks(deed: Deed): List<String>
    fun run(deed: Deed): Outcome
}

/** Reads what the model wants to see or do. What is unclear goes back to the model and never to the person. */
internal fun deed(see: Boolean, args: JsonObject, now: LocalDateTime, apps: () -> List<Opened>): Deed {
    fun word(key: String, most: Int = 200, from: JsonObject = args) = from.get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().trim().also { if (it.length > most) throw Refuse("$key is too long: at most $most characters. Nothing was done.") }
    fun need(key: String, most: Int = 200, from: JsonObject = args) = word(key, most, from).ifEmpty { throw Refuse("$key is missing. Nothing was done.") }
    fun number(key: String, from: JsonObject = args) = from.get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble.toInt() }.getOrNull() ?: throw Refuse("$key must be a number. Nothing was done.") }
    fun day(s: String): LocalDate? = runCatching { LocalDate.parse(s.take(10)) }.getOrNull()
    fun dial(key: String): String {
        val s = need(key, 40).map { c -> Character.digit(c, 10).let { if (it >= 0) '0' + it else c } }.joinToString("").replace(Regex("[\\s().\\-\u2066-\u2069]"), "")
        if (!Regex("\\+?[0-9]{3,15}").matches(s)) throw Refuse("$key must be a telephone number that the person gave you or that see_phone found. Codes with * or # are not sent. Nothing was done.")
        return s
    }
    fun mail(s: String) = s.trim().also { if (!Regex("[^\\s@,?&]+@[^\\s@,?&]+\\.[^\\s@,?&]+").matches(it)) throw Refuse("\"$it\" is not a mail address. Nothing was done.") }
    fun meeting(o: JsonObject): Meeting {
        val from = need("start", from = o)
        val date = day(from) ?: throw Refuse("start must look like 2026-05-31T14:30, or 2026-05-31 for a whole day. Nothing was done.")
        val whole = from.length <= 10
        fun time(s: String) = try { LocalDateTime.parse(s.replace(' ', 'T').take(16)) } catch (_: DateTimeParseException) { throw Refuse("\"$s\" is not a time such as 2026-05-31T14:30. Nothing was done.") }
        val start = if (whole) date.atStartOfDay() else time(from)
        if (if (whole) date < now.toLocalDate() else start < now.minusMinutes(5)) throw Refuse("$from is in the past: it is ${now.toLocalDate()} ${now.format(Deed.CLOCK)} now. Nothing was done.")
        val to = word("end", from = o)
        val end = if (whole) (if (to.isEmpty()) date else day(to) ?: throw Refuse("end is not a date. Nothing was done.")).plusDays(1).atStartOfDay() else if (to.isEmpty()) start.plusHours(1) else time(to)
        if (end <= start || end > start.plusDays(366)) throw Refuse("end must come after start. Nothing was done.")
        return Meeting(need("title", from = o), start, end, whole, word("place", from = o), word("text", 2000, o), number("remind", o)?.also { if (it !in 0..40_320) throw Refuse("remind is a number of minutes before the start. Nothing was done.") })
    }
    if (see) return when (val what = need("what")) {
        "status" -> Deed.Status
        "apps" -> Deed.Apps(word("query"))
        "contacts" -> Deed.Contacts(need("query").also { if (it.length < 2) throw Refuse("Give at least two letters of a name, or digits of a number.") })
        "calendar" -> {
            val from = word("from").let { if (it.isEmpty()) now.toLocalDate() else day(it) ?: throw Refuse("from must be a date such as 2026-05-31.") }
            val to = word("to").let { if (it.isEmpty()) from.plusDays(7) else day(it) ?: throw Refuse("to must be a date such as 2026-05-31.") }
            if (to < from || to > from.plusDays(366)) throw Refuse("to must come after from, by a year at most.")
            Deed.Calendar(from, to)
        }
        else -> throw Refuse("what is status, apps, contacts or calendar, not $what.")
    }
    return when (val act = need("action")) {
        "alarm" -> Deed.Alarm(runCatching { LocalTime.parse(need("time").padStart(5, '0')) }.getOrNull() ?: throw Refuse("time must look like 07:30. Nothing was done."),
            (args.get("days") as? JsonArray)?.map { d -> DayOfWeek.entries.find { it.name.startsWith(d.asString.uppercase().take(3)) } ?: throw Refuse("days are mon, tue, wed, thu, fri, sat, sun. Nothing was done.") }.orEmpty().distinct().sorted(), word("title"))
        "timer" -> Deed.Timer(((args.get("minutes")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble }.getOrNull() } ?: throw Refuse("minutes is missing. Nothing was done.")) * 60).toInt().also { if (it !in 1..86_400) throw Refuse("A timer runs for up to 24 hours (1440 minutes). For later, use event. Nothing was done.") }, word("title"))
        "event" -> Deed.Events(((args.get("events") as? JsonArray)?.takeIf { it.size() > 0 }?.map { it as? JsonObject ?: throw Refuse("events is a list of objects. Nothing was done.") } ?: listOf(args)).also { if (it.size > 50) throw Refuse("At most 50 at a time. Nothing was done.") }.map(::meeting))
        "open_event" -> Deed.OpenEvent(need("id").toLongOrNull() ?: throw Refuse("id is the number that see_phone gave. Nothing was done."))
        "contact" -> Deed.Person(need("name"), word("to").let { if (it.isEmpty()) "" else dial("to") }, word("mail").let { if (it.isEmpty()) "" else mail(it) }).also { if (it.number.isEmpty() && it.mail.isEmpty()) throw Refuse("Give a number in to, or a mail address in mail. Nothing was done.") }
        "call" -> Deed.Call(word("name"), dial("to"))
        "message" -> Deed.Message(word("name"), dial("to"), need("text", 4000), false)
        "whatsapp" -> Deed.Message(word("name"), dial("to").also { if (!it.startsWith("+")) throw Refuse("WhatsApp needs the number with its country, such as +964… Nothing was done.") }, need("text", 4000), true)
        "mail" -> Deed.Mail(word("to", 1000).split(',', ';').filter { it.isNotBlank() }.map(::mail), word("title", 300), need("text", 20_000))
        "share" -> Deed.Share(need("text", 50_000))
        "map" -> Deed.Place(need("place"))
        "link" -> Deed.Link(need("url", 2000).also { u -> if (!u.startsWith("https://") || runCatching { java.net.URI(u).host }.getOrNull().isNullOrEmpty()) throw Refuse("Only whole addresses that begin with https:// are opened. Nothing was done.") })
        "app" -> {
            val name = need("app")
            val all = apps()
            val fit = all.filter { it.id == name }.ifEmpty { all.filter { it.name.equals(name, true) } }.ifEmpty { all.filter { it.name.contains(name, true) || name.length > 3 && it.id.contains(name.replace(" ", ""), true) } }.distinctBy { it.id }
            when (fit.size) { 1 -> Deed.App(fit[0].name, fit[0].id); 0 -> throw Refuse("There is no app named $name on this phone. see_phone with what: apps lists them. Nothing was done."); else -> throw Refuse("Several apps fit $name: ${fit.take(12).joinToString { "${it.name} (${it.id})" }}. Give the name in brackets. Nothing was done.") }
        }
        "settings" -> Deed.Page(word("page").ifEmpty { "main" }.also { if (it !in Deed.PAGES) throw Refuse("page is one of: ${Deed.PAGES.keys.joinToString()}. Nothing was done.") })
        "copy" -> Deed.Copy(need("text", 50_000))
        "torch" -> Deed.Torch(args.get("on")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: throw Refuse("on must be true or false. Nothing was done."))
        "volume" -> Deed.Volume(word("stream").ifEmpty { "media" }.also { if (it !in Deed.STREAMS) throw Refuse("stream is one of: ${Deed.STREAMS.keys.joinToString()}. Nothing was done.") }, number("level")?.takeIf { it in 0..100 } ?: throw Refuse("level is a number from 0 to 100. Nothing was done."))
        "music" -> Deed.Media(word("key").also { if (it !in Deed.KEYS) throw Refuse("key is one of: ${Deed.KEYS.keys.joinToString()}. Nothing was done.") })
        else -> throw Refuse("There is no action named $act. Nothing was done.")
    }
}
