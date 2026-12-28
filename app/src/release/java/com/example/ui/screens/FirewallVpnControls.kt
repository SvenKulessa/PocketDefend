package com.example.ui.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.example.security.firewall.RethinkProfile

@Composable
internal fun FirewallVpnControls(profile: RethinkProfile) {
  Text("Nur lokale Einzelprüfung · " + profile.title + ". In diesem Build ist kein VPN-Dienst enthalten.")
}
