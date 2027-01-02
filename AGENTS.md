# AGENTS.md — PocketDefend repository execution policy

Version: MIGRATION-P0-1 | 2026-11-18. Scope: DeviceCare-KI only.

## Repository authority
This is the sole repository-wide operating policy. The prior
[AI-DeviceCare AGENTS.md](https://github.com/SvenKulessa/AI-DeviceCare/blob/main/AGENTS.md)
is a reference for approved patterns, not an independent authorization here.
Preserve the single existing Gradle root `settings.gradle.kts` and `:app`,
applicationId, Firebase/Cloud and UI features. Do not bulk-overwrite them with
the former multi-module project. Proven features may be ported as isolated slices.

## Execution and evidence
Work on feature/fix branches and use pull requests. Confirm current main and
open PRs, map Android capability and privacy boundaries, implement the smallest
compatible change, run applicable unit/negative tests, Android lint, build and
security/license scans. Record precise commit SHA, run ID, exit status, APK
hash and signing certificate. No merge while CI or device acceptance is missing.
Do not invent test results. Supply rollback instructions. Only the owner may
approve Google Play publishing and production release signing.

## Safety and consent
No root, ADB, AccessibilityService automation, broad hidden package access,
stealth diagnostics, third-party cache clearing or unapproved permissions.
Device findings must distinguish local evidence from unproven external
freshness, CVEs, Play Protect, Play System patch, OEM OTA and malware verdicts.
No automated changes to Android/Google settings. Sensitive scans require
user initiation, minimal collection, bounded resource budgets and redaction.

Optional Firebase Auth, Firestore and Firebase AI are separate opt-in cloud
data paths: never upload local security evidence automatically. Keep Firebase
configuration and signing keys out of the repository. Never replace or expose
an existing production signing key. Debug APKs are signed for internal testing
and are not production-ready or suitable for Google Play distribution.

## Merge / release gates
Require green Gradle unit tests, lint, signed-debug APK validation, Trivy
vulnerability/secret/license scan and manifest review. Before any public Play
release, independently verify consent, Firebase data rules, package signature
continuity, accessibility, real-device Android 15, privacy policy, Data Safety
and release provenance. Do not create a release key on CI for a production build.


## Cross-repository execution — owner direction 2026-11-18

Adopt the execution pattern of [CAPITAL-AI Root AGENTS.md](https://github.com/SvenKulessa/Capital-AI/blob/main/AGENTS.md), contract `SOLO_MAINTAINER_FLOW@2`, **as repository-local practice**. This root file remains the only authorizing instruction here. No foreign workflow, rule, check, provider credential, deploy authorization or finance-specific regulation is imported.

- **One-pass convergence:** inspect current main, this root policy, open PRs/issues and the actual affected checks once; reuse existing evidence and prioritize a single smallest complete change. Prefer repairing an existing scoped PR to opening a competing PR. Classify old PRs as MERGE_READY, REPAIR, SUPERSEDED, BLOCKED or NOT_PROVEN against exact SHAs; close only verified duplicates/superseded work with a link.
- **Execution-first:** analyze → implement → relevant positive/negative tests → repair bounded failures → review actual CI/rulesets/reviews → merge when legitimately authorized and fully green → verify new main. Do not create empty milestone PRs or redundant evidence-only branches. Never claim a blocked gate is green.
- **Merge immediately when eligible:** this owner instruction delegates safe repository-local *code PR* merging within active protections, using the merge method actually permitted by that repository. Check current base/head SHA, mergeability, all relevant CI/security/license checks, review threads and requested reviewers; use an expected-head-SHA guard. For critical auth, secrets, data, signing, release/publishing, paid actions and missing human approvals: stop the particular protected action and report BLOCKED instead of weakening gates. No standalone approval loop for routine code when checks and existing authorization suffice.
- **Domain orchestration:** select one accountable primary domain among PRODUCT, MARKET, PLATFORM, TRUST, GROWTH. Invoke fit-for-purpose specialists (Android/mobile, accessibility, AI/data, app security, compliance, release) from the advisory [CAPITAL-AI skill registry](https://github.com/SvenKulessa/Capital-AI/blob/main/.agents/skills/registry.json) and this repository's actual local tools. Specialists exchange evidence only, not new permissions or independent policies.
- **Backlog hygiene:** reconcile issues to code/PRs on each scoped run; deduplicate and link cause to fix. Close confirmed finished/superseded issues only after code and checks prove resolution. Keep release and deployment approval boundaries intact.

This addendum does not change branch protection, required checks, action permissions or production/release gates.

## Approved UI branding — DeviceCare KI Universe v1.0 (owner, 2026-11-19)

Use `docs/brand/APPROVED-UNIVERSE-V1.md` and `assets/branding/approved/` as the
visual source of truth for all new screens and maintenance of existing surfaces.
The official brand uses an original shield/device/chip/orbit motif, seven named
colors and accessible Material3 semantics. Existing explicit user-selected legacy
palettes remain supported for backwards compatibility; never use those as a
new feature's visual default. No copyrighted film assets. Never present mocked
scores, Play Protect state, device health or marketing imagery as live evidence.
Preserve existing privacy and production-signing gates.

## HOLD/BLOCKED aktiv auflösen — SOLO2_HOLD_RESOLUTION@1

Owner-Auftrag 2026-12-05; gilt für die Arbeit in diesem Repository.
HOLD bezeichnet eine gesperrte Aktion, BLOCKED ein konkret blockiertes
Arbeitsergebnis. Beide benötigen eine Begründung und einen bearbeitbaren
Auflösungspfad; sie sind kein pauschaler Arbeitsstopp.

- **Begründen:** Im bestehenden PR/Task die betroffene Aktion, Ursache,
  Quelle der Sperre (aktueller Auftrag, Root-Regel, aktiver GitHub-Schutz,
  fehlendes Recht oder konkreter technischer Befund), Auswirkung,
  zuständige Rolle und das prüfbare Auflösungskriterium festhalten.
  Technische Fehler, fehlende Evidence, laufende Checks und fehlende
  Berechtigungen getrennt behandeln. Laufende Checks als WAIT, unbekannte
  Ergebnisse als NOT_PROVEN führen; keinen Erfolg ableiten.
- **Korrelieren:** Aktuellen Main-, PR-Head- und tatsächlich getesteten SHA,
  relevante Checks/Run-IDs, Dateischnittmengen und semantische Abhängigkeiten
  gezielt abgleichen. Gültige Evidence verlinken und wiederverwenden.
  Nur durch einen relevanten Diff, eine geänderte Abhängigkeit oder einen
  nachgewiesenen Fehler ungültige Nachweise neu erheben.
- **Bearbeiten:** Innerhalb des aktuellen autorisierten Scopes die kleinste
  vollständige reversible Reparatur im vorhandenen Scope-PR umsetzen,
  passende Prüfungen ausführen und deren tatsächliches Ergebnis auswerten.
  Höchstens zwei sachlich verschiedene Reparaturansätze; kein Blind-Retry.
  Ein blockierter Pfad hält unabhängige autorisierte Arbeit nicht auf.
- **Freigabe prüfen:** Eine aktuelle ausdrückliche Owner-Anweisung kann
  frühere auftragsbezogene HOLDs nur im tatsächlich freigegebenen Scope
  ersetzen. Die Zuordnung von alter Sperre, neuer Autorisierung und
  erlaubter Aktion nachvollziehbar festhalten. Kein Entfernen einer Sperre
  aufgrund von Alter, RAG, Logs, CI-Erfolg, Score oder Graphzustand.
  Fehlende Toolrechte, Kosten-, Lizenz-, Security- und Produktionsgrenzen
  durch die jeweils erforderliche reale Voraussetzung auflösen.
- **Abschließen:** Vorherigen Status, Reparatur/Autorisierungsquelle,
  geprüften SHA, Ergebnisnachweis und Restgrenzen im bestehenden PR/Task
  aktualisieren. Erst nach erfülltem Auflösungskriterium die konkrete
  Sperre als aufgehoben dokumentieren. Mergefähigkeit separat anhand der
  lokalen Root-Regeln, aktiven Rulesets, relevanten Checks, Reviews und
  aktuellen Main/Head-SHAs prüfen; Merge mit Head-SHA-Absicherung.
  Implementiert, getestet, mergefähig, gemergt und live verifiziert bleiben
  getrennte Aussagen.
- **Gezielt eskalieren:** Bleibt eine echte Owner-Entscheidung, fehlende
  Berechtigung oder ein materielles Risiko offen, Ursache, bereits geprüfte
  Ansätze und kleinste notwendige Entscheidung nennen. Bereits erteilte
  gültige Autorisierung nicht erneut anfordern.

Diese Arbeitsregel ergänzt den vorhandenen PR-/Evidence-Pfad. Sie schafft
keinen neuen Required Check, Pflichtreport, Scheduler, Orchestrator oder
Providerzugang und erteilt keine pauschale Merge-, Deploy-, Publishing- oder
Kostenfreigabe. Lokale Geräte-, Review-, Release- und Sicherheitsbedingungen
bleiben maßgeblich; fremde Repository-Regeln werden nicht importiert.


## PocketDefend branding — E17

PocketDefend is the current product display name. Preserve technical identifiers, signing, IAM project keys, historical evidence and required CI checks.

## SYMBIOSIS_ORCHESTRA_V2 — project-local continuity (V5)

This section adds a working process, not authorization. The current root policy,
active GitHub protection, existing grants and action-specific HOLDs remain in
force. Before scoped project work, read the assigned domain's existing private
Notion task registry and reconcile the task ID, revision, current main/head,
dependencies, evidence, actual permissions and conflicts. Map the existing five
root domains to PD-PRODUCT, PD-MARKET, PD-PLATFORM, PD-TRUST and PD-GROWTH;
SUNNY coordinates. Do not infer identity, permission or a new chat from a label.

RECOVER → RECONCILE → ROUTE/PULL → CLAIM/ACK → EXECUTE → VALIDATE → DOCUMENT
(writeback/readback) → HANDOVER → REPULL. Notion is a persistent inbox, never
an atomic lock, admission or proof of execution. Reuse verified evidence and
existing task IDs; prevent conflicting writes, do not self-authorize. Use the
existing status vocabulary DISCOVERED, READY, RUNNING, WAIT_OWNER, BLOCKED,
REVIEW, DONE, HOLD; ACK is evidence, not a substitute for authorization. DONE
requires actual acceptance. At an empty runnable queue, reconcile current
GitHub issues/PRs/CI and read the inbox again. Checkpoint on limits or blockers;
no invented background execution, repetitive retries, or duplicate registry.
Report real outcomes, counts and remaining acceptance criteria.

The owner-approved separate offline QA3 package (#52, test-only draft) is an
isolated device-test exception, not a merge/release exception. Preserve all
existing app installations, package IDs and signing continuity; never merge the
QA3 packaging draft, publish its artifact, or use its temporary key in production.
No network, cloud, VPN, backup or production-key activation in the offline test.
Private QA evidence stays private. Actual device UX/Frame-Time acceptance of
#51 and device VPN/consent acceptance of #38 remain separate; check any shared
file scope before sequential integration. No root-policy or gate relaxation.

## ACOPY invocation syntax — U7-ACODE-ROUTING R7

For owner-authorized noninteractive Android terminal work, perform a syntax preflight before presenting the single copyable block. Use `acopy COMMAND [ARG...]`; for multi-step scripts use `acopy sh -s <<'ACODE'` with the exact closing delimiter `ACODE` on its own line. Diagnostics: `acopy --probe` or `acopy --config`; redact sensitive output. Argumentless `acopy` and `COMMAND | acopy` are prohibited. Do not capture interactive authentication, credentials or keys. Keep actual task/UTC/SHA/exit evidence, native clipboard ACK, bridge ACK and independent target readback distinct. Syntax validity is not execution/admission. The existing project policy, isolation, device, CI, security, cost and HOLD requirements remain unchanged. No new runtime, registry, permission, workflow or mandatory check.
