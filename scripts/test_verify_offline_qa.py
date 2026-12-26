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

if __name__ == "__main__":
    unittest.main()
