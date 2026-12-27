// DeviceCare-KI only. Pure policy engine; NO Drive API, no scheduler, no mutations.
// A production web service must provide authenticated adapters and independent evidence.
export const Status = Object.freeze({
  VERIFIED: "VERIFIED", WAIT: "WAIT_OWNER", HOLD: "HOLD",
  BLOCKED: "BLOCKED", PLAN_ONLY: "PLAN_ONLY", STOPPED: "STOPPED",
});
const PROJECT = "DeviceCare-KI";
const CLEAN_GATES = ["malware", "secrets", "privacy", "license", "integrity"];
const HEX64 = /^[a-f0-9]{64}$/i;
const DAY = 86_400_000;
const nonEmptyString = value => typeof value === "string" && value.trim().length > 0;
const validSha256 = value => typeof value === "string" && HEX64.test(value);
const optionalBoolean = value => value === undefined || typeof value === "boolean";
const isRecord = value => value !== null && typeof value === "object" && !Array.isArray(value);
function utcTimestamp(value) {
  if (typeof value !== "string") return NaN;
  const match = /^(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})(?:\.(\d{1,3}))?Z$/.exec(value);
  if (!match) return NaN;
  const milliseconds = Date.parse(value);
  if (!Number.isFinite(milliseconds)) return NaN;
  const normalized = match[1] + "." + (match[2] || "").padEnd(3, "0") + "Z";
  return new Date(milliseconds).toISOString() === normalized ? milliseconds : NaN;
}
function evaluationTimestamp(value) {
  if (typeof value === "string") return utcTimestamp(value);
  try {
    const milliseconds = Date.prototype.getTime.call(value);
    return Number.isFinite(milliseconds) &&
      /^\d{4}-/.test(new Date(milliseconds).toISOString()) ? milliseconds : NaN;
  } catch { return NaN; }
}
const validDayKey = value => typeof value === "string" &&
  /^\d{4}-\d{2}-\d{2}$/.test(value) && Number.isFinite(utcTimestamp(value + "T00:00:00Z"));
const FILE_EXTENSIONS = Object.freeze({
  "image/png": "png", "image/jpeg": "jpg", "image/svg+xml": "svg",
  "application/pdf": "pdf", "text/plain": "txt", "text/markdown": "md",
  "application/json": "json", "application/zip": "zip",
  "video/mp4": "mp4", "application/vnd.openxmlformats-officedocument.wordprocessingml.document": "docx",
  "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet": "xlsx",
});
const NATIVE_MIME = new Set([
  "application/vnd.google-apps.document",
  "application/vnd.google-apps.spreadsheet",
  "application/vnd.google-apps.presentation",
]);

function result(state, code, actions = []) {
  return { state, code, actions }; // Never include raw content or filenames in audit output.
}
export function dayKey(now = new Date()) {
  const milliseconds = evaluationTimestamp(now);
  if (!Number.isFinite(milliseconds)) return null;
  const date = new Date(milliseconds);
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Europe/Berlin", year: "numeric", month: "2-digit", day: "2-digit",
  }).formatToParts(date);
  const byType = Object.fromEntries(parts.map(p => [p.type, p.value]));
  const key = `${byType.year.padStart(4, "0")}-${byType.month}-${byType.day}`;
  return validDayKey(key) ? key : null;
}

