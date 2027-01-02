package org.alfa.mobile

internal enum class Look {
    SYSTEM, LIGHT, DARK;
    fun title(l: Lang) = when (this) { SYSTEM -> l.of("وەک مۆبایل", "Like the phone"); LIGHT -> l.of("ڕووناک", "Light"); DARK -> l.of("تاریک", "Dark") }
}

/** When Alfa asks before it changes a file. */
internal enum class Ask {
    DELETE, ALWAYS, NEVER;
    fun title(l: Lang) = when (this) {
        DELETE -> l.of("تەنها پێش سڕینەوە", "Only before deleting")
        ALWAYS -> l.of("پێش هەر گۆڕانکارییەک", "Before every change")
        NEVER -> l.of("هەرگیز", "Never")
    }
    fun say(l: Lang) = when (this) {
        DELETE -> l.of("خۆی فایل دەنووسێت، بۆ سڕینەوە لێت دەپرسێت", "Writes files on its own, asks before it deletes one")
        ALWAYS -> l.of("هەر فایلێک پێش نووسین پیشانت دەدرێت", "Shows you each file before writing it")
        NEVER -> l.of("بە تەواوی خۆی کار دەکات. دەتوانیت هەموو گۆڕانکارییەک بگەڕێنیتەوە", "Works entirely on its own. You can still undo every change")
    }
}

/** Whether chats may go to the connected provider. */
internal enum class Outside {
    NEVER, ASK, AUTO;
    fun title(l: Lang) = when (this) { NEVER -> l.of("هەرگیز", "Never"); ASK -> l.of("بۆ هەر چاتێک بپرسە", "Ask for each chat"); AUTO -> l.of("خۆکار", "Automatic") }
}

/** Monthly tokens, in millions; 0 is no limit. */
internal val LIMITS = listOf(0, 1, 2, 5, 10, 25, 50)

internal val DOLLARS = listOf(0, 1, 2, 5, 10, 20, 50, 100)

