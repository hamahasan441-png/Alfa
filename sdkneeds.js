/**
 * Alfa — which SDKs a project asks for (plan 3.1, increment 8a; zero
 * dependencies). It only reads files the project already keeps: version
 * files, wrappers and manifests. Nothing is run and nothing is guessed: a
 * project that names no version needs "any", and says so.
 */
import path from "node:path"
import { loadBuiltin } from "./lazybuiltin.js"
const fs = loadBuiltin("fs")

export const SDK_NAMES = { node: "Node.js", python: "Python", jdk: "JDK", gradle: "Gradle", android: "Android SDK", go: "Go", rust: "Rust" }
const SKIP = new Set(["node_modules", ".git", "build", "dist", "target", "vendor", "out", "venv", ".venv", "__pycache__", ".gradle", ".idea"])
const MAX_DIRS = 200

const read = (f) => { try { const st = fs.statSync(f); return st.isFile() && st.size < 512 * 1024 ? fs.readFileSync(f, "utf8") : "" } catch { return "" } }
const json = (s) => { try { return JSON.parse(s) } catch { return null } }

// ---- versions -----------------------------------------------------------------
export const parts = (v) => (/\d+(?:\.\d+)*/.exec(String(v ?? "").replace(/_/g, "."))?.[0] ?? "").split(".").filter(Boolean).map(Number)
/** Is it a finished release, not an alpha, beta or candidate? */
export const isStable = (v) => !/(?:^|[\d.\-_])(?:a|b|rc|alpha|beta|nightly|milestone|m|ea|snapshot|preview)(?:[.\-]?\d|$|\.)/i.test(String(v ?? ""))
export function compareVersions(a, b) {
  const x = parts(a), y = parts(b)
  for (let i = 0; i < Math.max(x.length, y.length); i++) if ((x[i] ?? 0) !== (y[i] ?? 0)) return (x[i] ?? 0) - (y[i] ?? 0)
  return isStable(a) === isStable(b) ? 0 : isStable(a) ? 1 : -1
}
const startsWith = (v, p) => p.every((n, i) => (v[i] ?? 0) === n)
const bump = (p, i) => [...p.slice(0, i), p[i] + 1]

/** Does `version` satisfy a range as npm, pip, Cargo and version files write it? */
export function satisfies(version, range) {
  const v = parts(version)
  if (!v.length) return false
  const text = String(range ?? "").trim()
  if (!text || /^(?:\*|x|any|latest|stable|lts(?:\/.*)?|node|current|system)$/i.test(text)) return true
  return text.split("||").some((alt) => {
    const hyphen = /^\s*v?([\d.]+)\s+-\s+v?([\d.]+)\s*$/.exec(alt)
    const list = hyphen ? [`>=${hyphen[1]}`, `<=${hyphen[2]}`] : alt.replace(/(>=|<=|===|==|~=|!=|>|<|\^|~|=)\s+/g, "$1").split(/[\s,]+/).filter(Boolean)
    return list.length > 0 && list.every((c) => {
      const m = /^(>=|<=|===|==|~=|!=|>|<|\^|~|=)?\s*[vV]?(\d+(?:\.\d+)*)?(?:\.?[xX*](?:\.[xX*])*)?(.*)$/.exec(c)
      if (!m || m[2] === undefined) return /^[*xX]$/.test(c)
      const op = m[1] ?? "", p = m[2].split(".").map(Number)
      const cmp = compareVersions(v.join("."), p.join("."))
      const below = (q) => compareVersions(v.join("."), q.join(".")) < 0
      if (op === ">=") return cmp >= 0
      if (op === ">") return cmp > 0 && !startsWith(v, p)
      if (op === "<") return cmp < 0
      if (op === "<=") return cmp <= 0 || startsWith(v, p)
      if (op === "!=") return !startsWith(v, p)
      if (op === "^") { const i = p.findIndex((n) => n > 0); return cmp >= 0 && below(bump(p, i < 0 ? p.length - 1 : i)) }
      if (op === "~") return cmp >= 0 && below(bump(p, p.length > 1 ? 1 : 0))
      if (op === "~=") return cmp >= 0 && below(bump(p, Math.max(0, p.length - 2)))
      return startsWith(v, p)
    })
  })
}

