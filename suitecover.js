/**
 * forge — does this full test run cover THIS change? (A06)
 *
 * The orchestrator asks a medium-risk change for a focused test. A project
 * whose only command is `npm test` answered with its whole suite, which counts
 * as a regression run, so finished work stayed WAITING for a "focused" test
 * that would have been a part of what had just passed.
 *
 * A green suite is not enough by itself: it may hold no test that ever loads
 * the changed file. So a full run counts as focused evidence only when both
 * can be shown:
 *   1. a test file imports the changed file, directly or through others, and
 *   2. the run included that test — its name is in the output, or the script
 *      names it, or the script is a runner's plain default discovery and the
 *      file matches the runner's own pattern.
 * Filters, custom match settings, masked exit codes and unknown arguments
 * leave (2) unproven. What is unproven is said, never assumed.
 */
import path from "node:path"
import { loadBuiltin } from "./lazybuiltin.js"
import { buildCrossGraph } from "./repomap.js"
import { isTestFile } from "./lang.js"

const fs = loadBuiltin("fs")
const posix = (f) => String(f ?? "").replace(/\\/g, "/").replace(/^\.\//, "")
const PROSE = /\.(?:md|markdown|mdx|txt|rst|adoc|png|jpe?g|gif|webp|svg|ico|pdf|csv|tsv|log)$|(?:^|\/)(?:readme|license|changelog|notice)[^/]*$/i

/** Default discovery: [the files a runner finds with no arguments, settings that change it]. */
const RUNNERS = {
  "node --test": [/(?:^|\/)(?:[^/]+[.\-_]test|test-[^/]+|test)\.[cm]?[jt]s$|(?:^|\/)test\/.+\.[cm]?[jt]s$/, null],
  jest: [/(?:^|\/)__tests__\/.+\.[cm]?[jt]sx?$|(?:^|\/)(?:[^/]+\.)?(?:spec|test)\.[cm]?[jt]sx?$/, /testMatch|testRegex|testPathIgnorePatterns|modulePathIgnorePatterns|roots|projects|rootDir/],
  vitest: [/\.(?:test|spec)\.[cm]?[jt]sx?$/, /include|exclude|\bdir\b|projects|workspace/],
  mocha: [/^test\/[^/]+\.[cm]?js$/, /spec|ignore|exclude|extension|grep/],
  pytest: [/(?:^|\/)(?:test_[^/]+|[^/]+_test)\.py$/, /testpaths|python_files|addopts|norecursedirs|collect_ignore/],
  "go test ./...": [/_test\.go$/, null],
}
const SETTINGS = { jest: ["jest.config.js", "jest.config.ts", "jest.config.cjs", "jest.config.mjs", "jest.config.json"], vitest: ["vitest.config.js", "vitest.config.ts", "vitest.config.mjs", "vite.config.js", "vite.config.ts", "vitest.workspace.ts", "vitest.workspace.js"], mocha: [".mocharc.json", ".mocharc.js", ".mocharc.cjs", ".mocharc.yml", ".mocharc.yaml"], pytest: ["pytest.ini", "tox.ini", "setup.cfg", "pyproject.toml", "conftest.py"] }
const FILTER = /(?:^|\s)(?:-t|-g|-k|-m|-o|-x|-f|--(?:grep|fgrep|invert|testNamePattern|testPathPatterns?|test-name-pattern|test-skip-pattern|test-only|test-shard|shard|onlyChanged|changed|related|findRelatedTests|exclude|ignore|deselect|project|selectProjects|filter|config|run|short|lf|last-failed))(?=[\s=]|$)/

const readText = (f) => { try { return fs.readFileSync(f, "utf8") } catch { return "" } }

/** The simple commands a test command comes down to, or null when it cannot be followed. */
export function resolveScript(command, cwd, depth = 0) {
  const text = String(command ?? "").trim()
  if (!text || depth > 3 || /\|\||[;|`\n]|\$\(|(^|[^&])&([^&]|$)/.test(text.replace(/\d?>&\d/g, ""))) return null
  const out = []
  for (let part of text.split("&&").map((s) => s.trim().replace(/\s*\d?>&\d\s*/g, " ").replace(/^(?:(?:cross-env|env|npx|c8|nyc)\s+|[A-Za-z_]\w*=\S*\s+)*/, "").trim())) {
    const pm = /^(?:npm|pnpm|yarn|bun)\s+(?:run\s+)?((?:test|t)(?:[:\w-]*)|[\w:-]+)(?:\s+--)?(?:\s+(.*))?$/.exec(part)
    if (pm && !/^bun\s+test/.test(part)) {
      let scripts = {}
      try { scripts = JSON.parse(readText(path.join(cwd, "package.json"))).scripts ?? {} } catch { return null }
      const script = scripts[pm[1] === "t" ? "test" : pm[1]]
      if (typeof script !== "string") return null
      const inner = resolveScript(`${script} ${pm[2] ?? ""}`, cwd, depth + 1)
      if (!inner) return null
      out.push(...inner)
    } else out.push(part)
  }
  return out
}

/** Does this simple command run `file`? Only a yes that can be shown. */
function runsFile(cmd, file, cwd) {
  const words = cmd.split(/\s+/).map((w) => w.replace(/^['"]|['"]$/g, ""))
  let name = null, rest = []
  if (words[0] === "node") { const t = words.indexOf("--test"); name = t > 0 ? "node --test" : "node"; rest = words.slice(1).filter((_, i) => i + 1 !== t) }
  else if (/^(?:jest|mocha|pytest)$/.test(words[0])) { name = words[0]; rest = words.slice(1) }
  else if (words[0] === "vitest") { name = "vitest"; rest = words.slice(words[1] === "run" ? 2 : 1) }
  else if (/^python[\d.]*$/.test(words[0]) && words[1] === "-m" && words[2] === "pytest") { name = "pytest"; rest = words.slice(3) }
  else if (words[0] === "go" && words[1] === "test") { name = "go test ./..."; rest = words.slice(2); if (!rest.includes("./...")) return false; rest = rest.filter((w) => w !== "./...") }
  if (!name || FILTER.test(` ${rest.join(" ")}`)) return false
  const named = rest.filter((w) => w && !w.startsWith("-")).map(posix)
  if (named.length) {
    return named.some((w) => {
      if (/[*?]/.test(w)) return new RegExp(`^${w.replace(/[.+^${}()|[\]\\]/g, "\\$&").replace(/\*\*\/?/g, "\u0000").replace(/\*/g, "[^/]*").replace(/\?/g, "[^/]").replace(/\u0000/g, "(?:.*/)?")}$`).test(file)
      return w === file || (name !== "node" && file.startsWith(`${w.replace(/\/$/, "")}/`))
    })
  }
  const rule = RUNNERS[name]
  if (!rule || !rule[0].test(file)) return false
  if (rule[1]) {
    for (const f of SETTINGS[name] ?? []) { const s = readText(path.join(cwd, f)); if (s && (/\.(?:[cm]?[jt]s|json|ya?ml|py)$/.test(f) || s.includes(name)) && rule[1].test(s)) return false }
    try { const own = JSON.parse(readText(path.join(cwd, "package.json")) || "{}")[name]; if (own && rule[1].test(JSON.stringify(own))) return false } catch { return false }
  }
  return true
}

/** file → the files that import it. */
function importersOf(g) {
  const importers = new Map()
  for (const e of g.edges ?? []) if (e.kind === "IMPORT") { const l = importers.get(posix(e.to)); if (l) l.push(posix(e.from)); else importers.set(posix(e.to), [posix(e.from)]) }
  return importers
}

/** Languages whose tests see the code beside them without importing it. */
const SAME_PACKAGE = /\.(?:go|java|kt|kts|cs|swift|scala|rs)$/
/** Names that say nothing about a file. */
const GENERIC = new Set(["index", "main", "mod", "__init__", "utils", "util", "lib", "core", "app", "types", "test", "config", "common", "base"])

/** Does this test's text speak of `file`? (A test that starts a program names it, and imports nothing.) */
function mentions(text, file) {
  const base = path.posix.basename(file), stem = base.replace(/\.[^.]+$/, "")
  const word = (w) => new RegExp(`(?:^|[^\\w-])${w.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}(?![\\w-])`).test(text)
  return word(base) || (stem.length > 3 && !GENERIC.has(stem.toLowerCase()) && word(stem))
}

/**
 * Is this focused test about THIS change?
 * { related: true | false | null, tests, why } — false only when the test
 * files the command names are known and none of them loads, sits beside (in a
 * language where that is enough) or speaks of any changed file; null when the
 * command does not show which files it runs.
 */
export function testRelation({ cwd = process.cwd(), command = "", files = [], graph = null } = {}) {
  const unknown = { related: null, tests: [], why: "" }
  try {
    const code = [...new Set(files.map(posix))].filter((f) => f && !PROSE.test(f))
    if (!code.length) return unknown
    const steps = resolveScript(command, cwd) ?? [String(command)]
    const tests = [...new Set(steps.flatMap((s) => s.split(/[\s|;&]+/)).map((w) => posix(w.replace(/^['"]|['"]$/g, "").replace(/::.*$/, ""))))]
      .map((w) => (path.isAbsolute(w) ? posix(path.relative(cwd, w)) : w))
      .filter((w) => /\.\w+$/.test(w) && !w.startsWith("..") && isTestFile(w) && fs.existsSync(path.join(cwd, w)))
    if (!tests.length) return unknown
    const importers = importersOf(graph ?? buildCrossGraph(cwd))
    const named = new Set(tests)
    for (const f of code) {
      const seen = new Set([f]), queue = [f]
      while (queue.length) { const cur = queue.pop(); if (named.has(cur)) return { related: true, tests: [cur], why: `${cur} loads ${f}` }; for (const n of importers.get(cur) ?? []) if (!seen.has(n)) { seen.add(n); queue.push(n) } }
    }
    for (const t of tests) {
      const text = readText(path.join(cwd, t)).slice(0, 512 * 1024)
      const f = code.find((c) => (SAME_PACKAGE.test(c) && path.posix.dirname(c) === path.posix.dirname(t)) || mentions(text, c))
      if (f) return { related: true, tests: [t], why: `${t} is about ${f}` }
    }
    return { related: false, tests, why: `${tests.slice(0, 2).join(", ")} passed, but nothing in ${tests.length === 1 ? "it" : "them"} loads ${code.slice(0, 3).join(", ")}` }
  } catch { return unknown }
}

/**
 * { covers, tests, uncovered, why }. Never throws; a doubt is `covers: false`.
 * `graph` is injectable for tests.
 */
export function suiteCoversChange({ cwd = process.cwd(), command = "", output = "", files = [], graph = null } = {}) {
  const no = (why, uncovered = []) => ({ covers: false, tests: [], uncovered, why })
  try {
    // package.json is what `npm test` itself is read from: the run exercised it
    const code = [...new Set(files.map(posix))].filter((f) => f && !PROSE.test(f) && !(f === "package.json" && /^(?:npm|pnpm|yarn|bun)\b/.test(String(command).trim())))
    if (!code.length) return no("no code file changed")
    const out = String(output ?? "")
    if (/^\s*(?:#|ℹ)\s*(?:tests|pass)\s+0\s*$/m.test(out) || /\bno tests? (?:found|ran|files)\b/i.test(out)) return no("the run executed no test", code)
    const g = graph ?? buildCrossGraph(cwd)
    const importers = importersOf(g)
    const steps = resolveScript(command, cwd)
    const ran = new Map()
    const wasRun = (t) => {
      if (!ran.has(t)) ran.set(t, new RegExp(`(?:^|[\\s/\\\\"'(:>])${path.posix.basename(t).replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}(?=$|[\\s"'):,>])`, "m").test(out) || Boolean(steps?.some((s) => runsFile(s, t, cwd))))
      return ran.get(t)
    }
    const tests = new Set(), uncovered = [], unproven = new Set()
    for (const f of code) {
      const seen = new Set([f]), queue = [f]
      let hit = null
      while (queue.length) { const cur = queue.pop(); if (cur !== f || isTestFile(cur)) { if (wasRun(cur)) { hit = cur; break } if (isTestFile(cur)) unproven.add(cur) } for (const n of importers.get(cur) ?? []) if (!seen.has(n)) { seen.add(n); queue.push(n) } }
      if (hit) tests.add(hit); else uncovered.push(f)
    }
    if (!uncovered.length) return { covers: true, tests: [...tests], uncovered: [], why: `the full run includes ${[...tests].slice(0, 3).join(", ")}, which ${tests.size === 1 ? "loads" : "load"} the changed code` }
    const list = uncovered.slice(0, 3).join(", ")
    return no(unproven.size ? `the full suite passed, but nothing shows that it ran ${[...unproven].slice(0, 2).join(", ")} (a test that loads ${list})` : `the full suite passed, but no test in it loads ${list}`, uncovered)
  } catch { return no("could not relate the run to the change") }
}
