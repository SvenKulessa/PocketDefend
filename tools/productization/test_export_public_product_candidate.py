"""Privacy and contract negative tests; no Android or network access."""
import json
import unittest
import tempfile
from pathlib import Path
from export_public_product_candidate import build_public_candidate, read_bounded_input


def sample():
    return {
        "productId": "device-health-report",
        "productName": "Device Health Report",
        "valueProposition": "Erstellt nachvollziehbare, nutzerinitiierte Hinweise zur Gerätepflege.",
        "audience": ["Privatnutzer und IT-Administratoren"],
        "differentiators": ["Lokal vorbereiteter Bericht", "Kein ungefragter Upload"],
        "channels": ["EMAIL"],
        "sourceEvidenceRef": "docs/productization/PRODUCT_CANDIDATE_SOURCE.md",
        "rightsStatus": "NOT_PROVEN",
    }


def export(value):
    return build_public_candidate(json.dumps(value, sort_keys=True).encode("utf-8"))


class ProductCandidateTests(unittest.TestCase):
    def test_export_is_deterministic_and_separate(self):
        first = export(sample())
        self.assertEqual(first, export(sample()))
        self.assertEqual(first["projectId"], "DEVICE_CARE_KI")
        self.assertEqual(first["dataClassification"], "PUBLIC_PRODUCT_METADATA")
        self.assertEqual(len(first["sourceSha256"]), 64)
        self.assertNotIn("customer", first)
        self.assertNotIn("device", first)
        self.assertNotIn("crmConnection", first)

    def test_unknown_personal_or_authority_fields_rejected(self):
        for field, value in [
            ("contactEmail", "someone@example.test"),
            ("deviceSerial", "not-allowed"),
            ("token", "secret"),
            ("publicPublishAllowed", True),
            ("sourceSha256", "fake"),
            ("projectId", "CAPITAL_AI"),
        ]:
            with self.subTest(field=field):
                self.assertRaises(ValueError, export, {**sample(), field: value})

    def test_rights_and_unverified_urls_fail_closed(self):
        self.assertRaises(ValueError, export, {**sample(), "rightsStatus": "VERIFIED"})
        for url in ["http://example.test/", "https://user:pass@example.test/",
                    "https://example.test/?token=secret", "https://example.test:9999/"]:
            with self.subTest(url=url):
                self.assertRaises(ValueError, export, {**sample(), "canonicalUrl": url})

    def test_no_synthetic_profit(self):
        result = export(sample())
        self.assertIsNone(result["economics"]["priceEurCents"])
        self.assertIsNone(result["economics"]["variableCostEurCents"])

    def test_duplicate_json_keys_and_nonstandard_numbers_are_rejected(self):
        for raw in (
            json.dumps(sample())[:-1] + ', "productId": "other-product"}',
            json.dumps({**sample(), "economics": {"priceEurCents": 10}}).replace('"priceEurCents": 10', '"priceEurCents": 10, "priceEurCents": 20'),
        ):
            with self.subTest(raw=raw), self.assertRaises(ValueError):
                build_public_candidate(raw.encode())
        with self.assertRaises(ValueError):
            build_public_candidate((json.dumps(sample())[:-1] + ', "economics": {"priceEurCents": NaN}}').encode())

    def test_bounded_input_and_safe_integer_cents(self):
        with self.assertRaises(ValueError):
            build_public_candidate(b' ' * 65537 + json.dumps(sample()).encode())
        bad = {**sample(), "economics": {"priceEurCents": 2**53}}
        with self.assertRaises(ValueError):
            export(bad)
        self.assertEqual(export({**sample(), "economics": {"priceEurCents": 2**53 - 1}})["economics"]["priceEurCents"], 2**53 - 1)

    def test_local_input_is_bounded_regular_file(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            valid = directory / "approved.json"
            raw = json.dumps(sample()).encode()
            valid.write_bytes(raw)
            self.assertEqual(read_bounded_input(valid), raw)
            oversized = directory / "too-big.json"
            oversized.write_bytes(b" " * 65537)
            with self.assertRaises(ValueError):
                read_bounded_input(oversized)
            with self.assertRaises((ValueError, OSError)):
                read_bounded_input(directory)
            alias = directory / "alias.json"
            alias.symlink_to(valid)
            with self.assertRaises(ValueError):
                read_bounded_input(alias)


if __name__ == "__main__":
    unittest.main()
