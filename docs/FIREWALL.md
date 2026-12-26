# PocketDefend · lokale Firewall im internen Android-Test

Die interne Variante enthält einen manuell gestarteten DNS-Filter ab Android 10. Das Release-Quellset enthält weder den VPN-Dienst noch dessen Manifest-Eintrag. Der Produktname, die Signaturkonfiguration und die applicationId bleiben in diesem Entwurf unverändert. Bestehende interne Routen, Präferenzschlüssel und Testkennungen bleiben kompatibel. Die App bezeichnet das Modul als Firewall.

## Stufen und Grenzen

| Stufe | Kumulative exakte DNS-Namen | Auswirkung |
| --- | --- | --- |
| Schnell | Malware | geringster Listenbedarf |
| Standard | zusätzlich Scam | auch bekannte Betrugsziele |
| Privacy | zusätzlich Tracking | mögliche Probleme mit Logins und Analysefunktionen |
| Secure + | zusätzlich Risk | auch legitime Verwaltungsdienste können betroffen sein |

Ein Schutzprofil startet keinen Dienst. Nach eigener Zustimmung und Android-Freigabe belegt die App den VPN-Platz des Profils. Sie lehnt den Start bei erkanntem Fremd-VPN ab. Der einzige geroutete Endpunkt ist 192.0.2.2/32. Android erhält für diesen virtuellen Resolver UDP/53-Antworten, auch für AAAA-Fragen. Direkte Verbindungen und IPv6-Verkehr bleiben außerhalb des Tunnels. Kein Remote-Gateway, IP-Wechsel, HTTPS-Mitlesen, Kill-Switch oder garantierter DNS-Leak-Schutz. Apps mit eigenem DNS, Private DNS, Cache, direkte IPs, TCP-DNS, CNAME-Ketten und abweichende Subdomains können die Bewertung umgehen oder zu Auflösungsfehlern führen. Ein Ausfall des VPN lässt den normalen Netzwerkpfad wieder zu. System-DNS kann unverschlüsselt sein. Keine automatischen Einstellungsänderungen.

Der DNS-Parser prüft Paketlänge, Ziel, Fragmentierung und Frageformat. Nur exakte Treffer erhalten lokal NXDOMAIN. Keine dynamischen Sperren durch KI oder aus HTML. Der Systemresolver verwendet das beim Start ermittelte physische Netzwerk. Maximal 16 parallele Auflösungen, 4,5 Sekunden je Wartefenster, bei Überlast oder ungeeigneter Antwort SERVFAIL. Bei Verlust des Zugangsnetzes wird der Filter gestoppt. Benutzer müssen ihn danach neu starten. Die Statusanzeige belegt die eingerichtete Schnittstelle, keine vollständige Abdeckung. Lokale Warnungen sind freiwillig, ohne Adressen und auf eine pro Minute beschränkt. Keine Fern-Push-Infrastruktur.

## Datenschutz und Bedrohungsmodell

