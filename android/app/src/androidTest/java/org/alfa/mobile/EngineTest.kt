package org.alfa.mobile

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

/** The real engine in the phone's own WebView. Nothing here is played by a stand-in. */
class EngineTest {
    private val engine = Engine(InstrumentationRegistry.getInstrumentation().targetContext)
    private fun go(language: Language, code: String? = null, path: String = "", files: Map<String, String> = emptyMap(), input: String = "", seconds: Int = 90) =
        engine.run(Program(language, code, path, files, input, seconds = seconds), Halt()).also { assertEquals(it.out, "", it.trouble) }

    @Test fun pythonRunsWithFilesAndInput() {
        val e = go(Language.PYTHON, "import helper, sys\nprint('سڵاو', helper.twice(21), input('name? '))\nopen('made.txt', 'w').write('kept')", files = mapOf("helper.py" to "def twice(n): return n * 2"), input = "Ali\n")
        assertEquals("سڵاو 42 Ali", e.out.replace("name? ", "").trim())
        assertEquals(0, e.code)
        assertEquals(mapOf("made.txt" to "kept"), e.files)
    }

    @Test fun pythonErrorNamesTheLine() {
        val e = go(Language.PYTHON, path = "a/b.py", files = mapOf("a/b.py" to "def f():\n    return 1 / 0\nf()\n"))
        assertEquals(1, e.code)
        assertTrue(e.out, "File \"a/b.py\", line 2" in e.out && "ZeroDivisionError" in e.out && "/alfa/" !in e.out)
    }

    @Test fun pytestFindsTheFailure() {
        val files = mapOf("m.py" to "def add(a, b): return a + b", "test_m.py" to "from m import add\ndef test_good(): assert add(1, 2) == 3\ndef test_bad(): assert add(1, 2) == 4")
        val e = go(Language.PYTHON, "import pytest\nraise SystemExit(pytest.main(['-q']))", files = files)
        assertEquals(1, e.code)
        assertTrue(e.out, "1 failed, 1 passed" in e.out)
        assertEquals(emptyMap<String, String>(), e.files)
    }

    @Test fun librariesCountAndDraw() {
        val e = go(Language.PYTHON, "import numpy as np, pandas as pd\nimport matplotlib.pyplot as plt\nprint(pd.DataFrame({'a': np.arange(5)}).a.sum())\nplt.plot([1, 3, 2]); plt.show()", seconds = 180)
        assertEquals("10", e.out.trim())
        assertEquals(1, e.pictures.size)
        assertEquals(0xFF.toByte(), e.pictures[0][0])
    }

    @Test fun javascriptRunsItsTests() {
        val e = go(Language.JAVASCRIPT, path = "t.test.js", files = mapOf("lib.js" to "export const f = (x) => x + 1", "t.test.js" to "import test from 'node:test'\nimport assert from 'node:assert/strict'\nimport { f } from './lib.js'\ntest('good', () => assert.equal(f(1), 2))\ntest('bad', () => assert.equal(f(1), 3))"))
        assertEquals(1, e.code)
        assertTrue(e.out, "pass 1, fail 1" in e.out)
    }

    @Test fun typescriptLosesItsTypes() {
        val e = go(Language.TYPESCRIPT, path = "a.ts", files = mapOf("a.ts" to "enum E { A = 3 }\nimport { g, type P } from './b'\nconst p: P = { x: 1 }\nconsole.log(g(p), E.A)", "b.ts" to "export interface P { x: number }\nexport const g = (p: P): number => p.x"))
        assertEquals("1 3", e.out.trim())
    }

    @Test fun nothingReachesTheNetworkOrTheApp() {
        val e = go(Language.JAVASCRIPT, "for (const u of ['https://example.com/', 'file:///data/data/org.alfa.mobile/', 'content://x/']) { try { await import(u + 'x.js'); console.log('OPEN ' + u) } catch { console.log('shut') } }\ntry { await fetch('https://example.com'); console.log('OPEN') } catch { console.log('shut') }")
        assertEquals("shut\nshut\nshut\nshut", e.out.trim())
        val p = go(Language.PYTHON, "from js import fetch\ntry:\n    r = await fetch('https://example.com')\n    print('OPEN')\nexcept Exception: print('shut')")
        assertEquals("shut", p.out.trim())
    }

    @Test fun anEndlessProgramIsStopped() {
        val e = go(Language.JAVASCRIPT, "console.log('begun'); while (true) {}", seconds = 2)
        assertTrue(e.late)
        assertEquals("begun", e.out.trim())
        val halt = Halt()
        val seen = AtomicReference<Throwable>()
        val t = Thread { try { engine.run(Program(Language.PYTHON, "print('x')\nwhile True: pass"), halt) { halt.stop() } } catch (e: Throwable) { seen.set(e) } }
        t.start(); t.join(90_000)
        assertTrue("${seen.get()}", seen.get() is Stopped)
        assertEquals("2", go(Language.JAVASCRIPT, "console.log(1 + 1)").out.trim())
    }

