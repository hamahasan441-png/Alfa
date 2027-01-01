#!/usr/bin/env node
/**
 * Plan 3.1 increment 8a: SDKs. Reads needs from real project files, then
 * installs, updates and removes from a local stand-in for the publishers
 * (the same lists and checksums, tiny archives). tests/live-sdk.mjs does it
 * with the real publishers.
 */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import http from "node:http"
import crypto from "node:crypto"
import { spawnSync } from "node:child_process"
import { fileURLToPath } from "node:url"
import { makeStoreZip } from "../zipingest.js"

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), "alfa-sdk-"))
process.env.FORGE_HOME = path.join(TMP, "home")
const N = await import("../sdkneeds.js")
const Src = await import("../sdksources.js")
const S = await import("../sdk.js")
const { checkWithSdks } = await import("../sdkcheck.js")

let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? " — " + JSON.stringify(extra).slice(0, 700) : ""}`) } }
let n = 0
const project = (files) => { const d = path.join(TMP, `p${++n}`); fs.mkdirSync(d, { recursive: true }); for (const [f, s] of Object.entries(files)) { fs.mkdirSync(path.dirname(path.join(d, f)), { recursive: true }); fs.writeFileSync(path.join(d, f), s) } return d }
const sha = (b, a = "sha256") => crypto.createHash(a).update(b).digest("hex")

console.log("== versions ==")
{
  const t = (v, r) => N.satisfies(v, r)
  ok("npm ranges", t("20.11.1", ">=18 <21") && !t("21.0.0", ">=18 <21") && t("22.1.0", "^20 || ^22") && t("18.3.0", "18.x") && !t("19.0.0", "~18") && t("0.2.9", "^0.2.3") && !t("0.3.0", "^0.2.3") && t("19.0.0", "18 - 20") && t("20.0.0", ">= 18"))
  ok("pip ranges", t("3.11.4", ">=3.9,<4") && t("3.12.1", "==3.12.*") && !t("3.13.0", "~=3.12.1") && t("3.12.9", "~=3.12.1") && t("3.14.0", "~=3.9") && !t("3.9.1", "!=3.9.*,>=3.8"))
  ok("bare versions and words", t("20.11.1", "20") && !t("2.0.1", "20") && t("20.1.0", "lts/*") && t("1.85.1", "1.85") && t("5.0.0", ""))
  ok("the newest finished release wins", N.pickVersion(["3.14.0", "3.15.0a2", "3.9.1", "3.13.9"], ">=3.9") === "3.14.0" && N.pickVersion(["24.1.0", "25.0.0"], ">=18", { prefer: (v) => v.startsWith("24") }) === "24.1.0" && N.pickVersion(["1.0"], "2") === null)
}

console.log("== what a project asks for ==")
{
  const needs = (files) => N.projectNeeds(project(files)).map((x) => `${x.tool} ${x.range} ${x.from}`).join(" | ")
  const is = (name, files, want) => { const g = needs(files); ok(name, g === want, [g, want]) }
  is("Node: .nvmrc before engines", { ".nvmrc": "v20.11\n", "package.json": '{"engines":{"node":">=18"}}' }, "node 20.11 .nvmrc")
  is("Node: no version named", { "package.json": "{}" }, "node  package.json")
  is("Python", { "pyproject.toml": '[project]\nrequires-python = ">=3.10"\n' }, "python >=3.10 pyproject.toml")
  is("Go: a minimum, or the toolchain it names", { "go.mod": "module x\n\ngo 1.22\n\ntoolchain go1.23.4\n" }, "go >=1.23.4 go.mod (toolchain)")
  is("Rust", { "Cargo.toml": '[package]\nrust-version = "1.75"\n', "rust-toolchain.toml": '[toolchain]\nchannel = "1.80"\n' }, "rust 1.80 rust-toolchain")
  is("Maven", { "pom.xml": "<maven.compiler.source>1.8</maven.compiler.source>" }, "jdk >=8 pom.xml")
  is("Android, in a folder below", { "settings.gradle.kts": "", "gradle/wrapper/gradle-wrapper.properties": "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.10.2-bin.zip\n", "app/build.gradle.kts": 'plugins { id("com.android.application") }\nandroid { compileSdk = 35 }\nkotlin { jvmToolchain(17) }' }, "jdk 17 app/build.gradle.kts | gradle 8.10.2 gradle-wrapper.properties | android 35 app/build.gradle.kts")
  is("asdf's file", { ".tool-versions": "nodejs 22.1.0 # ours\ngolang 1.23\n" }, "node 22.1.0 .tool-versions | go 1.23 .tool-versions")
  is("nothing", { "a.txt": "x", "node_modules/a/package.json": "{}" }, "")
}

// ---- a stand-in for the publishers ---------------------------------------------------
const files = new Map(), hits = []
const server = http.createServer((q, r) => { hits.push(q.url); const b = files.get(q.url.split("?")[0]); if (!b) { r.writeHead(404); return r.end() } r.writeHead(200, { "content-length": b.length }); q.method === "HEAD" ? r.end() : r.end(b) })
await new Promise((r) => server.listen(0, "127.0.0.1", r))
const at = `http://127.0.0.1:${server.address().port}`
const put = (p, b) => files.set(p, Buffer.isBuffer(b) ? b : Buffer.from(typeof b === "string" ? b : JSON.stringify(b)))
const tgz = (top, tree) => { const d = fs.mkdtempSync(path.join(TMP, "t-")); for (const [f, s] of Object.entries(tree)) { const x = path.join(d, top, f); fs.mkdirSync(path.dirname(x), { recursive: true }); fs.writeFileSync(x, s, { mode: f.includes("bin/") ? 0o755 : 0o644 }) } const o = path.join(d, "o.tgz"); spawnSync("tar", ["-czf", o, "-C", d, top]); return fs.readFileSync(o) }
const linux = { os: "linux", arch: "x64", musl: false }
const fake = (name, says) => `#!/bin/sh\n[ "$1" = version ] || [ "$1" = --version ] || { echo "${name} ran $*"; exit 0; }\necho "${says}"\n`
Object.assign(Src.SOURCES, { node: `${at}/node`, go: `${at}/go/`, rust: `${at}/rust`, python: `${at}/py/latest.json`, android: `${at}/android/` })
const nodeList = (...vs) => { put("/node/index.json", vs.map(([v, lts]) => ({ version: `v${v}`, lts, files: ["linux-x64", "src"] }))); for (const [v] of vs) { const b = tgz(`node-v${v}-linux-x64`, { "bin/node": fake("node", `v${v}`) }); put(`/node/v${v}/node-v${v}-linux-x64.tar.gz`, b); put(`/node/v${v}/SHASUMS256.txt`, `${sha(b)}  node-v${v}-linux-x64.tar.gz\n`) } }

