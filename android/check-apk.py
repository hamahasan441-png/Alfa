"""Static checks for the two APKs. Requires SDK Build Tools and GNU readelf."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import zipfile


def require(condition, reason):
    if not condition:
        raise SystemExit(reason)


# The offline build must stay unable to reach any network. The connected one may
# reach the provider a person adds, and finish its work with a notice.
PILOT, ALFA = "org.alfa.mobile.pilot", "org.alfa.mobile"
# A phone accepts an update only from the key that signed the app it has. A build host
# without the owner's key makes its own, which is fine for tests and not for an update.
OWNER = "2765fbbcfc873b3f337a9474bd46edb62452214552bb06d51c34f17ad3ab643a"
PERMISSIONS = {
    PILOT: set(),
    ALFA: {"android.permission." + name for name in (
        "INTERNET", "ACCESS_NETWORK_STATE", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_DATA_SYNC", "POST_NOTIFICATIONS",
        # Asked for when they are first needed. There is none for sending messages or for calling.
        "READ_CONTACTS", "READ_CALENDAR", "WRITE_CALENDAR")} | {"com.android.alarm.permission.SET_ALARM"},
}


def check(apk, package):
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools" / "35.0.0"

    def run(*cmd):
        return subprocess.check_output(cmd, text=True, env={**os.environ, "LC_ALL": "C"})

    signature = run(tools / "apksigner", "verify", "--print-certs", apk)
    print(next(line for line in signature.splitlines() if "certificate SHA-256 digest" in line))
    print("Signed with", "the owner's key: it updates the installed app" if OWNER in signature else "another key: it cannot update the app the owner has")
    run(tools / "zipalign", "-c", "-P", "16", "4", apk)
    manifest = run(tools / "aapt", "dump", "badging", apk)
    for field in (f"package: name='{package}'", "sdkVersion:'29'",
                  "targetSdkVersion:'35'", "launchable-activity: name='org.alfa.mobile.MainActivity'",
                  "native-code: 'arm64-v8a'"):
        require(field in manifest, "Missing " + field)
    perms = run(tools / "aapt", "dump", "permissions", apk)
    allowed = PERMISSIONS[package] | {package + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
    for line in perms.splitlines():
        if line.startswith("uses-permission"):
            name = re.search(r"name='([^']+)'", line)
            require(name and name.group(1) in allowed, "Unexpected permission " + line)
    print(perms.strip())
    with zipfile.ZipFile(apk) as z, tempfile.TemporaryDirectory() as work:
        native = [n for n in z.namelist() if n.endswith(".so")]
        # llama.cpp, built here from its pinned source, with one processor library for each generation of ARM.
        llama = ["alfa-gguf", "llama", "ggml", "ggml-base", "c++_shared"] + [f"ggml-cpu-android_armv{v}" for v in ("8.0_1", "8.2_1", "8.2_2", "8.6_1", "9.0_1", "9.2_1", "9.2_2")]
        require(sorted(native) == sorted(f"lib/arm64-v8a/lib{n}.so" for n in ["androidx.graphics.path", "litertlm_jni"] + llama), "Review native inventory: " + " ".join(native))
        require(not any(n.lower().endswith(".gguf") for n in z.namelist()), "Bundled GGUF")
        require(not any(n.lower().endswith(".litertlm") for n in z.namelist()), "Bundled model")
        for name in ("LITERT-LM-NOTICES.txt", "LITERT-LM-LICENSE.txt", "LLAMA-CPP-MIT.txt", "NLOHMANN-JSON-MIT.txt"):
            require(len(z.read("assets/licenses/" + name)) > 0, "Missing " + name)
        for name in ("Apache-2.0.txt", "OFL-Vazirmatn.txt", "MPL-2.0.txt", "Python-PSF.txt", "Amaro-MIT.txt", "pypdf-BSD-3.txt", "python-docx-MIT.txt", "Superpowers-MIT.txt", "Skills-MIT.txt", "Mermaid-KaTeX-MIT.txt", "Mermaid-third-party.txt"):
            require("assets/notices/" + name in z.namelist(), "Missing license " + name)
        skills = [n for n in z.namelist() if re.fullmatch(r"assets/skills/[a-z0-9-]+/SKILL\.md", n)]
        require(len(skills) == 28, "Review the list of skills")
        # Everything a program may use is in the app: it has no network to fetch the rest.
        lock = json.loads(z.read("assets/run/py/pyodide-lock.json"))["packages"]
        for library in lock.values():
            require(hashlib.sha256(z.read("assets/run/py/" + library["file_name"])).hexdigest() == library["sha256"],
                    "Changed library " + library["file_name"])
        wheels = {n.rsplit("/", 1)[1] for n in z.namelist() if n.endswith(".whl")}
        require(wheels == {p["file_name"] for p in lock.values()}, "Library list and files differ")
        for name in ("py/pyodide.asm.wasm", "py/pyodide.asm.mjs", "py/pyodide.mjs", "py/python_stdlib.zip", "ts/internal.js", "page.js", "work.js", "node.js", "host.js", "wrap.py", "paper.py", "pdf.py", "word.py", "letters.txt", "index.html"):
            require("assets/run/" + name in z.namelist(), "Missing engine part " + name)
        for name in ("index.html", "draw.js", "mermaid.min.js", "charts.js", "katex/katex.min.js", "katex/katex.min.css", "katex/fonts/KaTeX_Main-Regular.woff2"):
            require("assets/draw/" + name in z.namelist(), "Missing drawing part " + name)
        for entry in native:
            lib = Path(work) / "lib.so"
            lib.write_bytes(z.read(entry))
            header = run("readelf", "-hW", lib)
            require("AArch64" in header and "ELF64" in header, "Unexpected architecture")
            loads = [line.split() for line in run("readelf", "-lW", lib).splitlines()
                     if line.lstrip().startswith("LOAD ")]
            require(loads and all(int(row[-1], 16) >= 16384 and
                                  (int(row[1], 16) - int(row[2], 16)) % 16384 == 0
                                  for row in loads), "Incompatible ELF segments")
            print(entry, hashlib.sha256(lib.read_bytes()).hexdigest(), "align", [r[-1] for r in loads])
    print("APK SHA-256", hashlib.sha256(apk.read_bytes()).hexdigest())


if __name__ == "__main__":
    outputs = Path(__file__).parent / "app/build/outputs/apk"
    for flavor, package in (("offline", PILOT), ("connected", ALFA)):
        check(outputs / flavor / "debug" / f"app-{flavor}-debug.apk", package)