- Nur Debug hat die für diesen Entwurfs-PR freigegebenen Berechtigungen für Netzwerkstatus und Vordergrunddienst (systemExempted). Android schützt den nicht exportierten Dienst über BIND_VPN_SERVICE. Kein Boot-Empfänger oder Always-on. Vor dem Start sind Offenlegung, Nutzerauswahl, Systemfreigabe und ein einmaliges prozesslokales Startsignal nötig.
- Das Protokoll ist standardmäßig aus. Je Modus nur Sperren, DNS-Ereignisse oder Byte-Differenzen aller Schnittstellen bei sichtbarem Bedienfeld. Die letzten 256 Ereignisse liegen im Arbeitsspeicher. Uhrzeiten sind Unix-Minuten. Summen gelten für die gesamte laufende Messung. Kein Browserverlauf, kein Paketinhalt, keine personenbezogenen App-Kennungen. Exporte können trotzdem Rückschlüsse auf Nutzungszeiten zulassen.
- Speichern erfolgt über die Android-Dokumentauswahl. Der Teilen-Dialog gewährt Leserechte an einem einzelnen content-URI. Die App erzeugt keine öffentlichen Weblinks. Die Kopie liegt im eigenen Cache bis zum Leeren, zur nächsten Freigabe oder bis zur Cache-Bereinigung. Empfänger können Kopien behalten.
- Die Diagnose enthält nur Android-API, laufende Stufe, aggregierte Zähler und optional öffentliche Bulletin-Kategorien. Vorschau und expliziter Empfänger vor jeder Weitergabe. Der neue Firebase-AI-Pfad bleibt bis zur Anbieter-, Kosten- und Datenschutzfreigabe ausgeschaltet. Keine automatische Übermittlung, keine Übernahme vorgeschlagener Regeln. Die manuelle Recherche ruft nur den laufenden Monat und bei HTTP 404 den Vormonat über HTTPS auf source.android.com ab. Kein Ausführen von HTML oder Weiterreichen fremder Texte. Ein Treffer ist kein Nachweis einer Infektion.
- [Android-Bulletin Dezember 2026](https://source.android.com/docs/security/bulletin/2026/2026-12-01), [Android VPN](https://developer.android.com/develop/connectivity/vpn), [Play-Deklaration](https://support.google.com/googleplay/android-developer/answer/12564964), [Gemini API](https://ai.google.dev/gemini-api/terms).

## Herkunft und kommerzielle Nutzung

- [ShadowWhisperer BlockLists](https://github.com/ShadowWhisperer/BlockLists/tree/3bfcbd4c573f3f1703b296d1ccb3b321cb23d0bf), Unlicense. Stand 11.12.2026. Nur Malware, Scam, Tracking und Risk. Die vier SHA-256-geprüften Quellen sind normalisiert, sortiert und komprimiert. Keine Wildcards, Downloads im Hintergrund oder Resolver eines Drittanbieters. Aktualisierungen erfordern neue Rechteprüfung, geprüfte Hashes, Tests und ein App-Update. Reproduktion mit python3 tools/firewall_lists.py /pfad/zum/BlockLists-Checkout. Der Laufzeitabgleich prüft Anzahl, Reihenfolge und SHA-256 der entpackten Listen.
- JetBrains Mono, Plus Jakarta Sans, Space Grotesk. OFL 1.1 von [google/fonts](https://github.com/google/fonts/tree/97b86ff6f36da243cc5de16185f9e82eebec2970/ofl). Texte in app/src/main/assets/licenses und im Firewall-Bedienfeld. Vier JPGs ohne nachvollziehbaren Rechtebeleg sind aus dem Android-Ressourcensatz herausgenommen. Für die Architekturansicht wird die freigegebene Universe-Vektorgrafik verwendet.
- Keine pauschale Vertriebsfreigabe. Die Rechtekette der vorhandenen Rastermarken, die Originalität und Namen der Font-Subsets, das vollständige Release-SBOM samt Lizenzhinweisen der SDKs, Firebase-Konditionen, Datenschutz-URL und Herausgeberdaten sind vor Vertrieb zu bestätigen.

## Abnahme auf einem separaten Android-15-Testgerät

1. APK-Hash, Paket, Zertifikat, Test-Merge und Modell dokumentieren. Keine bestehende Installation ersetzen. Netzwerk ohne fremdes VPN und ein Profil mit aktivem Fremd-VPN getrennt prüfen. Ablehnen beider Dialoge, Stoppen, Widerruf, Prozessende und Netzverlust prüfen.
2. Vier Stufen mit kontrollierten DNS-Fixtures und lokalem Testresolver vergleichen. Keine echten verdächtigen Ziele besuchen. NXDOMAIN nur bei passenden Treffern, keine Upstream-Anfrage dafür. Erlaubte A- und AAAA-Anfragen, Zeitüberschreitung und Netzwerkwechsel prüfen. Auswirkungen von Private DNS, IPv6, TCP und eigenem DoH belegen. Latenz, Energie und Speicher messen.
3. Ohne Opt-in keine Einträge und Warnungen. Bei Freigabe Rate-Limit, Sperrbildschirm, Ablehnung, Ringpuffer und Moduswechsel prüfen. Nur eigene Testdaten exportieren. URI-Leserechte, Abbruch, Cache-Löschung und unberechtigten Zugriff prüfen. Bericht ohne Rohdaten und ohne automatischen Versand prüfen.
4. Bei 200 % Schrift und mit TalkBack die Start- und Stoppwege, alle vier Stufen, Freigaben und Fehler prüfen. Play-, Rechts-, Cloud- und Signaturfreigaben bleiben getrennt.

Rollback durch Stoppen der Test-Firewall und Revert des PR-Commits. Keine Schlüsselmigration, kein Löschen bestehender Nutzerdaten.
