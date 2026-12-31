"""Check the compiled offline pilot against Python's CSV and JSON writers."""
import argparse
import base64
import csv
import hashlib
import io
import json
import os
from pathlib import Path
import random
import subprocess
import zipfile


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


SAMPLE = {
    "README.md": "# کتێبخانەی من\n\nلە خانەی ناوی فایل README.md بنووسە و کردنەوە بە ناو هەڵبژێرە.\n",
    "داتا/README.md": "# داتای کتێبەکان\n\nنموونەی دوو کتێب لە دوو فۆرماتدا.\n",
    "داتا/books.json": '[{"ناو":"باران","لاپەڕە":96},{"ناو":"ڕووبار","لاپەڕە":120}]\n',
    "داتا/books.csv": "ناو,لاپەڕە\r\nباران,96\r\nڕووبار,120\r\n",
    "تێبینی.txt": "سەرجەم لاپەڕەکان ٢١٦ لاپەڕەن.\n",
    "code/Books.kt": "val pages = listOf(96, 120)\n",
    "code/books.js": "const pages = [96, 120];\n",
    "code/books.py": "pages = [96, 120]\n",
}


def project(method):
    stream = io.BytesIO()
    with zipfile.ZipFile(stream, "w") as archive:
        for path, text in SAMPLE.items():
            entry = zipfile.ZipInfo(path, date_time=(2000, 1, 1, 0, 0, 0))
            archive.writestr(entry, text, compress_type=method)
    return stream.getvalue()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--sample", type=Path, help="Write the tested Sorani ZIP to a new file")
    args = parser.parse_args()
    lines = [kind + base64.b64encode(text.encode()).decode() for kind, text in corpus()]
    payload = "\n".join(lines)
    archives = [project(method) for method in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED)]
    inputs = lines + ["Z" + base64.b64encode(data).decode() for data in archives]
    check = subprocess.run(
        ["java", "--class-path", classpath(), str(ROOT / "checks/CheckDocument.java")],
        input="\n".join(inputs), stdout=subprocess.PIPE, text=True, check=True,
    )
    actual = check.stdout.splitlines()
    if len(actual) != len(inputs):
        raise SystemExit(f"Only {len(actual)} of {len(inputs)} results")
    for number, (source, output) in enumerate(zip(lines, actual), 1):
        if source[1:] != output:
            raise SystemExit(f"Changed bytes at fixture {number}")
    print(len(lines), "exact round trips, fixture SHA-256", hashlib.sha256(payload.encode()).hexdigest())
    for encoded in actual[len(lines):]:
        with zipfile.ZipFile(io.BytesIO(base64.b64decode(encoded))) as archive:
            if sorted(archive.namelist()) != sorted(SAMPLE) or archive.testzip() is not None:
                raise SystemExit("Incorrect project paths or CRC")
            for path, text in SAMPLE.items():
                if archive.read(path) != text.encode():
                    raise SystemExit(f"Changed project file {path}")
    print("Stored and deflated ZIPs verified by Python,", len(SAMPLE), "files each")
    if args.sample:
        with args.sample.open("xb") as output:
            output.write(archives[-1])
