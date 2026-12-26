#!/usr/bin/env python3
"""Offline source contract for the single debug VPN lint exception, not device evidence."""
from pathlib import Path
import xml.etree.ElementTree as ET

A = "{http://schemas.android.com/apk/res/android}"
T = "{http://schemas.android.com/tools}"
DEBUG = "app/src/debug/AndroidManifest.xml"
SERVICE = "com.example.security.firewall.LocalDnsVpn"
PERMISSIONS = {
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_SYSTEM_EXEMPTED",
}
ALARM = {"android.permission.SCHEDULE_EXACT_ALARM", "android.permission.USE_EXACT_ALARM"}
SERVICE_SOURCE = "app/src/debug/java/com/example/security/firewall/LocalDnsVpn.kt"
CONTROLS = "app/src/debug/java/com/example/ui/screens/FirewallVpnControls.kt"
SESSION = "app/src/main/java/com/example/security/firewall/FirewallSession.kt"


def require(condition, label):
    if not condition:
        raise ValueError(label)


def ordered(source, *markers):
    pos = 0
    for marker in markers:
        index = source.find(marker, pos)
        require(index >= 0, "CONSENT_CONTRACT: " + marker)
        pos = index + len(marker)


def verify(root):
    root = Path(root)
    debug = ET.parse(root / DEBUG).getroot()
    require(debug.tag == "manifest", "DEBUG_MANIFEST")
    permissions = [el.get(A + "name") for el in debug if el.tag.startswith("uses-permission")]
    require(len(permissions) == len(PERMISSIONS) and set(permissions) == PERMISSIONS, "DEBUG_PERMISSIONS")
    services = list(debug.iter("service"))
    require(len(services) == 1, "DEBUG_SERVICE_COUNT")
    service = services[0]
    require(service.attrib == {
        A + "name": SERVICE,
        A + "enabled": "@bool/local_dns_vpn_supported",
        A + "exported": "false",
        A + "foregroundServiceType": "systemExempted",
        A + "permission": "android.permission.BIND_VPN_SERVICE",
        T + "ignore": "ForegroundServicePermission",
    }, "DEBUG_SERVICE_ATTRIBUTES")
    require(len(list(service)) == 2, "DEBUG_SERVICE_CHILDREN")
    intent = service.find("intent-filter")
    require(intent is not None and not intent.attrib and len(list(intent)) == 1
            and intent[0].tag == "action"
            and intent[0].attrib == {A + "name": "android.net.VpnService"}, "DEBUG_VPN_INTENT")
    meta = service.find("meta-data")
    require(meta is not None and meta.attrib == {
        A + "name": "android.net.VpnService.SUPPORTS_ALWAYS_ON",
        A + "value": "false",
    }, "DEBUG_ALWAYS_ON")
    for path in sorted((root / "app/src").rglob("AndroidManifest.xml")):
        manifest = ET.parse(path).getroot()
        is_debug = path == root / DEBUG
        for element in manifest.iter():
            name = element.get(A + "name", "")
            permission = element.get(A + "permission", "")
            ignored = element.get(T + "ignore", "")
            if element.tag.startswith("uses-permission"):
                require(name not in ALARM, "ALARM_PERMISSION_FORBIDDEN")
                if not is_debug:
                    require(name not in PERMISSIONS - {"android.permission.ACCESS_NETWORK_STATE"},
                            "NONDEBUG_FGS_PERMISSION")
            if ignored and ("ForegroundServicePermission" in ignored or "all" in ignored.lower().split(",")):
                require(is_debug and element.tag == "service" and name == SERVICE
                        and ignored == "ForegroundServicePermission", "LINT_EXCEPTION_SCOPE")
            if not is_debug:
                require("LocalDnsVpn" not in name and name != "android.net.VpnService"
                        and permission != "android.permission.BIND_VPN_SERVICE"
                        and name != "android.permission.BIND_VPN_SERVICE", "NONDEBUG_VPN")
            require(name not in {"android.intent.action.BOOT_COMPLETED",
                                 "android.intent.action.LOCKED_BOOT_COMPLETED"},
                    "BOOT_ACTIVATION_FORBIDDEN")
    for variant, expected in (("values", "false"), ("values-v29", "true")):
        doc = ET.parse(root / f"app/src/debug/res/{variant}/firewall.xml").getroot()
        node = doc.find("./bool[@name='local_dns_vpn_supported']")
        require(node is not None and node.text == expected, "API_GATE_" + variant)

    code = (root / SERVICE_SOURCE).read_text(encoding="utf-8")
    ordered(code, "if (Build.VERSION.SDK_INT < 29)", "return START_NOT_STICKY", "return startVpn(intent)")
    ordered(code, "if (intent?.action != START || level == null || !FirewallSession.consumeStart(level))",
            "return START_NOT_STICKY", "check(VpnService.prepare(this) == null)", "startForeground(",
            "check(!stopped && cm.activeNetwork == net && VpnService.prepare(this@LocalDnsVpn) == null)",
            "Builder().setSession(", ".establish())")
    require("return START_STICKY" not in code and "return START_REDELIVER_INTENT" not in code, "AUTO_RESTART")
    ordered(code, "override fun onRevoke()", "finishSession(", "private fun finishSession(", "scope.cancel()", "tunnel?.close()")
    ui = (root / CONTROLS).read_text(encoding="utf-8")
    ordered(ui, "fun start(level: RethinkProfile)", "check(registered(context) && available(context) && VpnService.prepare(context) == null)",
            "FirewallSession.requestStart(level)", "ContextCompat.startForegroundService(")
    ordered(ui, "ActivityResultContracts.StartActivityForResult()", "pending = null",
            "if (level != null && result.resultCode == Activity.RESULT_OK) start(level)")
    ordered(ui, "Button(onClick = { consent = true }", "if (consent) Confirm(", "Zustimmen und fortfahren",
            "if (!registered(context))", "else if (!available(context))", "val intent = VpnService.prepare(context)",
            "if (intent == null) start(profile)", "system.launch(intent)")
    session = (root / SESSION).read_text(encoding="utf-8")
    ordered(session, "@Synchronized fun consumeStart(profile: RethinkProfile): Boolean",
            "val match = pendingStart == profile", "pendingStart = null", "return match")
    for variant in ("qa", "release"):
        controls = (root / f"app/src/{variant}/java/com/example/ui/screens/FirewallVpnControls.kt").read_text()
        require("startForegroundService" not in controls and "VpnService" not in controls
                and "LocalDnsVpn" not in controls, "NONDEBUG_CONTROLS_" + variant)
    print("DEBUG_VPN_BOUNDARY_SOURCE_CONTRACT=PASS (device runtime NOT_PROVEN)")


if __name__ == "__main__":
    verify(Path(__file__).resolve().parents[1])