/** The best of `versions` for a range: finished releases first, then `prefer`, then the newest. */
export function pickVersion(versions, range = "", { prefer = null } = {}) {
  const fit = versions.filter((v) => satisfies(v, range)).sort((a, b) => compareVersions(b, a))
  const stable = fit.filter(isStable)
  const from = stable.length ? stable : fit
  return (prefer && from.find(prefer)) || from[0] || null
}

// ---- what the files say ----------------------------------------------------------
const line1 = (s) => s.split("\n").map((l) => l.replace(/#.*/, "").trim()).find(Boolean) ?? ""
const toolVersions = (text, names) => { for (const l of text.split("\n")) { const [n, v] = l.replace(/#.*/, "").trim().split(/\s+/); if (names.includes(n) && v) return v } return "" }

function readDir(dir) {
  const at = (f) => path.join(dir, f)
  const has = (f) => { try { return fs.existsSync(at(f)) } catch { return false } }
  const out = []
  /** the first source that names a version wins; `need` alone means any version */
  const need = (tool, sources, present, extra = {}) => {
    for (const [file, value] of sources) { const range = String(value() ?? "").trim(); if (range) { out.push({ tool, range, from: file, ...extra }); return } }
    if (present) out.push({ tool, range: "", from: present, ...extra })
  }
  const pkg = has("package.json") ? json(read(at("package.json"))) : null
  const tv = has(".tool-versions") ? read(at(".tool-versions")) : ""

  need("node", [
    [".nvmrc", () => line1(read(at(".nvmrc"))).replace(/^v/, "")],
    [".node-version", () => line1(read(at(".node-version"))).replace(/^v/, "")],
    [".tool-versions", () => toolVersions(tv, ["nodejs", "node"])],
    ["package.json (volta)", () => pkg?.volta?.node],
    ["package.json (engines)", () => pkg?.engines?.node],
  ], pkg ? "package.json" : null)

  const pyproject = has("pyproject.toml") ? read(at("pyproject.toml")) : ""
  need("python", [
    [".python-version", () => line1(read(at(".python-version"))).replace(/^(?:cpython-|python-)/, "")],
    [".tool-versions", () => toolVersions(tv, ["python"])],
    ["runtime.txt", () => /python-([\d.]+)/.exec(read(at("runtime.txt")))?.[1]],
    ["pyproject.toml", () => /^\s*requires-python\s*=\s*["']([^"']+)["']/m.exec(pyproject)?.[1] ?? /^\s*python\s*=\s*["']([^"']+)["']/m.exec(pyproject)?.[1]],
    ["Pipfile", () => /python_(?:full_)?version\s*=\s*["']([^"']+)["']/.exec(read(at("Pipfile")))?.[1]],
  ], ["pyproject.toml", "requirements.txt", "setup.py", "Pipfile"].find(has))

  const gomod = has("go.mod") ? read(at("go.mod")) : ""
  need("go", [
    ["go.mod (toolchain)", () => { const t = /^toolchain\s+go([\d.]+\S*)/m.exec(gomod)?.[1]; return t ? `>=${t}` : "" }],
    [".tool-versions", () => toolVersions(tv, ["golang", "go"])],
    ["go.mod", () => { const g = /^go\s+([\d.]+\S*)/m.exec(gomod)?.[1]; return g ? `>=${g}` : "" }],
  ], gomod ? "go.mod" : null)

  const tc = read(at("rust-toolchain.toml")) || read(at("rust-toolchain"))
  const cargo = has("Cargo.toml") ? read(at("Cargo.toml")) : ""
  need("rust", [
    ["rust-toolchain", () => /^\s*channel\s*=\s*["']([^"']+)["']/m.exec(tc)?.[1] ?? (/\[/.test(tc) ? "" : line1(tc))],
    [".tool-versions", () => toolVersions(tv, ["rust"])],
    ["Cargo.toml", () => { const r = /^\s*rust-version\s*=\s*["']([^"']+)["']/m.exec(cargo)?.[1]; return r ? `>=${r}` : "" }],
  ], cargo ? "Cargo.toml" : null)

  const gradleFile = ["build.gradle.kts", "build.gradle"].find(has) ?? null
  const settings = ["settings.gradle.kts", "settings.gradle"].find(has) ?? null
  const gradle = gradleFile ? read(at(gradleFile)) : ""
  const pom = has("pom.xml") ? read(at("pom.xml")) : ""
  const java = (s) => (s === "1.8" ? "8" : s)
  need("jdk", [
    [".java-version", () => line1(read(at(".java-version"))).replace(/^[a-z-]+(?=\d)/i, "")],
    [".sdkmanrc", () => /^\s*java\s*=\s*([\d.]+)/m.exec(read(at(".sdkmanrc")))?.[1]],
    [".tool-versions", () => toolVersions(tv, ["java"]).replace(/^[a-z-]+(?=\d)/i, "")],
    [gradleFile ?? "build.gradle", () => /JavaLanguageVersion\.of\(\s*(\d+)/.exec(gradle)?.[1] ?? /jvmToolchain\(\s*(\d+)/.exec(gradle)?.[1]],
    [gradleFile ?? "build.gradle", () => { const s = /(?:source|target)Compatibility\s*=?\s*(?:JavaVersion\.VERSION_|["'])?(1[._]8|\d+)/.exec(gradle)?.[1]; return s ? `>=${java(s.replace("_", "."))}` : "" }],
    ["pom.xml", () => { const s = /<(?:maven\.compiler\.(?:release|source)|java\.version|release)>\s*(1\.8|\d+)/.exec(pom)?.[1]; return s ? `>=${java(s)}` : "" }],
  ], gradleFile && /\b(?:java|kotlin|com\.android|application)\b/.test(gradle) ? gradleFile : pom ? "pom.xml" : settings)

  const wrapper = read(at("gradle/wrapper/gradle-wrapper.properties"))
  need("gradle", [["gradle-wrapper.properties", () => /distributions\/gradle-([\d.]+(?:-\w+)*?)-(?:bin|all)\.zip/.exec(wrapper)?.[1]]],
    settings ?? gradleFile, { wrapper: has("gradlew") && has("gradle/wrapper/gradle-wrapper.jar") })

  const api = /compileSdk(?:Version)?\s*(?:=|\()?\s*(\d{2})/.exec(gradle)?.[1]
  if (api) out.push({ tool: "android", range: api, from: gradleFile, buildTools: /buildToolsVersion\s*=?\s*["']([\d.]+)["']/.exec(gradle)?.[1] ?? null })
  return out
}

/** What the project at `cwd` asks for, its own folder first, then two levels down. */
export function projectNeeds(cwd = process.cwd(), { depth: most = 2 } = {}) {
  const seen = new Map()
  let dirs = [cwd], count = 0
  for (let depth = 0; depth <= most && dirs.length; depth++) {
    const next = []
    for (const d of dirs) {
      if (++count > MAX_DIRS) break
      const where = path.relative(cwd, d).split(path.sep).join("/")
      for (const n of readDir(d)) {
        const need = { ...n, from: where ? `${where}/${n.from}` : n.from, dir: d }
        // the same need in a deeper folder adds nothing; a version beats "any"
        const key = n.tool, old = seen.get(key) ?? []
        if (old.some((o) => o.range === need.range || (!need.range && o.range))) continue
        seen.set(key, [...old.filter((o) => o.range), need])
      }
      try { for (const e of fs.readdirSync(d, { withFileTypes: true })) if (e.isDirectory() && !SKIP.has(e.name) && !e.name.startsWith(".")) next.push(path.join(d, e.name)) } catch { /* unreadable: nothing read from it */ }
    }
    dirs = next
  }
  const order = Object.keys(SDK_NAMES)
  return [...seen.values()].flat().sort((a, b) => order.indexOf(a.tool) - order.indexOf(b.tool))
}
