/**
 * Alfa — where each SDK comes from (plan 3.1, increment 8a; zero dependencies).
 *
 * One function per SDK turns "what the project asks for" into an offer: the
 * exact version, its download addresses at the publisher, the checksum the
 * publisher states, its size and its licence. An offer downloads nothing but
 * the publisher's own lists.
 */
import { lazyBuiltin, loadBuiltin } from "./lazybuiltin.js"
import { pickVersion, satisfies, compareVersions, parts, isStable, SDK_NAMES } from "./sdkneeds.js"
const crypto = lazyBuiltin("crypto")
const fs = loadBuiltin("fs")

/** Publisher hosts; tests point them at a local server. */
export const SOURCES = {
  node: "https://nodejs.org/dist",
  go: "https://go.dev/dl/",
  rust: "https://static.rust-lang.org/dist",
  python: "https://raw.githubusercontent.com/astral-sh/python-build-standalone/latest-release/latest-release.json",
  jdk: "https://api.adoptium.net/v3",
  gradle: "https://services.gradle.org/versions/all",
  android: "https://dl.google.com/android/repository/",
}

const TIMEOUT = 30_000
async function ask(url, what, { signal } = {}) {
  let r
  try { r = await fetch(url, { redirect: "follow", signal: signal ? AbortSignal.any([signal, AbortSignal.timeout(TIMEOUT)]) : AbortSignal.timeout(TIMEOUT) }) } catch (e) {
    throw new Error(`${new URL(url).host} could not be reached for ${what} (${e?.cause?.code ?? e?.cause?.message ?? e?.message ?? e})`)
  }
  if (!r.ok) throw new Error(`${new URL(url).host} answered ${r.status} for ${what}`)
  return r
}
const askJson = async (url, what, o) => (await ask(url, what, o)).json()
const askText = async (url, what, o) => (await ask(url, what, o)).text()
const sizeOf = async (url) => { try { const r = await fetch(url, { method: "HEAD", redirect: "follow", signal: AbortSignal.timeout(TIMEOUT) }); return r.ok ? Number(r.headers.get("content-length")) || null : null } catch { return null } }

/** This computer, in the words a publisher uses. */
export function platformOf({ platform = process.platform, arch = process.arch, musl = null } = {}) {
  const m = musl ?? (platform === "linux" && (() => { try { return !process.report.getReport().header.glibcVersionRuntime } catch { return false } })())
  return { os: platform, arch, musl: Boolean(m) }
}
const WHERE = (p) => `${p.os}${p.musl ? " (musl)" : ""} on ${p.arch}`
const none = (tool, p) => { throw new Error(`${SDK_NAMES[tool]}: its publisher has no ready build for ${WHERE(p)}${p.os === "android" ? " — use your system's own packages (pkg install) or a computer" : ""}`) }
const noVersion = (tool, range, have) => { throw new Error(`${SDK_NAMES[tool]} ${range}: the publisher offers no such version${have.length ? ` — newest there is ${have[0]}` : ""}`) }

