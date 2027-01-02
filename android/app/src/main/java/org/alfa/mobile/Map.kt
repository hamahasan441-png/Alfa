package org.alfa.mobile

/** Something that a file defines: a function, a class, a table, a heading. deep: how far it stands inside something else. */
internal class Landmark(val line: Int, val deep: Int, val say: String)
/** uses: files of the same project that it names. */
internal class Sight(val path: String, val lines: Int, val marks: List<Landmark>, val uses: Set<String>)

private val PY = Regex("""^(\s*)((?:async\s+)?def\s+\w+.*|class\s+\w+.*)""")
private val JS = Regex("""^(\s*)((?:export\s+)?(?:default\s+)?(?:abstract\s+)?(?:async\s+)?(?:function\b\*?\s*\w*|class\s+\w+|interface\s+\w+|enum\s+\w+|type\s+\w+\s*=|(?:const|let|var)\s+\w+\s*=\s*(?:async\s*)?(?:function\b|\([^()]*\)\s*(?::[^=]+)?=>|\w+\s*=>)).*)""")
private val JS_PART = Regex("""^(\s{2,8})((?:(?:public|private|protected|static|async|get|set|readonly)\s+)*(?!(?:if|for|while|switch|catch|return|function|with|else|do|new|await|super)\b)[#\w$]+\s*\([^()]*\)\s*(?::\s*[^{]+)?\{.*)""")
private val BRACES = Regex("""^(\s*)((?:@\w+\s+)*(?:(?:public|private|protected|internal|open|override|abstract|sealed|data|inline|suspend|operator|static|final|export|pub(?:\([^)]*\))?|async|unsafe|virtual|partial|readonly|companion|tailrec|infix|external|const|fileprivate|mutating)\s+)*(?:fun|func|fn|class|interface|object|enum|struct|trait|impl|record|protocol|extension|namespace|module|mod|type)\b\s*[^\s={(;].*|func\s*\([^()]*\)\s*\w.*)""")
private val CALLED = Regex("""^(\s*)((?:(?:public|private|protected|static|final|abstract|synchronized|virtual|inline|const|unsigned|extern|override|async)\s+)*(?!(?:return|else|new|throw|if|for|while|switch|delete|goto|case|using)\b)[\w:<>,\[\]*&?]+\s+[*&]?[\w:~]+\s*\([^;{}]*\)\s*(?:const\s*)?(?:throws [\w, .]+)?\{?\s*)$""")
private val RUBY = Regex("""^(\s*)((?:def|class|module)\s+\S.*)""")
private val SHELL = Regex("""^(\s*)((?:function\s+)?[\w-]+\s*\(\)\s*\{?.*)""")
private val SQL = Regex("""(?i)^(\s*)(create\s+(?:or\s+replace\s+)?(?:temp(?:orary)?\s+|unique\s+)?(?:table|view|index|function|trigger|procedure|type)\b.*)""")
private val HEAD = Regex("""^(#{1,4})\s+(.+)""")
private val PAGE_PART = Regex("""(?i)<(title|h[1-3]|form|section|main|nav|script|dialog|template)\b([^>]*)>([^<]{0,80})""")
/** What another file is named by: a path in quotes, or the module of an import. */
private val NAMED = Regex("""(?:from|import|require|include|src|href|url|load|open)\b[^"'\n]{0,40}["']([^"'\n]{1,200})["']""")
private val MODULE = Regex("""(?m)^\s*(?:from\s+([.\w]+)\s+import\b|import\s+([.\w]+(?:\s*,\s*[.\w]+)*))""")

internal fun sight(path: String, text: String, all: Set<String>): Sight {
    val ending = path.substringAfterLast('.', "").lowercase()
    val lines = text.split('\n')
    val marks = mutableListOf<Landmark>()
    var fence = false
    val rules = when (ending) {
        "py" -> listOf(PY)
        "js", "mjs", "cjs", "jsx", "ts", "mts", "cts", "tsx", "vue", "svelte" -> listOf(JS, JS_PART)
        "kt", "kts", "swift", "go", "rs", "scala" -> listOf(BRACES)
        "java", "cs", "c", "h", "cc", "cpp", "hpp", "m", "dart", "php" -> listOf(BRACES, CALLED, JS)
        "rb" -> listOf(RUBY)
        "sh", "bash" -> listOf(SHELL)
        "sql" -> listOf(SQL)
        else -> emptyList()
    }
    val step = lines.firstOrNull { it.startsWith("  ") || it.startsWith("\t") }?.takeWhile { it.isWhitespace() }?.replace("\t", "    ")?.length?.coerceIn(2, 8) ?: 4
    for ((i, raw) in lines.withIndex()) {
        // A line that long was made by a machine.
        if (raw.length > 400 || marks.size >= 400) continue
        val line = raw.trimEnd()
        when (ending) {
            "md" -> { if (line.startsWith("```")) fence = !fence; if (!fence) HEAD.find(line)?.let { marks += Landmark(i + 1, it.groupValues[1].length - 1, it.groupValues[2]) } }
            "html", "htm" -> PAGE_PART.find(line)?.let { m ->
                val name = Regex("""(?:id|src|name)\s*=\s*["']?([^"'\s>]+)""").find(m.groupValues[2])?.groupValues?.get(1)
                val say = listOfNotNull(name?.let { "#$it" }, m.groupValues[3].trim().takeIf { it.isNotEmpty() && !m.groupValues[1].equals("script", true) }).joinToString(" ")
                if (say.isNotEmpty()) marks += Landmark(i + 1, 0, "${m.groupValues[1].lowercase()} $say")
            }
            else -> {
                val t = line.trimStart()
                if (rules.isEmpty() || t.isEmpty() || t.startsWith("//") || t.startsWith("*") || t.startsWith("/*") || t.startsWith("#") && ending !in setOf("js", "ts")) continue
                rules.firstNotNullOfOrNull { it.find(line) }?.let { m ->
                    val deep = m.groupValues[1].replace("\t", "    ").length / step
                    if (deep <= 2) marks += Landmark(i + 1, deep, m.groupValues[2].substringBefore(" //").let { s -> if (ending == "py" || ending == "sql") s else Regex("""^.*?=>|^.*?(?=\s*\{)""").find(s)?.value ?: s }.trim().trimEnd(':', '=', ' ').take(140))
                }
            }
        }
    }
    return Sight(path, if (text.endsWith("\n")) lines.size - 1 else lines.size, marks, uses(path, ending, text, all))
}