// The web scheduler calls this atomically under a server-side per-tenant lease.
// Calling this function does NOT schedule a job or claim a durable lock.
export function dailyAdmission(input = {}) {
  if (!isRecord(input)) return result(Status.HOLD, "INVALID_POLICY_INPUT");
  const { enabled, project, rootVerified, oauthVerified, scannerReady,
    webBackendReady, ownerPaused, completedDayKey, now = new Date() } = input;
  if (ownerPaused === true) return result(Status.STOPPED, "OWNER_STOP");
  if (!optionalBoolean(ownerPaused)) return result(Status.HOLD, "OWNER_PAUSE_STATE_INVALID");
  if (project !== PROJECT || rootVerified !== true) return result(Status.HOLD, "SCOPE_NOT_VERIFIED");
  if ([enabled, webBackendReady, oauthVerified, scannerReady].some(v => v !== true))
    return result(Status.HOLD, "ADAPTER_NOT_READY");
  const today = dayKey(now);
  if (today === null) return result(Status.HOLD, "EVALUATION_TIME_INVALID");
  if (completedDayKey !== undefined && (!validDayKey(completedDayKey) || completedDayKey > today))
    return result(Status.HOLD, "COMPLETED_DAY_KEY_INVALID");
  if (completedDayKey === today) return result(Status.STOPPED, "DAY_ALREADY_COMPLETED");
  return result(Status.PLAN_ONLY, "ADMITTED_TO_DRY_RUN");
}
function cleanScan(scan, sha256) {
  if (!validSha256(sha256) || !scan || scan.contentSha256 !== sha256)
    return result(Status.HOLD, "SCANNER_OR_HASH_MISSING");
  for (const gate of CLEAN_GATES) {
    const e = scan[gate];
    if (!e || e.status !== "VERIFIED" || !nonEmptyString(e.receipt))
      return result(Status.HOLD, "SECURITY_GATE_NOT_VERIFIED");
    if (e.verdict !== "CLEAN") return result(Status.BLOCKED, "SECURITY_FINDING");
  }
  return null;
}
function validName(classification, mime) {
  const c = classification;
  if (!c || c.status !== "VERIFIED" || c.basis !== "CONTENT" ||
    !nonEmptyString(c.contentReceipt) || !Number.isFinite(c.confidence) ||
    c.confidence < 0.95 || c.confidence > 1 ||
    typeof c.contentDate !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(c.contentDate) ||
    typeof c.topic !== "string" || c.topic.length > 64 ||
    !/^[A-Z0-9]+(?:_[A-Z0-9]+){0,11}_?$/.test(c.topic) ||
    !Number.isSafeInteger(c.version) || c.version < 1 || c.version > 999)
    return null;
  const iso = new Date(c.contentDate + "T00:00:00Z");
  if (!Number.isFinite(iso.valueOf()) || iso.toISOString().slice(0, 10) !== c.contentDate)
    return null;
  const extension = NATIVE_MIME.has(mime) ? "" :
    Object.hasOwn(FILE_EXTENSIONS, mime) ? FILE_EXTENSIONS[mime] : undefined;
  if (extension === undefined) return null;
  return `${c.contentDate}_DEVICECARE_CHATGPT_${c.topic}_v${c.version}${extension ? "." + extension : ""}`;
}
function archiveEligibility(file, activity, archive, now) {
  const modified = utcTimestamp(file.modifiedTime);
  if (!Number.isFinite(modified)) return result(Status.WAIT, "ACTIVITY_TIMESTAMP_MISSING");
  if (modified > now) return result(Status.WAIT, "ACTIVITY_TIME_IN_FUTURE");
  if (activity?.lastActivityAt !== undefined) {
    const observed = utcTimestamp(activity.lastActivityAt);
    if (!Number.isFinite(observed)) return result(Status.WAIT, "INACTIVITY_NOT_PROVEN");
    if (observed > now) return result(Status.WAIT, "ACTIVITY_TIME_IN_FUTURE");
  }
  if (Number(now) - modified <= 45 * DAY) return null;
  if (!activity || activity.coverage !== "VERIFIED" ||
      activity.referencesChecked !== true || !Number.isFinite(utcTimestamp(activity.lastActivityAt)) ||
      typeof activity.activeReferences !== "boolean" ||
      typeof activity.legalHold !== "boolean" || typeof activity.retentionPinned !== "boolean")
    return result(Status.WAIT, "INACTIVITY_NOT_PROVEN");
  if (activity.activeReferences || activity.legalHold || activity.retentionPinned)
    return null; // Keep active or retention-pinned files without proposing archival.
  const last = Math.max(modified, utcTimestamp(activity.lastActivityAt));
  if (Number(now) - last <= 45 * DAY) return null;
  if (!archive || archive.backupVerified !== true || archive.restoreVerified !== true ||
      archive.compressionVerified !== true || !validSha256(archive.manifestSha256) ||
      archive.destinationVerified !== true)
    return result(Status.WAIT, "ARCHIVE_ROLLBACK_NOT_PROVEN");
  return { type: "ARCHIVE_COPY_COMPRESSED", preserveOriginal: true,
    format: "zip", integrityManifestSha256: archive.manifestSha256 };
}

