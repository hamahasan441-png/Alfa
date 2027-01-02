package org.alfa.mobile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal val Deed.icon get() = when (this) {
    Deed.Status, is Deed.Torch, is Deed.Volume, is Deed.Media -> Icons.hand
    is Deed.Apps, is Deed.App -> Icons.run
    is Deed.Contacts, is Deed.Person, is Deed.Call -> Icons.team
    is Deed.Calendar, is Deed.Alarm, is Deed.Timer -> Icons.clock
    is Deed.Events, is Deed.OpenEvent -> Icons.list
    is Deed.Message, is Deed.Mail -> Icons.chat
    is Deed.Share -> Icons.share
    is Deed.Place, is Deed.Link -> Icons.globe
    is Deed.Page -> Icons.gear
    is Deed.Copy -> Icons.copy
}

/** What Alfa can do with the phone, with words to begin with, and what it may do without asking. */
@Composable
internal fun PhoneScreen(desk: Desk, go: (Screen) -> Unit, onBack: () -> Unit) {
    val l = lang
    val c = desk.choices
    val context = LocalContext.current
    fun words(text: String) { if (desk.shown.turns.isNotEmpty()) desk.new(text = text) else desk.draft(text); go(Screen.CHAT) }
    Column(Modifier.fillMaxSize()) {
        TopBar(t("مۆبایل", "Phone"), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally), Arrangement.spacedBy(18.dp)) {
            Text(t("لە چاتدا بە قسەی ئاسایی بڵێ چیت دەوێت، ئەلفا لەسەر مۆبایلەکەت دەیکات. پێش هەر کارێک پیشانت دەدات و چاوەڕێی «بەڵێ» دەکات.", "Say what you want in a chat, in plain words, and Alfa does it on your phone. It shows you each thing first and waits for your yes."), color = palette.muted)
            Section(t("دۆخ", "State")) { Toggle(Icons.hand, t("ئەلفا مۆبایلەکە بەکاربهێنێت", "Let Alfa use the phone"), if (desk.ready) t("لە شێوازی خۆکار و ئەجێنتدا", "In the modes Auto and Agent") else t("پێویستی بە مۆدێلێکی بەستراوە هەیە", "Needs a connected model"), c.phone) { desk.choose(c.copy(phone = it)) } }
            if (c.phone) {
                Section(t("نموونە، دەستیان لێ بدە", "Examples to tap")) {
                    listOf(
                        Triple(Icons.clock, t("زەنگ و کاتژمێر", "Alarms and timers"), t("سبەی ٧ی بەیانی بە ئاگام بهێنەوە", "Wake me at 7 tomorrow morning")),
                        Triple(Icons.list, t("ڕۆژژمێر و بیرخستنەوە", "Calendar and reminders"), t("پێنجشەممە سەعات ٤ چاوپێکەوتنی پزیشکم بۆ دابنێ و سەعاتێک پێشتر بیرم بخەرەوە", "Put a doctor's appointment on Thursday at 4 and remind me an hour before")),
                        Triple(Icons.eye, t("بەرنامەی ڕۆژەکەم", "My week"), t("ئەم هەفتەیە چیم هەیە؟", "What is on my calendar this week?")),
                        Triple(Icons.chat, t("نامە و ئیمەیڵ", "Messages and mail"), t("نامەیەک بۆ … بنووسە کە نیو سەعات دوادەکەوم", "Write a message to … that I am half an hour late")),
                        Triple(Icons.team, t("پەیوەندی و ناوەکان", "Calls and contacts"), t("ژمارەی … بدۆزەرەوە و ئامادەی بکە بۆ پەیوەندی", "Find the number of … and get it ready to call")),
                        Triple(Icons.globe, t("نەخشە و بەستەر", "Map and links"), t("نزیکترین دەرمانخانەم لە نەخشەدا پیشان بدە", "Show me the nearest pharmacy on the map")),
                        Triple(Icons.run, t("ئەپ و ڕێکخستنەکان", "Apps and settings"), t("ڕێکخستنی وایفای بکەرەوە", "Open the Wi-Fi settings")),
                        Triple(Icons.hand, t("دەنگ، مۆسیقا، لایت، پاتری", "Sound, music, torch, battery"), t("دەنگەکە بکە بە ٣٠٪ و پێم بڵێ پاتری چەندی ماوە", "Set the volume to 30% and tell me how much battery is left"))
                    ).forEach { (icon, name, say) -> Line(icon, name, "«$say»") { words(say) } }
                }
                Section(t("بەبێ پرسیار", "Without asking")) {
                    Ease.entries.forEach { e -> Toggle(if (e.name.startsWith("SEE")) Icons.eye else Icons.check, e.title(l), if (e.name.startsWith("SEE")) t("ئەوەی دەیبینێت بۆ پرۆڤایدەری مۆدێلەکە دەچێت", "What it sees goes to the provider of the model") else t("یەکسەر دەیکات", "Done at once"), e in c.eased) { desk.choose(c.copy(eased = if (it) c.eased + e else c.eased - e)) } }
                    Small(t("نامە، ئیمەیڵ، پەیوەندی، بەستەر، زیادکردنی ناو و نووسین لە ڕۆژژمێر هەمیشە لێت دەپرسرێت. نامە و پەیوەندی تەنها ئامادە دەکرێن و خۆت دوا دوگمە دادەگریت.", "You are always asked about messages, mail, calls, links, new contacts and entries in the calendar. Messages and calls are only prepared, and the last press is yours."), Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
                Section(t("مۆڵەتەکانی ئەندرۆید", "Permissions of Android")) {
                    fun has(name: String) = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
                    val people = has(Manifest.permission.READ_CONTACTS)
                    val dates = has(Manifest.permission.READ_CALENDAR)
                    Line(Icons.key, t("ناوەکان: ", "Contacts: ") + (if (people) t("ڕێگە دراوە", "allowed") else t("هێشتا نا", "not yet")) + t("، ڕۆژژمێر: ", ", calendar: ") + (if (dates) t("ڕێگە دراوە", "allowed") else t("هێشتا نا", "not yet")),
                        t("یەکەم جار کە پێویست بوو دەپرسرێت. لێرە دەتوانیت بیانگۆڕیت", "Asked for when first needed. You can change them here")) { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) } }
                }
                Section(t("ئەوەی ناتوانێت", "What it cannot do")) {
                    Small(t("ناتوانێت لەناو ئەپەکانی تردا دوگمە دابگرێت یان شاشەیان ببینێت، خۆی وایفای و بلوتوس بگۆڕێت، نامەی هاتوو بخوێنێتەوە، یان کاتێک ئەلفا لەسەر شاشە نییە ئەپێکی تر بکاتەوە. ئەندرۆید ڕێگە بەمانە نادات، یان مۆڵەتی زۆر گەورەتریان دەوێت.", "It cannot press buttons in other apps or see their screens, switch Wi-Fi or Bluetooth by itself, read messages that come in, or open another app while Alfa is not on the screen. Android does not allow these, or they need far wider permissions."), Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
