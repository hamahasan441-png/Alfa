package org.alfa.mobile

import android.Manifest
import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** The phone that Alfa runs on. Another app is only opened with everything filled in; the last press is the person's. */
internal class AndroidPhone(private val app: Context, /** Android lets an app open another only while it is on the screen. */ private val onScreen: () -> Boolean) : Phone {
    private val zone get() = ZoneId.systemDefault()

    override fun apps(): List<Opened> = app.packageManager.let { pm ->
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { Opened(it.loadLabel(pm).toString().trim(), it.activityInfo.packageName) }.filter { it.id != app.packageName }.distinctBy { it.id }.sortedBy { it.name.lowercase() }
    }

    override fun lacks(deed: Deed): List<String> = when (deed) {
        is Deed.Contacts -> listOf(Manifest.permission.READ_CONTACTS)
        is Deed.Calendar -> listOf(Manifest.permission.READ_CALENDAR)
        is Deed.Events -> listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        else -> emptyList()
    }.filter { app.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    override fun run(deed: Deed): Outcome = try { when (deed) {
        Deed.Status -> status()
        is Deed.Apps -> apps().filter { deed.query.isBlank() || it.name.contains(deed.query, true) || it.id.contains(deed.query, true) }.let { all -> Outcome(if (all.isEmpty()) "No app fits." else all.take(300).joinToString("\n") { "${it.name} (${it.id})" }) }
        is Deed.Contacts -> contacts(deed.query)
        is Deed.Calendar -> calendar(deed)
        is Deed.Alarm -> show(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, deed.at.hour).putExtra(AlarmClock.EXTRA_MINUTES, deed.at.minute).putExtra(AlarmClock.EXTRA_SKIP_UI, true).apply {
            if (deed.label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, deed.label)
            // Sunday is 1 in the clock's calendar.
            if (deed.days.isNotEmpty()) putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(deed.days.map { it.value % 7 + 1 }))
        }, "The clock app was told to set the alarm. It does not report back, so say that it was set there and not that you checked it.")
        is Deed.Timer -> show(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, deed.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true).apply { if (deed.label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, deed.label) }, "The clock app was told to start the timer. It does not report back.")
        is Deed.Events -> events(deed.all)
        is Deed.OpenEvent -> show(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, deed.id)), "The entry is open in the calendar app, where the person can change or delete it.")
        is Deed.Person -> show(Intent(Intent.ACTION_INSERT).setType(ContactsContract.RawContacts.CONTENT_TYPE).putExtra(ContactsContract.Intents.Insert.NAME, deed.name).putExtra(ContactsContract.Intents.Insert.PHONE, deed.number).putExtra(ContactsContract.Intents.Insert.EMAIL, deed.mail), "The contact is filled in and open. It is kept once the person saves it.")
        is Deed.Call -> show(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", deed.number, null)), "The number stands in the dialler. The person calls by pressing the button; nobody was called yet.")
        is Deed.Message -> if (deed.whatsapp) {
            val to = Uri.parse("https://wa.me/${deed.number.drop(1)}?text=${Uri.encode(deed.text)}")
            val said = "The message is open in WhatsApp. Nothing was sent: the person sends it there."
            try { open(Intent(Intent.ACTION_VIEW, to).setPackage("com.whatsapp")); Outcome(said) } catch (_: ActivityNotFoundException) { show(Intent(Intent.ACTION_VIEW, to), "WhatsApp was not found, so its page was opened in the browser. Nothing was sent.") }
        } else show(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", deed.number, null)).putExtra("sms_body", deed.text), "The message is written in the messages app. Nothing was sent: the person sends it there.")
        is Deed.Mail -> show(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + deed.to.joinToString(",") { Uri.encode(it, "@") } + "?subject=" + Uri.encode(deed.subject) + "&body=" + Uri.encode(deed.text))), "The mail is open in the mail app. Nothing was sent: the person sends it there.")
        is Deed.Share -> show(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, deed.text), null), "The person is choosing an app for the text. Whether it was sent is not known.")
        is Deed.Place -> show(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(deed.query))), "The map app was opened with this search.")
        is Deed.Link -> show(Intent(Intent.ACTION_VIEW, Uri.parse(deed.url)).addCategory(Intent.CATEGORY_BROWSABLE), "The link was opened.")
        is Deed.App -> show(app.packageManager.getLaunchIntentForPackage(deed.id) ?: throw ActivityNotFoundException(), "${deed.name} was opened. You cannot see or press anything in it.")
        is Deed.Page -> show(page(deed.name), "The page is open. Only the person can change something there.")
        is Deed.Copy -> { app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Alfa", deed.text)); Outcome("Copied. The person can paste it anywhere.") }
        is Deed.Torch -> torch(deed.on)
        is Deed.Volume -> volume(deed)
        is Deed.Media -> media(deed.key)
    } } catch (e: ActivityNotFoundException) { no("There is no app on this phone that can do that. Nothing was done; tell the person.")
    } catch (e: SecurityException) { no("Android did not allow this. The person can allow it in Android's settings, under Alfa's permissions. Nothing was done.")
    } catch (e: Refuse) { no(e.message!!)
    } catch (e: RuntimeException) { Faults.note(e); no("The phone answered with an error (${e.javaClass.simpleName}). Whether anything was done is not known.") }

    private fun no(why: String) = Outcome(why, error = true)
    private fun open(i: Intent) {
        if (!onScreen()) throw Refuse("Alfa is not on the screen now, and then Android does not let it open another app. Nothing was opened. Say what is ready, and that it can be opened once the person is back here.")
        app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    private fun show(i: Intent, said: String): Outcome { open(i); return Outcome(said) }

    private fun status(): Outcome {
        val battery = app.getSystemService(BatteryManager::class.java)
        val room = StatFs(Environment.getDataDirectory().path)
        val sound = app.getSystemService(AudioManager::class.java)
        val alarm = app.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime().withNano(0) }
        fun gb(n: Long) = "%.1f GB".format(java.util.Locale.ROOT, n / 1e9)
        return Outcome(listOfNotNull(
            "Battery: ${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%${if (battery.isCharging) ", charging" else ""}",
            "Storage: ${gb(room.availableBytes)} free of ${gb(room.totalBytes)}",
            "Connection: ${linked(app)}",
            "Sound: " + when (sound.ringerMode) { AudioManager.RINGER_MODE_SILENT -> "silent"; AudioManager.RINGER_MODE_VIBRATE -> "vibrates"; else -> "rings" } + "; " + STREAM.entries.joinToString { (k, s) -> "$k ${sound.getStreamVolume(s) * 100 / maxOf(1, sound.getStreamMaxVolume(s))}%" } + if (sound.isMusicActive) "; something is playing" else "",
            "Next alarm: ${alarm ?: "none"}", "Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}", "Language: ${java.util.Locale.getDefault().toLanguageTag()}, time zone: $zone"
        ).joinToString("\n"))
    }

    private fun contacts(query: String): Outcome {
        val out = LinkedHashMap<String, MutableSet<String>>()
        fun take(uri: Uri, name: String, value: String) = app.contentResolver.query(Uri.withAppendedPath(uri, Uri.encode(query)), arrayOf(name, value), null, null, null)?.use { c ->
            while (c.moveToNext() && out.size < 25) out.getOrPut(c.getString(0).orEmpty()) { LinkedHashSet() } += c.getString(1).orEmpty().trim()
        }
        take(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
        take(ContactsContract.CommonDataKinds.Email.CONTENT_FILTER_URI, ContactsContract.CommonDataKinds.Email.DISPLAY_NAME, ContactsContract.CommonDataKinds.Email.ADDRESS)
        return Outcome(if (out.isEmpty()) "No contact fits \"$query\". Ask the person, or try another spelling." else out.entries.joinToString("\n") { "${it.key}: ${it.value.joinToString()}" } + if (out.size > 1) "\nIf it is not clear who is meant, ask." else "", short = "${out.size}")
    }

    private fun calendar(d: Deed.Calendar): Outcome {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, d.from.atStartOfDay(zone).toInstant().toEpochMilli()); ContentUris.appendId(it, d.to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1) }.build()
        val out = mutableListOf<String>()
        var more = 0
        app.contentResolver.query(uri, arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION), null, null, CalendarContract.Instances.BEGIN)?.use { c ->
            while (c.moveToNext()) {
                if (out.size >= 150) { more++; continue }
                // Whole days are kept in world time.
                val whole = c.getInt(4) == 1
                fun at(i: Int) = Instant.ofEpochMilli(c.getLong(i)).atZone(if (whole) ZoneOffset.UTC else zone).toLocalDateTime()
                val time = if (whole) "${at(2).toLocalDate()} all day" else "${at(2)} to ${at(3).let { e -> if (e.toLocalDate() == at(2).toLocalDate()) e.toLocalTime().toString() else e.toString() }}"
                out += "$time: ${c.getString(1).orEmpty().ifBlank { "(no title)" }.take(200)}${c.getString(5).orEmpty().let { if (it.isBlank()) "" else ", at ${it.take(120)}" }} [id ${c.getLong(0)}]"
            }
        }
        return Outcome(if (out.isEmpty()) "Nothing is in the calendar from ${d.from} to ${d.to}." else out.joinToString("\n") + if (more > 0) "\n… $more more; ask for fewer days." else "", short = "${out.size}")
    }

    private fun events(all: List<Meeting>): Outcome {
        fun LocalDateTime.millis(whole: Boolean) = atZone(if (whole) ZoneOffset.UTC else zone).toInstant().toEpochMilli()
        val calendar = if (lacks(Deed.Events(all)).isNotEmpty()) null else app.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.IS_PRIMARY),
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR} AND ${CalendarContract.Calendars.VISIBLE} = 1", null, "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID}")?.use { c -> if (c.moveToFirst()) c.getLong(0) to c.getString(1).orEmpty() else null }
        if (calendar == null) {
            // Without the permission or an account the calendar app can still be opened with one entry filled in.
            val e = all.singleOrNull() ?: return no("Alfa may not write to the calendar, or there is no calendar account on this phone. The person can allow it in Android's settings. Nothing was added.")
            return show(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.start.millis(e.whole)).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end.millis(e.whole)).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, e.whole)
                .putExtra(CalendarContract.Events.TITLE, e.title).putExtra(CalendarContract.Events.EVENT_LOCATION, e.place).putExtra(CalendarContract.Events.DESCRIPTION, e.note), "The entry is filled in and open in the calendar app. It is kept once the person saves it.")
        }
        val kept = mutableListOf<String>()
        for (e in all) {
            val id = app.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendar.first); put(CalendarContract.Events.TITLE, e.title); put(CalendarContract.Events.DTSTART, e.start.millis(e.whole)); put(CalendarContract.Events.DTEND, e.end.millis(e.whole))
                put(CalendarContract.Events.ALL_DAY, if (e.whole) 1 else 0); put(CalendarContract.Events.EVENT_TIMEZONE, if (e.whole) "UTC" else zone.id)
                if (e.place.isNotEmpty()) put(CalendarContract.Events.EVENT_LOCATION, e.place); if (e.note.isNotEmpty()) put(CalendarContract.Events.DESCRIPTION, e.note)
            })?.let(ContentUris::parseId) ?: return no("Only ${kept.size} of ${all.size} were added: ${kept.joinToString()}. The calendar did not take ${e.title}.")
            e.remind?.let { m -> app.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply { put(CalendarContract.Reminders.EVENT_ID, id); put(CalendarContract.Reminders.MINUTES, m); put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT) }) }
            kept += "${e.title} [id $id]"
        }
        return Outcome("Added to the calendar \"${calendar.second}\": ${kept.joinToString("; ")}.", short = "${kept.size}")
    }

    private fun page(name: String) = Intent(when (name) {
        "internet" -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY; "wifi" -> Settings.ACTION_WIFI_SETTINGS; "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS; "mobile_data" -> Settings.ACTION_DATA_ROAMING_SETTINGS; "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
        "sound" -> Settings.ACTION_SOUND_SETTINGS; "display" -> Settings.ACTION_DISPLAY_SETTINGS; "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY; "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS; "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
        "apps" -> Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS; "language" -> Settings.ACTION_LOCALE_SETTINGS; "date" -> Settings.ACTION_DATE_SETTINGS; "security" -> Settings.ACTION_SECURITY_SETTINGS; "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
        "notifications" -> if (Build.VERSION.SDK_INT >= 33) Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS else Settings.ACTION_SETTINGS; "nfc" -> Settings.ACTION_NFC_SETTINGS
        else -> Settings.ACTION_SETTINGS
    })

    private fun torch(on: Boolean): Outcome {
        val cameras = app.getSystemService(CameraManager::class.java)
        val id = cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return no("This phone has no torch.")
        return try { cameras.setTorchMode(id, on); Outcome("The torch is ${if (on) "on" else "off"}.") } catch (_: android.hardware.camera2.CameraAccessException) { no("The camera is in use, so the torch was not changed.") }
    }

    private fun volume(d: Deed.Volume): Outcome {
        val sound = app.getSystemService(AudioManager::class.java)
        val stream = STREAM.getValue(d.stream)
        val most = sound.getStreamMaxVolume(stream)
        sound.setStreamVolume(stream, maxOf(sound.getStreamMinVolume(stream), Math.round(most * d.percent / 100f)), AudioManager.FLAG_SHOW_UI)
        // Do not disturb and some makers keep a level, so what it is now counts.
        return Outcome("The level of ${d.stream} is ${sound.getStreamVolume(stream) * 100 / maxOf(1, most)}% now.")
    }

    private fun media(key: String): Outcome {
        val sound = app.getSystemService(AudioManager::class.java)
        val code = when (key) { "play" -> KeyEvent.KEYCODE_MEDIA_PLAY; "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; else -> KeyEvent.KEYCODE_MEDIA_PREVIOUS }
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) sound.dispatchMediaKeyEvent(KeyEvent(action, code))
        Thread.sleep(600)
        return Outcome("The key was sent to the app that plays. Something is ${if (sound.isMusicActive) "" else "not "}playing now.")
    }

    private companion object { val STREAM = linkedMapOf("media" to AudioManager.STREAM_MUSIC, "ring" to AudioManager.STREAM_RING, "alarm" to AudioManager.STREAM_ALARM, "call" to AudioManager.STREAM_VOICE_CALL) }
}
