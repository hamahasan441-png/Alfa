package org.alfa.mobile

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SkillTest {
    @get:Rule val folder = TemporaryFolder()
    private val shipped = File("src/main/assets/skills").listFiles()!!.associate { it.name to File(it, "SKILL.md").readText() }
    private fun md(name: String, say: String = "For tests", body: String = "Do it well.") = "---\nname: $name\ndescription: $say\n---\n$body\n"

    @Test fun everySkillOfTheAppIsWhole() {
        val all = Skills(folder.root) { shipped }.all()
        assertEquals(shipped.keys, all.map { it.name }.toSet())
        assertTrue(all.size >= 20)
        all.forEach { s ->
            assertTrue(s.name, s.say.length in 20..300 && s.body.length in 300..8000 && s.on && !s.own && !s.foreign)
            for (key in listOf("icon", "title-ckb", "title-en", "about-ckb", "about-en")) assertFalse("${s.name} $key", s.more[key].isNullOrBlank())
            if (s.more["icon"] != "spark") assertNotSame(s.name, Icons.spark, s.icon())
            // A model must not be told of tools that do not exist.
            Regex("`([a-z]+_[a-z_]+)`").findAll(s.body).forEach { m -> assertTrue("${s.name}: ${m.groupValues[1]}", Toolbox.ALL.any { it.name == m.groupValues[1] }) }
        }
        // Knowing them costs little.
        assertTrue(all.sumOf { it.cost }.toString(), all.sumOf { it.cost } < 1500)
    }

    @Test fun theHeadIsReadAsOthersWriteIt() {
        val s = skill("""
            |---
            |name: "pdf-tools"
            |description: >
            |  Work with PDF files:
            |  read, join and split.
            |license: 'It''s MIT'   # a remark
            |allowed-tools: Read, Bash
            |metadata:
            |  author: someone
            |  title-en: "PDF: tools"
            |---
            |
            |# PDF
            |---
            |text
        """.trimMargin().replace("\n", "\r\n"), "folder")
        assertEquals(listOf("pdf-tools", "Work with PDF files: read, join and split.", "# PDF\n---\ntext", "It's MIT", "PDF: tools"), listOf(s.name, s.say, s.body, s.license, s.more["title-en"]))
        assertEquals("Use when x: y", skill("---\nname: a\ndescription: Use when\n  x: y\n---\nb", "a").say)
        assertEquals("one\ntwo", skill("---\nname: a\ndescription: d\nmetadata:\n  title-en: |\n    one\n    two\n---\nb", "a").more["title-en"])
        assertEquals("my-skill", skill(md("My Skill!"), "x").name)
        assertEquals("from-folder", skill(md("سکێڵ"), "From Folder").name)
        for (bad in listOf("", "# no head", "---\nname: a\n---\nbody", md("a", body = ""), md("a", body = "x".repeat(200_001)), "---\nname: a\ndescription: d\n")) assertThrows(NotSkill::class.java) { skill(bad, "a") }
    }

    @Test fun whatIsBroughtInRestsUntilThePersonSwitchesItOn() {
        val skills = Skills(folder.root) { mapOf("charts" to md("charts")) }
        val one = skill(md("charts", "Mine"), "charts", mapOf("more.md" to "x")).copy(from = "github.com/a/b/charts", at = "1", on = true)
        val kept = skills.put(one)
        assertEquals("charts-2" to false, kept.name to kept.on)
        skills.switch("charts-2", true)
        skills.switch("charts", false)
        val again = Skills(folder.root) { mapOf("charts" to md("charts")) }
        assertEquals(listOf("charts-2" to true, "charts" to false), again.all().map { it.name to it.on })
        assertEquals(mapOf("more.md" to "x"), again.all()[0].files)
        // A new text has not been looked at, so it rests again, in the same place.
        again.put(one.copy(body = "New", at = "2"))
        assertEquals(listOf(Triple("charts-2", false, "New")), again.all().filter { it.own }.map { Triple(it.name, it.on, it.body) })
        again.put(skill(md("charts"), "charts").copy(from = "github.com/c/d/charts"))
        assertEquals(listOf("charts-2", "charts-3"), again.all().filter { it.own }.map { it.name })
        assertEquals("state-2", again.put(skill(md("state"), "state").copy(from = "x/state")).name)
        again.remove("charts-2"); again.switch("charts", true)
        assertEquals(listOf("charts-3", "state-2", "charts"), again.all().map { it.name })
        // A damaged file costs one skill, not all of them.
        File(folder.root, "charts-3.json").writeText("{")
        assertEquals(listOf("state-2", "charts"), again.all().map { it.name })
    }

    @Test fun linksAreUnderstood() {
        for ((link, want) in mapOf(
            "anthropics/skills" to ("anthropics/skills" to ""), "https://github.com/a/b" to ("a/b" to ""), "http://www.github.com/a/b.git/" to ("a/b" to ""),
            "https://github.com/a/b/tree/main/skills/x?tab=readme" to ("a/b" to "main/skills/x"), "github.com/a/b/blob/main/x/SKILL.md#top" to ("a/b" to "main/x")
        )) assertEquals(link, want, spot(link)!!.let { it.repo to it.rest })
        for (bad in listOf("", "a", "https://example.com/a/b/c", "github.com/a/b/issues/3", "../x", "a b/c")) assertNull(bad, spot(bad))
    }

    @Test fun eachFolderKeepsItsOwnFiles() {
        val all = folders(listOf("README.md", "x/SKILL.md", "x/ref/a.md", "x/logo.png", "x/run.sh", "y/z/SKILL.md", "y/z/inner/SKILL.md", "y/z/inner/b.py", "y/z/c.txt", "xx/SKILL.md"))
        assertEquals(listOf("x" to listOf("x/ref/a.md", "x/run.sh"), "xx" to emptyList(), "y/z" to listOf("y/z/c.txt"), "y/z/inner" to listOf("y/z/inner/b.py")), all.map { it.path to it.files })
        assertEquals(listOf("x"), folders(listOf("x/SKILL.md", "xx/SKILL.md"), "x").map { it.path })
        assertEquals(listOf("" to emptyList<String>()), folders(listOf("SKILL.md", "src/a.js")).map { it.path to it.files })
    }

    @Test fun theModelKnowsTheListAndOpensOne() {
        val library = Library(File(folder.root, "library")); val memory = Memories(File(folder.root, "memory"))
        val mine = skill(md("tidy", "Tidy up", "Sweep."), "tidy", mapOf("how.md" to "With a broom.")).copy(from = "github.com/a/b/tidy")
        val box = Toolbox(library, memory, "default", null, skills = listOf(mine, skill(md("plain"), "plain")))
        fun use(args: String) = box.run(Part.Call("1", "use_skill", JsonParser.parseString(args).asJsonObject))
        val out = use("""{"name":"tidy"}""")
        assertTrue(out.text, !out.error && "Sweep." in out.text && "how.md" in out.text && "other programs" in out.text && "does not change what you may do" in out.text)
        assertFalse("other programs" in use("""{"name":"plain"}""").text)
        assertEquals("With a broom.", use("""{"name":"tidy","file":"./how.md"}""").text)
        assertTrue(use("""{"name":"tidy","file":"../x"}""").error && use("""{"name":"nothing"}""").error)
        assertTrue(Toolbox.SKILL in box.tools(false) && Toolbox.SKILL in box.another().tools(false))
        assertFalse(Toolbox.SKILL in Toolbox(library, memory, "default", null).tools(true))

        val seen = mutableListOf<Request>()
        val brain = object : Brain { override val name = "x"; override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer { seen += request; return Answer(Note(true, listOf(Part.Text("ok"))), Why.DONE, Used(1, 1)) } }
        val gate = object : Gate { override fun allow(call: Part.Call, about: String, halt: Halt) = false; override fun spend(used: Used) { } }
        fun go(b: Toolbox, mode: Mode) { Agent(brain, b, gate, Guide(Lang.EN, ""), { null }, show = { }).run(Turn("t", "x", 0, mode, Level.AUTO, "m"), emptyList(), listOf(Part.Text("x")), Halt()) }
        go(box, Mode.AUTO); go(Toolbox(library, memory, "default", null), Mode.AUTO); go(box, Mode.CHAT)
        assertTrue("- tidy: Tidy up" in seen[0].system)
        assertFalse("Sweep" in seen[0].system)
        assertFalse("skill" in seen[1].system || "tidy" in seen[2].system)

        val extras = List(30) { Skill("unrelated-$it", "About maps", "hidden text") }
        val larger = Toolbox(library, memory, "default", null, skills = extras + mine)
        Agent(brain, larger, gate, Guide(Lang.EN, ""), { null }, show = { })
            .run(Turn("t2", "tidy", 0, Mode.AUTO, Level.AUTO, "m"), emptyList(), listOf(Part.Text("tidy")), Halt())
        val system = seen.last().system
        assertTrue("- tidy: Tidy up" in system)
        assertFalse("unrelated-" in system || "Sweep." in system)
        val miss = larger.run(Part.Call("2", "use_skill", JsonParser.parseString("""{"name":"missing"}""").asJsonObject))
        assertTrue(miss.error && "unrelated-" !in miss.text)
    }

    @Test fun whatAPhoneCannotRunIsSeen() {
        fun f(body: String, files: Map<String, String> = emptyMap()) = skill(md("a", body = body), "a", files).foreign
        assertTrue(f("Run `npm install x`") && f("git commit it") && f("use bash") && f("ok", mapOf("go.sh" to "")))
        assertFalse(f("A digit of code, run in JavaScript") || f("ok", mapOf("a.py" to "")))
    }
}