    @Test fun aPageIsTriedOut() {
        val files = mapOf(
            "index.html" to "<!doctype html><title>List</title><link rel=stylesheet href=s.css><input id=name><button id=add>Add</button><ul></ul><script src=app.js></script>",
            "s.css" to "body { background: #006b5c }", "app.js" to "document.querySelector('#add').onclick = () => { const l = document.createElement('li'); l.textContent = document.querySelector('#name').value; document.querySelector('ul').append(l) }"
        )
        val good = go(Language.PAGE, "await type('#name', 'milk'); await click('#add'); return $$('li').map((x) => x.textContent)", "index.html", files)
        assertEquals(good.out, 0, good.code)
        assertTrue(good.out, "The steps gave: [\"milk\"]" in good.out && "Title: List" in good.out)
        val shot = android.graphics.BitmapFactory.decodeByteArray(good.pictures.single(), 0, good.pictures.single().size)
        val dot = shot.getPixel(shot.width / 2, shot.height - 20)
        assertTrue("The picture is empty: ${Integer.toHexString(dot)}", android.graphics.Color.green(dot) in 90..125 && android.graphics.Color.red(dot) < 30)
        val bad = go(Language.PAGE, null, "index.html", mapOf("index.html" to "<h1>Hi</h1>\n<script>foo()</script><img src=https://example.com/a.png>"))
        assertEquals(1, bad.code)
        assertTrue(bad.out, "foo is not defined (index.html:2)" in bad.out && "https://example.com/a.png" in bad.out)
    }

    @Test fun aHangingPageEndsAndTheNextOneOpens() {
        assertTrue(go(Language.PAGE, null, "a.html", mapOf("a.html" to "<script>setTimeout(() => { while (true) {} }, 200)</script>"), seconds = 4).late)
        val next = go(Language.PAGE, null, "b.html", mapOf("b.html" to "<p>fine"))
        assertTrue(next.out, "fine" in next.out)
    }

    /** Words are played here, but every condition is a real program and a real page. */
    @Test fun aGoalIsProvenByRealPrograms() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val root = java.io.File(app.cacheDir, "goal-${java.util.UUID.randomUUID()}").also { check(it.mkdirs()) }
        try {
            val files = ProjectStore(root).let { it.library(it.state().active) }
            fun text(s: String) = com.google.gson.Gson().toJson(s)
            val proofs = calls("set_proofs", """{"proofs":[
                {"text":"Python adds","language":"python","code":${text("from calc import add\nassert add(2, 3) == 5")}},
                {"text":"The page counts","language":"page","path":"index.html","code":${text("await click('#more'); if (text('#n') !== '1') throw new Error('it shows ' + text('#n'))")}}]}""")
            fun write(path: String, s: String) = calls("write_file", """{"path":"$path","text":${text(s)}}""")
            fun page(by: Int) = "<button id=more onclick='n.textContent = +n.textContent + $by'>+</button><p id=n>0</p>"
            val look = calls("run_code", """{"path":"calc.py"}""")
            val yes = calls("verdict", """{"ok":true,"say":"right"}""")
            val brain = Cast("plan" to listOf(proofs, says("plan")), "check" to listOf(look, look, yes, yes),
                "work" to listOf(write("calc.py", "def add(a, b): return a + b"), write("index.html", page(2)), says("first"), write("index.html", page(1)), says("second")), "end" to listOf(says("Ready")))
            val gate = object : Gate { override fun allow(call: Part.Call, about: String, halt: Halt) = true; override fun spend(used: Used) {} }
            val t = Agent(brain, Toolbox(files, Memories(java.io.File(root, "memory")), "default", null, null, engine), gate, Guide(Lang.EN, ""), { null }) {}
                .run(Turn("t", "go", 0, Mode.GOAL, Level.AUTO, "test/model"), emptyList(), listOf(Part.Text("go")), Halt())
            assertEquals(t.trouble?.say, End.DONE, t.end)
            assertEquals(listOf(Block.Round(1, 1, 2), Block.Round(2, 2, 2)), t.blocks.filterIsInstance<Block.Round>())
            assertEquals(true, t.tried)
            assertTrue(brain.seen.joinToString("\n"), brain.seen.any { it.first == "plan" && "No module named 'calc'" in it.second } && brain.seen.any { it.first == "work" && "it shows 2" in it.second })
        } finally { root.deleteRecursively() }
    }

    /** Every task of the trial fails as it is given and passes once it is solved, so a mark means something. */
    @Test fun theTasksOfTheTrialCanBeSolvedAndOnlyThen() {
        val i = InstrumentationRegistry.getInstrumentation()
        val all = tasks(i.targetContext.assets.open("exam/tasks.json").use { it.readBytes().decodeToString() })
        val answers = com.google.gson.JsonParser.parseString(i.context.assets.open("exam-answers.json").use { it.readBytes().decodeToString() }).asJsonObject
        assertEquals(all.map { it.id }.toSet(), answers.keySet())
        for (t in all) {
            val solved = t.files + answers.getAsJsonObject(t.id).entrySet().associate { it.key to it.value.asString }
            if (t.path.isEmpty() || t.path in t.files) assertNotEquals("${t.id} as given", 0, go(t.language, t.code, t.path, t.files).code)
            go(t.language, t.code, t.path, solved).let { assertEquals("${t.id} solved: ${it.out}", 0, it.code) }
        }
    }
}