const canRun = process.platform === "linux" || process.platform === "darwin"
if (!canRun) console.log("  skip installing: the stand-in SDKs are shell scripts")
else {
  console.log("== offer, decline, install ==")
  nodeList(["23.1.0", false], ["22.4.0", "Jod"], ["20.9.0", "Iron"])
  const o = await Src.offerFor("node", { range: ">=20", platform: linux })
  ok("a long-term version is preferred, with size, checksum and licence", o.version === "22.4.0" && o.size > 0 && o.files[0].sum.length === 64 && o.licence.name === "MIT", o)
  const shown = S.formatOffer(o, { from: "package.json", range: ">=20" }).join("\n")
  ok("the offer says what, from where, how big, which licence and where to", ["Node.js 22.4.0", "package.json", at, "to download", "MIT", "SHA-256", S.SDK_DIR].every((x) => shown.includes(x)), shown)
  const no = await S.installSdk(o)
  ok("declined: nothing changes", !no.ok && !fs.existsSync(S.SDK_DIR))
  const bad = await S.installSdk({ ...o, files: [{ ...o.files[0], sum: "0".repeat(64) }] }, { approved: true })
  ok("a wrong checksum is refused and nothing stays", /checksum is wrong/.test(bad.error) && !fs.existsSync(S.SDK_DIR), bad)
  const big = await S.installSdk({ ...o, files: [{ ...o.files[0], size: 10 }] }, { approved: true })
  ok("so is a file longer than stated", /larger than the 10 bytes/.test(big.error) && !fs.existsSync(S.SDK_DIR), big)
  const full = await S.installSdk({ ...o, size: 5e9 }, { approved: true })
  ok("the limit is kept before any download", /of 10\.0 GB/.test(full.error) || /disk has/.test(full.error), full)
  const before = process.env.PATH
  const done = await S.installSdk(o, { approved: true })
  ok("installed in Alfa's folder, tried, and PATH untouched", done.ok && done.says === "22.4.0" && done.dir.startsWith(process.env.FORGE_HOME) && process.env.PATH === before, done)
  ok("no leftovers", fs.readdirSync(S.SDK_DIR).join() === "node", fs.readdirSync(S.SDK_DIR))

  console.log("== used by projects that ask for it ==")
  const p20 = project({ "package.json": '{"engines":{"node":"22"},"scripts":{"test":"node --test"}}' })
  const env = { ...process.env }
  const used = S.useProjectSdks(p20, env)
  ok("first on PATH for the project", used.using[0]?.version === "22.4.0" && env.PATH.startsWith(path.join(done.dir, "bin")), used)
  ok("only once", (S.useProjectSdks(p20, env), env.PATH.split(path.join(done.dir, "bin")).length === 2))
  const other = { ...env }
  S.useProjectSdks(project({ "package.json": '{"engines":{"node":"20"}}' }), other)
  ok("not for a project that asks for another version", other.PATH === env.PATH && S.sdkStatus(project({ ".nvmrc": "99" }))[0].state === "missing")
  const none = S.useProjectSdks(project({ "go.mod": "go 1.22\n" }), { PATH: TMP })
  ok("what is nowhere is said, with the command", /asks for Go >=1\.22 \(go\.mod\).*alfa sdk install go/.test(S.sdkNotes(none).join()), none)
  const good = await checkWithSdks({ cwd: p20, command: "node build", show: false })
  ok("a check runs with it and is kept as evidence", good.exitCode === 0 && /node ran build/.test(good.output) && good.versions.join() === "Node.js 22.4.0", good)
  const broken = await checkWithSdks({ cwd: p20, command: "node build && exit 3", show: false })
  ok("a failing check fails visibly", broken.ran && broken.exitCode === 3, broken)

  console.log("== update and remove ==")
  nodeList(["23.1.0", false], ["22.5.1", "Jod"], ["20.9.0", "Iron"])
  const up = await Src.offerFor("node", { range: S.lineOf({ tool: "node", version: "22.4.0", range: "" }), platform: linux })
  ok("an update stays on its line", up.version === "22.5.1", up.version)
  await S.installSdk(up, { approved: true })
  ok("remove one version", S.removeSdk("node@22.4.0").ok && S.listSdks().map((s) => s.version).join() === "22.5.1")
  ok("remove the rest: nothing is left", S.removeSdk("node").ok && !fs.existsSync(S.SDK_DIR) && !S.removeSdk("node").ok)

  console.log("== the other publishers' lists ==")
  {
    const g = tgz("go", { "bin/go": fake("go", "go version go1.24.2 linux/amd64") })
    put("/go/", [{ version: "go1.25rc1", files: [] }, { version: "go1.24.2", files: [{ filename: "go1.24.2.linux-amd64.tar.gz", os: "linux", arch: "amd64", kind: "archive", sha256: sha(g), size: g.length }] }]); put("/go/go1.24.2.linux-amd64.tar.gz", g)
    const r = await S.installSdk(await Src.offerFor("go", { range: ">=1.22", platform: linux }), { approved: true })
    ok("Go", r.ok && r.says === "1.24.2", r)
  }
  {
    const t = "x86_64-unknown-linux-gnu", part = (name, tree) => { const b = tgz(`${name}-1.90.0-${t}`, { components: `${name}\n`, ...Object.fromEntries(Object.entries(tree).map(([k, v]) => [`${name}/${k}`, v])), [`${name}/manifest.in`]: "x" }); put(`/rust/d/${name}.tar.gz`, b); return `[pkg.${name}.target.${t}]\navailable = true\nurl = "https://static.rust-lang.org/dist/d/${name}.tar.gz"\nhash = "${sha(b)}"\n` }
    put("/rust/channel-rust-stable.toml", `[pkg.rust]\nversion = "1.90.0 (abc 2026-01-01)"\n\n${part("rustc", { "bin/rustc": fake("rustc", "rustc 1.90.0 (abc)") })}\n${part("cargo", { "bin/cargo": fake("cargo", "cargo 1.90.0") })}\n${part("rust-std", { "lib/std.rlib": "x" })}`)
    const r = await S.installSdk(await Src.offerFor("rust", { platform: linux }), { approved: true })
    ok("Rust: its parts are merged", r.ok && fs.existsSync(path.join(r.dir, "bin/cargo")) && fs.existsSync(path.join(r.dir, "lib/std.rlib")) && !fs.existsSync(path.join(r.dir, "manifest.in")), r)
  }
  {
    const b = tgz("python", { "bin/python3": fake("python", "Python 3.12.9") }), f = "cpython-3.12.9+2026-x86_64-unknown-linux-gnu-install_only_stripped.tar.gz"
    put("/py/latest.json", { asset_url_prefix: `${at}/py/r` }); put("/py/r/SHA256SUMS", `${sha(b)}  ${f}\n`); put(`/py/r/${encodeURIComponent(f)}`, b)
    const offer = await Src.offerFor("python", { range: "3.12.1", platform: linux })
    ok("Python: another patch of the same line is said", offer.version === "3.12.9" && /3\.12\.1 itself is not offered/.test(offer.note), offer.note)
    ok("and installs", (await S.installSdk(offer, { approved: true })).ok)
  }
  {
    const zip = (name, tree) => { const b = makeStoreZip(tree); put(`/android/${name}`, b); return b }
    const pkg = (p, file, tree) => { const b = zip(file, tree); return `<remotePackage path="${p}"><type-details xsi:type="generic:genericDetailsType"/><revision><major>35</major></revision><display-name>${p}</display-name><channelRef ref="channel-0"/><archives><archive><complete><size>${b.length}</size><checksum type="sha1">${sha(b, "sha1")}</checksum><url>${file}</url></complete></archive></archives></remotePackage>` }
    put("/android/repository2-3.xml", `<license id="android-sdk-license" type="text">Terms &amp; more</license>${pkg("platforms;android-35", "p.zip", { "android-35/android.jar": "jar" })}${pkg("build-tools;35.0.0", "b.zip", { "android-15/aapt2": "x" })}${pkg("platform-tools", "t.zip", { "platform-tools/adb": fake("adb", "Android Debug Bridge version 1.0.41") })}`)
    const offer = await Src.offerFor("android", { range: "35", platform: linux })
    ok("Android: three packages and the whole licence", offer.files.length === 3 && offer.licence.text === "Terms & more" && offer.buildTools === "35.0.0", offer)
    const r = await S.installSdk(offer, { approved: true })
    // a stored zip has no file modes, so the stand-in adb cannot be started: a fair refusal
    ok("an SDK that does not run here is not installed", !r.ok && /does not run here/.test(r.error) && !S.listSdks().some((s) => s.tool === "android"), r)
  }
  ok("one folder holds them all", fs.readdirSync(S.SDK_DIR).sort().join() === "go,python,rust", fs.readdirSync(S.SDK_DIR))

  console.log("== refusals in plain words ==")
  const says = async (...a) => { try { await Src.offerFor(...a); return "" } catch (e) { return e.message } }
  ok("no such version", /offers no such version — newest there is 23\.1\.0/.test(await says("node", { range: "99", platform: linux })))
  ok("no build for this computer", /no ready build for android on arm64 — use your system's own packages/.test(await says("node", { platform: { os: "android", arch: "arm64", musl: false } })))
  ok("an SDK Alfa does not know", /does not manage "swift"/.test(await says("swift", {})))
  {
    const evil = path.join(TMP, "evil.zip"); fs.writeFileSync(evil, makeStoreZip({ "a/../../out.txt": "x" }))
    let why = ""; try { S.unzip(evil, path.join(TMP, "z")) } catch (e) { why = e.message }
    ok("a zip cannot write outside its folder", /leaves its folder/.test(why) && !fs.existsSync(path.join(TMP, "out.txt")), why)
  }

  console.log("== the real command line ==")
  const alfa = (cwd, ...a) => spawnSync(process.execPath, [path.join(ROOT, "forge.js"), "sdk", ...a], { cwd, encoding: "utf8", env: { ...process.env, NO_COLOR: "1" }, input: "", timeout: 60000 })
  const seen = hits.length, pg = project({ "go.mod": "module x\ngo 1.24\n", "main.go": "" })
  const list = alfa(pg)
  ok("alfa sdk shows needs and installs", /Go >=1\.24\s+✓ 1\.24\.2, from Alfa's folder/.test(list.stdout) && /Installed by Alfa/.test(list.stdout), list.stdout + list.stderr)
  ok("and asks no network", hits.length === seen)
  const chk = alfa(pg, "check", "go build ./... && exit 4")
  ok("alfa sdk check ends with the command's own exit code", chk.status === 4 && /go ran build/.test(chk.stdout) && /exit code 4 — Go 1\.24\.2/.test(chk.stdout + chk.stderr), chk.stdout + chk.stderr)
  ok("alfa sdk remove", alfa(pg, "remove", "go").status === 0 && alfa(pg, "remove", "go").status === 1)
}
server.close()
fs.rmSync(TMP, { recursive: true, force: true })
console.log(`\n${PASS} passed, ${FAIL} failed`)
process.exit(FAIL ? 1 : 0)
