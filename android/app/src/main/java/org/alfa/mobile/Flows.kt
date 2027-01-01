package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.util.UUID

internal data class Phase(val title: String, val jobs: List<Job>)

/** A way of working that can be used again: phases one after another, the jobs of a phase side by side. */
internal data class Flow(val id: String, val name: String, val say: String, val phases: List<Phase>, val repo: Boolean = false, val own: Boolean = false)

/** The ways of working that come with Alfa. */
internal fun builtIn(l: Lang): List<Flow> {
    fun read(ku: String, en: String, ask: String) = Job(l.of(ku, en), Sort.READ, ask, ask)
    fun write(ku: String, en: String, ask: String) = Job(l.of(ku, en), Sort.WRITE, ask, ask)
    fun check(ku: String, en: String, ask: String) = Job(l.of(ku, en), Sort.CHECK, ask, ask)
    fun phase(ku: String, en: String, vararg jobs: Job) = Phase(l.of(ku, en), jobs.toList())
    val right = check("ڕاستی", "Correctness", "Compare the files with each part of the request. Is every part done, and done right, also for empty, large and unusual input?")
    val harm = check("زیان", "Side effects", "Find everything that uses what was changed. Does anything that worked before break, or is anything changed that the request did not need?")
    return listOf(
        Flow("bug", l.of("چاککردنی هەڵە", "Fix a bug"), l.of("هۆکارەکە دەدۆزێتەوە، چاکی دەکات و دوو پشکنەر سەیری دەکەن", "Finds the cause, fixes it, and two checkers look at it"), listOf(
            phase("تێگەیشتن", "Understand", read("هۆکار", "Cause", "Follow the code from what the person sees to the first line that is wrong. Name the cause with file and line, and say what proves it. Name other places with the same mistake."),
                read("تاقیکردنەوەکان", "Tests and habits", "Find the tests near this behaviour, how they are written, and the conventions a fix must follow. Say which test would have caught this.")),
            phase("چاککردن", "Fix", write("چاککردن", "Fix", "Fix the cause with the smallest complete change, not only its symptom, and add a test that fails without the fix where the project has tests.")),
            phase("پشکنین", "Check", right, harm)
        )),
        Flow("review", l.of("پێداچوونەوە", "Review"), l.of("چوار خوێنەر پێکەوە بەدوای هەڵەدا دەگەڕێن و هیچ ناگۆڕن", "Four readers look for problems at once and change nothing"), listOf(
            phase("گەڕان", "Look", read("هەڵە", "Bugs", "Look for bugs: wrong results, crashes, lost data, races. For each, give file, line, and the input that shows it."),
                read("پاراستن", "Safety", "Look for ways that input, files or secrets could be misused. For each, give file, line and how it could happen."),
                read("سادەیی", "Simplicity", "Look for repeated or needless code and for what could be much simpler. Give file and line."),
                read("کەموکوڕی", "Gaps", "Look for what is missing: cases not handled, tests not written, words that no longer match the code.")),
            phase("دڵنیابوون", "Confirm", read("دڵنیابوون", "Confirm", "Read the code behind each finding of the earlier helpers. Drop what is not true, join what is the same, and order the rest by how much it matters."))
        )),
        Flow("checks", l.of("چاککردنی پشکنینەکان", "Make the checks pass"), l.of("لۆگی پشکنینە شکستخواردووەکانی GitHub دەخوێنێتەوە و چاکیان دەکات", "Reads the logs of the failed checks on GitHub and repairs them"), listOf(
            phase("تێگەیشتن", "Understand", read("لۆگەکان", "Logs", "Read the failed checks with github_checks. For each, name the first real error, the file and line behind it, and the cause.")),
            phase("چاککردن", "Repair", write("چاککردن", "Repair", "Repair the causes in the code. Never skip, weaken or remove a check or a test to make it pass.")),
            phase("پشکنین", "Check", right.copy(ask = "Read the logs with github_checks and the files. Does the repair remove the cause of every failure, without weakening any check or test?"))
        ), repo = true),
        Flow("research", l.of("لێکۆڵینەوە", "Research"), l.of("چەند لایەنێک پێکەوە دەپشکنێت و دڵنیا دەبێتەوە", "Looks into several sides at once and verifies what it finds"), listOf(
            phase("گەڕان", "Search", read("وەڵامی ڕاستەوخۆ", "Direct answer", "Look for the direct answer in the files, and on the web if you can. Give a source for each statement."),
                read("دژەکان", "Against it", "Look for evidence against the obvious answer, for exceptions and for recent changes. Give a source for each statement."),
                read("پاشخان", "Background", "Collect the background and the numbers that are needed to judge the question. Give a source for each statement.")),
            phase("دڵنیابوون", "Verify", read("دڵنیابوون", "Verify", "Check the most important statements of the earlier helpers against their sources. Say which hold, which do not, and which could not be checked."))
        )),
        Flow("migrate", l.of("گۆڕینی گەورە", "Large change"), l.of("هەموو شوێنەکان دەدۆزێتەوە، هەنگاو بە هەنگاو دەیگۆڕێت", "Finds every place first, then changes step by step"), listOf(
            phase("دۆزینەوە", "Find", read("شوێنەکان", "Places", "Find every place the change touches, also in settings, tests and words. Give a complete list with files and lines."),
                read("مەترسی", "Risks", "Say what could break, what others rely on, and the order in which the change can be made so that nothing is broken half-way.")),
            phase("گۆڕین", "Change", write("گۆڕین", "Change", "Make the whole change in the order the earlier helpers found, in every place on their list.")),
            phase("پشکنین", "Check", check("تەواوی", "Complete", "Search the files for what should be gone or renamed. Is any place left out or half done?"), harm)
        ))
    )
}

