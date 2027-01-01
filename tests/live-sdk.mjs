#!/usr/bin/env node
/**
 * The live half of plan 3.1's increment 8a. It needs the network and a few GB, so it is run by
 * hand and is not part of run-all:
 *
 *   node tests/live-sdk.mjs [node python go rust jdk android]
 *
 * In a clean Alfa folder each language gets the version its project asks for
 * from the real publisher; the project must build, run and pass its test, and
 * the same project with one mistake must fail.
 */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"

const TMP = fs.mkdtempSync(path.join(process.env.ALFA_LIVE_DIR || os.tmpdir(), "alfa-live-sdk-"))
process.env.FORGE_HOME = path.join(TMP, "home")
const { offerFor } = await import("../sdksources.js")
const S = await import("../sdk.js")
const { projectNeeds } = await import("../sdkneeds.js")
const { checkWithSdks } = await import("../sdkcheck.js")

// Google's mirror of Maven Central first: the original answers 429 to shared addresses
const MIRROR = "maven { url 'https://maven-central.storage-download.googleapis.com/maven2/' }"
const GRADLE = { "settings.gradle": `pluginManagement { repositories { google(); ${MIRROR}; gradlePluginPortal() } }\ndependencyResolutionManagement { repositories { google(); ${MIRROR}; mavenCentral() } }\nrootProject.name = 'hello'\n` }
const PROPS = { "gradle/wrapper/gradle-wrapper.properties": "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.14-bin.zip\n" }
const gradle = `gradle --no-daemon -q --project-cache-dir .pc`
const PROJECTS = {
  node: { files: { "package.json": '{"type":"module","engines":{"node":"22"}}', "add.js": "export const add = (a, b) => a + b\nif (process.argv[2]) console.log('runs', process.version, add(1, 2))\n", "add.test.js": "import t from 'node:test'; import a from 'node:assert'; import { add } from './add.js'\nt('add', () => a.equal(add(1, 2), 3))\n" }, run: "node add.js go && node --test", prints: /runs v22\..* 3/, mistake: ["add.js", "a + b", "a - b"] },
  python: { files: { ".python-version": "3.12\n", "add.py": "import sys\ndef add(a, b):\n    return a + b\nif __name__ == '__main__':\n    print('runs', sys.version.split()[0], add(1, 2))\n", "test_add.py": "import unittest, add\nclass T(unittest.TestCase):\n    def test(self): self.assertEqual(add.add(1, 2), 3)\n" }, run: "python3 -m compileall -q . && python3 add.py && python3 -m unittest -q", prints: /runs 3\.12\.\d+ 3/, mistake: ["add.py", "a + b", "a - b"] },
  go: { files: { "go.mod": "module hello\n\ngo 1.24\n", "main.go": "package main\n\nimport (\n\t\"fmt\"\n\t\"runtime\"\n)\n\nfunc add(a, b int) int { return a + b }\nfunc main() { fmt.Println(\"runs\", runtime.Version(), add(1, 2)) }\n", "main_test.go": "package main\n\nimport \"testing\"\n\nfunc TestAdd(t *testing.T) { if add(1, 2) != 3 { t.Fatal(\"wrong\") } }\n" }, run: "go build -o hello . && ./hello && go test ./...", prints: /runs go1\.\d+.* 3/, mistake: ["main.go", "a + b", "a - b"] },
  rust: { files: { "rust-toolchain.toml": '[toolchain]\nchannel = "1.90"\n', "Cargo.toml": '[package]\nname = "hello"\nversion = "0.1.0"\nedition = "2021"\n', "src/main.rs": "fn add(a: i32, b: i32) -> i32 { a + b }\nfn main() { println!(\"runs {}\", add(1, 2)); }\n#[test]\nfn adds() { assert_eq!(add(1, 2), 3); }\n" }, run: "rustc --version && cargo build -q && cargo run -q && cargo test -q", prints: /rustc 1\.90\.[\s\S]*runs 3/, mistake: ["src/main.rs", "a + b", "a - b"] },
  jdk: { files: { ...GRADLE, ...PROPS, "build.gradle": "plugins { id 'application' }\njava { toolchain { languageVersion = JavaLanguageVersion.of(21) } }\napplication { mainClass = 'Main' }\ntasks.register('checkAdd', JavaExec) { classpath = sourceSets.main.runtimeClasspath; mainClass = 'Main'; args 'check' }\n", "src/main/java/Main.java": "public class Main {\n  static int add(int a, int b) { return a + b; }\n  public static void main(String[] x) {\n    System.out.println(\"runs \" + System.getProperty(\"java.version\") + \" \" + add(1, 2));\n    if (x.length > 0 && add(1, 2) != 3) System.exit(1);\n  }\n}\n" }, run: `${gradle} build run checkAdd`, prints: /runs 21\..* 3/, mistake: ["src/main/java/Main.java", "a + b", "a - b"] },
  android: { files: { ...GRADLE, ...PROPS, "build.gradle": "plugins { id 'com.android.application' version '8.10.0' }\nandroid {\n  namespace 'krd.alfa.hello'\n  compileSdk 35\n  defaultConfig { applicationId 'krd.alfa.hello'; minSdk 26; targetSdk 35; versionCode 1; versionName '1' }\n  compileOptions { sourceCompatibility JavaVersion.VERSION_17; targetCompatibility JavaVersion.VERSION_17 }\n}\n", "src/main/AndroidManifest.xml": "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\"><application android:label=\"Alfa\"><activity android:name=\".Main\" android:exported=\"true\"/></application></manifest>\n", "src/main/java/krd/alfa/hello/Main.java": "package krd.alfa.hello;\npublic class Main extends android.app.Activity { static int add(int a, int b) { return a + b; } }\n" }, run: `${gradle} assembleDebug && ls -l build/outputs/apk/debug/`, prints: /-debug\.apk/, mistake: ["src/main/java/krd/alfa/hello/Main.java", "return a + b;", "return a + ;"] },
}

