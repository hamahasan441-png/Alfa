"""Static checks for the two APKs. Requires SDK Build Tools and GNU readelf."""
import hashlib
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
PERMISSIONS = {
    PILOT: set(),
    ALFA: {"android.permission." + name for name in (
        "INTERNET", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_DATA_SYNC", "POST_NOTIFICATIONS")},
}


def check(apk, package):
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools" / "35.0.0"

    def run(*cmd):
        return subprocess.check_output(cmd, text=True, env={**os.environ, "LC_ALL": "C"})

    signature = run(tools / "apksigner", "verify", "--print-certs", apk)
    print(next(line for line in signature.splitlines() if "certificate SHA-256 digest" in line))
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
        require(native == ["lib/arm64-v8a/libandroidx.graphics.path.so"], "Review native inventory")
        require(not any(n.lower().endswith(".gguf") for n in z.namelist()), "Bundled GGUF")
        for name in ("Apache-2.0.txt", "OFL-Vazirmatn.txt"):
            require("assets/notices/" + name in z.namelist(), "Missing license " + name)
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