const offers = {
  async node({ range, p, signal }) {
    const os = { linux: "linux", darwin: "darwin", win32: "win" }[p.os], arch = { x64: "x64", arm64: "arm64" }[p.arch]
    if (!os || !arch || p.musl) none("node", p)
    const index = await askJson(`${SOURCES.node}/index.json`, "the list of Node.js versions", { signal })
    const file = { linux: `linux-${arch}`, darwin: `osx-${arch}-tar`, win: `win-${arch}-zip` }[os]
    const list = index.filter((x) => x.files?.includes(file)).map((x) => ({ v: x.version.slice(1), lts: x.lts }))
    const lts = new Set(list.filter((x) => x.lts).map((x) => x.v))
    const name = /^lts\/(?!\*)(.+)$/i.exec(range)?.[1]?.toLowerCase()
    const pool = name ? list.filter((x) => String(x.lts).toLowerCase() === name) : list
    const v = pickVersion(pool.map((x) => x.v), range, { prefer: (x) => lts.has(x) }) ?? noVersion("node", range, list.map((x) => x.v))
    const base = `node-v${v}-${os}-${arch}.${os === "win" ? "zip" : "tar.gz"}`
    const sums = await askText(`${SOURCES.node}/v${v}/SHASUMS256.txt`, "its checksums", { signal })
    const sum = new RegExp(`^([0-9a-f]{64})\\s+${base.replace(/[.]/g, "\\.")}$`, "m").exec(sums)?.[1]
    const url = `${SOURCES.node}/v${v}/${base}`
    return { version: v, licence: { name: "MIT", url: "https://github.com/nodejs/node/blob/main/LICENSE" }, files: [{ url, algo: "sha256", sum, size: await sizeOf(url) }] }
  },

  async go({ range, p, signal }) {
    const os = { linux: "linux", darwin: "darwin", win32: "windows" }[p.os], arch = { x64: "amd64", arm64: "arm64" }[p.arch]
    if (!os || !arch) none("go", p)
    const list = await askJson(`${SOURCES.go}?mode=json&include=all`, "the list of Go versions", { signal })
    const all = list.map((x) => x.version.replace(/^go/, ""))
    const v = pickVersion(all, range) ?? noVersion("go", range, all)
    const f = list.find((x) => x.version === `go${v}`).files.find((x) => x.os === os && x.arch === arch && x.kind === "archive") ?? none("go", p)
    return { version: v, licence: { name: "BSD-3-Clause", url: "https://go.dev/LICENSE" }, files: [{ url: new URL(f.filename, SOURCES.go).href, algo: "sha256", sum: f.sha256, size: f.size }] }
  },

  async rust({ range, p, signal }) {
    const cpu = { x64: "x86_64", arm64: "aarch64" }[p.arch]
    const triple = { linux: p.musl ? `${cpu}-unknown-linux-musl` : `${cpu}-unknown-linux-gnu`, darwin: `${cpu}-apple-darwin`, win32: `${cpu}-pc-windows-msvc` }[p.os]
    if (!cpu || !triple) none("rust", p)
    const exact = /^=?\s*(\d+\.\d+(?:\.\d+)?)$/.exec(String(range).trim())?.[1]
    const dated = /^(nightly|beta)(?:-(\d{4}-\d{2}-\d{2}))?$/.exec(String(range).trim())
    const channel = dated ? `${dated[2] ? `${dated[2]}/` : ""}channel-rust-${dated[1]}` : `channel-rust-${exact ?? "stable"}`
    const toml = await askText(`${SOURCES.rust}/${channel}.toml`, `Rust ${dated ? range : exact ?? "stable"}`, { signal })
    const version = /^\[pkg\.rust\]\s*\nversion = "(\S+)/m.exec(toml)?.[1]
    if (!version) throw new Error("static.rust-lang.org sent a list Alfa cannot read")
    if (!exact && !dated && !satisfies(version, range)) noVersion("rust", range, [version])
    const files = []
    for (const pkg of ["rustc", "cargo", "rust-std", "rustfmt-preview", "clippy-preview"]) {
      const m = new RegExp(`^\\[pkg\\.${pkg}\\.target\\.${triple}\\]\\navailable = (true|false)(?:\\nurl = "([^"]+)"\\nhash = "([0-9a-f]{64})")?`, "m").exec(toml)
      if (!m?.[2]) { if (/preview/.test(pkg)) continue; none("rust", p) }
      files.push({ url: m[2].replace("https://static.rust-lang.org/dist", SOURCES.rust), algo: "sha256", sum: m[3], size: await sizeOf(m[2].replace("https://static.rust-lang.org/dist", SOURCES.rust)), shape: "rust" })
    }
    return { version, licence: { name: "MIT or Apache-2.0", url: "https://www.rust-lang.org/policies/licenses" }, files }
  },

  async python({ range, p, signal }) {
    const cpu = { x64: "x86_64", arm64: "aarch64" }[p.arch]
    const triple = { linux: `${cpu}-unknown-linux-${p.musl ? "musl" : "gnu"}`, darwin: `${cpu}-apple-darwin`, win32: `${cpu}-pc-windows-msvc` }[p.os]
    if (!cpu || !triple) none("python", p)
    const latest = await askJson(SOURCES.python, "the newest Python builds", { signal })
    const sums = await askText(`${latest.asset_url_prefix}/SHA256SUMS`, "their checksums", { signal })
    const list = [...sums.matchAll(new RegExp(`^([0-9a-f]{64})\\s+(cpython-([^+\\s]+)\\+\\d+-${triple}-install_only_stripped\\.tar\\.gz)$`, "gm"))].map((m) => ({ sum: m[1], file: m[2], v: m[3] }))
    const all = list.map((x) => x.v).sort((a, b) => compareVersions(b, a))
    let v = pickVersion(all, range), note = ""
    // an exact patch release that is no longer built: the same minor version, and say so
    const exact = /^=*\s*(\d+\.\d+)\.\d+$/.exec(String(range).trim())
    if (!v && exact && (v = pickVersion(all, exact[1]))) note = `${range} itself is not offered any more; ${v} is the same ${exact[1]} line with later fixes`
    if (!v) noVersion("python", range, all.filter(isStable))
    const f = list.find((x) => x.v === v), url = `${latest.asset_url_prefix}/${encodeURIComponent(f.file)}`
    return { version: v, note: [note, "python.org has no ready build that installs into a folder; this one is made by the python-build-standalone project"].filter(Boolean).join(". "), licence: { name: "PSF-2.0, with its libraries' own licences", url: "https://docs.python.org/3/license.html" }, files: [{ url, algo: "sha256", sum: f.sum, size: await sizeOf(url) }] }
  },

  async jdk({ range, p, signal }) {
    const os = { linux: p.musl ? "alpine-linux" : "linux", darwin: "mac", win32: "windows" }[p.os], arch = { x64: "x64", arm64: "aarch64" }[p.arch]
    if (!os || !arch) none("jdk", p)
    const info = await askJson(`${SOURCES.jdk}/info/available_releases`, "the list of JDK versions", { signal })
    const majors = info.available_releases.map(String), lts = new Set((info.available_lts_releases ?? []).map(String))
    // 21 runs every Gradle from 8.5 on; a newer one may be refused by an older Gradle
    const major = pickVersion(majors, parts(range).length > 1 && /^[\d.]+$/.test(range) ? String(parts(range)[0]) : range, { prefer: (v) => v === "21" }) ?? noVersion("jdk", range, [...majors].reverse())
    const [a] = await askJson(`${SOURCES.jdk}/assets/latest/${major}/hotspot?architecture=${arch}&image_type=jdk&os=${os}&vendor=eclipse`, `JDK ${major}`, { signal })
    const pkg = a?.binary?.package ?? none("jdk", p)
    return { version: a.version.openjdk_version.split("+")[0], note: lts.has(major) ? "" : `${major} is not a long-term version`, licence: { name: "GPL-2.0 with the Classpath exception", url: "https://openjdk.org/legal/gplv2+ce.html" }, files: [{ url: pkg.link, algo: "sha256", sum: pkg.checksum, size: pkg.size }] }
  },

  async gradle({ range, signal }) {
    const list = (await askJson(SOURCES.gradle, "the list of Gradle versions", { signal })).filter((x) => !x.broken && !x.snapshot)
    const v = list.find((x) => x.version === range)?.version ?? pickVersion(list.map((x) => x.version), range) ?? noVersion("gradle", range, list.map((x) => x.version).filter(isStable))
    const g = list.find((x) => x.version === v)
    const sum = g.checksum ?? (await askText(g.checksumUrl, "its checksum", { signal })).trim()
    return { version: v, licence: { name: "Apache-2.0", url: "https://www.apache.org/licenses/LICENSE-2.0" }, files: [{ url: g.downloadUrl, algo: "sha256", sum, size: await sizeOf(g.downloadUrl) }] }
  },

  async android({ range, p, buildTools = null, signal }) {
    const os = { linux: "linux", darwin: "macosx", win32: "windows" }[p.os]
    if (!os || p.musl || (p.os === "linux" && p.arch !== "x64")) none("android", p)
    const xml = await askText(new URL("repository2-3.xml", SOURCES.android).href, "the list of Android packages", { signal })
    const pkgs = [...xml.matchAll(/<remotePackage path="([^"]+)"[^>]*>([\s\S]*?)<\/remotePackage>/g)].filter((m) => /channelRef ref="channel-0"/.test(m[2])).map((m) => ({ path: m[1], body: m[2] }))
    const fileOf = (pkg, into) => {
      for (const a of pkg?.body.match(/<archive>[\s\S]*?<\/archive>/g) ?? []) {
        const host = /<host-os>(\w+)</.exec(a)?.[1], cpu = /<host-arch>(\w+)</.exec(a)?.[1]
        if ((host && host !== os) || (cpu && cpu !== (p.arch === "arm64" ? "aarch64" : "x64"))) continue
        const c = /<checksum(?: type="(\w+)")?>([0-9a-f]+)</.exec(a)
        return { url: new URL(/<url>([^<]+)</.exec(a)[1], SOURCES.android).href, algo: c[1] ?? "sha1", sum: c[2], size: Number(/<size>(\d+)</.exec(a)[1]), into, pkg: pkg.path, xml: pkg.body }
      }
      return null
    }
    const apis = pkgs.map((x) => /^platforms;android-(\d+)$/.exec(x.path)?.[1]).filter(Boolean).sort((a, b) => b - a)
    const api = range ? apis.find((x) => x === String(parts(range)[0])) : apis[0]
    if (!api) noVersion("android", range, apis)
    const tools = pkgs.map((x) => /^build-tools;([\d.]+)$/.exec(x.path)?.[1]).filter(Boolean)
    const bt = (buildTools && tools.find((t) => t === buildTools)) || tools.filter((t) => parts(t)[0] === Number(api)).sort((a, b) => compareVersions(b, a))[0] || tools.sort((a, b) => compareVersions(b, a))[0]
    const get = (name) => pkgs.find((x) => x.path === name)
    const files = [fileOf(get(`platforms;android-${api}`), `platforms/android-${api}`), fileOf(get(`build-tools;${bt}`), `build-tools/${bt}`), fileOf(get("platform-tools"), "platform-tools")]
    if (files.some((f) => !f)) none("android", p)
    const text = /<license id="android-sdk-license"[^>]*>([\s\S]*?)<\/license>/.exec(xml)?.[1] ?? ""
    const plain = text.replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&amp;/g, "&")
    return { version: api, buildTools: bt, note: `platform ${api}, build-tools ${bt} and platform-tools; Google states only SHA-1 checksums for these`, licence: { name: "Android Software Development Kit License Agreement", url: "https://developer.android.com/studio/terms", text: plain.trim(), id: "android-sdk-license" }, files }
  },
}

