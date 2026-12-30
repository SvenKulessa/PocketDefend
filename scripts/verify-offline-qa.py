#!/usr/bin/env python3
"""Verify the assembled offline QA Android manifest, not just source intent."""
import argparse
import json
import xml.etree.ElementTree as ET

A = "{http://schemas.android.com/apk/res/android}"
PACKAGE = "com.aistudio.formwerk.vktmrx.qa"
QA2_PACKAGE = "com.aistudio.formwerk.vktmrx.qa2"
QA3_PACKAGE = "com.aistudio.formwerk.vktmrx.qa3"
QA4_PACKAGE = "com.aistudio.formwerk.vktmrx.qa4"


def verify_manifest(raw, expected_package=PACKAGE):
    if expected_package not in (PACKAGE, QA2_PACKAGE, QA3_PACKAGE, QA4_PACKAGE):
        raise ValueError("QA_VARIANT_NOT_ALLOWED")
    root = ET.fromstring(raw)
    if root.tag != "manifest" or root.get("package") != expected_package:
        raise ValueError("QA_PACKAGE_MISMATCH")
    if expected_package == QA4_PACKAGE and (root.get(A + "versionName") != "1.0-qa4" or root.get(A + "versionCode") != "1"):
        raise ValueError("QA4_VERSION_MISMATCH")
    if root.get(A + "sharedUserId"):
        raise ValueError("QA_SHARED_UID")
    permissions = {n.get(A + "name") for n in root if n.tag.startswith("uses-permission")}
    if "android.permission.INTERNET" in permissions:
        raise ValueError("QA_INTERNET_PERMISSION")
    if "android.permission.MANAGE_EXTERNAL_STORAGE" in permissions:
        raise ValueError("QA_BROAD_STORAGE")
    app = root.find("application")
    if app is None or app.get(A + "allowBackup") != "false":
        raise ValueError("QA_BACKUP_NOT_DISABLED")
    # The offline QA source set must never register a VPN service.
    for service in app.findall("service"):
        if service.get(A + "permission") == "android.permission.BIND_VPN_SERVICE" or any(
            action.get(A + "name") == "android.net.VpnService"
            for action in service.findall("./intent-filter/action")
        ):
            raise ValueError("QA_VPN_SERVICE")
    providers = app.findall("provider")
    if any(n.get(A + "name") == "com.google.firebase.provider.FirebaseInitProvider" for n in providers):
        raise ValueError("QA_FIREBASE_AUTO_INIT")
    fp = [n for n in providers if n.get(A + "name") == "androidx.core.content.FileProvider"]
    if len(fp) != 1 or fp[0].get(A + "authorities") != expected_package + ".fileprovider" or fp[0].get(A + "exported") != "false":
        raise ValueError("QA_FILE_PROVIDER_BOUNDARY")
    return {"package": expected_package, "internet": "ABSENT", "backup": "DISABLED",
            "firebase_auto_init": "ABSENT", "file_provider": "ISOLATED",
            "status": "PASS", "device_acceptance": "NOT_PROVEN"}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("manifest")
    parser.add_argument("--variant", choices=("qa", "qa2", "qa3", "qa4"), default="qa")
    args = parser.parse_args()
    with open(args.manifest, "rb") as stream:
        raw = stream.read(1024 * 1024 + 1)
    if len(raw) > 1024 * 1024:
        raise SystemExit("QA_MANIFEST_TOO_LARGE")
    try:
        expected = {"qa": PACKAGE, "qa2": QA2_PACKAGE, "qa3": QA3_PACKAGE, "qa4": QA4_PACKAGE}[args.variant]
        print(json.dumps(verify_manifest(raw, expected), sort_keys=True))
    except (ValueError, ET.ParseError) as exc:
        raise SystemExit(str(exc))
