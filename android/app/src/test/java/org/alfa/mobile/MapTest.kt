package org.alfa.mobile

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MapTest {
    @get:Rule val folder = TemporaryFolder()
    private fun marks(path: String, text: String) = sight(path, text, emptySet()).marks.map { "${it.line}:${it.deep}:${it.say}" }

    @Test fun findsWhatCodeDefines() {
        assertEquals(listOf("1:0:class A(Base)", "2:1:def f(self, x)", "4:1:async def g(self)", "7:0:def top()"), marks("a.py", "class A(Base):\n    def f(self, x):\n        return x\n    async def g(self):\n        pass\n# def no():\ndef top():\n    x = 1\n"))
        assertEquals(listOf("1:0:export function go(a, b)", "4:0:const add = (x, y) =>", "5:0:class Cart", "6:1:total()", "7:1:async load(url)"),
            marks("a.js", "export function go(a, b) {\n  if (a) { b() }\n}\nconst add = (x, y) => x + y\nclass Cart {\n  total() { return 1 }\n  async load(url) {\n    for (const a of b) { }\n  }\n}\n"))
        assertEquals(listOf("1:0:interface P", "2:0:export type Id", "3:0:export const f = (a: string): number =>"), marks("a.ts", "interface P { x: number }\nexport type Id = string\nexport const f = (a: string): number => {\n}").map { it.replace(" { x: number }", "").replace(" = string", "") })
        assertEquals(listOf("1:0:internal class A(val x: Int)", "2:1:override fun f(): Int = 1", "4:0:data class B(val y: Int)"), marks("a.kt", "internal class A(val x: Int) {\n    override fun f(): Int = 1\n}\ndata class B(val y: Int)\nval x = 3\n"))
        assertEquals(listOf("1:0:public class M", "2:1:public static void main(String[] a)"), marks("M.java", "public class M {\n    public static void main(String[] a) {\n        return f(a);\n        if (x) {\n    }\n}"))
        assertEquals(listOf("1:0:func (s *S) Run(x int) error", "2:0:type S struct"), marks("a.go", "func (s *S) Run(x int) error {\ntype S struct {"))
        assertEquals(listOf("1:0:CREATE TABLE users ("), marks("a.sql", "CREATE TABLE users (\n id int);\nselect 1;"))
        assertEquals(listOf("1:0:Title", "3:1:ناو"), marks("a.md", "# Title\n\n## ناو\n```\n# not one\n```"))
        assertEquals(listOf("1:0:title سڵاو", "2:0:form #login"), marks("a.html", "<title>سڵاو</title>\n<form id=\"login\">"))
        assertEquals(emptyList<String>(), marks("a.csv", "def f():\n1"))
        assertEquals(emptyList<String>(), marks("min.js", "function a(){}".repeat(100)))
    }

    @Test fun knowsWhatAFileUses() {
        val all = setOf("main.py", "shop/cart.py", "shop/__init__.py", "shop/price.py", "web/app.js", "web/lib/x.js", "web/index.html", "web/a.css")
        fun uses(path: String, text: String) = sight(path, text, all).uses
        assertEquals(setOf("shop/cart.py", "shop/__init__.py"), uses("main.py", "from shop.cart import Cart\nimport shop, json\n"))
        assertEquals(setOf("shop/price.py"), uses("shop/cart.py", "from .price import tax"))
        assertEquals(setOf("web/lib/x.js"), uses("web/app.js", "import { a } from './lib/x.js'\nconst y = require(\"./none\")"))
        assertEquals(setOf("web/app.js", "web/a.css"), uses("web/index.html", "<script src=\"app.js\"></script><link href=\"a.css?v=2\"><a href=\"https://x.org/app.js\">"))
        assertEquals(emptySet<String>(), uses("web/app.js", "import a from '../../../etc/passwd'"))
    }

    @Test fun staysShortAndSaysSo() {
        val lib = ProjectStore(folder.newFolder("p")).let { it.library(it.state().active) }
        fun map(path: String = "") = Toolbox(lib, null, "default", null).run(Part.Call("1", "project_map", JsonParser.parseString("""{"path":"$path"}""").asJsonObject))
        assertTrue(map().error)
        for (i in 1..30) lib.put("m$i/part$i.py", "from core.base import go\n" + (1..40).joinToString("") { "def name_of_function_$it(first, second):\n    pass\n" })
        lib.put("core/base.py", "def go():\n    pass\n")
        val o = map()
        assertTrue(o.text, o.text.length < 14_300 && "Shortened" in o.text && "core/base.py  (2 lines, used by 30)" in o.text && "uses core/base.py" in o.text)
        map("m3").let { assertTrue("40 functions whole", "name_of_function_40" in it.text && "m4/" !in it.text && "Shortened" !in it.text) }
        assertTrue(map("nothing").error)
        // Long lines and deep nesting of brackets do not hold it up.
        val from = System.nanoTime()
        for (end in listOf("js", "ts", "java", "cpp", "kt", "py", "html", "php")) sight("x.$end", (listOf("(".repeat(390), "a ".repeat(195), "public static ".repeat(28), "const a = (" + "a,".repeat(180), "  get set static ".repeat(20), "<a ".repeat(130)).joinToString("\n") + "\n").repeat(40), emptySet())
        assertTrue("${(System.nanoTime() - from) / 1_000_000} ms", System.nanoTime() - from < 5_000_000_000)
    }

    @Test fun aPhoneModelIsNotBurdenedWithIt() {
        val lib = ProjectStore(folder.newFolder("q")).let { it.library(it.state().active) }
        assertTrue(Toolbox.MAP in Toolbox(lib, null, "default", null).tools(false))
        assertFalse(Toolbox.MAP in Toolbox(lib, null, "default", null, blind = true).tools(true))
    }
}
