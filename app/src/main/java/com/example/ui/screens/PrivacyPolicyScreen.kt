package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R

/** Bundled offline privacy notice. Keep in sync with docs/PLAY-M1-PRIVACY-{DE,EN}.md. */
private data class PrivacySection(val tag: String, val title: String, val body: String)

private fun privacySections(isGerman: Boolean): List<PrivacySection> =
  if (isGerman) {
    listOf(
      PrivacySection(
        "controller",
        "1. Verantwortlicher und Kontakt",
        "PocketDefend. Rechtlicher Herausgeber, ladungsfähige Anschrift und Datenschutzkontakt: [VOR FREIGABE EINTRAGEN]. Dies ist eine Vorabfassung, noch nicht für den öffentlichen Store-Vertrieb freigegeben.",
      ),
      PrivacySection(
        "scope",
        "2. Geltungsbereich",
        "Diese Erklärung gilt für die Android-App PocketDefend. Sie beschreibt alle aktuellen lokalen Geräteprüfungen sowie die optional aktivierbaren Cloud-Notizen und die KI-Beratung.",
      ),
      PrivacySection(
        "access",
        "3. Lokaler Datenzugriff und Zweck",
        "Erst nach deinem aktiven Antippen liest die App Akkuwerte (Ladestand, Status, Temperatur, Spannung, Systemzustand), grobe Speicher- und Wärmesignale, ein lokales Hardware- und Sensorinventar (einzelne Sensortests erst nach weiterer Bestätigung) sowie vom System freigegebene App- und Berechtigungsangaben. Die Schnellprüfung begrenzt große App-Listen je nach Geräteauslastung automatisch.",
      ),
      PrivacySection(
        "security",
        "4. Optionaler System- und Google-Sicherheitscheck",
        "Eine getrennt manuell gestartete Prüfung liest Android-Version, gemeldetes Sicherheitspatchdatum sowie verfügbare Versionsangaben von Google Play-Diensten, Play Store und System-WebView. Es erfolgen keine Online-Schwachstellenabfrage, kein versteckter Malware-Scan und keine Aussage über den tatsächlichen Play-Protect-Status.",
      ),
      PrivacySection(
        "storage",
        "5. Speicherung, Export und Löschung",
        "Diagnose-, Akku-, Hardware- und Berechtigungsergebnisse bleiben ausschließlich flüchtig im Arbeitsspeicher und werden nicht automatisch als Verlauf gespeichert. Darstellungs- und Designwünsche liegen nur lokal auf deinem Gerät; ein Export als Datei (CSV/JSON) erfolgt nur auf deinen ausdrücklichen Wunsch über den Teilen-Dialog. Automatische Cloud-App-Backups sind deaktiviert. Optionale Cloud-Notizen werden erst nach aktiver Google-Anmeldung unter deinem Konto gesichert und können dort jederzeit geändert oder gelöscht werden. Die Firewall protokolliert nur auf Wunsch bis zu 256 Zeilen im Arbeitsspeicher. Enthalten sind Minuten und Ereigniskategorien oder über Android gemessene Byte-Differenzen aller Schnittstellen. Keine Domains, IPs oder Inhalte. Moduswechsel und Leeren entfernen den Puffer. Die Schutzstufe bleibt lokal gespeichert. Beim Teilen entsteht eine Cache-Kopie bis zum nächsten Teilen, manuellen Leeren oder zur Cache-Bereinigung. Gespeicherte oder geteilte Kopien außerhalb der App verwaltest du beim Empfänger.",
      ),
      PrivacySection(
        "network",
        "6. Übermittlung, Cloud-Funktionen und KI",
        "Netzwerkzugriffe erfolgen ausschließlich für von dir ausdrücklich gestartete Online-Funktionen: optionale Anmeldung mit deinem Google-Konto für persönliche Cloud-Notizen sowie optionale Text- und Datenschutzberatung über den integrierten KI-Berater. Ohne deine aktive Nutzung dieser Funktionen sendet die lokale Prüfung keinerlei Diagnosedaten ins Internet. Werbe- oder Tracking-Dienste sind nicht enthalten. Eine manuelle Domainprüfung bleibt lokal. Beim optionalen Abruf des Android-Bulletins sieht Google die IP und den angeforderten Monat. Nur nach Sichtprüfung teilst du eine Diagnose mit einer ausgewählten App. Ein separater Versand der Vorschau an Google Firebase AI ist im aktuellen Firewall-Build gesperrt. Bei freigegebenem DNS-VPN gehen erlaubte Namen über den Android-Resolver an den jeweiligen DNS-Anbieter.",
      ),
      PrivacySection(
        "permission",
        "7. Berechtigungen und Sicherheit",
        "Kein Zugriff auf Kamera, Mikrofon, Standort, Kontakte oder Bedienungshilfen. Das nur im internen Debug-Test verfügbare DNS-VPN benötigt eine gesonderte Freigabe und eine Android-Bestätigung. QA und Release enthalten keinen VPN-Dienst. Es verarbeitet DNS-Namen lokal, nutzt den Netzwerkstatus und läuft als stoppbarer Vordergrunddienst. Ohne Dienstfreigabe erfolgt keine automatische Sperre. Android 13 und neuer fragt für freiwillige Akku- oder Firewall-Warnungen nach einer Mitteilungsberechtigung. Es gibt keinen externen Push-Dienst für Firewall-Treffer.",
      ),
      PrivacySection(
        "legal",
        "8. Rechtsgrundlage und Rechte",
        "Die abschließende rechtliche Einordnung (einschließlich optional genutzter Cloud- und KI-Dienste) erfolgt vor einer öffentlichen Freigabe durch den Herausgeber. Betroffene haben gesetzliche Rechte auf Auskunft, Berichtigung, Löschung, Einschränkung sowie Beschwerde bei einer Datenschutzaufsicht.",
      ),
      PrivacySection(
        "support",
        "9. Supportanfragen und Aufbewahrung",
        "Kontaktdaten oder Hinweise, die außerhalb der App an den Support gesendet werden, sind nicht Bestandteil der lokalen Geräteprüfung. Verantwortliche Stelle, Kontaktweg und Löschfristen für Supportvorgänge werden vor einer öffentlichen Freigabe ergänzt.",
      ),
      PrivacySection(
        "updates",
        "10. Änderungen dieser Erklärung",
        "Fassung: 26.12.2026 – Vorabfassung. Bei Änderungen am Funktionsumfang, an Datenflüssen oder Speicherfristen werden diese Erklärung und die In-App-Ansicht gemeinsam aktualisiert. Vor einer öffentlichen Veröffentlichung wird eine frei erreichbare HTTPS-Datenschutzseite bereitgestellt.",
      ),
    )
  } else {
    listOf(
      PrivacySection(
        "controller",
        "1. Controller and contact",
        "PocketDefend. Legal publisher, postal address and privacy contact: [TO BE COMPLETED BEFORE RELEASE]. This is a draft notice not yet approved for public store distribution.",
      ),
      PrivacySection(
        "scope",
        "2. Scope",
        "This notice covers the Android app PocketDefend. It describes all current on-device checks as well as the optional Cloud Notes and AI Advisor features.",
      ),
      PrivacySection(
        "access",
        "3. On-device access and purpose",
        "Only after explicit user action does the app read battery metrics (level, status, temperature, voltage, health), coarse memory and thermal signals, an on-device hardware and sensor inventory (individual sensor samples only after separate confirmation), and system-visible app and permission details. Quick inspection caps large app lists automatically based on device load.",
      ),
      PrivacySection(
        "security",
        "4. Optional system and Google security check",
        "A separate user-initiated check reads the Android version, reported security patch date, and available version details for Google Play services, Play Store, and the active WebView component. No live vulnerability lookup, hidden malware scan, or Play Protect verification is performed.",
      ),
      PrivacySection(
        "storage",
        "5. Retention, export and deletion",
        "Diagnostic, battery, hardware, and permission results remain transient in memory and are not automatically saved as history. Display preferences stay locally on your device; optional CSV/JSON file exports run only on explicit request via the system share sheet. Automatic cloud app backups are disabled. Optional Cloud Notes are stored under your Google account only after sign-in and can be edited or deleted there at any time. Optional firewall logging keeps up to 256 rows in memory. It records minutes and event categories or changes in Android byte counts across all network interfaces. No domains, IPs or content are logged. Clear or change modes to discard the buffer. The selected level is stored locally. Sharing creates a cached copy until the next share, manual clearing or cache eviction. Copies saved or received elsewhere remain under your control or that of the recipient.",
      ),
      PrivacySection(
        "network",
        "6. Transfers, cloud features and AI",
        "Network access is used solely for online features you explicitly start: optional Google Sign-In for personal Cloud Notes and optional text/privacy guidance in the integrated AI Advisor. Without actively using those features, local inspection sends no diagnostic data over the internet. No advertising or tracking services are included. Manual domain checks stay local. When you request an Android bulletin, Google sees your IP and the requested month. You can share a previewed diagnostic with an app you choose. Separate transmission of the preview to Google Firebase AI is disabled in this firewall build. If the DNS VPN is approved and running, allowed names go to the network DNS provider through the Android resolver.",
      ),
      PrivacySection(
        "permission",
        "7. Permissions and security",
        "No access to the camera, microphone, location, contacts or accessibility services. The DNS VPN is available only in the internal debug build and requires separate approval and Android consent. QA and release contain no VPN service. It processes DNS names locally, checks network state and runs as a foreground service you can stop. No automatic blocking without service approval. Android 13 and later request notification permission for optional battery or firewall alerts. No remote push provider receives firewall events.",
      ),
      PrivacySection(
        "legal",
        "8. Legal basis and rights",
        "Final GDPR legal basis and transfer assessments (including optional cloud and AI services) will be completed by the publisher prior to public release. Data subjects have statutory rights of access, rectification, erasure, restriction, and complaint to a supervisory authority.",
      ),
      PrivacySection(
        "support",
        "9. Support correspondence",
        "Support details sent voluntarily outside the app are not part of on-device diagnostics. Before public release, the responsible entity, contact channel, and retention period for support requests will be confirmed.",
      ),
      PrivacySection(
        "updates",
        "10. Changes to this policy",
        "Version: 26 December 2026 – draft notice. Changes to features, data flows, or retention require updating this notice and the in-app view together. A publicly accessible HTTPS privacy page will be provided before public distribution.",
      ),
    )
  }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyPolicyScreen(
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)
  val german = LocalConfiguration.current.locales[0].language.equals("de", ignoreCase = true)
  val sections = privacySections(german)

  Scaffold(
    modifier = modifier.fillMaxSize().testTag("privacy_policy_screen"),
    containerColor = Color.Transparent,
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = if (german) "Datenschutz & Transparenz" else "Privacy Policy",
            modifier = Modifier.semantics { heading() }.testTag("privacy_policy_title"),
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("privacy_policy_back"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f),
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )
    },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Surface(
        modifier = Modifier.fillMaxWidth().widthIn(max = 860.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(22.dp),
          )
          Text(
            text =
              if (german) "Vorabfassung · nicht zur öffentlichen Verbreitung freigegeben · vor jedem Scan einsehbar"
              else "Draft notice · not approved for public release · readable prior to any scan",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
          )
        }
      }

      sections.forEach { section ->
        Card(
          modifier = Modifier.fillMaxWidth().widthIn(max = 860.dp),
          shape = MaterialTheme.shapes.large,
          colors =
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = section.title,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.semantics { heading() }.testTag("privacy_policy_${section.tag}"),
            )
            Text(
              text = section.body,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(4.dp))
      Button(
        onClick = onBack,
        modifier =
          Modifier.fillMaxWidth()
            .widthIn(max = 860.dp)
            .minimumInteractiveComponentSize()
            .testTag("privacy_policy_back_footer"),
      ) {
        Text(if (german) "Zurück zur Übersicht" else "Back to overview")
      }
    }
  }
}
