package com.example.security.firewall

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeout

internal object FirewallSession {
  val journal = TrafficJournal()
  val mode = MutableStateFlow(TrafficJournal.Mode.OFF)
  val active = MutableStateFlow<RethinkProfile?>(null)
  val status = MutableStateFlow("DNS-Filter aus")
  val alerts = MutableStateFlow(false)
  private var pendingStart: RethinkProfile? = null

  @Synchronized fun requestStart(profile: RethinkProfile?) { pendingStart = profile }
  @Synchronized fun consumeStart(profile: RethinkProfile): Boolean {
    val match = pendingStart == profile
    pendingStart = null
    return match
  }

  fun configure(next: TrafficJournal.Mode) {
    journal.configure(next)
    mode.value = next
  }

  fun rules(context: Context, profile: RethinkProfile): DomainRules {
    val depth = when (profile) {
      RethinkProfile.FAST -> 1
      RethinkProfile.EVERYDAY -> 2
      RethinkProfile.STRICT_PRIVACY -> 3
      RethinkProfile.LOCKDOWN -> 4
    }
    return DomainRules({ name -> context.assets.open(name) }, depth)
  }
}

/** Only typed aggregates are accepted. No shared chat history or untrusted bulletin text. */
internal class FirewallReport private constructor(val preview: String) {
  companion object {
    fun snapshot(api: Int, bulletin: AndroidBulletin?): FirewallReport {
      val scope = FirewallSession.active.value?.title ?: "aus"
      val publicReport = bulletin?.summary() ?: "kein Online-Abgleich"
      return FirewallReport("Android API $api · DNS-Filter $scope\n" +
        FirewallSession.journal.summary() + "\n" + publicReport)
    }
  }

  suspend fun explain(consent: Boolean, providerApproved: Boolean): String {
    check(consent && providerApproved)
    val prompt = "Erkläre die folgenden Messgrenzen und sichere nächste Schritte kurz auf Deutsch. " +
      "Ein Listentreffer oder eine CVE ist kein Nachweis eines Angriffs. Keine Links, Befehle, " +
      "Sperrregeln oder Vermutungen zu installierten Apps.\n$preview"
    return withTimeout(30_000L) {
      Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
        .generateContent(prompt).text?.take(1800)?.takeIf { it.isNotBlank() }
        ?: error("Keine Auswertung")
    }
  }
}
