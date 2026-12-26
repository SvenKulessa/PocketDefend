#!/usr/bin/env python3
"""Verify the assembled offline QA Android manifest, not just source intent."""
import argparse
import json
import xml.etree.ElementTree as ET

A = "{http://schemas.android.com/apk/res/android}"
PACKAGE = "com.aistudio.formwerk.vktmrx.qa"


def verify_manifest(raw):
    root = ET.fromstring(raw)
    if root.tag != "manifest" or root.get("package") != PACKAGE:
        raise ValueError("QA_PACKAGE_MISMATCH")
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
    providers = app.findall("provider")
    if any(n.get(A + "name") == "com.google.firebase.provider.FirebaseInitProvider" for n in providers):
        raise ValueError("QA_FIREBASE_AUTO_INIT")
    fp = [n for n in providers if n.get(A + "name") == "androidx.core.content.FileProvider"]
    if len(fp) != 1 or fp[0].get(A + "authorities") != PACKAGE + ".fileprovider" or fp[0].get(A + "exported") != "false":
        raise ValueError("QA_FILE_PROVIDER_BOUNDARY")
    return {"package": PACKAGE, "internet": "ABSENT", "backup": "DISABLED",
            "firebase_auto_init": "ABSENT", "file_provider": "ISOLATED",
            "status": "PASS", "device_acceptance": "NOT_PROVEN"}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("manifest")
    args = parser.parse_args()
    with open(args.manifest, "rb") as stream:
        raw = stream.read(1024 * 1024 + 1)
    if len(raw) > 1024 * 1024:
        raise SystemExit("QA_MANIFEST_TOO_LARGE")
    try:
        print(json.dumps(verify_manifest(raw), sort_keys=True))
    except (ValueError, ET.ParseError) as exc:
        raise SystemExit(str(exc))
