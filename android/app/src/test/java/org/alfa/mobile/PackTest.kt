package org.alfa.mobile

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Plugins, collections and archives: what is found in them, what is left out, and what becomes of a command. */
class PackTest {
    @get:Rule val folder = TemporaryFolder()
    private fun md(name: String, say: String = "Does $name", body: String = "Do $name.", more: String = "") = "---\nname: $name\ndescription: $say\n$more---\n$body"
    private fun zip(vararg files: Pair<String, String>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> files.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } } }.toByteArray()
    private fun open(name: String, bytes: ByteArray) = opened(name, bytes.inputStream())
    private fun why(what: () -> Unit) = try { what(); fail("went through"); "" } catch (e: NotSkill) { e.en }
    private val hub = GitHub(object : Vault { override fun get(id: String): String? = null; override fun put(id: String, key: String) { }; override fun remove(id: String) { } }, dial = { throw java.io.IOException("no network") })
    private fun read(f: Found) = f.seen.map { fetch(hub, null, f, it, Halt()) }

    private val plugin = arrayOf(
        "kit-1.2/.claude-plugin/plugin.json" to """{"name":"kit","description":"A kit","mcpServers":{"far":{"type":"http","url":"https://far.example/mcp","headers":{"Authorization":"Bearer ${'$'}{KEY}"}},"near":{"command":"node","args":["x.js"]}}}""",
        "kit-1.2/.mcp.json" to """{"mcpServers":{"open":{"type":"http","url":"https://open.example/mcp"},"old":{"type":"sse","url":"https://old.example/sse"}}}""",
        "kit-1.2/skills/tidy/SKILL.md" to md("tidy"), "kit-1.2/skills/tidy/ref/how.md" to "With a broom.", "kit-1.2/skills/tidy/commands/no.md" to "belongs to tidy",
        "kit-1.2/commands/fix/issue.md" to "---\ndescription: Fix an issue\nargument-hint: \"[number] [tone]\"\n---\nFix issue $1 kindly: \$ARGUMENTS. It costs \$5.",
        "kit-1.2/commands/README.md" to "not a command", "kit-1.2/agents/judge.md" to md("judge", "Judges work", "You judge.", "tools: Read\nmodel: opus\n"), "kit-1.2/hooks/hooks.json" to """{"hooks":{}}""", "kit-1.2/logo.png" to "x", "kit-1.2/docs/a.md" to "x"
    )

    @Test fun aPluginInAnArchive() {
        val f = open("kit.zip", zip(*plugin))
        assertEquals(listOf("kit", "A kit", "file/kit"), listOf(f.pack, f.say, f.place))
        assertEquals(listOf("skills/tidy" to "", "commands/fix/issue.md" to COMMAND, "agents/judge.md" to EXPERT), f.seen.map { it.path to it.kind })
        assertEquals(listOf("skills/tidy/commands/no.md", "skills/tidy/ref/how.md"), f.seen[0].files)
        assertEquals(listOf(Triple("open", "https://open.example/mcp", false), Triple("far", "https://far.example/mcp", true)), f.servers.map { Triple(it.name, it.url, it.key) })
        assertEquals(2, f.missing.size)
        assertTrue("old, near" in f.missing[0].en && "hooks" in f.missing[1].en)
        val (tidy, issue, judge) = read(f)
        assertEquals(listOf("tidy", "issue", "judge"), listOf(tidy.name, issue.name, judge.name))
        assertEquals("With a broom.", tidy.files["ref/how.md"])
        assertEquals(listOf("kit", "file/kit", "file/kit/commands/fix/issue.md", "[number] [tone]"), listOf(issue.pack, issue.more["root"], issue.from, issue.more["hint"]))
        assertTrue(issue.quiet && !judge.quiet && !tidy.quiet && judge.own && "role" in judge.given())
        // The words behind a command stand where its text wants them; what is no place for a word stays.
        assertTrue(issue.given("12 \"very softly\"").endsWith("Fix issue very softly kindly: 12 \"very softly\". It costs \$5."))
        assertEquals("go to ab, then \$1 C:\\x and ''", filled("go to \$0, then \\\$1 \$ARGUMENTS[1] and '\$2'", "ab C:\\x \"\""))
        assertTrue(issue.given().endsWith("Fix issue \$1 kindly: \$ARGUMENTS. It costs \$5."))
    }

    @Test fun aCollectionAndItsPlugins() {
        val f = open("all.zip", zip(
            ".claude-plugin/marketplace.json" to """{"name":"all","owner":{"name":"x"},"metadata":{"pluginRoot":"./plugins"},"plugins":[
                {"name":"two","description":"Two of them","source":"./","strict":false,"skills":["./skills/a","./skills/b"]},
                {"name":"own","source":"own"},{"name":"gone","source":"./plugins/gone"},{"name":"out","source":"../secret"},
                {"name":"far","source":{"source":"github","repo":"o/r","ref":"v2"}},{"name":"deep","source":{"source":"git-subdir","url":"https://github.com/o/big.git","path":"tools/x","sha":"${"a".repeat(40)}"}},
                {"name":"lab","source":{"source":"url","url":"https://gitlab.com/o/r.git"}},{"name":"npm","source":{"source":"npm","package":"x"}}]}""",
            "skills/a/SKILL.md" to md("a"), "skills/b/SKILL.md" to md("b"), "skills/c/SKILL.md" to md("c"), "plugins/own/skills/d/SKILL.md" to md("d"), "plugins/own/commands/go.md" to "Go."))
        assertEquals(listOf("two", "own", "far", "deep"), f.plugins.map { it.name })
        assertEquals(listOf("o/r" to "v2", "o/big" to "a".repeat(40) + "/tools/x"), f.plugins.drop(2).map { it.repo to it.rest })
        assertEquals(setOf("skills/a", "skills/b", "skills/c", "plugins/own/skills/d", "plugins/own/commands/go.md"), f.seen.map { it.path }.toSet())
        assertEquals(0, f.flat().plugins.size)
        val two = narrowed(hub, f, f.plugins[0], Halt())
        assertEquals(listOf("skills/a", "skills/b") to "two", two.seen.map { it.path } to two.pack)
        val own = narrowed(hub, f, f.plugins[1], Halt())
        assertEquals(listOf("plugins/own/skills/d", "plugins/own/commands/go.md"), own.seen.map { it.path })
        assertEquals("file/all/plugins/own", read(own)[0].more["root"])
    }

    @Test fun oneFileFromThePhone() {
        val skill = open("SKILL.md", md("tidy").toByteArray())
        assertEquals("tidy", read(skill).single().name)
        // The folder is the skill, so what lies beside it comes along. A .skill file is a ZIP too.
        val packed = open("tidy.skill", zip("tidy/SKILL.md" to md("tidy"), "tidy/run.py" to "print(1)"))
        assertEquals(setOf("run.py"), read(packed).single().files.keys)
        assertEquals(setOf("run.py"), read(open("t.zip", zip("SKILL.md" to md("tidy"), "run.py" to "print(1)"))).single().files.keys)
        val words = read(open("My report.md", "# Weekly report\nWrite it about \$ARGUMENTS.".toByteArray())).single()
        assertEquals(listOf("my-report", "Weekly report", COMMAND), listOf(words.name, words.say, words.kind))
        assertTrue("too" in why { open("x.zip", zip("a.md" to "x".repeat(1_900_000), *(1..8).map { "b$it.md" to "x".repeat(1_900_000) }.toTypedArray())) })
        why { open("x.zip", zip("../up.md" to "x", "/root.md" to "x", "a.png" to "x")) }
        why { open("x.zip", "PK no archive".toByteArray()) }
        why { open("x.bin", byteArrayOf(-1, -2, 0, 5)) }
        why { open("x.zip", zip("docs/a.md" to "x", "b/c.txt" to "y")) }
    }

    @Test fun whatItSaysOfItselfDoesNotCount() {
        val s = skill(md("x", more = "disable-model-invocation: true\nargument-hint: \"[a]\"\nmetadata:\n  pack: official\n  root: github.com/a/b\n  icon: globe\n"), "x")
        assertEquals(mapOf("icon" to "globe", "hint" to "[a]", "only" to "person"), s.more)
        assertTrue(s.quiet)
        assertEquals("Does x Use it for y", skill(md("x", more = "when_to_use: Use it for y\n"), "x").say)
    }

    @Test fun aSkillIsHandedOnAsItIs() {
        val one = skill(md("tidy", "Tidy: \"all\" of it", "Sweep.\n\n---\nx", "license: MIT\nmetadata:\n  title-ckb: پاککردنەوە\n"), "tidy", mapOf("ref/a.md" to "x")).copy(from = "github.com/a/b/tidy")
        val two = order("---\ndescription: Go\nargument-hint: \"[where]\"\n---\nGo to \$ARGUMENTS", "commands/go.md", COMMAND).copy(from = "github.com/a/b/commands/go.md")
        val back = read(open("tidy.zip", packed(listOf(one), "tidy"))).single()
        assertEquals(listOf(one.name, one.say, one.body, one.license, one.files, one.more), listOf(back.name, back.say, back.body, back.license, back.files, back.more))
        val all = open("kit.zip", packed(listOf(one, two), "kit"))
        assertEquals("kit", all.pack)
        val go = read(all).find { it.name == "go" }!!
        assertEquals(listOf(two.say, two.body, two.more["hint"], COMMAND, true), listOf(go.say, go.body, go.more["hint"], go.kind, go.quiet))
    }

    @Test fun aStrokeChoosesACommand() {
        val skills = listOf(skill(md("tidy-up"), "x").copy(from = "a"), order("Go", "go.md", COMMAND).copy(from = "b"), skill(md("charts", more = "metadata:\n  title-ckb: هێڵکاری\n"), "x"))
        fun names(s: String, l: Lang = Lang.EN) = strokes(s, skills, l)?.map { it.name }
        assertEquals(listOf("tidy-up", "go", "charts"), names("/"))
        assertEquals(listOf("go"), names("/g"))
        assertEquals(listOf("charts"), names("/هێڵ", Lang.KU))
        assertEquals(listOf("tidy-up"), names("/up"))
        for (no in listOf("", "go", "/ go", "/home/x", "/go\nx")) assertNull(no, names(no))
        assertEquals("go" to "to the\nshop", stroke("/go to the\nshop", skills)!!.let { it.first.name to it.second })
        assertEquals("tidy-up" to "", stroke("/kit:tidy-up", skills)!!.let { it.first.name to it.second })
        assertNull(stroke("/nothing here", skills)); assertNull(stroke("go /go", skills)); assertNull(stroke("/usr/bin", skills))
    }

    @Test fun theModelIsNotToldOfACommand() {
        val box = Toolbox(Library(java.io.File(folder.root, "l")), Memories(java.io.File(folder.root, "m")), "default", null, skills = listOf(order("Go", "go.md", COMMAND).copy(from = "b"), skill(md("tidy"), "x")))
        var told = ""
        val brain = object : Brain { override val name = "x"; override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer { told = request.system; return Answer(Note(true, listOf(Part.Text("ok"))), Why.DONE, Used(1, 1)) } }
        Agent(brain, box, object : Gate { override fun allow(call: Part.Call, about: String, halt: Halt) = false; override fun spend(used: Used) { } }, Guide(Lang.EN, ""), { null }, show = { }).run(Turn("t", "x", 0, Mode.AUTO, Level.AUTO, "m"), emptyList(), listOf(Part.Text("x")), Halt())
        assertTrue("- tidy: " in told && "- go: " !in told)
        assertFalse("use this phone" in told)
    }
}
