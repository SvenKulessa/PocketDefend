package com.example.ui.screens

import android.content.Intent
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.devicecare.DevGuardReport
import com.example.devicecare.DevGuardWorkspace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun MobileDevGuardScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<android.net.Uri?>(null) }
    var report by remember { mutableStateOf<DevGuardReport?>(null) }
    var message by remember { mutableStateOf("Noch keine Prüfung.") }
    var job by remember { mutableStateOf<Job?>(null) }
    var picking by remember { mutableStateOf(false) }
    val busy = job != null
    fun leave() { job?.cancel(); onBack() }
    BackHandler { leave() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        picking = false
        selected = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        report = null
        message = if (selected == null) "Keine Auswahl." else "Ordner ausgewählt. Prüfung manuell starten."
    }
    fun scan(hash: Boolean) {
        val uri = selected ?: return
        if (job != null || picking) return
        report = null
        message = "Prüfung läuft."
        job = scope.launch {
            try {
                report = withContext(Dispatchers.IO) {
                    DevGuardWorkspace.scan(context.applicationContext.contentResolver, uri, hash)
                }
                message = "Lokale Beobachtung, keine Sicherheitsfreigabe."
            } catch (cancelled: CancellationException) {
                message = "Prüfung abgebrochen."
                throw cancelled
            } catch (_: Exception) {
                message = "Prüfung nicht bestätigt: Ordner, Provider, Zugriff oder Dateistand nicht zulässig."
            } finally { job = null }
        }
    }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = ::leave, modifier = Modifier.heightIn(min = 48.dp)) { Text("Zurück") }
            Text("Mobile DevGuard", style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() })
            Text("PocketDefend Workspace-Audit · READ_ONLY. Nur ausgewählte lokale Unterordner, keine Rekursion, kein Upload, keine Löschung.")
            Text("Dateinamen mit Schutzmerkmalen werden ausgeschlossen. Unbekannte Geheimnisse in erlaubten Dateien sind nicht erkennbar. SHA-256 liest deren Inhalt lokal; keine Malware- oder Signaturprüfung.")
            Button(onClick = {
                selected = null; report = null; picking = true
                try { picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                catch (_: RuntimeException) { picking = false; message = "Ordnerwahl nicht verfügbar." }
            }, enabled = !busy && !picking, modifier = Modifier.heightIn(min = 48.dp).testTag("devguard_pick")) {
                Text("Lokalen Arbeitsordner auswählen")
            }
            Button(onClick = { scan(false) }, enabled = selected != null && !busy && !picking,
                modifier = Modifier.heightIn(min = 48.dp).testTag("devguard_metadata")) { Text("Metadaten prüfen") }
            OutlinedButton(onClick = { scan(true) }, enabled = selected != null && !busy && !picking,
                modifier = Modifier.heightIn(min = 48.dp).testTag("devguard_hash")) { Text("SHA-256 lokal berechnen") }
            if (busy) OutlinedButton(onClick = { job?.cancel() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Abbrechen") }
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(message)
                report?.let {
                    Text(if (it.complete) "Begrenzte Prüfung abgeschlossen" else "Teilprüfung – unvollständig")
                    Text("Einträge: ${it.entries} · geschützt: ${it.protectedEntries} · Unterordner: ${it.directories}")
                    Text("Geeignete Dateien: ${it.eligibleFiles} · übersprungen: ${it.skipped}")
                    Text("Gehasht: ${it.hashed} · Bytes: ${it.bytes}")
                    it.aggregate?.let { digest -> Text("SHA-256 (Aggregat der beobachteten Dateihashes): $digest") }
                    Text("Keine Dateinamen oder Inhalte im Bericht. Keine Wiederherstellungs- oder Löschfreigabe.")
                }
            }
        }
    }
}