/** Kept on the phone between launches. Keys are not here: see Vault. */
internal data class Choices(
    val lang: Lang = Lang.KU, val look: Look = Look.SYSTEM, val mode: Mode = Mode.AUTO, val level: Level = Level.AUTO,
    val provider: String = "", val models: Map<String, String> = emptyMap(), val server: String = "",
    val ask: Ask = Ask.DELETE, val outside: Outside = Outside.AUTO, val web: Boolean = false, val limit: Int = 5,
    val background: Boolean = true, val instructions: String = "",
    /** The public name of a GitHub App, when the person registered one of their own. */
    val client: String = "",
    /** Thousands of tokens for one request, and minutes for one goal; 0 is no limit. */
    val cap: Int = 2000, val minutes: Int = 60,
    /** Ultra and goals may build several solutions of a hard part and keep the best. */
    val ways: Boolean = true,
    /** Kind of helper to "provider|model". Without one it uses the model of the chat. */
    val helpers: Map<Sort, String> = emptyMap(),
    /** Dollars for one month; 0 is no limit. */
    val dollars: Int = 0,
    /** "provider|model" to what the person says it costs: dollars for a million tokens in, and out. */
    val prices: Map<String, String> = emptyMap(),
    /** Alfa may look for skills and servers by itself. Adding one always waits for a yes. */
    val finds: Boolean = true,
    /** "provider|model" that makes pictures, NOBODY, or empty: the first provider with a key that can. */
    val painter: String = "",
    /** Alfa may look into earlier chats of the same project. */
    val recall: Boolean = true,
    /** Alfa may use the phone around it. */
    val phone: Boolean = true,
    /** What the person no longer wants to be asked about, by the names in Ease. */
    val eased: Set<Ease> = emptySet(),
    val projectMemory: Boolean = true,
    /** Models that answer together with the one of the chat: "provider|model", or the key of a PhoneSelection. */
    val together: List<String> = emptyList(),
    /** Project to the program in it that runs by itself after Alfa's work. */
    val after: Map<String, String> = emptyMap()
) {
    val model get() = models[provider].orEmpty()

    fun write(put: (String, String) -> Unit) {
        put("lang", lang.name); put("look", look.name); put("mode", mode.name); put("level", level.name)
        put("provider", provider); put("server", server); put("ask", ask.name); put("outside", outside.name)
        put("web", "$web"); put("limit", "$limit"); put("background", "$background"); put("instructions", instructions); put("client", client)
        put("cap", "$cap"); put("minutes", "$minutes"); put("ways", "$ways"); put("finds", "$finds"); put("painter", painter); put("recall", "$recall"); put("phone", "$phone"); put("eased", eased.joinToString(",") { it.key })
        put("projectMemory", "$projectMemory"); put("together", together.joinToString("\n")); put("after", after.entries.joinToString("\n") { "${it.key}\t${it.value}" })
        put("dollars", "$dollars"); put("prices", prices.entries.joinToString("\n") { "${it.key}\t${it.value}" })
        for (s in Sort.entries) put("helper." + s.name, helpers[s].orEmpty())
        for (p in PROVIDERS) put("model." + p.id, models[p.id].orEmpty())
    }
    companion object {
        /** An unknown value, from an older or newer version, falls back to the default. */
        fun read(get: (String) -> String?): Choices {
            val d = Choices()
            fun <T : Enum<T>> one(key: String, all: List<T>, other: T) = all.find { it.name == get(key) } ?: other
            fun yes(key: String, other: Boolean) = get(key)?.toBooleanStrictOrNull() ?: other
            return Choices(
                one("lang", Lang.entries, d.lang), one("look", Look.entries, d.look), one("mode", Mode.entries, d.mode), one("level", Level.entries, d.level),
                get("provider").orEmpty().takeIf { provider(it) != null }.orEmpty(),
                PROVIDERS.mapNotNull { p -> get("model." + p.id)?.takeIf { it.isNotBlank() }?.let { p.id to it } }.toMap(),
                get("server").orEmpty(), one("ask", Ask.entries, d.ask), one("outside", Outside.entries, d.outside), yes("web", d.web),
                get("limit")?.toIntOrNull()?.takeIf { it in LIMITS } ?: d.limit, yes("background", d.background), get("instructions").orEmpty().take(INSTRUCTIONS), get("client")?.takeIf { Regex("[A-Za-z0-9.]{10,60}").matches(it) }.orEmpty(),
                get("cap")?.toIntOrNull()?.takeIf { it in CAPS } ?: d.cap, get("minutes")?.toIntOrNull()?.takeIf { it in MINUTES } ?: d.minutes, yes("ways", d.ways),
                Sort.entries.mapNotNull { s -> get("helper." + s.name)?.takeIf { '|' in it && provider(it.substringBefore('|')) != null }?.let { s to it } }.toMap(),
                get("dollars")?.toIntOrNull()?.takeIf { it in DOLLARS } ?: d.dollars,
                get("prices").orEmpty().lines().mapNotNull { x -> x.split('\t').takeIf { it.size == 2 && ownPrice(it[1]) != null }?.let { it[0] to it[1] } }.toMap(), yes("finds", d.finds),
                get("painter")?.takeIf { it == NOBODY || '|' in it && it.substringBefore('|') in PAINTERS }.orEmpty(), yes("recall", d.recall), yes("phone", d.phone),
                get("eased").orEmpty().split(',').mapNotNull { k -> Ease.entries.find { it.key == k } }.toSet(),
                yes("projectMemory", d.projectMemory),
                get("together").orEmpty().lines().filter { '|' in it && (it.startsWith("$PHONE|") && phoneSelection(it) != null || provider(it.substringBefore('|')) != null) }.distinct().take(TOGETHER),
                get("after").orEmpty().lines().mapNotNull { x -> x.split('\t').takeIf { it.size == 2 && it[0].isNotEmpty() && Language.file(it[1]) != null }?.let { it[0] to it[1] } }.toMap()
            )
        }
    }
}
/** Each of them answers every message, so more would be slow and dear. */
internal const val TOGETHER = 3
internal const val INSTRUCTIONS = 2000
internal const val NOBODY = "none"