const want = process.argv.slice(2).length ? process.argv.slice(2) : Object.keys(PROJECTS)
// what the tools fetch for themselves stays in the test's folder too
Object.assign(process.env, { GRADLE_USER_HOME: path.join(TMP, "gradle"), CARGO_HOME: path.join(TMP, "cargo"), GOPATH: path.join(TMP, "gopath"), GOCACHE: path.join(TMP, "gocache"), ANDROID_USER_HOME: path.join(TMP, "android") })
delete process.env.ANDROID_HOME; delete process.env.ANDROID_SDK_ROOT
let bad = 0
const say = (name, good, extra = "") => { if (!good) bad++; console.log(`  ${good ? "ok  " : "FAIL"} ${name}${extra ? ` — ${extra}` : ""}`) }
try {
  for (const name of want) {
    const P = PROJECTS[name], dir = path.join(TMP, name)
    for (const [f, s] of Object.entries(P.files)) { fs.mkdirSync(path.dirname(path.join(dir, f)), { recursive: true }); fs.writeFileSync(path.join(dir, f), s) }
    console.log(`== ${name} ==`)
    for (const need of projectNeeds(dir)) {
      if (S.installedFor(need)) continue
      const t = Date.now()
      try {
        const offer = await offerFor(need.tool, need)
        const r = await S.installSdk(offer, { approved: true, config: { sdk: { maxGB: 20 } } })
        say(`${need.tool} ${offer.version} for "${need.range || "any"}" (${need.from})`, r.ok, r.ok ? `says ${r.says}, ${S.sizeText(offer.size)} down, ${S.sizeText(r.bytes)} on disk, ${Math.round((Date.now() - t) / 1000)}s` : r.error)
      } catch (e) { say(`${need.tool} ${need.range}`, false, e.message) }
    }
    const good = await checkWithSdks({ cwd: dir, command: P.run, show: false, timeoutMs: 8 * 60_000 })
    say("builds, runs and passes its test", good.exitCode === 0 && P.prints.test(good.output), good.exitCode === 0 && P.prints.test(good.output) ? `exit 0, ${Math.round(good.ms / 1000)}s, ${good.versions.join(", ")}` : JSON.stringify(good).slice(-1500))
    const [f, a, b] = P.mistake
    fs.writeFileSync(path.join(dir, f), P.files[f].replace(a, b))
    const broken = await checkWithSdks({ cwd: dir, command: P.run, show: false, timeoutMs: 8 * 60_000 })
    say("with one mistake it fails", broken.ran && broken.exitCode !== 0, `exit ${broken.exitCode}`)
  }
  for (const t of new Set(S.listSdks().map((s) => s.tool))) S.removeSdk(t)
  say("removed: the SDK folder is gone", !S.hasSdks())
} finally { fs.rmSync(TMP, { recursive: true, force: true }) }
process.exit(bad ? 1 : 0)
