package com.example.ui.screens

import android.content.Intent
import android.net.TrafficStats
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.BuildConfig
import com.example.security.firewall.*
import kotlinx.coroutines.*

private const val PROVIDER_APPROVED = false

@Composable
private fun Label(title: String) {
  Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Choice(label: String, selected: Boolean, tag: String, select: () -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)
      .selectable(selected, role = Role.RadioButton, onClick = select),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    RadioButton(selected, onClick = null, modifier = Modifier.padding(10.dp))
    Text(label)
  }
}

@Composable
internal fun FirewallPanel(
  profile: RethinkProfile,
  choose: (RethinkProfile) -> Unit,
  back: () -> Unit,
) {
  BackHandler(onBack = back)
  val active by FirewallSession.active.collectAsState()
  val status by FirewallSession.status.collectAsState()
  Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
    TextButton(onClick = back, modifier = Modifier.heightIn(min = 48.dp)) { Text("Zurück zu den Empfehlungen") }
    Column(
      Modifier.weight(1f).widthIn(max = 760.dp).fillMaxWidth().align(Alignment.CenterHorizontally)
        .verticalScroll(rememberScrollState()).testTag("firewall_panel"),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text("Firewall", style = MaterialTheme.typography.headlineMedium)
      Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Label(status)
          Text("Lokaler DNS-Filter · kein Fernzugang und keine IP-Verschleierung. Apps mit eigenem DNS, direkte IPs und bereits aufgelöste Ziele können den Filter umgehen.")
          if (active == null) {
            Column(Modifier.selectableGroup()) {
              RethinkProfile.entries.forEach { option ->
                Choice(option.title, profile == option, "firewall_level_" + option.name) { choose(option) }
              }
            }
            Text(profile.subtitle)
          } else {
            Text("Aktiv · ${active?.title}. Zum Wechseln zuerst stoppen.")
          }
          Text("ShadowWhisperer · 11.12.2026 · exakte Namen, keine automatische Aktualisierung.",
            style = MaterialTheme.typography.bodySmall)
          FirewallVpnControls(profile)
        }
      }
      LocalDomainCheck(active ?: profile)
      HorizontalDivider()
      TrafficControls(active != null)
      HorizontalDivider()
      BulletinAndDiagnostics()
      HorizontalDivider()
      Notices()
      Spacer(Modifier.height(20.dp))
    }
  }
}

@Composable
private fun LocalDomainCheck(profile: RethinkProfile) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var name by remember { mutableStateOf("") }
  var result by remember(profile) { mutableStateOf("") }
  var checking by remember { mutableStateOf(false) }
  Label("Domain lokal prüfen")
  OutlinedTextField(
    value = name, onValueChange = { name = it.take(254); result = "" },
    singleLine = true, enabled = !checking, label = { Text("Nur Domain, ohne URL") },
    modifier = Modifier.fillMaxWidth(),
  )
  OutlinedButton(enabled = !checking && name.isNotBlank(), onClick = {
    checking = true
    val input = name.trim()
    scope.launch {
      try {
        result = withContext(Dispatchers.IO) {
          val host = DomainRules.canonical(input)
          val hit = FirewallSession.rules(context, profile).match(host)
          if (hit != null) "Listentreffer · $hit. Diese Stufe würde den Namen abweisen. Kein Angriffsnachweis."
          else "Kein exakter Treffer. Das ist keine Sicherheitsfreigabe."
        }
      } catch (_: IllegalArgumentException) {
        result = "Bitte nur einen gültigen Domainnamen eingeben."
      } catch (_: java.io.IOException) {
        result = "Regelliste nicht prüfbar."
      } finally { checking = false }
    }
  }) { Text(if (checking) "Prüfe …" else "Offline prüfen") }
  if (result.isNotEmpty()) Text(result)
}