/** What would be installed for a need. Throws with a sentence a person can read. */
export async function offerFor(tool, { range = "", buildTools = null, platform = platformOf(), signal } = {}) {
  if (!offers[tool]) throw new Error(`Alfa does not manage "${tool}" yet — it knows ${Object.keys(offers).join(", ")}`)
  const o = await offers[tool]({ range: String(range ?? ""), p: platform, buildTools, signal })
  if (o.files.some((f) => !/^[0-9a-f]{40,128}$/.test(f.sum ?? ""))) throw new Error(`${SDK_NAMES[tool]} ${o.version}: the publisher states no checksum for it, so Alfa will not install it`)
  return { tool, range, ...o, size: o.files.every((f) => f.size) ? o.files.reduce((n, f) => n + f.size, 0) : null }
}

/**
 * Download one file, hashing as it arrives. A wrong checksum or a file longer
 * than announced leaves nothing behind.
 */
export async function download(file, dest, { signal, onProgress, maxBytes = 2 * 1024 ** 3 } = {}) {
  const limit = file.size ? file.size : maxBytes
  const ac = new AbortController()
  const stop = () => ac.abort(signal.reason)
  signal?.addEventListener("abort", stop, { once: true })
  let idle = setTimeout(() => ac.abort(new Error("no data for 60 seconds")), 60_000)
  const hash = crypto.createHash(file.algo)
  let got = 0, fd = null
  try {
    const r = await fetch(file.url, { redirect: "follow", signal: ac.signal })
    if (!r.ok) throw new Error(`${new URL(file.url).host} answered ${r.status}`)
    fd = fs.openSync(dest, "wx", 0o600)
    for await (const chunk of r.body) {
      idle.refresh()
      got += chunk.length
      if (got > limit) throw new Error(`it is larger than the ${limit} bytes the publisher states`)
      hash.update(chunk); fs.writeSync(fd, chunk)
      onProgress?.(got, file.size)
    }
    const sum = hash.digest("hex")
    if (sum !== file.sum) throw new Error(`its checksum is wrong (expected ${file.sum.slice(0, 16)}…, got ${sum.slice(0, 16)}…) — it was thrown away`)
    return { bytes: got }
  } catch (e) {
    if (fd !== null) { try { fs.closeSync(fd) } catch { } fd = null }
    try { fs.rmSync(dest, { force: true }) } catch { }
    if (signal?.aborted) throw new Error("stopped")
    throw new Error(`${file.url.split("/").pop()}: ${ac.signal.reason?.message ?? e?.cause?.message ?? e?.message ?? e}`)
  } finally {
    clearTimeout(idle); signal?.removeEventListener("abort", stop)
    if (fd !== null) fs.closeSync(fd)
  }
}
