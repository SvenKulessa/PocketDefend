import importlib.util
import pathlib
import unittest

spec = importlib.util.spec_from_file_location("verify_qa", pathlib.Path(__file__).with_name("verify-offline-qa.py"))
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)

BASE = '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.aistudio.formwerk.vktmrx.qa"><application android:allowBackup="false"><provider android:name="androidx.core.content.FileProvider" android:authorities="com.aistudio.formwerk.vktmrx.qa.fileprovider" android:exported="false"/></application></manifest>'

class QAIsolation(unittest.TestCase):
    def test_isolated(self):
        self.assertEqual(mod.verify_manifest(BASE)["status"], "PASS")
    def test_qa2_isolated_and_not_original_qa(self):
        qa2 = BASE.replace("vktmrx.qa", "vktmrx.qa2")
        self.assertEqual(mod.verify_manifest(qa2, mod.QA2_PACKAGE)["package"], mod.QA2_PACKAGE)
        with self.assertRaisesRegex(ValueError, "QA_PACKAGE_MISMATCH"):
            mod.verify_manifest(qa2)
        with self.assertRaisesRegex(ValueError, "QA_PACKAGE_MISMATCH"):
            mod.verify_manifest(BASE, mod.QA2_PACKAGE)
    def test_qa3_exact_scope(self):
        qa3 = BASE.replace("vktmrx.qa", "vktmrx.qa3")
        self.assertEqual(mod.verify_manifest(qa3, mod.QA3_PACKAGE)["package"], mod.QA3_PACKAGE)
        for variant in (mod.PACKAGE, mod.QA2_PACKAGE):
            with self.assertRaisesRegex(ValueError, "QA_PACKAGE_MISMATCH"):
                mod.verify_manifest(qa3, variant)
        for original in (BASE, BASE.replace("vktmrx.qa", "vktmrx.qa2")):
            with self.assertRaisesRegex(ValueError, "QA_PACKAGE_MISMATCH"):
                mod.verify_manifest(original, mod.QA3_PACKAGE)
    def test_qa3_provider_wrong_package(self):
        qa3 = BASE.replace('vktmrx.qa"', 'vktmrx.qa3"', 1)
        with self.assertRaisesRegex(ValueError, "QA_FILE_PROVIDER_BOUNDARY"):
            mod.verify_manifest(qa3, mod.QA3_PACKAGE)
    def test_qa3_safety_rejections(self):
        qa3 = BASE.replace("vktmrx.qa", "vktmrx.qa3")
        for raw, error in (
            (qa3.replace("<application", '<uses-permission android:name="android.permission.INTERNET"/><application', 1), "QA_INTERNET_PERMISSION"),
            (qa3.replace('allowBackup="false"', 'allowBackup="true"'), "QA_BACKUP_NOT_DISABLED"),
            (qa3.replace("</application>", '<provider android:name="com.google.firebase.provider.FirebaseInitProvider"/></application>'), "QA_FIREBASE_AUTO_INIT"),
            (qa3.replace("</application>", '<service android:name=".V" android:permission="android.permission.BIND_VPN_SERVICE"/></application>'), "QA_VPN_SERVICE"),
        ):
            with self.assertRaisesRegex(ValueError, error):
                mod.verify_manifest(raw, mod.QA3_PACKAGE)
    def test_qa2_provider_wrong_package(self):
        qa2 = BASE.replace('vktmrx.qa"', 'vktmrx.qa2"', 1)
        with self.assertRaisesRegex(ValueError, "QA_FILE_PROVIDER_BOUNDARY"):
            mod.verify_manifest(qa2, mod.QA2_PACKAGE)
    def test_unsupported_variant(self):
        with self.assertRaisesRegex(ValueError, "QA_VARIANT_NOT_ALLOWED"):
            mod.verify_manifest(BASE, "com.aistudio.formwerk.vktmrx")
    def test_vpn_rejected(self):
        for service in (
            '<service android:name=".V" android:permission="android.permission.BIND_VPN_SERVICE"/>',
            '<service android:name=".V"><intent-filter><action android:name="android.net.VpnService"/></intent-filter></service>',
        ):
            with self.assertRaisesRegex(ValueError, "QA_VPN_SERVICE"):
                mod.verify_manifest(BASE.replace("</application>", service + "</application>"))
    def test_production_id(self):
        with self.assertRaisesRegex(ValueError, "QA_PACKAGE_MISMATCH"):
            mod.verify_manifest(BASE.replace('vktmrx.qa"', 'vktmrx"', 1))
    def test_shared_uid(self):
        with self.assertRaisesRegex(ValueError, "QA_SHARED_UID"):
            mod.verify_manifest(BASE.replace("<application", '<uses-sdk/><application', 1).replace('package=', 'android:sharedUserId="old" package=', 1))
    def test_network(self):
        with self.assertRaisesRegex(ValueError, "QA_INTERNET_PERMISSION"):
            mod.verify_manifest(BASE.replace("<application", '<uses-permission android:name="android.permission.INTERNET"/><application', 1))
    def test_broad_storage(self):
        with self.assertRaisesRegex(ValueError, "QA_BROAD_STORAGE"):
            mod.verify_manifest(BASE.replace("<application", '<uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE"/><application', 1))
    def test_backup(self):
        with self.assertRaisesRegex(ValueError, "QA_BACKUP_NOT_DISABLED"):
            mod.verify_manifest(BASE.replace('allowBackup="false"', 'allowBackup="true"'))
    def test_firebase(self):
        with self.assertRaisesRegex(ValueError, "QA_FIREBASE_AUTO_INIT"):
            mod.verify_manifest(BASE.replace("</application>", '<provider android:name="com.google.firebase.provider.FirebaseInitProvider"/></application>'))
    def test_provider(self):
        with self.assertRaisesRegex(ValueError, "QA_FILE_PROVIDER_BOUNDARY"):
            mod.verify_manifest(BASE.replace("vktmrx.qa.fileprovider", "vktmrx.fileprovider"))
    def test_exported_provider(self):
        with self.assertRaisesRegex(ValueError, "QA_FILE_PROVIDER_BOUNDARY"):
            mod.verify_manifest(BASE.replace('exported="false"', 'exported="true"'))

    def qa4(self):
        return BASE.replace("vktmrx.qa", "vktmrx.qa4").replace(' package=', ' android:versionName="1.0-qa4" android:versionCode="1" package=', 1)

    def test_qa4_identity_and_separation(self):
        qa4 = self.qa4()
        self.assertEqual(mod.verify_manifest(qa4, mod.QA4_PACKAGE)["package"], mod.QA4_PACKAGE)
        for previous in (mod.PACKAGE, mod.QA2_PACKAGE, mod.QA3_PACKAGE):
            with self.subTest(previous=previous):
                with self.assertRaisesRegex(ValueError, "QA_PACKAGE_MISMATCH"):
                    mod.verify_manifest(qa4, previous)
                with self.assertRaisesRegex(ValueError, "QA_PACKAGE_MISMATCH"):
                    mod.verify_manifest(BASE.replace(mod.PACKAGE, previous), mod.QA4_PACKAGE)

    def test_qa4_version(self):
        qa4 = self.qa4()
        for raw in (qa4.replace('android:versionName="1.0-qa4"', 'android:versionName="1.0-qa3"'),
                    qa4.replace('android:versionName="1.0-qa4"', ''),
                    qa4.replace('android:versionCode="1"', 'android:versionCode="2"'),
                    qa4.replace('android:versionCode="1"', '')):
            with self.subTest(raw=raw):
                with self.assertRaisesRegex(ValueError, "QA4_VERSION_MISMATCH"):
                    mod.verify_manifest(raw, mod.QA4_PACKAGE)

    def test_qa4_provider_isolation(self):
        qa4 = self.qa4()
        for prior in (mod.PACKAGE, mod.QA2_PACKAGE, mod.QA3_PACKAGE, "com.aistudio.formwerk.vktmrx"):
            with self.subTest(prior=prior):
                with self.assertRaisesRegex(ValueError, "QA_FILE_PROVIDER_BOUNDARY"):
                    mod.verify_manifest(qa4.replace(mod.QA4_PACKAGE + ".fileprovider", prior + ".fileprovider"), mod.QA4_PACKAGE)

    def test_qa4_safety_rejections(self):
        qa4 = self.qa4()
        for raw, error in (
            (qa4.replace("<application", '<uses-permission android:name="android.permission.INTERNET"/><application', 1), "QA_INTERNET_PERMISSION"),
            (qa4.replace("<application", '<uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE"/><application', 1), "QA_BROAD_STORAGE"),
            (qa4.replace('allowBackup="false"', 'allowBackup="true"'), "QA_BACKUP_NOT_DISABLED"),
            (qa4.replace('</application>', '<provider android:name="com.google.firebase.provider.FirebaseInitProvider"/></application>'), "QA_FIREBASE_AUTO_INIT"),
            (qa4.replace('</application>', '<service android:name=".V" android:permission="android.permission.BIND_VPN_SERVICE"/></application>'), "QA_VPN_SERVICE"),
            (qa4.replace('</application>', '<service android:name=".V"><intent-filter><action android:name="android.net.VpnService"/></intent-filter></service></application>'), "QA_VPN_SERVICE"),
            (qa4.replace('exported="false"', 'exported="true"'), "QA_FILE_PROVIDER_BOUNDARY"),
            (qa4.replace(' package=', ' android:sharedUserId="old" package=',1), "QA_SHARED_UID"),
        ):
            with self.subTest(error=error):
                with self.assertRaisesRegex(ValueError, error):
                    mod.verify_manifest(raw, mod.QA4_PACKAGE)


if __name__ == "__main__":
    unittest.main()