@Composable
private fun TrafficControls(running: Boolean) {
  val context = LocalContext.current
  val owner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()
  val log = FirewallSession.journal
  val mode by FirewallSession.mode.collectAsState()
  var count by remember { mutableIntStateOf(log.size()) }
  var interval by remember { mutableIntStateOf(10) }
  var message by remember { mutableStateOf("") }
  var pending by remember { mutableStateOf<String?>(null) }
  var share by remember { mutableStateOf<String?>(null) }
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
    val data = pending
    pending = null
    if (uri != null && data != null) {
      scope.launch {
        message = try {
          withContext(Dispatchers.IO) {
            requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
              it.write(data.toByteArray(Charsets.UTF_8))
            }
          }
          "Datei gespeichert."
        } catch (_: Exception) { "Speichern fehlgeschlagen." }
      }
    }
  }
  LaunchedEffect(mode, interval, owner) {
    owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      // Reset the baseline on resume, never account for a hidden interval.
      if (mode == TrafficJournal.Mode.VOLUME) log.volume(0, -1, -1)
      while (isActive) {
        if (mode == TrafficJournal.Mode.VOLUME) {
          log.volume(System.currentTimeMillis(), TrafficStats.getTotalRxBytes(), TrafficStats.getTotalTxBytes())
        }
        count = log.size()
        if (mode == TrafficJournal.Mode.OFF) break
        delay(if (mode == TrafficJournal.Mode.VOLUME) interval * 1000L else 2000L)
      }
    }
  }
  Label("Verkehrsprotokoll · $count / ${TrafficJournal.CAP}")
  Text("Auswahlwechsel leert den Arbeitsspeicher. Nur Minuten, Ereignistyp oder Byte-Differenzen. Keine IPs, Domains, App-Namen oder Inhalte.")
  Column(Modifier.selectableGroup()) {
    TrafficJournal.Mode.values().forEach { option ->
      val label = when (option) {
        TrafficJournal.Mode.OFF -> "Aus"
        TrafficJournal.Mode.BLOCKS -> "Nur DNS-Sperren"
        TrafficJournal.Mode.DNS -> "DNS-Entscheidungen und Fehler"
        TrafficJournal.Mode.VOLUME -> "Gerätevolumen · alle Netzschnittstellen"
      }
      Choice(label, mode == option, "firewall_log_" + option.name) {
        if (option != mode) {
          FirewallSession.configure(option)
          count = 0
          message = ""
        }
      }
    }
  }
  if (mode == TrafficJournal.Mode.VOLUME) {
    Text("Nur solange diese Ansicht sichtbar ist. Mehrfachzählung über virtuelle Schnittstellen ist möglich.")
    OutlinedButton(onClick = { interval = if (interval == 10) 60 else 10 }) {
      Text("Intervall ändern · aktuell $interval Sekunden")
    }
  } else if (mode != TrafficJournal.Mode.OFF && !running) Text("Keine DNS-Aufzeichnung, solange der Filter aus ist.")
  if (count > 0) {
    Text(log.summary())
    Text(log.csv().trimEnd().lines().takeLast(3).joinToString("\n"), style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = {
      pending = log.csv()
      try { save.launch("PocketDefend-Firewall.csv") }
      catch (_: Exception) { pending = null; message = "Dateiauswahl nicht verfügbar." }
    }) { Text("Als CSV speichern") }
    OutlinedButton(onClick = { share = log.csv() }) { Text("Dateilink teilen") }
  }
  TextButton(onClick = {
    log.clear()
    count = 0
    scope.launch {
      message = try {
        withContext(Dispatchers.IO) { removeFirewallCopies(context) }
        "Puffer und lokale Freigabekopien entfernt. Externe Kopien bleiben bestehen."
      } catch (_: Exception) { "Puffer geleert. Freigabekopie konnte nicht entfernt werden." }
    }
  }) { Text("Puffer und Freigabekopien leeren") }
  if (message.isNotBlank()) Text(message)
  share?.let { csv ->
    Confirm("Protokoll freigeben?", "Die gewählte App erhält einen lesbaren Dateilink mit Uhrzeiten und Ereignissen oder Mengen. Die Kopie bleibt bis zum Leeren, zur nächsten Freigabe oder zur Cache-Bereinigung. Empfänger können die Datei behalten.", "Empfänger wählen", { share = null }) {
      share = null
      scope.launch {
        try {
          val intent = withContext(Dispatchers.IO) { trafficShareIntent(context, csv) }
          context.startActivity(Intent.createChooser(intent, "Firewall-Protokoll teilen"))
        } catch (_: Exception) { message = "Freigabe nicht verfügbar." }
      }
    }
  }
}

@Composable
internal fun Confirm(title: String, copy: String, action: String, dismiss: () -> Unit, accept: () -> Unit) {
  AlertDialog(
    onDismissRequest = dismiss,
    title = { Text(title) },
    text = { Text(copy, Modifier.verticalScroll(rememberScrollState())) },
    confirmButton = { TextButton(onClick = accept) { Text(action) } },
    dismissButton = { TextButton(onClick = dismiss) { Text("Abbrechen") } },
  )
}

