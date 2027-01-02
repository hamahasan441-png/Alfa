package org.alfa.mobile

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.*
import org.junit.Assert.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

/** Seeing, changing and making pictures: the phone's own work on real pixels, and a whole chat around it. */
class PictureTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val script = mutableListOf<(Request, Halt) -> Answer>()
    private val asked = CopyOnWriteArrayList<Pair<String, JsonObject?>>()
    private lateinit var root: File
    private lateinit var desk: Desk
    private val dark = Darkroom()

    private inner class Made(link: Link) : Painter(link) {
        override fun ask(path: String, body: JsonObject?, halt: Halt): JsonObject {
            asked += path to body
            return obj("data" to JsonArray().apply { add(obj("b64_json" to Base64.getEncoder().encodeToString(four(900, 600, Color.MAGENTA)))) }, "usage" to obj("input_tokens" to 100, "output_tokens" to 1449))
        }
    }

    @Before fun show() {
        root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}").also { check(it.mkdirs()) }
        ui.activityRule.scenario.onActivity { a ->
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(mutableMapOf("openai" to "k")), connected = true, brainOf = { Fake(script) }, studio = Darkroom(a), painterOf = { Made(it) })
            desk.choose(Choices(Lang.EN, provider = "openai", models = mapOf("openai" to "m")))
            a.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
        }
        wait { desk.loaded && desk.ready }
    }
    @After fun clean() { ui.activity.deleteSharedPreferences(root.name); root.deleteRecursively() }
    private fun wait(what: () -> Boolean) = ui.waitUntil(15_000) { ui.waitForIdle(); what() }

    // ---- real pixels -----------------------------------------------------------------

    /** Red, green, blue and white quarters; or one colour. */
    private fun four(w: Int, h: Int, one: Int? = null): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        listOf(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE).forEachIndexed { i, x -> c.drawRect((i % 2) * w / 2f, (i / 2) * h / 2f, (i % 2 + 1) * w / 2f, (i / 2 + 1) * h / 2f, Paint().apply { color = one ?: x }) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 100, it) }.toByteArray()
    }
    private fun open(b: ByteArray) = BitmapFactory.decodeByteArray(b, 0, b.size)
    private fun steps(text: String) = JsonParser.parseString("[$text]").asJsonArray.map { it.asJsonObject }
    private fun edit(from: ByteArray, text: String, other: (String) -> ByteArray = { throw Refuse("none") }) = dark.edit(from, steps(text), other)
    private fun near(want: Int, b: Bitmap, x: Int, y: Int, by: Int = 12) {
        val p = b.getPixel(x.coerceIn(0, b.width - 1), y.coerceIn(0, b.height - 1))
        assertTrue("$x,$y is ${Integer.toHexString(p)}, not ${Integer.toHexString(want)}", listOf(24, 16, 8, 0).all { s -> abs((p ushr s and 255) - (want ushr s and 255)) <= by })
    }

    @Test fun cutTurnAndSize() {
        val from = four(400, 200)
        open(edit(from, """{"do":"crop","left":50,"top":0,"right":100,"bottom":50}""")).let { assertEquals(200 to 100, it.width to it.height); near(Color.GREEN, it, 100, 50) }
        open(edit(from, """{"do":"crop","ratio":"1:1","left":0,"right":10}""")).let { assertEquals(200 to 200, it.width to it.height); near(Color.RED, it, 50, 50) }
        open(edit(from, """{"do":"turn","by":90}""")).let { assertEquals(200 to 400, it.width to it.height); near(Color.BLUE, it, 50, 100); near(Color.RED, it, 150, 100) }
        open(edit(from, """{"do":"turn","by":10}""")).let { assertTrue(it.width > 400 && it.height > 200); near(Color.WHITE, it, 1, 1) }
        open(edit(from, """{"do":"flip","way":"side"}""")).let { near(Color.GREEN, it, 50, 50) }
        open(edit(from, """{"do":"resize","width":100}""")).let { assertEquals(100 to 50, it.width to it.height) }
        open(edit(from, """{"do":"resize","width":100,"height":100}""")).let { assertEquals(100 to 100, it.width to it.height); near(Color.RED, it, 10, 10) }
        open(edit(from, """{"do":"flatten","corners":[0,0,50,0,50,50,0,50]}""")).let { assertEquals(200 to 100, it.width to it.height); near(Color.RED, it, 100, 50) }
        open(edit(from, """{"do":"margin","by":10,"color":"#000000"}""")).let { assertEquals(480 to 280, it.width to it.height); near(Color.BLACK, it, 10, 10); near(Color.RED, it, 60, 60) }
        open(edit(from, """{"do":"margin","ratio":"1:1","color":"blur"}""")).let { assertEquals(400 to 400, it.width to it.height) }
        // The picture that was given is not touched, and a bad step makes nothing.
        assertArrayEquals(four(400, 200), from)
        val e = assertThrows(Refuse::class.java) { edit(from, """{"do":"turn"},{"do":"melt"}""") }
        assertTrue(e.message!!, e.message!!.startsWith("Step 2 (melt)"))
        for (bad in listOf("""{"do":"resize","width":90000}""", """{"do":"crop","left":50,"right":50}""", """{"do":"text"}""", """{"do":"flatten","corners":[1,2]}""", """{"do":"colors","look":"pink"}""", """{"do":"hide","color":"nocolour"}""", """{"do":"place","picture":"x"}"""))
            assertThrows(bad, Refuse::class.java) { edit(from, bad) }
    }

    @Test fun coloursAndHiding() {
        val from = four(400, 200)
        open(edit(from, """{"do":"colors","look":"grey"}""")).getPixel(50, 50).let { assertTrue(abs(Color.red(it) - Color.green(it)) < 6) }
        open(edit(from, """{"do":"colors","look":"negative","left":0,"top":0,"right":50,"bottom":50}""")).let { near(Color.CYAN, it, 50, 50); near(Color.GREEN, it, 300, 50) }
        open(edit(from, """{"do":"hide","left":0,"top":0,"right":50,"bottom":50}""")).let { near(Color.BLACK, it, 5, 5); near(Color.BLACK, it, 190, 90); near(Color.GREEN, it, 300, 50) }
        for (way in listOf("blur", "pixels")) open(edit(from, """{"do":"hide","way":"$way","left":40,"top":0,"right":60,"bottom":50}""")).let { near(Color.RED, it, 100, 50); near(Color.GREEN, it, 300, 50) }
        // A dull picture gets its full range back, and green stays green.
        val dull = Bitmap.createBitmap(300, 100, Bitmap.Config.ARGB_8888)
        Canvas(dull).apply { drawColor(Color.rgb(80, 80, 80)); drawRect(100f, 0f, 200f, 100f, Paint().apply { color = Color.rgb(90, 130, 80) }); drawRect(200f, 0f, 300f, 100f, Paint().apply { color = Color.rgb(160, 160, 160) }) }
        open(edit(ByteArrayOutputStream().also { dull.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), """{"do":"auto"}""")).let { b ->
            assertTrue(Color.red(b.getPixel(50, 50)) < 50 && Color.red(b.getPixel(250, 50)) > 190)
            b.getPixel(150, 50).let { assertEquals(90f / 130, Color.red(it).toFloat() / Color.green(it), 0.05f); assertEquals(80f / 130, Color.blue(it).toFloat() / Color.green(it), 0.05f) }
        }
        // A dark page with a shadow across it becomes white paper, and its ink stays dark.
        val page = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
        Canvas(page).apply { for (x in 0 until 600) drawRect(x.toFloat(), 0f, x + 1f, 400f, Paint().apply { val v = 90 + x * 120 / 600; color = Color.rgb(v, v, v - 20) }); drawRect(100f, 200f, 500f, 206f, Paint().apply { color = Color.rgb(25, 25, 60) }) }
        val bytes = ByteArrayOutputStream().also { page.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
        open(edit(bytes, """{"do":"scan"}""")).let { near(Color.WHITE, it, 20, 50, 20); near(Color.WHITE, it, 580, 350, 20); assertTrue(Color.red(it.getPixel(300, 203)) < 90) }
        // A background that can be seen through is kept as such.
        val logo = edit(four(200, 200, Color.WHITE), """{"do":"draw","shape":"oval","fill":true,"left":25,"top":25,"right":75,"bottom":75,"color":"#ff0000"},{"do":"clear"}""")
        assertTrue(isPng(logo))
        open(logo).let { assertEquals(0, Color.alpha(it.getPixel(3, 3))); near(Color.RED, it, 100, 100) }
        open(edit(from, """{"do":"place","picture":"logo","left":0,"top":0,"right":50,"bottom":100}""") { logo }).let { near(Color.RED, it, 100, 100); near(Color.BLUE, it, 5, 190) }
        assertTrue(isPng(edit(from, """{"do":"round","by":20}""")))
    }

    @Test fun aThingIsTakenOutOfItsBackground() {
        val photo = edit(four(900, 600, Color.rgb(70, 120, 150)), """{"do":"draw","shape":"oval","fill":true,"left":30,"top":20,"right":70,"bottom":80,"color":"#d05a20"}""")
        val out = edit(photo, """{"do":"cutout","left":25,"top":12,"right":75,"bottom":88}""")
        assertTrue(isPng(out))
        open(out).let { b -> assertEquals(900 to 600, b.width to b.height); near(Color.rgb(208, 90, 32), b, 450, 300, 12); for ((x, y) in listOf(5 to 5, 290 to 130, 890 to 590)) assertEquals(0, Color.alpha(b.getPixel(x, y))) }
        // A middle that is pointed at goes too.
        open(edit(photo, """{"do":"draw","shape":"oval","fill":true,"left":45,"top":42,"right":55,"bottom":58,"color":"#467896"},{"do":"cutout","left":25,"top":12,"right":75,"bottom":88,"goes":[50,50]}""")).let { assertEquals(0, Color.alpha(it.getPixel(450, 300))); assertEquals(255, Color.alpha(it.getPixel(320, 300))) }
        assertThrows(Refuse::class.java) { edit(four(300, 300, Color.WHITE), """{"do":"cutout"}""") }
    }

    @Test fun kurdishWritingIsJoined() {
        val white = four(800, 300, Color.WHITE)
        fun ink(text: String, more: String = ""): Int = open(edit(white, """{"do":"text","text":"$text","color":"#000000","size":40$more}""")).let { b -> var n = 0; for (x in 0 until 800 step 1) if ((0 until 300 step 3).any { Color.red(b.getPixel(x, it)) < 120 }) n++; n }
        val word = "پێشمەرگە"
        val joined = ink(word)
        assertTrue("$joined", joined > 60)
        // The same letters kept apart are wider.
        assertTrue("${ink(word.toList().joinToString("\u200C"))} $joined", ink(word.toList().joinToString("\u200C")) > joined * 1.15)
        // A long text becomes smaller until all of it is inside its part.
        open(edit(white, """{"do":"text","text":"${"دەقێکی درێژ ".repeat(40)}","color":"#000000","size":30,"left":10,"top":10,"right":60,"bottom":70}""")).let { b ->
            for (y in 0 until 300 step 2) for (x in 0 until 800 step 2) if (x !in 72..488 || y !in 24..216) assertTrue("$x $y", Color.red(b.getPixel(x, y)) > 200)
        }
        open(edit(white, """{"do":"text","text":"A","color":"white","background":"#0000ff","at":"bottom"}""")).let { b -> assertTrue((200 until 300).any { Color.blue(b.getPixel(400, it)) > 200 && Color.red(b.getPixel(400, it)) < 90 }) }
    }

    @Test fun lookingCloserJoiningAndKeepingTheRest() {
        val large = four(3000, 2000)
        assertEquals(1568, dark.size(dark.view(large)).first)
        open(dark.closer(large, Area(50f, 0f, 100f, 50f), 0, false)).let { assertEquals(1500, it.width); near(Color.GREEN, it, 700, 500) }
        open(dark.closer(large, Area(0f, 0f, 10f, 10f), 90, true)).let { assertTrue(it.height >= 1100) }
        val a = four(400, 200); val b = four(300, 300, Color.YELLOW)
        open(dark.join(listOf(a, b), "row", 2f, "", listOf("پێش", "دوا"))).let { assertTrue(it.width > it.height); near(Color.WHITE, it, 2, 2) }
        open(dark.join(listOf(a, b), "column", 0f, "#000000", emptyList())).let { assertTrue(it.height > it.width) }
        open(dark.join(List(5) { a }, "grid", 3f, "", emptyList())).let { assertTrue(it.width > 900) }
        assertThrows(Refuse::class.java) { dark.join(listOf(a, b), "pile", 1f, "", emptyList()) }
        // Only the part that was to change is taken from what a provider gave back.
        val one = open(dark.only(a, four(1600, 800, Color.MAGENTA), Area(50f, 0f, 100f, 50f))!!)
        near(Color.MAGENTA, one, 300, 50); near(Color.RED, one, 190, 50); near(Color.RED, one, 50, 50); near(Color.BLUE, one, 50, 150); near(Color.WHITE, one, 300, 110)
        assertNull(dark.only(a, four(800, 800), Area(0f, 0f, 50f, 50f)))
        assertThrows(Refuse::class.java) { dark.closer(byteArrayOf(1, 2, 3), Area(0f, 0f, 100f, 100f), 0, false) }
    }

    // ---- a chat ------------------------------------------------------------------------

    @Test fun aPictureIsSeenChangedAndMade() {
        ui.runOnUiThread { desk.photos = listOf(four(2400, 1200)) }
        var label = ""; var tools = emptyList<String>()
        script += { r, h -> label = (r.notes.last().parts.first() as Part.Picture).file.label; tools = r.tools.map { it.name }; assertEquals(SEEN, BitmapFactory.decodeByteArray(r.picture((r.notes.last().parts.first() as Part.Picture).file), 0, r.picture((r.notes.last().parts.first() as Part.Picture).file)!!.size).width); calls("look_closer", """{"picture":"$label","left":50,"top":0,"right":100,"bottom":50}""")(r, h) }
        script += { r, h -> assertEquals(1, r.notes.last().parts.count { it is Part.Picture }); calls("edit_picture", """{"picture":"$label","steps":[{"do":"crop","ratio":"1:1"},{"do":"text","text":"سڵاو","at":"bottom"}]}""")(r, h) }
        script += { r, h -> val made = (r.notes.last().parts.last() as Part.Picture).file.label; calls("make_picture", """{"prompt":"Put a \"red\" sun behind it","pictures":["$made"]}""")(r, h) }
        script += says("All done.")
        ui.runOnUiThread { desk.send("Read it, cut it and add a sun") }
        wait { desk.permit != null }
        assertTrue(tools.containsAll(listOf("look_closer", "edit_picture", "join_pictures", "make_picture")))
        // Nothing has gone to the provider yet, and the price is on the card.
        assertTrue(asked.isEmpty())
        ui.onNodeWithText("Put a \"red\" sun behind it").assertExists()
        ui.onNodeWithText("This picture is sent to OpenAI.").assertExists()
        ui.onNodeWithText("Finest", true).performScrollTo().performClick(); ui.waitForIdle()
        ui.onNodeWithText("Make it · ", true).performClick()
        wait { desk.runs.isEmpty() }
        val (path, body) = asked.single()
        assertEquals("/images/edits", path); assertEquals("high", body!!["quality"].asString); assertEquals(1, body.getAsJsonArray("images").size())
        val turn = desk.shown.turns.single()
        assertEquals("All done.", turn.answer); assertEquals(End.DONE, turn.end)
        assertEquals(listOf(true, false, false), turn.blocks.filterIsInstance<Block.Shots>().map { it.quiet })
        assertEquals((100 * 5 + 1449 * 30) / 1e6, desk.spent, 1e-5)
        // The next message knows the pictures by their names, and the newest are shown again.
        script += { r, h -> assertEquals(3, r.notes.sumOf { n -> n.parts.count { it is Part.Picture } }); assertTrue(r.notes.any { n -> n.parts.any { it is Part.Text && it.text.startsWith("(Picture ") } }); says("Yes.")(r, h) }
        ui.runOnUiThread { desk.send("Is it good?") }
        wait { desk.runs.isEmpty() && desk.shown.turns.size == 2 }
        assertEquals("Yes.", desk.shown.turns.last().answer)
        // A copy of the chat has pictures of its own, and deleting it leaves the first one's alone.
        val first = desk.shown
        ui.runOnUiThread { desk.branch(first.turns.last()) }
        wait { desk.shown.id != first.id && desk.shown.turns.size == 1 }
        val copy = desk.shown
        assertTrue(copy.turns[0].shots.isNotEmpty() && copy.turns[0].shots.none { it in first.turns[0].shots })
        ui.runOnUiThread { desk.delete(copy.id) }
        wait { copy.turns[0].shots.none { desk.chats.picture(it).exists() } }
        assertTrue((first.turns[0].shots + first.turns[0].pictures).all { desk.chats.picture(it).isFile })
    }

    @Test fun withoutAYesNothingIsSent() {
        script += calls("make_picture", """{"prompt":"A cat"}""")
        script += { r, h -> assertTrue((r.notes.last().parts.single() as Part.Result).text.contains("did not want")); says("Fine.")(r, h) }
        // Whatever is chosen for files: a picture costs money.
        ui.runOnUiThread { desk.choose(desk.choices.copy(ask = Ask.NEVER)); desk.send("Draw a cat") }
        wait { desk.permit != null }
        ui.onNodeWithText("No").performClick()
        wait { desk.runs.isEmpty() }
        assertTrue(asked.isEmpty()); assertEquals("Fine.", desk.shown.turns.single().answer)
        // Switched off, the tool is not even offered; without pictures the others are not either.
        ui.runOnUiThread { desk.paintWith(NOBODY) }
        script += { r, h -> assertTrue(r.tools.none { "picture" in it.name || it.name == "look_closer" }); says("No tools.")(r, h) }
        ui.runOnUiThread { desk.send("Draw a dog") }
        wait { desk.runs.isEmpty() && desk.shown.turns.size == 2 }
        assertEquals("No tools.", desk.shown.turns.last().answer)
    }

    @Test fun aPictureOpensAndGoesIntoTheNextMessage() {
        ui.runOnUiThread { desk.photos = listOf(four(600, 400), four(300, 300, Color.BLUE)) }
        script += says("Two pictures.")
        ui.runOnUiThread { desk.send("What are these?") }
        wait { desk.runs.isEmpty() && ui.onAllNodesWithContentDescription("Attached picture").fetchSemanticsNodes().size == 2 }
        ui.onAllNodesWithContentDescription("Attached picture").onFirst().performClick()
        wait { ui.onAllNodesWithText("1 of 2").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Save").assertIsDisplayed(); ui.onNodeWithText("Share").assertIsDisplayed()
        ui.onNodeWithText("Use in a message").assertIsDisplayed()
        // The way back closes it, and the chat is there again.
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitForIdle()
        ui.onNodeWithText("1 of 2").assertDoesNotExist()
        ui.onAllNodesWithContentDescription("Attached picture").onLast().performClick()
        wait { ui.onAllNodesWithText("2 of 2").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Use in a message").performClick()
        wait { desk.photos.size == 1 }
        ui.onNodeWithText("2 of 2").assertDoesNotExist()
    }

    @Test fun anotherAppSharesTextAndPictures() {
        ui.runOnUiThread { desk.receive("A note", listOf(four(200, 200))) }
        wait { desk.photos.size == 1 }
        assertEquals("A note", desk.shown.draft)
        // Files of the app itself, and paths, are not taken.
        fun shared(uri: String) = Intent(Intent.ACTION_SEND).setType("image/jpeg").apply { clipData = android.content.ClipData.newRawUri("", android.net.Uri.parse(uri)) }
        ui.runOnUiThread { receive(ui.activity, desk, shared("content://org.alfa.mobile.pictures/pictures/x.jpg")); receive(ui.activity, desk, shared("file:///data/data/org.alfa.mobile/x")) }
        ui.waitForIdle()
        assertEquals(1, desk.photos.size)
        // A chat that has begun is left as it is; what is shared waits in a new one.
        script += says("Ok.")
        ui.runOnUiThread { desk.send("Go") }
        wait { desk.runs.isEmpty() && desk.shown.turns.size == 1 }
        val before = desk.shown.id
        ui.runOnUiThread { desk.receive("x".repeat(ASK_LIMIT + 1), emptyList()) }
        ui.waitForIdle()
        assertNotEquals(before, desk.shown.id); assertEquals(1, desk.files.size); assertEquals("", desk.shown.draft)
    }
}
