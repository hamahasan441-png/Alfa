package org.alfa.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp

internal fun priceLine(desk: Desk, p: Provider, l: Lang): String = desk.price(p, desk.choices.model)?.let { it.say(l) + if (it.rate.free) "" else l.of(" بۆ ملیۆنێک تۆکن", " for a million tokens") }
    ?: if (p.id == "openrouter") l.of("OpenRouter نرخی هەر وەڵامێک دەڵێت", "OpenRouter tells the cost of each answer") else l.of("نازانرێت. دەتوانیت خۆت بینووسیت", "Not known. You can enter it")

/** The two limits of a month. Whichever is reached first stops Alfa. */
@Composable
internal fun LimitSheet(desk: Desk, onClose: () -> Unit) = Sheet(t("سنووری مانگانە", "Monthly limit"), onClose) {
    val c = desk.choices
    val l = lang
    Small(t("کاتێک یەکێک لەم دووانە پڕ دەبێت، ئەلفا تا مانگی داهاتوو هیچ نانێرێت.", "When either of these is reached, Alfa sends nothing until next month."), Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
    Text(t("تۆکن", "Tokens"), Modifier.padding(start = 14.dp, top = 6.dp), palette.muted, style = MaterialTheme.typography.labelMedium)
    Picks(LIMITS.drop(1) + 0, c.limit, { l.cap(it * 1000) }) { desk.choose(c.copy(limit = it)) }
    Text(t("پارە", "Money"), Modifier.padding(start = 14.dp, top = 12.dp), palette.muted, style = MaterialTheme.typography.labelMedium)
    Picks(DOLLARS.drop(1) + 0, c.dollars, { if (it == 0) l.of("بێ سنوور", "No limit") else l.money(it.toDouble()) }) { desk.choose(c.copy(dollars = it)) }
    Small(t("پارە تەنها بۆ ئەو وەڵامانە دەژمێردرێت کە نرخیان دەزانرێت. ", "Money counts only answers whose price is known. ") +
        if (desk.blind > 0) t("نرخی ${l.short(desk.blind)} تۆکنی ئەم مانگە نازانرێت، بۆیە سنووری تۆکنیش دابنێ.", "The price of ${l.short(desk.blind)} tokens of this month is not known, so set a token limit too.") else t("ژمارەی ڕاستەقینە لە هەژماری پرۆڤایدەرەکەتدایە.", "The exact amount is in your account with the provider."), Modifier.padding(14.dp))
}

/** What a model costs, where that is known from, and the person's own numbers in its place. */
@Composable
internal fun PriceSheet(desk: Desk, p: Provider, model: String, onClose: () -> Unit) = Sheet(t("نرخی مۆدێلەکە", "Price of the model"), onClose) {
    val l = lang
    val links = LocalUriHandler.current
    val price = desk.price(p, model)
    var sent by rememberSaveable { mutableStateOf(price?.takeIf { it.own }?.rate?.input?.let { "$it".removeSuffix(".0") }.orEmpty()) }
    var got by rememberSaveable { mutableStateOf(price?.takeIf { it.own }?.rate?.output?.let { "$it".removeSuffix(".0") }.orEmpty()) }
    Column(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp)) {
        Small("${p.title(l)} · \u2068$model\u2069")
        if (price != null) {
            @Composable fun row(name: String, d: Double) = Row(Modifier.fillMaxWidth()) { Text(name, Modifier.weight(1f)); Text(l.money(d)) }
            row(t("ملیۆنێک تۆکنی نێردراو", "A million tokens sent"), price.rate.input)
            row(t("ملیۆنێک تۆکنی وەڵام", "A million tokens answered"), price.rate.output)
            if (price.rate.read < price.rate.input) row(t("دووبارە نێردراو، لە کاشی پرۆڤایدەرەوە", "Sent again, from the provider's cache"), price.rate.read)
            if (price.long != null) Small(t("کاتێک چاتەکە لە ${l.short(price.over)} تۆکن درێژتر بێت: ", "When the chat is longer than ${l.short(price.over)} tokens: ") + price.copy(rate = price.long).say(l))
        }
        Small(
            if (price?.own == true) t("ئەم نرخە خۆت نووسیوتە.", "You entered this price.")
            else if (price != null) t("لە پەڕەی فەرمی پرۆڤایدەرەکە وەرگیراوە، لە ${l.num("2027/1/1")}. لەوانەیە دوای ئەوە گۆڕابێت.", "Read on the provider's own page on 2027/1/1. It may have changed since.")
            else if (p.id == "openrouter") t("OpenRouter لەگەڵ هەر وەڵامێکدا دەڵێت چەندی لە هەژمارەکەت بڕیوە، و ئەلفا هەمان ژمارە پیشان دەدات.", "With each answer OpenRouter says what it took from your account, and Alfa shows that number.")
            else t("ئەلفا نرخی ئەم مۆدێلە نازانێت، بۆیە تەنها تۆکنەکان دەژمێرێت.", "Alfa does not know the price of this model, so it counts only tokens.")
        )
        pricePage(p)?.let { page -> TextButton({ runCatching { links.openUri(page) } }, contentPadding = PaddingValues(0.dp)) { Text(t("پەڕەی نرخەکان", "The page of prices")) } }
        if (p.id != "openrouter") {
            Text(t("نرخی خۆت، بە دۆلار بۆ ملیۆنێک تۆکن", "Your own price, in dollars for a million tokens"), color = palette.muted, style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                @Composable fun field(value: String, name: String, onChange: (String) -> Unit) = OutlinedTextField(value, { onChange(it.take(9)) }, Modifier.weight(1f), label = { Text(name) }, singleLine = true,
                    textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(14.dp))
                field(sent, t("نێردراو", "Sent")) { sent = it }
                field(got, t("وەڵام", "Answered")) { got = it }
            }
            val mine = "${plainNumber(sent)} ${plainNumber(got)}"
            Button({ desk.price(p, model, mine); onClose() }, Modifier.fillMaxWidth().heightIn(min = 52.dp), ownPrice(mine) != null, RoundedCornerShape(16.dp)) { Text(t("هەڵیبگرە", "Keep")) }
            if (price?.own == true) TextButton({ desk.price(p, model, null); onClose() }, Modifier.fillMaxWidth()) { Text(t("نرخەکەی خۆم لابە", "Remove my price")) }
        }
    }
}
