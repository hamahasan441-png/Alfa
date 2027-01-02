package org.alfa.mobile

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.google.gson.JsonParser
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/** The phone as Android has it: what is asked of other apps, and what goes into the calendar. Nothing leaves this test. */
class PhoneTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val started = mutableListOf<Intent>()
    private val kept = mutableListOf<Pair<Uri, ContentValues>>()
    private var allowed = true
    private var screen = true
    private var without = ""
    private val zone = ZoneId.systemDefault()

    private val book = object : ContentProvider() {
        override fun onCreate() = true
        override fun getType(uri: Uri) = "x/y"
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) = MatrixCursor(projection!!).apply {
            val path = uri.toString()
            when {
                "/calendars" in path -> addRow(arrayOf<Any>(7L, "Home", 1))
                "/instances" in path -> {
                    val at = LocalDateTime.of(2026, 6, 4, 16, 0).atZone(zone).toInstant().toEpochMilli()
                    addRow(arrayOf<Any?>(3L, "Doctor", at, at + 3_600_000, 0, "Hewlêr"))
                    val day = LocalDate.of(2026, 6, 5).toEpochDay() * 86_400_000
                    addRow(arrayOf<Any?>(4L, "Newroz", day, day + 86_400_000, 1, null))
                }
                "phones" in path && "Ali" in path -> { addRow(arrayOf("Ali Ahmed", "0750 123 4567")); addRow(arrayOf("Ali Ahmed", "0770 1")) }
            }
        }
        override fun insert(uri: Uri, values: ContentValues?): Uri { kept += uri to values!!; return Uri.withAppendedPath(uri, "${40 + kept.size}") }
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = error("nothing is deleted")
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = error("nothing is changed")
    }
    private val phone by lazy {
        book.attachInfo(ui.activity.applicationContext, ProviderInfo().apply { authority = "com.android.calendar;com.android.contacts" })
        AndroidPhone(object : ContextWrapper(ui.activity.applicationContext) {
            override fun startActivity(intent: Intent) { if (intent.`package` == "com.whatsapp" && without == "whatsapp" || intent.action == without) throw ActivityNotFoundException(); started += intent }
            override fun checkSelfPermission(permission: String) = if (allowed) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
            override fun getContentResolver(): ContentResolver = ContentResolver.wrap(book)
        }) { screen }
    }

    @Test fun otherAppsAreOnlyOpenedAndFilledIn() {
        fun go(d: Deed): Intent { val o = phone.run(d); assertFalse(o.text, o.error); return started.last() }
        val alarm = go(Deed.Alarm(LocalTime.of(7, 5), listOf(java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.SUNDAY), "Up"))
        assertEquals(listOf<Any?>(AlarmClock.ACTION_SET_ALARM, 7, 5, "Up", listOf(2, 1)), listOf(alarm.action, alarm.getIntExtra(AlarmClock.EXTRA_HOUR, 0), alarm.getIntExtra(AlarmClock.EXTRA_MINUTES, 0), alarm.getStringExtra(AlarmClock.EXTRA_MESSAGE), alarm.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS)))
        assertEquals(90, go(Deed.Timer(90, "")).getIntExtra(AlarmClock.EXTRA_LENGTH, 0))
        // The dialler, never the call itself.
        assertEquals(Intent.ACTION_DIAL to "tel:%2B9647501", go(Deed.Call("", "+9647501")).let { it.action to it.dataString!!.replace("tel:+", "tel:%2B") })
        val sms = go(Deed.Message("", "0750", "سڵاو & hi", false))
        assertEquals(listOf(Intent.ACTION_SENDTO, "smsto:0750", "سڵاو & hi"), listOf(sms.action, sms.dataString, sms.getStringExtra("sms_body")))
        val wa = go(Deed.Message("", "+964750", "a & b?\nc", true))
        assertEquals(listOf("com.whatsapp", "wa.me", "/964750", "a & b?\nc"), listOf(wa.`package`, wa.data!!.host, wa.data!!.path, wa.data!!.getQueryParameter("text")))
        val mail = go(Deed.Mail(listOf("a@b.co"), "One & two", "x?y&bcc=z@z.z")).dataString!!
        assertTrue(mail, mail.startsWith("mailto:a@b.co?subject=One%20%26%20two&body=x%3Fy%26bcc"))
        assertEquals("geo:0,0?q=Qella%20%26%20bazar", go(Deed.Place("Qella & bazar")).dataString)
        assertEquals(android.provider.Settings.ACTION_WIFI_SETTINGS, go(Deed.Page("wifi")).action)
        for (page in Deed.PAGES.keys) go(Deed.Page(page))
        assertTrue(started.all { it.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0 })
        assertTrue(started.none { it.action == Intent.ACTION_CALL || it.action == Intent.ACTION_SEND || it.action == SearchManager.INTENT_ACTION_GLOBAL_SEARCH })
    }

    @Test fun whatCouldNotBeDoneIsSaid() {
        screen = false
        phone.run(Deed.Call("", "104")).let { assertTrue(it.error && "not on the screen" in it.text) }
        screen = true; without = Intent.ACTION_DIAL
        phone.run(Deed.Call("", "104")).let { assertTrue(it.error && "no app" in it.text) }
        phone.run(Deed.App("Gone", "org.gone")).let { assertTrue(it.error) }
        assertTrue(started.isEmpty())
        without = "whatsapp"
        phone.run(Deed.Message("", "+964750", "x", true)).let { assertTrue("not found" in it.text) }
        assertNull(started.single().`package`)
        assertTrue(phone.run(Deed.Status).text.let { "Battery: " in it && "Storage: " in it && "time zone: $zone" in it })
    }

    @Test fun theCalendarAndContactsAreReadAndWritten() {
        val seen = phone.run(Deed.Calendar(LocalDate.of(2026, 6, 4), LocalDate.of(2026, 6, 6))).text
        assertEquals("2026-06-04T16:00 to 17:00: Doctor, at Hewlêr [id 3]\n2026-06-05 all day: Newroz [id 4]", seen)
        assertEquals("Ali Ahmed: 0750 123 4567, 0770 1", phone.run(Deed.Contacts("Ali")).text)
        assertTrue("No contact" in phone.run(Deed.Contacts("Nobody")).text)

        val start = LocalDateTime.of(2026, 6, 4, 16, 0)
        val two = Deed.Events(listOf(Meeting("Doctor", start, start.plusHours(1), false, "Hewlêr", "Papers", 60), Meeting("Newroz", start.toLocalDate().atStartOfDay(), start.toLocalDate().plusDays(1).atStartOfDay(), true, "", "", null)))
        val done = phone.run(two)
        assertTrue(done.text, "Added to the calendar \"Home\": Doctor [id 41]; Newroz [id 43]" in done.text)
        val (one, remind, whole) = kept.map { it.second }
        assertEquals(listOf<Any>(7L, "Doctor", start.atZone(zone).toInstant().toEpochMilli(), 0, zone.id, "Hewlêr"), listOf(one.getAsLong("calendar_id"), one.getAsString("title"), one.getAsLong("dtstart"), one.getAsInteger("allDay"), one.getAsString("eventTimezone"), one.getAsString("eventLocation")))
        assertEquals(41L to 60, remind.getAsLong(CalendarContract.Reminders.EVENT_ID) to remind.getAsInteger(CalendarContract.Reminders.MINUTES))
        assertEquals(listOf<Any>("UTC", 1, LocalDate.of(2026, 6, 4).toEpochDay() * 86_400_000), listOf(whole.getAsString("eventTimezone"), whole.getAsInteger("allDay"), whole.getAsLong("dtstart")))

        // Without the permission one entry is opened for the person to save, and several are not half done.
        allowed = false; kept.clear()
        assertEquals(2, phone.lacks(two).size)
        assertTrue(phone.run(two).error)
        assertTrue("once the person saves" in phone.run(Deed.Events(two.all.take(1))).text && started.single().action == Intent.ACTION_INSERT && kept.isEmpty())
    }

    // ---- as a person meets it ----------------------------------------------------------------

    private class Hand : Phone {
        val done = mutableListOf<Deed>()
        override fun apps() = listOf(Opened("Camera", "x.camera"))
        override fun lacks(deed: Deed) = emptyList<String>()
        override fun run(deed: Deed) = Outcome("Done").also { synchronized(done) { done += deed } }
    }
    private val hand = Hand()
    private val script = mutableListOf<(Request, Halt) -> Answer>()
    private lateinit var root: File
    private lateinit var desk: Desk
    private fun show(l: Lang = Lang.EN) {
        root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}").also { check(it.mkdirs()) }
        ui.activityRule.scenario.onActivity { a ->
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(mutableMapOf("anthropic" to "k")), connected = true, brainOf = { Fake(script) }, phone = hand)
            // Even where nothing else is asked, the phone is.
            desk.choose(Choices(l, ask = Ask.NEVER, provider = "anthropic", models = mapOf("anthropic" to "claude-opus-5-6")))
            a.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
        }
        wait { desk.loaded && desk.ready }
    }
    @After fun clean() { if (::root.isInitialized) { ui.activity.deleteSharedPreferences(root.name); root.deleteRecursively() } }
    private fun wait(what: () -> Boolean) = ui.waitUntil(10_000) { ui.waitForIdle(); what() }
    private fun await(text: String) = wait { ui.onAllNodesWithText(text, true).fetchSemanticsNodes().isNotEmpty() }
    private fun ask(args: String, tool: String = "use_phone") { script += calls(tool, args); script += { r, h -> says("Ready")(r, h) }; ui.runOnUiThread { desk.send("Do it") } }

    @Test fun theWholeMessageIsShownAndNothingIsDoneWithoutAYes() {
        show()
        val text = """{"action":"message","to":"0750 123 4567","name":"Ali","text":"I am late & sorry"}"""
        ask(text)
        await("prepare this message")
        ui.onNodeWithText("Ali · \u206607501234567\u2069").assertExists(); ui.onNodeWithText("I am late & sorry").assertExists()
        ui.onNodeWithText("Stop asking", true).assertDoesNotExist()
        ui.onNodeWithText("No").performClick()
        wait { desk.runs.isEmpty() }
        assertTrue(hand.done.isEmpty())
        ask(text); await("prepare this message")
        ui.onNodeWithText("Yes").performClick()
        wait { desk.runs.isEmpty() }
        assertEquals(listOf<Deed>(Deed.Message("Ali", "07501234567", "I am late & sorry", false)), hand.done)
        // A phone's own state is free to see.
        ask("""{"what":"status"}""", "see_phone"); wait { desk.runs.isEmpty() && desk.shown.turns.size == 3 }
        assertEquals(Deed.Status, hand.done.last())
    }

    @Test fun whatIsHarmlessCanBeAllowedForGood() {
        show()
        ask("""{"action":"app","app":"camera"}"""); await("Stop asking: Opening apps")
        ui.onNodeWithText("Stop asking", true).performClick()
        wait { desk.runs.isEmpty() && Ease.APPS in desk.choices.eased }
        ask("""{"action":"settings","page":"wifi"}"""); wait { desk.runs.isEmpty() && desk.shown.turns.size == 2 }
        assertEquals(listOf<Deed>(Deed.App("Camera", "x.camera"), Deed.Page("wifi")), hand.done)
        // And taken back, in the part for the phone.
        ui.onNodeWithContentDescription("Alfa's menu").performClick(); ui.waitForIdle()
        ui.onNodeWithText("Phone").performClick(); ui.waitForIdle()
        ui.onNodeWithText("Opening apps and settings").performScrollTo().performClick()
        wait { desk.choices.eased.isEmpty() }
        ui.onNodeWithText("Alarms and timers").performScrollTo().performClick()
        ui.waitForIdle()
        ui.onNodeWithText("Wake me at 7 tomorrow morning").assertExists()
        ui.runOnUiThread { desk.choose(desk.choices.copy(phone = false)) }
        script += { r, h -> assertTrue(r.tools.none { it.name.endsWith("_phone") }); says("Off")(r, h) }
        ui.runOnUiThread { desk.send("Again") }
        wait { desk.runs.isEmpty() && desk.shown.turns.lastOrNull()?.answer == "Off" }
    }
}