/** The workflows a person has saved. */
internal class Flows(private val file: File) {
    fun all(): List<Flow> = synchronized(this) {
        if (!file.isFile) return emptyList()
        runCatching { JsonParser.parseString(file.readText()).asJsonArray.map { it.asJsonObject }.map { o ->
            Flow(o["id"].asString, o["name"].asString, "", o.getAsJsonArray("phases").map { it.asJsonObject }.map { p -> Phase(p["title"].asString, p.getAsJsonArray("jobs").map { job(it.asJsonObject) }) }, own = true)
        } }.getOrDefault(emptyList())
    }
    fun put(flow: Flow) = synchronized(this) { val now = all(); check(now.size < 50 || now.any { it.id == flow.id }); write(now.filter { it.id != flow.id } + flow) }
    fun remove(id: String) = synchronized(this) { write(all().filter { it.id != id }) }
    private fun write(flows: List<Flow>) {
        check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
        replace(file, JsonArray().apply { flows.forEach { f -> add(JsonObject().apply {
            addProperty("id", f.id); addProperty("name", f.name)
            add("phases", JsonArray().apply { f.phases.forEach { p -> add(JsonObject().apply { addProperty("title", p.title); add("jobs", JsonArray().apply { p.jobs.forEach { add(it.encode()) } }) }) } })
        }) } }.toString())
    }
}

/** What a turn's helpers did, as a way of working for other requests. null: there is nothing to save. */
internal fun Turn.asFlow(name: String): Flow? {
    val phases = blocks.filterIsInstance<Block.Team>().map { t ->
        // The general sentence of each job, not the words that were about this one request.
        Phase(t.title, t.members.filter { it.job.role.isNotBlank() }.map { it.job.copy(ask = it.job.role) })
    }.filter { it.jobs.isNotEmpty() }
    // Rounds of the same kind repeat by themselves when a check fails.
    val kept = phases.fold(emptyList<Phase>()) { all, p -> if (all.any { it.jobs.map { j -> j.ask } == p.jobs.map { j -> j.ask } }) all else all + p }.take(8)
    return if (kept.isEmpty()) null else Flow(UUID.randomUUID().toString(), name.trim().take(60), "", kept, own = true)
}
