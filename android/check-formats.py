"""Check the compiled offline pilot against Python's CSV and JSON writers."""
import base64
import csv
import hashlib
import io
import json
import os
from pathlib import Path
import random
import subprocess


ROOT = Path(__file__).resolve().parent


def classpath():
    home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    artifacts = home / "caches/modules-2/files-2.1"
    result = [ROOT / "app/build/tmp/kotlin-classes/offlineDebug"]
    for row in (ROOT / "pilot-runtime.sha256").read_text().splitlines():
        digest, coordinate, name = row.split()
        group, module, version = coordinate.split(":")
        if module not in {"gson", "kotlin-stdlib"}:
            continue
        folder = artifacts / group / module / version
        matches = [p for p in folder.glob("*/" + name) if hashlib.sha256(p.read_bytes()).hexdigest() == digest]
        if not matches:
            raise SystemExit(f"Build the pilot with the pinned {coordinate} first")
        result.append(matches[0])
    return os.pathsep.join(map(str, result))


def corpus():
    rng = random.Random(441)

    def word():
        return "".join(rng.choices('a \t\r\n"کوردی,😀', k=rng.randrange(1, 35)))

    for index in range(500):
        rows = [[str(index), word(), word()] for _ in range(3)]
        stream = io.StringIO(newline="")
        csv.writer(stream).writerows(rows)
        yield "C", stream.getvalue()
        yield "J", json.dumps({"کوردی": rows}, ensure_ascii=index % 2 == 0)


if __name__ == "__main__":
    lines = [kind + base64.b64encode(text.encode()).decode() for kind, text in corpus()]
    payload = "\n".join(lines)
    check = subprocess.run(
        ["java", "--class-path", classpath(), str(ROOT / "checks/CheckDocument.java")],
        input=payload, stdout=subprocess.PIPE, text=True, check=True,
    )
    actual = check.stdout.splitlines()
    if len(actual) != len(lines):
        raise SystemExit(f"Only {len(actual)} of {len(lines)} results")
    for number, (source, output) in enumerate(zip(lines, actual), 1):
        if source[1:] != output:
            raise SystemExit(f"Changed bytes at fixture {number}")
    print(len(lines), "exact round trips, fixture SHA-256", hashlib.sha256(payload.encode()).hexdigest())
