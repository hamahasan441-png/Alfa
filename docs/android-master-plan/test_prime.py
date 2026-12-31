"""Regression tests for the Infinity Prime register and carried evidence."""
import hashlib
import json
import tempfile
import unittest
from pathlib import Path

import check_prime as prime


class RegisterTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.cards = [card["id"] for card in prime.check.read(prime.ROOT / "work.json")]
        cls.docs = {
            key: (prime.ROOT / "spec" / name).read_text(encoding="utf-8")
            for key, name in [
                ("delivery", "infinity-prime.md"),
                ("capabilities", "capabilities.md"),
                ("research", "research.md"),
            ]
        }

    def test_published_register(self):
        prime.validate_register(self.cards, **self.docs)

    def test_invalid_register(self):
        mutations = [
            ("delivery", "| A01 |", "| A02 |", "Delivery map"),
            ("capabilities", "| P01.1 |", "| P01.2 |", "Criteria for group"),
            ("capabilities", "| P24.5 |", "| missing |", "Criteria for group"),
            ("capabilities", "Priority scheduling", "OBJECTIVE   management", "Duplicate capability"),
            ("capabilities", "| Objective management | C02 |", "| Objective management | X99 |", "Owner"),
            ("capabilities", "| Objective management |", "|  |", "Empty field"),
            ("research", "| FCT01 | Agent | E05 |", "| FCT01 | Agent | X99 |", "Unknown owner"),
            ("research", "| L08 |", "| L07 |", "Research IDs"),
            ("research", "| M12 |", "| M13 |", "Research IDs"),
            ("research", "| I10 |", "| I11 |", "Research IDs"),
        ]
        for key, old, new, error in mutations:
            with self.subTest(row=old):
                self.assertIn(old, self.docs[key])
                docs = self.docs.copy()
                docs[key] = docs[key].replace(old, new, 1)
                with self.assertRaisesRegex(ValueError, error):
                    prime.validate_register(self.cards, **docs)

    def test_unassigned_extra_row(self):
        docs = self.docs.copy()
        docs["capabilities"] = "| P01.1 | Duplicate | A01 | Extra |\n" + docs["capabilities"]
        with self.assertRaisesRegex(ValueError, "outside an engine"):
            prime.validate_register(self.cards, **docs)


class CarriedEvidenceTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name) / "run"
        self.root.mkdir()
        self.ledger = self.root / "progress.json"
        self.proof = self.root / "evidence.txt"
        self.proof.write_bytes(b"fixture")
        self.save_ledger(self.proof.name)

    def save_ledger(self, path):
        item = {"path": path, "sha256": hashlib.sha256(b"fixture").hexdigest()}
        record = {"status": "BLOCKED", "proof": [item]}
        self.ledger.write_text(json.dumps({"records": {"A02": record, "A03": record}}),
                               encoding="utf-8")

    def test_shared_proof_counted_once(self):
        self.assertEqual(prime.validate_proofs(self.ledger), 1)

    def test_modified_blocked_proof(self):
        self.proof.write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "changed proof"):
            prime.validate_proofs(self.ledger)

    def test_missing_blocked_proof(self):
        self.proof.unlink()
        with self.assertRaisesRegex(ValueError, "missing local proof"):
            prime.validate_proofs(self.ledger)

    def test_nonlocal_or_absolute_proof(self):
        (self.root.parent / "outside.txt").write_bytes(b"fixture")
        for path in ["../outside.txt", str(self.proof.resolve())]:
            with self.subTest(path=path):
                self.save_ledger(path)
                with self.assertRaisesRegex(ValueError, "proof"):
                    prime.validate_proofs(self.ledger)


if __name__ == "__main__":
    unittest.main()
