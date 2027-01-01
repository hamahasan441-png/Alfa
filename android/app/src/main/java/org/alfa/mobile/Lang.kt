package org.alfa.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The two languages of the app. A sentence is written in both where it is used,
 * so neither can be forgotten and a reviewer reads them side by side.
 */
internal enum class Lang(val title: String, val rtl: Boolean) {
    KU("کوردی", true), EN("English", false);

    fun of(ku: String, en: String) = if (this == KU) ku else en

    /** Numbers the way each language writes them. */
    fun num(value: Any): String {
        val text = value.toString().removeSuffix(".0")
        return if (this == EN) text else text.map {
            if (it in '0'..'9') '٠' + (it - '0') else if (it == '.') '٫' else it
        }.joinToString("")
    }

    /** 1234567 as 1.2M: for token counts, where the order of size is what matters. */
    fun short(n: Long): String = when {
        n < 1000 -> num(n)
        n < 1_000_000 -> num(tenths(n, 1000)) + of(" هەزار", "k")
        else -> num(tenths(n, 1_000_000)) + of(" ملیۆن", "M")
    }

    private fun tenths(n: Long, unit: Long): String {
        val t = n * 10 / unit
        return if (t % 10 == 0L || t >= 1000) "${t / 10}" else "${t / 10}.${t % 10}"
    }
}

internal val LocalLang = staticCompositionLocalOf { Lang.KU }
internal val lang: Lang @Composable @ReadOnlyComposable get() = LocalLang.current

@Composable @ReadOnlyComposable
internal fun t(ku: String, en: String) = lang.of(ku, en)

@Composable @ReadOnlyComposable
internal fun num(value: Any) = lang.num(value)