private fun uses(path: String, ending: String, text: String, all: Set<String>): Set<String> {
    val folder = path.substringBeforeLast('/', "")
    val found = linkedSetOf<String>()
    fun tidy(p: String): String? { val out = mutableListOf<String>(); for (s in p.split('/')) when (s) { "", "." -> {}; ".." -> if (out.isEmpty()) return null else out.removeAt(out.lastIndex); else -> out += s }; return out.joinToString("/") }
    fun take(base: String?) { for (end in listOf("", ".py", "/__init__.py", ".js", ".ts", ".tsx", ".jsx", ".mjs", "/index.js", "/index.ts")) if (base != null && base + end in all) { if (base + end != path) found += base + end; return } }
    if (ending == "py") for (m in MODULE.findAll(text.take(200_000))) for (name in m.groupValues[1].ifEmpty { m.groupValues[2] }.split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
        val up = name.takeWhile { it == '.' }.length
        val rest = name.drop(up).replace('.', '/')
        if (up > 0) take(tidy("$folder/" + "../".repeat(up - 1) + rest)) else { take(tidy("$folder/$rest")); take(rest) }
    }
    for (m in NAMED.findAll(text.take(200_000))) { val p = m.groupValues[1].substringBefore('?').substringBefore('#'); if ("://" !in p) take(tidy(if (p.startsWith("/")) p else "$folder/$p")) }
    return found
}

/** The project in short, so that its parts are found without reading all of it. What others use most comes first when there is not room for everything. */
internal fun chart(shelf: Shelf, under: String, room: Int, halt: Halt): Outcome {
    val entries = shelf.entries().filter { under.isEmpty() || it.path == under || it.path.startsWith("$under/") }
    if (entries.isEmpty()) throw Refuse(if (under.isEmpty()) "The project has no files yet." else "There is nothing at $under. Use list_files to see what exists.")
    val all = shelf.entries().mapTo(HashSet()) { it.path }
    var budget = 12_000_000
    val seen = entries.mapNotNull { e ->
        halt.check()
        if (Paper.of(e.path) != null || budget <= 0) return@mapNotNull null
        val text = try { shelf.open(e) } catch (_: java.io.IOException) { return@mapNotNull null }
        budget -= text.length
        sight(e.path, text, all)
    }
    val wanted = HashMap<String, Int>()
    seen.forEach { s -> s.uses.forEach { wanted.merge(it, 1, Int::plus) } }
    fun Sight.head() = "$path  ($lines lines${wanted[path]?.let { ", used by $it" }.orEmpty()})" + if (uses.isEmpty()) "" else "\n  uses ${uses.take(12).joinToString()}" + if (uses.size > 12) " and ${uses.size - 12} more" else ""
    fun Sight.body(most: Int, depth: Int) = marks.filter { it.deep <= depth }.let { m -> m.take(most).joinToString("") { "\n" + "  ".repeat(it.deep + 1) + "${it.line}: ${it.say}" } + if (m.size > most) "\n  … ${m.size - most} more" else "" }
    // Less of each file before fewer files.
    val order = seen.sortedWith(compareByDescending<Sight> { wanted[it.path] ?: 0 }.thenByDescending { it.marks.size }.thenBy { it.path })
    for ((most, depth) in listOf(400 to 2, 60 to 2, 25 to 1, 10 to 0, 0 to 0)) {
        val out = seen.sortedBy { it.path }.joinToString("\n\n") { it.head() + it.body(most, depth) }
        if (out.length <= room) return Outcome("${seen.size} text file(s). The number before each name is its line." + (if (most < 400) " Shortened: ask again with path, a folder or a file, for more." else "") + "\n\n$out", short = "${seen.size}")
    }
    val out = StringBuilder(); var n = 0
    for (s in order) { val one = s.head() + s.body(10, 0); if (out.length + one.length > room) break; out.append("\n\n").append(one); n++ }
    return Outcome("${seen.size} text files, too many for one look. These $n are used most by others or hold most. Ask again with path, one folder, for the rest.$out", short = "$n / ${seen.size}")
}
