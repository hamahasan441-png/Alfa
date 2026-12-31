"""Validate Infinity Prime's planning references and the working evidence ledger."""
import argparse
import re
from pathlib import Path

import check

ROOT = Path(__file__).resolve().parent
DEFAULT = ROOT.parent / "android-master-plan-progress" / "progress.json"


def rows(document, pattern):
    """Read only the data rows belonging to the selected table namespace."""
    for line in document.splitlines():
        if line.startswith("|") and line.endswith("|"):
            cells = [part.strip() for part in line[1:-1].split("|")]
            if re.fullmatch(pattern, cells[0]):
                check.require(all(cells), f"Empty field in {cells[0]}")
                yield cells


def validate_register(card_ids, delivery, capabilities, research):
    """Check ID coverage, single ownership, group membership and canonical order."""
    delivery_rows = list(rows(delivery, r"[A-H]\d+"))
    check.require([r[0] for r in delivery_rows] == card_ids, "Delivery map differs from work.json")
    check.require(all(len(r) == 2 for r in delivery_rows), "Malformed delivery row")
    groups = re.split(r"^## (\d\d) [^\n]+$", capabilities, flags=re.MULTILINE)
    check.require(groups[1::2] == [f"{i:02}" for i in range(1, 25)], "Engine headings")
    check.require(not any(rows(groups[0], r"P\d+\.\d+")), "Criterion outside an engine")
    names = set()
    for group, section in zip(groups[1::2], groups[2::2]):
        entries = list(rows(section, r"P\d+\.\d+"))
        expected = [f"P{group}.{i}" for i in range(1, 6)]
        check.require([r[0] for r in entries] == expected, f"Criteria for group {group}")
        for row in entries:
            check.require(len(row) == 4 and row[2] in card_ids, f"Owner or shape for {row[0]}")
            name = " ".join(row[1].casefold().split())
            check.require(name not in names, f"Duplicate capability {name}")
            names.add(name)
    for prefix, total, width in [("M", 12, 3), ("I", 10, 3), ("FCT", 8, 4), ("L", 8, 3)]:
        entries = list(rows(research, prefix + r"\d+"))
        expected = [f"{prefix}{i:02}" for i in range(1, total + 1)]
        check.require([r[0] for r in entries] == expected, f"Research IDs {prefix}")
        for row in entries:
            check.require(len(row) == width, f"Malformed {row[0]}")
            if prefix == "FCT":
                check.require(row[2] in card_ids, f"Unknown owner for {row[0]}")


def validate_proofs(ledger):
    """Also check attached proof on blocked records, which check.py skips."""
    ledger = ledger.resolve()
    records = check.read(ledger)["records"]
    seen = set()
    for card, record in records.items():
        for proof in record.get("proof", []):
            relative = Path(proof["path"])
            check.require(not relative.is_absolute(), f"{card} proof path must be relative")
            path = (ledger.parent / relative).resolve()
            check.require(ledger.parent in path.parents and path.is_file() and path.stat().st_size,
                          f"{card} missing local proof")
            check.require(check.file_digest(path) == proof["sha256"], f"{card} changed proof")
            seen.add(path)
    return len(seen)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("ledger", type=Path, nargs="?", default=DEFAULT)
    ledger = parser.parse_args().ledger.resolve()
    check.main(ledger)
    card_ids = [card["id"] for card in check.read(ROOT / "work.json")]
    files = ("infinity-prime.md", "capabilities.md", "research.md")
    validate_register(card_ids, *((ROOT / "spec" / name).read_text(encoding="utf-8") for name in files))
    count = validate_proofs(ledger)
    print("Plan structure OK. 38 mapped cards, 24 groups, 120 distinct criteria, "
          "12 memory views, 10 methods, 8 factories and 8 loops.")
    print(f"Verified {count} distinct referenced proof files by digest. No product tests run.")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, TypeError, KeyError, AttributeError) as error:
        raise SystemExit(f"STOP: {error}") from error
