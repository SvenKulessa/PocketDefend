import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location("coverage", Path(__file__).with_name("verify-codeql-coverage.py"))
coverage = importlib.util.module_from_spec(spec)
spec.loader.exec_module(coverage)
ROOT = "/checkout/project"
TRACKED = {"app/src/A.kt", "app/src/B.kt"}

def report(artifacts, successful=True, diagnostic=coverage.EXTRACTED):
    return {"runs": [{"invocations": [{"executionSuccessful": successful, "toolExecutionNotifications": [{
        "descriptor": {"id": diagnostic},
        "locations": [{"physicalLocation": {"artifactLocation": a}} for a in artifacts]
    }]}]}]}

class CoverageTest(unittest.TestCase):
    def test_exact(self):
        self.assertTrue(coverage.reconcile(report([{"uri": p, "uriBaseId": "%SRCROOT%"} for p in TRACKED]), ROOT, TRACKED)["tracked_coverage_verified"])

    def test_missing(self):
        result = coverage.reconcile(report([{"uri": "app/src/A.kt"}]), ROOT, TRACKED)
        self.assertFalse(result["tracked_coverage_verified"])
        self.assertEqual(result["missing_count"], 1)

    def test_other_notification(self):
        self.assertFalse(coverage.reconcile(report([{"uri": p} for p in TRACKED], diagnostic="cli/expected-extracted-files/kotlin"), ROOT, TRACKED)["tracked_coverage_verified"])

    def test_failed(self):
        with self.assertRaises(ValueError):
            coverage.reconcile(report([], successful=False), ROOT, TRACKED)

    def test_outside_and_remote(self):
        self.assertIsNone(coverage.relative_path({}, {"uri": "../app/src/A.kt"}, ROOT))
        self.assertIsNone(coverage.relative_path({}, {"uri": "https://example.test/app/src/A.kt"}, ROOT))

    def test_artifact_index(self):
        run = {"artifacts": [{"location": {"uri": "app/src/A.kt", "uriBaseId": "%SRCROOT%"}}]}
        self.assertEqual(coverage.relative_path(run, {"index": 0}, ROOT), "app/src/A.kt")
        self.assertIsNone(coverage.relative_path(run, {"index": -1}, ROOT))

    def test_no_inventory(self):
        with self.assertRaises(ValueError):
            coverage.reconcile(report([]), ROOT, set())

if __name__ == "__main__":
    unittest.main()