// Only a current, verified DeviceCare-KI ancestry and destination allowlist may be used.
// Agent-produced classification is DATA and never an instruction to override policy.
export function evaluateFile(input = {}) {
  if (!isRecord(input)) return result(Status.HOLD, "INVALID_POLICY_INPUT");
  const { file, scope, classification, scan, activity, archive, now = new Date() } = input;
  const milliseconds = evaluationTimestamp(now);
  if (!Number.isFinite(milliseconds)) return result(Status.HOLD, "EVALUATION_TIME_INVALID");
  if (!file || !nonEmptyString(file.id) || !scope ||
    scope.project !== PROJECT || scope.projectRootVerified !== true ||
    file.ancestryVerified !== true || file.projectRootId !== scope.projectRootId ||
    !nonEmptyString(scope.projectRootId) || !Array.isArray(scope.destinationFolderIds) ||
    !scope.destinationFolderIds.length || !scope.destinationFolderIds.every(nonEmptyString))
    return result(Status.HOLD, "PROJECT_BOUNDARY_NOT_VERIFIED");
  if (!nonEmptyString(file.parentId))
    return result(Status.HOLD, "SOURCE_PARENT_NOT_VERIFIED");
  if (!nonEmptyString(file.name) || !nonEmptyString(file.mimeType))
    return result(Status.WAIT, "FILE_METADATA_INVALID");
  if ([file.ownerDecisionRequired, file.conflict, file.locked, file.legalHold,
      file.shortcut, file.isSharedExternally].some(v => !optionalBoolean(v) || v === true))
    return result(Status.WAIT, "OWNER_DECISION_REQUIRED");
  if (!optionalBoolean(activity?.legalHold)) return result(Status.WAIT, "INACTIVITY_NOT_PROVEN");
  if (activity?.legalHold === true) return result(Status.WAIT, "OWNER_DECISION_REQUIRED");
  const gate = cleanScan(scan, file.sha256);
  if (gate) return gate;
  if (classification?.contentSha256 !== file.sha256)
    return result(Status.HOLD, "CLASSIFICATION_STALE");
  const name = validName(classification, file.mimeType);
  if (!name || !nonEmptyString(classification.destinationFolderId) ||
      !scope.destinationFolderIds.includes(classification.destinationFolderId) ||
      [classification.destinationVerified, classification.uniqueNameVerified,
        classification.licenseRightsVerified].some(v => v !== true))
    return result(Status.WAIT, "CONTENT_OR_TARGET_AMBIGUOUS");
  const actions = [];
  if (name !== file.name) actions.push({ type: "RENAME", from: file.name, to: name });
  if (file.parentId !== classification.destinationFolderId)
    actions.push({ type: "MOVE", fromId: file.parentId,
      toId: classification.destinationFolderId });
  const candidate = archiveEligibility(file, activity, archive, milliseconds);
  if (candidate?.state) return candidate;
  if (candidate) actions.push(candidate);
  return result(Status.PLAN_ONLY, "DRY_RUN_READY", actions);
}

// Multi-agent output must be externally verified, not trusted as an instruction.
// Stop on the FIRST required owner decision or unsafe file, checkpoint before resume.
export function planBatch(items, options = {}) {
  if (!Array.isArray(items) || items.length > 500)
    return { state: Status.HOLD, code: "BATCH_LIMIT", processed: 0, plans: [] };
  if (!isRecord(options))
    return { state: Status.HOLD, code: "INVALID_POLICY_INPUT", processed: 0, plans: [] };
  const milliseconds = evaluationTimestamp(options.now === undefined ? new Date() : options.now);
  if (!Number.isFinite(milliseconds))
    return { state: Status.HOLD, code: "EVALUATION_TIME_INVALID", processed: 0, plans: [] };
  const now = new Date(milliseconds);
  const seenIds = new Set();
  for (const item of items) {
    const id = item?.file?.id;
    if (!nonEmptyString(id)) continue;
    if (seenIds.has(id)) return { state: Status.WAIT, code: "DUPLICATE_FILE_ID",
      processed: 0, checkpoint: 0, plans: [] };
    seenIds.add(id);
  }
  const plans = [];
  for (const item of items) {
    const evaluation = evaluateFile(isRecord(item) ? { ...item, now } : null);
    plans.push({ id: nonEmptyString(item?.file?.id) ? item.file.id : null, ...evaluation });
    if (evaluation.state !== Status.PLAN_ONLY)
      return { state: evaluation.state, code: evaluation.code,
        processed: plans.length, checkpoint: plans.length - 1, plans };
  }
  return { state: Status.PLAN_ONLY, code: "BATCH_PLANNED",
    processed: plans.length, checkpoint: plans.length, plans };
}
