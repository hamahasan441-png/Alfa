package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * The sample shown before a model is connected. Its words are written here, not by
 * a model, and every turn it answers is labelled. The engine, the tools, the file it
 * writes and the undo button are the real ones.
 */
internal class Demo(private val l: Lang, private val pace: Long = 18) : Brain {
    override val name = ""

    private val file = l.of("نموونە/بەخێربێیت.md", "sample/welcome.md")
    private val steps = if (l == Lang.KU) listOf("فایلەکان ببینە", "فایلێکی نوێ بنووسە", "دووبارە بیخوێنەوە") else listOf("Look at the files", "Write a new file", "Read it again")
    private val text = l.of(
        "# بەخێربێیت بۆ ئەلفا\n\nئەم فایلە لە نموونەکەدا دروست کرا.\n\n- هەر چاتێک جیایە و لەسەر مۆبایلەکەت دەمێنێتەوە.\n- هەر پرۆژەیەک فایل و بیرگەی خۆی هەیە.\n",
        "# Welcome to Alfa\n\nThis file was made by the sample.\n\n- Each chat is separate and stays on your phone.\n- Each project has its own files and memory.\n"
    )

    override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
        val done = request.notes.sumOf { n -> n.parts.count { it is Part.Result } }
        fun say(words: String, kind: (String) -> Heard = { Heard.Word(it) }) { for (w in words.split(Regex("(?<=\\s)"))) { hear(kind(w)); halt.sleep(pace) } }
        fun use(vararg calls: Part.Call, before: String = ""): Answer {
            if (before.isNotEmpty()) say(before)
            calls.forEach { hear(Heard.Calling(it.name)) }
            halt.sleep(pace * 20)
            return Answer(Note(true, (if (before.isEmpty()) emptyList() else listOf(Part.Text(before))) + calls), Why.TOOLS, Used())
        }
        fun plan(at: Int) = Part.Call("p$at", Toolbox.PLAN.name, JsonObject().apply {
            add("steps", JsonArray().apply { steps.forEachIndexed { i, s -> add(JsonObject().apply { addProperty("text", s); addProperty("state", if (i < at) "done" else if (i == at) "doing" else "waiting") }) } })
        })
        fun args(vararg a: Pair<String, String>) = JsonObject().apply { a.forEach { (k, v) -> addProperty(k, v) } }
        if (Toolbox.VERDICT in request.tools) return use(Part.Call("v", Toolbox.VERDICT.name, JsonObject().apply {
            addProperty("ok", true)
            addProperty("say", l.of("نموونەی پشکنین: لێرەدا پشکنەرێکی جیا فایلەکان دەخوێنێتەوە و لەگەڵ داواکەت بەراوردیان دەکات.", "A sample check: here a separate checker reads the files and compares them with your request."))
        }))
        if (Toolbox.WRITE !in request.tools) {
            val words = l.of("ئەمە وەڵامێکی نموونەیە. کاتێک مۆدێلێک ببەستیتەوە، لێرەدا وەڵامی ڕاستەقینە دەبینیت.", "This is a sample answer. Once you connect a model, real answers appear here.")
            say(words)
            return Answer(Note(true, listOf(Part.Text(words))), Why.DONE, Used())
        }
        return when (done) {
            0 -> {
                say(l.of("سەرەتا دەبینم چی لە پرۆژەکەدا هەیە، پاشان فایلێکی بچووک دەنووسم و دەیپشکنم.", "First I will see what the project holds, then write a small file and check it.")) { Heard.Thinking(it) }
                use(plan(0), Part.Call("a", Toolbox.LIST.name, JsonObject()))
            }
            2 -> use(plan(1), Part.Call("b", Toolbox.WRITE.name, args("path" to file, "text" to text)), before = l.of("فایلێک لە پرۆژەکەتدا دەنووسم.\n", "I will write a file in your project.\n"))
            4 -> use(plan(2), Part.Call("c", Toolbox.READ.name, args("path" to file)))
            6 -> use(plan(3))
            else -> {
                val words = l.of(
                    "ئەمە **نموونەیەکە**، هیچ مۆدێلێک نەینووسیوە. بەڵام کارەکان ڕاستەقینەن:\n\n1. لیستی فایلەکانم بینی.\n2. فایلی `$file` دروست کرا.\n3. دووبارە خوێندمەوە و هەمان دەق بوو.\n\nلە خوارەوە دەتوانیت گۆڕانکارییەکە ببینیت یان بیگەڕێنیتەوە. بۆ وەڵامی ڕاستەقینە مۆدێلێک ببەستەوە.",
                    "This is a **sample**; no model wrote it. The work is real, though:\n\n1. I listed the project's files.\n2. The file `$file` was created.\n3. I read it again and the text matched.\n\nBelow you can look at the change or undo it. Connect a model to get real answers."
                )
                say(words)
                Answer(Note(true, listOf(Part.Text(words))), Why.DONE, Used())
            }
        }
    }
}