@Composable
private fun BulletinAndDiagnostics() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var notice by remember { mutableStateOf<AndroidBulletin?>(null) }
  var lookup by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  var result by remember { mutableStateOf("") }
  var report by remember { mutableStateOf<FirewallReport?>(null) }
  Label("Android-Sicherheit")
  Text("Stand 12/2026 · Android 15 ist unter anderem bei Medienverarbeitung und Systemdiensten in den Update-Hinweisen aufgeführt. DNS-Sperren ersetzen kein Systemupdate.")
  Text("EoP = Rechteausweitung · RCE = Codeausführung aus der Ferne · ID = Datenoffenlegung · DoS = Dienstausfall.")
  if (!BuildConfig.OFFLINE_QA) {
    OutlinedButton(enabled = !busy, onClick = { lookup = true }) { Text("Monatsbulletin abrufen") }
    if (lookup) Confirm("Öffentliche Hinweise laden?", "Google (source.android.com) sieht deine IP und die Anfrage für den aktuellen oder vorherigen Monat. Keine Gerätebefunde oder Protokolle werden angehängt.", "Abrufen", { lookup = false }) {
      lookup = false
      notice = null
      result = ""
      busy = true
      scope.launch {
        try { notice = withContext(Dispatchers.IO) { AndroidBulletin.lookup() } }
        catch (_: Exception) { result = "Kein verifizierbares Bulletin abrufbar. Aktualität offen." }
        finally { busy = false }
      }
    }
    notice?.let { Text(it.summary() + ". Die Angaben belegen keine Betroffenheit deines Geräts.") }
    TextButton(onClick = {
      try {
        val source = notice?.url() ?: AndroidBulletin.INDEX
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source)))
      } catch (_: Exception) { result = "Browser nicht verfügbar." }
    }) { Text("Android-Quelle im Browser öffnen") }
  } else {
    Text("Offline-QA: kein Online-Bulletin oder Browser-Aufruf.")
  }
  OutlinedButton(enabled = !busy, onClick = {
    report = FirewallReport.snapshot(Build.VERSION.SDK_INT, notice)
  }) { Text("Diagnose ansehen und senden") }
  if (busy) Text("Anfrage läuft …")
  if (result.isNotBlank()) Text(result)
  report?.let { data ->
    AlertDialog(
      onDismissRequest = { report = null },
      title = { Text("Nur diese Diagnose teilen?") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(data.preview)
          Text("Nur diese Zusammenfassung geht nach deiner Wahl an eine externe App. Keine Rohprotokolle. Der Empfänger kann sie speichern.")
          if (PROVIDER_APPROVED) {
            Text("KI-Auswertung sendet die Vorschau einmalig an Google Firebase AI. Antworten sind Hinweise und ändern keine Filter.")
            OutlinedButton(onClick = {
              report = null
              busy = true
              scope.launch {
                try { result = "KI-Hinweis · " + data.explain(consent = true, providerApproved = PROVIDER_APPROVED) }
                catch (_: Exception) { result = "KI-Auswertung nicht verfügbar." }
                finally { busy = false }
              }
            }) { Text("Einmalig an Google KI senden") }
          } else Text("KI-Versand gesperrt. Die Anbieterfreigabe steht aus.")
        }
      },
      confirmButton = {
        TextButton(onClick = {
          report = null
          val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, data.preview)
          try { context.startActivity(Intent.createChooser(intent, "Diagnose teilen")) }
          catch (_: Exception) { result = "Keine passende App verfügbar." }
        }) { Text("Empfänger wählen") }
      },
      dismissButton = { TextButton(onClick = { report = null }) { Text("Abbrechen") } },
    )
  }
}

@Composable
private fun Notices() {
  val context = LocalContext.current
  var show by remember { mutableStateOf(false) }
  TextButton(onClick = { show = !show }) { Text("Lizenzen für Sperrlisten und Schriften") }
  if (show) {
    val copy by produceState("Lade Lizenztexte …") {
      value = withContext(Dispatchers.IO) {
        listOf("blocklists", "jetbrainsmono", "plusjakartasans", "spacegrotesk").joinToString("\n\n") {
          context.assets.open("licenses/$it.txt").bufferedReader().use { file -> file.readText() }
        }
      }
    }
    Text(copy, style = MaterialTheme.typography.bodySmall)
  }
}
