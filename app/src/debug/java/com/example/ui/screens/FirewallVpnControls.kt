package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.security.firewall.FirewallSession
import com.example.security.firewall.LocalDnsVpn
import com.example.security.firewall.RethinkProfile

@Composable
internal fun FirewallVpnControls(profile: RethinkProfile) {
  val context = LocalContext.current
  when {
    Build.VERSION.SDK_INT < 29 -> Text("Für das lokale DNS-VPN ist Android 10 oder neuer erforderlich.")
    else -> ConsentControls(context, profile)
  }
}

@RequiresApi(29)
private fun registered(context: Context): Boolean {
  return try {
    val info = context.packageManager.getServiceInfo(ComponentName(context, LocalDnsVpn::class.java), 0)
    info.enabled && !info.exported && info.permission == Manifest.permission.BIND_VPN_SERVICE &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_NETWORK_STATE) == PackageManager.PERMISSION_GRANTED &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.FOREGROUND_SERVICE) == PackageManager.PERMISSION_GRANTED &&
      (Build.VERSION.SDK_INT < 34 || ContextCompat.checkSelfPermission(context,
        Manifest.permission.FOREGROUND_SERVICE_SYSTEM_EXEMPTED) == PackageManager.PERMISSION_GRANTED)
  } catch (_: PackageManager.NameNotFoundException) { false }
}

@RequiresApi(29)
private fun available(context: Context): Boolean {
  if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_NETWORK_STATE) != PackageManager.PERMISSION_GRANTED) return false
  val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
  val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
  return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) &&
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

@RequiresApi(29)
@Composable
private fun ConsentControls(context: Context, profile: RethinkProfile) {
  val active by FirewallSession.active.collectAsState()
  val alerts by FirewallSession.alerts.collectAsState()
  var consent by remember { mutableStateOf(false) }
  var pending by remember { mutableStateOf<RethinkProfile?>(null) }
  var message by remember { mutableStateOf("") }
  val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    FirewallSession.alerts.value = granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    if (!FirewallSession.alerts.value) message = "Warnungen nicht freigegeben."
  }
  fun start(level: RethinkProfile) {
    try {
      check(registered(context) && available(context) && VpnService.prepare(context) == null)
      FirewallSession.requestStart(level)
      ContextCompat.startForegroundService(context, Intent(context, LocalDnsVpn::class.java)
        .setAction(LocalDnsVpn.START).putExtra(LocalDnsVpn.LEVEL, level.name))
      message = ""
    } catch (_: Exception) {
      FirewallSession.requestStart(null)
      message = "Start nicht möglich. Netzwerk und VPN prüfen."
    }
  }
  val system = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    val level = pending
    pending = null
    if (level != null && result.resultCode == Activity.RESULT_OK) start(level)
    else message = "Keine VPN-Freigabe. Filter aus."
  }
  if (active == null) {
    Button(onClick = { consent = true }, enabled = pending == null,
      modifier = Modifier.testTag("firewall_start")) { Text("Lokales DNS-VPN starten") }
  } else {
    Button(onClick = { context.stopService(Intent(context, LocalDnsVpn::class.java)) }) { Text("VPN stoppen") }
  }
  OutlinedButton(onClick = {
    if (alerts) FirewallSession.alerts.value = false
    else if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
        Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
      permissions.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      FirewallSession.alerts.value = NotificationManagerCompat.from(context).areNotificationsEnabled()
      if (!FirewallSession.alerts.value) message = "Android-Benachrichtigungen sind gesperrt."
    }
  }) { Text(if (alerts) "Lokale Warnungen ausschalten" else "Lokal vor Malware- und Betrugstreffern warnen") }
  if (message.isNotBlank()) Text(message)
  if (consent) Confirm("Lokales VPN · " + profile.title,
    "Die Firewall belegt den VPN-Platz bis zum Stoppen und sieht die DNS-Anfragen an ihren virtuellen Resolver. Sie gleicht Namen lokal ab und gibt erlaubte Anfragen an den Android-Resolver des aktuellen Netzes weiter. Der Anbieter kann Namen sehen. Keine Inhaltsprüfung, kein Fernserver, kein Kill-Switch. Das optionale Journal speichert nur Kategorien und Minuten. Aktive andere VPNs bitte beibehalten.",
    "Zustimmen und fortfahren", { consent = false }) {
      consent = false
      try {
        // The disclosure is available without reading any system network or permission state.
        // Never open the platform dialog with missing manifest or runtime prerequisites.
        if (!registered(context)) {
          message = "VPN-Dienst oder Berechtigungen nicht verfügbar. Filter aus."
        } else if (!available(context)) {
          message = "Kein freies Netzwerk oder anderes VPN aktiv. Kein Wechsel."
        } else {
          val intent = VpnService.prepare(context)
          if (intent == null) start(profile)
          else { pending = profile; system.launch(intent) }
        }
      } catch (_: Exception) { pending = null; message = "VPN-Freigabe nicht verfügbar." }
    }
}
