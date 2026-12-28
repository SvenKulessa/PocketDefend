import importlib.util
from pathlib import Path
import shutil
import tempfile
import unittest

SPEC = importlib.util.spec_from_file_location("vpn_boundary", Path(__file__).with_name("verify-debug-vpn-boundary.py"))
gate = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(gate)
ROOT = Path(__file__).resolve().parents[1]


class BoundaryTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        files = [gate.SERVICE_SOURCE, gate.CONTROLS, gate.SESSION]
        files += [str(p.relative_to(ROOT)) for p in (ROOT / "app/src").rglob("AndroidManifest.xml")]
        files += [f"app/src/debug/res/{v}/firewall.xml" for v in ("values", "values-v29")]
        files += [f"app/src/{v}/java/com/example/ui/screens/FirewallVpnControls.kt" for v in ("qa", "release")]
        for rel in files:
            dest = self.root / rel
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ROOT / rel, dest)

    def rejected(self, path, old, new, marker):
        p = self.root / path
        original = p.read_text()
        self.assertIn(old, original)
        p.write_text(original.replace(old, new, 1))
        with self.assertRaisesRegex(ValueError, marker):
            gate.verify(self.root)

    def test_exact_source(self):
        gate.verify(self.root)

    def test_exported_service(self):
        self.rejected(gate.DEBUG, 'android:exported="false"', 'android:exported="true"', "DEBUG_SERVICE_ATTRIBUTES")

    def test_alarm_permission(self):
        self.rejected(gate.DEBUG, "<application>", '<uses-permission android:name="android.permission.USE_EXACT_ALARM" /><application>', "DEBUG_PERMISSIONS")

    def test_alarm_permission_main(self):
        self.rejected("app/src/main/AndroidManifest.xml", "<queries>", '<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" /><queries>', "ALARM_PERMISSION_FORBIDDEN")

    def test_broad_lint_exception(self):
        self.rejected(gate.DEBUG, "<application>", '<application tools:ignore="all">', "LINT_EXCEPTION_SCOPE")

    def test_missing_bind(self):
        self.rejected(gate.DEBUG, 'android:permission="android.permission.BIND_VPN_SERVICE"', "", "DEBUG_SERVICE_ATTRIBUTES")

    def test_always_on(self):
        self.rejected(gate.DEBUG, 'android:value="false"', 'android:value="true"', "DEBUG_ALWAYS_ON")

    def test_nondebug_vpn(self):
        self.rejected("app/src/qa/AndroidManifest.xml", "</application>", '<service android:name="com.example.security.firewall.LocalDnsVpn" /></application>', "NONDEBUG_VPN")

    def test_legacy_api_enabled(self):
        self.rejected("app/src/debug/res/values/firewall.xml", ">false<", ">true<", "API_GATE")

    def test_no_service_consent(self):
        self.rejected(gate.SERVICE_SOURCE, "check(VpnService.prepare(this) == null)", "check(true)", "CONSENT_CONTRACT")

    def test_no_establish_consent(self):
        self.rejected(gate.SERVICE_SOURCE, "&& VpnService.prepare(this@LocalDnsVpn) == null", "", "CONSENT_CONTRACT")

    def test_no_ui_consent(self):
        self.rejected(gate.CONTROLS, "&& VpnService.prepare(context) == null", "", "CONSENT_CONTRACT")

    def test_denial_starts(self):
        self.rejected(gate.CONTROLS, "result.resultCode == Activity.RESULT_OK", "result.resultCode != Activity.RESULT_OK", "CONSENT_CONTRACT")

    def test_replayable_start(self):
        self.rejected(gate.SESSION, "pendingStart = null\n    return match", "return match", "CONSENT_CONTRACT")


if __name__ == "__main__":
    unittest.main(verbosity=2)
