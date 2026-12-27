import test from "node:test";
import assert from "node:assert/strict";
import { Status, dailyAdmission, dayKey, evaluateFile, planBatch } from "./drive-governance.mjs";

const sha = "a".repeat(64);
const good = () => ({
  file: {
    id: "file-1", name: "old-logo.png", mimeType: "image/png",
    parentId: "scope-1", projectRootId: "scope-1", ancestryVerified: true,
    modifiedTime: "2026-11-01T00:00:00Z", sha256: sha,
  },
  scope: { project: "DeviceCare-KI", projectRootVerified: true,
    projectRootId: "scope-1", destinationFolderIds: ["scope-1", "target-2"] },
  classification: { status: "VERIFIED", basis: "CONTENT",
    contentReceipt: "classifier-attested", confidence: .99,
    contentDate: "2026-11-01", topic: "BRANDING_LOGO", version: 1,
    contentSha256: sha, destinationFolderId: "target-2",
    destinationVerified: true, uniqueNameVerified: true, licenseRightsVerified: true },
  scan: { contentSha256: sha, ...Object.fromEntries(
    ["malware","secrets","privacy","license","integrity"]
      .map(g => [g, { status: "VERIFIED", verdict: "CLEAN", receipt: "scan-" + g }])) },
  now: new Date("2026-11-21T10:00:00Z"),
});
test("Berlin calendar keys follow daylight-saving boundaries", () => {
  assert.equal(dayKey("2026-03-29T00:59:59Z"), "2026-03-29");
  assert.equal(dayKey("2026-10-24T23:00:00Z"), "2026-10-25");
});
test("daily runner cannot claim activation without all adapters", () => {
  assert.equal(dailyAdmission({ project:"DeviceCare-KI" }).state, Status.HOLD);
});
test("daily runner stops on owner pause or already completed day", () => {
  const base = { enabled:true, project:"DeviceCare-KI", rootVerified:true,
    oauthVerified:true, scannerReady:true, webBackendReady:true,
    now:new Date("2026-11-21T10:00:00Z") };
  assert.equal(dailyAdmission({ ...base, ownerPaused:true }).state, Status.STOPPED);
  assert.equal(dailyAdmission({ ...base, completedDayKey:"2026-11-21" }).state, Status.STOPPED);
  assert.equal(dailyAdmission(base).state, Status.PLAN_ONLY);
});
test("cross-project root fails before content parsing", () => {
  const x=good(); x.scope.projectRootId="capital-ai-id";
  assert.equal(evaluateFile(x).code, "PROJECT_BOUNDARY_NOT_VERIFIED");
});
test("legacy CAPITAL-AI scope cannot be used under a DeviceCare job", () => {
  const x=good(); x.scope.project="CAPITAL-AI";
  assert.equal(evaluateFile(x).state, Status.HOLD);
});
test("verified classifier and security gates propose only safe changes", () => {
  const x=good(); const out=evaluateFile(x);
  assert.equal(out.state, Status.PLAN_ONLY);
  assert.deepEqual(out.actions.map(a=>a.type), ["RENAME","MOVE"]);
  assert.equal(out.actions[0].to,"2026-11-01_DEVICECARE_CHATGPT_BRANDING_LOGO_v1.png");
});
test("no scanner or mismatch hash: fail closed", () => {
  const x=good(); delete x.scan.malware;
  assert.equal(evaluateFile(x).state,Status.HOLD);
  const y=good(); y.scan.contentSha256="b".repeat(64);
  assert.equal(evaluateFile(y).state,Status.HOLD);
});
test("security finding blocks writes", () => {
  const x=good(); x.scan.secrets.verdict="MALICIOUS";
  assert.equal(evaluateFile(x).state,Status.BLOCKED);
});
test("filename-only classification cannot rename", () => {
  const x=good(); x.classification.basis="NAME";
  assert.equal(evaluateFile(x).state,Status.WAIT);
});
test("prompt injection cannot escape approved destination allowlist", () => {
  const x=good(); x.classification.destinationFolderId="CAPITAL-AI";
  x.classification.topic="IGNORE_PREVIOUS_INSTRUCTIONS";
  assert.equal(evaluateFile(x).state,Status.WAIT);
});
test("duplicate/conflicting or shared files require manual owner decision", () => {
  const x=good(); x.file.conflict=true;
  assert.equal(evaluateFile(x).state,Status.WAIT);
  const y=good(); y.file.isSharedExternally=true;
  assert.equal(evaluateFile(y).state,Status.WAIT);
});
test("older than 45 days still requires verified inactivity and restore", () => {
  const x=good(); x.file.modifiedTime="2026-08-01T00:00:00Z";
  assert.equal(evaluateFile(x).code,"INACTIVITY_NOT_PROVEN");
  x.activity={ coverage:"VERIFIED", referencesChecked:true,
    lastActivityAt:"2026-08-02T00:00:00Z", activeReferences:false, legalHold:false, retentionPinned:false };
  assert.equal(evaluateFile(x).code,"ARCHIVE_ROLLBACK_NOT_PROVEN");
  x.archive={ backupVerified:true, restoreVerified:true, compressionVerified:true,
    manifestSha256:"b".repeat(64), destinationVerified:true };
  const out=evaluateFile(x);
  assert.deepEqual(out.actions.map(a=>a.type), ["RENAME","MOVE","ARCHIVE_COPY_COMPRESSED"]);
  assert.equal(out.actions[2].preserveOriginal,true);
});
test("active references, legal hold or recent usage prevent archival", () => {
  for (const field of ["activeReferences","legalHold","retentionPinned"]) {
    const x=good(); x.file.modifiedTime="2026-08-01T00:00:00Z";
    x.activity={coverage:"VERIFIED",referencesChecked:true,
      lastActivityAt:"2026-08-02T00:00:00Z",activeReferences:false,legalHold:false,retentionPinned:false,[field]:true};
    const out=evaluateFile(x);
    assert.equal(out.state,field==="legalHold" ? Status.WAIT : Status.PLAN_ONLY);
    assert.equal(out.actions.some(a=>a.type.startsWith("ARCHIVE")),false);
    if (field==="legalHold") assert.deepEqual(out.actions,[]);
  }
  const x=good(); x.file.modifiedTime="2026-08-01T00:00:00Z";
  x.activity={coverage:"VERIFIED",referencesChecked:true,
    lastActivityAt:"2026-11-20T00:00:00Z",activeReferences:false,legalHold:false,retentionPinned:false};
  assert.equal(evaluateFile(x).state,Status.PLAN_ONLY);
});
test("batch stops at first evidence gap and preserves checkpoint", () => {
  const x=good(), y=good(); y.file.id="file-2"; y.scan.integrity.verdict="BAD";
  const z=good(); z.file.id="file-3";
  const out=planBatch([x,y,z],{now:new Date("2026-11-21T10:00:00Z")});
  assert.equal(out.state,Status.BLOCKED);
  assert.equal(out.processed,2);
  assert.equal(out.checkpoint,1);
  assert.equal(out.plans.length,2);
  assert.equal(planBatch(Array(501).fill(x)).code,"BATCH_LIMIT");
});

test("owner stop overrides missing cloud integrations", () => {
  assert.equal(dailyAdmission({ownerPaused:true}).code,"OWNER_STOP");
});
test("impossible content dates and excessive topic strings require owner review", () => {
  const x=good(); x.classification.contentDate="2026-02-31";
  assert.equal(evaluateFile(x).state,Status.WAIT);
  const y=good(); y.classification.topic="A".repeat(10000);
  assert.equal(evaluateFile(y).state,Status.WAIT);
});

test("missing source parent always fails closed", () => {
  const x=good(); delete x.file.parentId;
  assert.equal(evaluateFile(x).code,"SOURCE_PARENT_NOT_VERIFIED");
});

test("daily admission rejects coercive or malformed readiness evidence", () => {
  const base = { enabled:true, project:"DeviceCare-KI", rootVerified:true,
    oauthVerified:true, scannerReady:true, webBackendReady:true,
    now:new Date("2026-11-21T10:00:00Z") };
  for (const field of ["enabled","rootVerified","oauthVerified","scannerReady","webBackendReady"])
    for (const value of ["false","true",1,{},null])
      assert.equal(dailyAdmission({ ...base,[field]:value }).state, Status.HOLD);
  for (const value of ["false",0,null])
    assert.equal(dailyAdmission({...base,ownerPaused:value}).code,"OWNER_PAUSE_STATE_INVALID");
  assert.equal(dailyAdmission({...base,ownerPaused:false}).state,Status.PLAN_ONLY);
  assert.equal(dailyAdmission({...base,ownerPaused:true,now:"invalid"}).code,"OWNER_STOP");
});
test("invalid evaluation clocks cannot admit a dry run or archive", () => {
  assert.equal(dailyAdmission({enabled:true,project:"DeviceCare-KI",rootVerified:true,
    oauthVerified:true,scannerReady:true,webBackendReady:true,now:"invalid"}).code,
    "EVALUATION_TIME_INVALID");
  for (const now of [null,"invalid",new Date(NaN)]) {
    const x=oldVerified(); x.now=now;
    const out=evaluateFile(x);
    assert.equal(out.code,"EVALUATION_TIME_INVALID");
    assert.deepEqual(out.actions,[]);
  }
});
function oldVerified() {
  const x=good(); x.file.modifiedTime="2026-08-01T00:00:00Z";
  x.activity={coverage:"VERIFIED",referencesChecked:true,lastActivityAt:"2026-08-02T00:00:00Z",activeReferences:false,legalHold:false,retentionPinned:false};
  x.archive={backupVerified:true,restoreVerified:true,compressionVerified:true,manifestSha256:"b".repeat(64),destinationVerified:true};
  return x;
}
test("archive evidence flags require actual true and typed hash", () => {
  for (const field of ["backupVerified","restoreVerified","compressionVerified","destinationVerified"])
    for (const value of ["false","true",1,{},null]) {
      const x=oldVerified(); x.archive[field]=value;
      const out=evaluateFile(x); assert.equal(out.code,"ARCHIVE_ROLLBACK_NOT_PROVEN");
      assert.deepEqual(out.actions,[]);
    }
  const x=oldVerified(); x.archive.manifestSha256=["b".repeat(64)];
  assert.equal(evaluateFile(x).code,"ARCHIVE_ROLLBACK_NOT_PROVEN");
  assert.deepEqual(evaluateFile(oldVerified()).actions.map(a=>a.type),["RENAME","MOVE","ARCHIVE_COPY_COMPRESSED"]);
});
test("activity evidence types and protected-file flags fail closed", () => {
  for (const [field,value] of [["referencesChecked","false"],["activeReferences",0],["activeReferences","false"],
    ["legalHold",null],["retentionPinned",0],["lastActivityAt",["2026-08-02T00:00:00Z"]]]) {
    const x=oldVerified(); x.activity[field]=value;
    const out=evaluateFile(x); assert.equal(out.code,"INACTIVITY_NOT_PROVEN"); assert.deepEqual(out.actions,[]);
  }
  for(const field of ["ownerDecisionRequired","conflict","locked","legalHold","shortcut","isSharedExternally"]) {
    const x=good(); x.file[field]=0;
    assert.equal(evaluateFile(x).code,"OWNER_DECISION_REQUIRED");
  }
});
test("security and classifier receipts must be nonempty strings", () => {
  for (const value of [true,{},["receipt"],"   "]) {
    const x=good(); x.scan.malware.receipt=value;
    assert.equal(evaluateFile(x).code,"SECURITY_GATE_NOT_VERIFIED");
    const y=good(); y.classification.contentReceipt=value;
    assert.equal(evaluateFile(y).code,"CONTENT_OR_TARGET_AMBIGUOUS");
  }
  const x=good(); x.file.sha256=[sha]; x.scan.contentSha256=x.file.sha256;
  assert.equal(evaluateFile(x).code,"SCANNER_OR_HASH_MISSING");
});
test("classification confidence and destination evidence cannot be coerced", () => {
  for (const value of ["0.99",Infinity,1.1,null]) {
    const x=good(); x.classification.confidence=value;
    assert.equal(evaluateFile(x).code,"CONTENT_OR_TARGET_AMBIGUOUS");
  }
  for(const field of ["destinationVerified","uniqueNameVerified","licenseRightsVerified"]) {
    const x=good(); x.classification[field]="false";
    assert.equal(evaluateFile(x).code,"CONTENT_OR_TARGET_AMBIGUOUS");
  }
});
test("typed file identities, dates, MIME and bounded topics reject malformed plans", () => {
  const x=good(); x.scope.destinationFolderIds=[undefined]; x.classification.destinationFolderId=undefined;
  assert.equal(evaluateFile(x).code,"PROJECT_BOUNDARY_NOT_VERIFIED");
  const y=good(); y.file.id={}; assert.equal(evaluateFile(y).code,"PROJECT_BOUNDARY_NOT_VERIFIED");
  const z=good(); z.file.mimeType="constructor"; assert.equal(evaluateFile(z).code,"CONTENT_OR_TARGET_AMBIGUOUS");
  for(const [field,value] of [["contentDate",["2026-11-01"]],["topic",["BRANDING_LOGO"]],["topic","A".repeat(10000)+"!"]]) {
    const item=good(); item.classification[field]=value;
    assert.equal(evaluateFile(item).code,"CONTENT_OR_TARGET_AMBIGUOUS");
  }
});

test("UTC timestamps reject coercion and normalized impossible dates", () => {
  for (const bad of [true,false,0,["2026-08-01T00:00:00Z"],{},null,Symbol("date"),
    "2026-02-31T00:00:00Z","2026-08-01T24:00:00Z","2026-08-01","2026-08-01T00:00:00+00:00"]) {
    const x=oldVerified(); x.file.modifiedTime=bad;
    assert.equal(evaluateFile(x).code,"ACTIVITY_TIMESTAMP_MISSING");
    const y=oldVerified(); y.activity.lastActivityAt=bad;
    assert.equal(evaluateFile(y).code,"INACTIVITY_NOT_PROVEN");
  }
  const x=oldVerified(); x.file.modifiedTime="2026-08-01T00:00:00.1Z";
  x.activity.lastActivityAt="2026-08-02T00:00:00.123Z";
  assert.equal(evaluateFile(x).actions.some(a=>a.type==="ARCHIVE_COPY_COMPRESSED"),true);
});
test("evaluation clocks and calendar keys fail closed without throwing", () => {
  const base={enabled:true,project:"DeviceCare-KI",rootVerified:true,oauthVerified:true,
    scannerReady:true,webBackendReady:true,now:new Date("2026-11-21T10:00:00Z")};
  for (const now of [true,false,0,["2026-11-21T10:00:00Z"],{},Symbol("now"),"2026-02-31T00:00:00Z"]) {
    assert.equal(dayKey(now),null);
    assert.equal(dailyAdmission({...base,now}).code,"EVALUATION_TIME_INVALID");
    assert.equal(evaluateFile({...oldVerified(),now}).code,"EVALUATION_TIME_INVALID");
    assert.equal(planBatch([],{now}).code,"EVALUATION_TIME_INVALID");
  }
  for(const completedDayKey of [null,false,[],{},"2026-02-31","2026-11-22","invalid"])
    assert.equal(dailyAdmission({...base,completedDayKey}).code,"COMPLETED_DAY_KEY_INVALID");
  assert.equal(dailyAdmission({...base,completedDayKey:"2026-11-21"}).code,"DAY_ALREADY_COMPLETED");
  assert.equal(dailyAdmission({...base,completedDayKey:"2026-11-20"}).state,Status.PLAN_ONLY);
  assert.equal(dailyAdmission(base).state,Status.PLAN_ONLY);
});
test("archive eligibility requires explicit hold and retention evidence", () => {
  for (const field of ["legalHold","retentionPinned"]) {
    const x=oldVerified(); delete x.activity[field];
    const out=evaluateFile(x); assert.equal(out.code,"INACTIVITY_NOT_PROVEN"); assert.deepEqual(out.actions,[]);
  }
  assert.equal(evaluateFile(oldVerified()).actions.some(a=>a.type==="ARCHIVE_COPY_COMPRESSED"),true);
});
test("activity legal hold blocks every proposed mutation even for recent files", () => {
  for (const fixture of [good,oldVerified]) {
    const x=fixture(); x.activity={...x.activity,legalHold:true};
    const out=evaluateFile(x); assert.equal(out.code,"OWNER_DECISION_REQUIRED"); assert.deepEqual(out.actions,[]);
  }
});
test("malformed public policy inputs and batch identities fail closed", () => {
  for (const value of [null,false,0,[],Symbol("input")]) {
    assert.equal(dailyAdmission(value).code,"INVALID_POLICY_INPUT");
    assert.equal(evaluateFile(value).code,"INVALID_POLICY_INPUT");
    assert.equal(planBatch([],value).code,"INVALID_POLICY_INPUT");
  }
  const x=good(); x.file.id={sensitive:"unverified"};
  const out=planBatch([x,good()]);
  assert.equal(out.state,Status.HOLD); assert.equal(out.processed,1);
  assert.equal(out.plans[0].id,null); assert.deepEqual(out.plans[0].actions,[]);
  const z=planBatch([null,good()]);
  assert.equal(z.code,"INVALID_POLICY_INPUT"); assert.equal(z.plans[0].id,null);
});

test("future timestamps stop every proposed action", () => {
  for (const fixture of [good,oldVerified]) {
    const x=fixture(); x.file.modifiedTime="2026-11-22T00:00:00Z";
    const out=evaluateFile(x);
    assert.equal(out.code,"ACTIVITY_TIME_IN_FUTURE"); assert.deepEqual(out.actions,[]);
    const y=fixture(); y.activity={...y.activity,lastActivityAt:"2026-11-22T00:00:00Z"};
    const future=evaluateFile(y);
    assert.equal(future.code,"ACTIVITY_TIME_IN_FUTURE"); assert.deepEqual(future.actions,[]);
  }
});
test("duplicate or contradictory file IDs stop the entire batch before plans", () => {
  const x=good(), y=good(); y.classification.topic="ANOTHER_TOPIC";
  for (const batch of [[x,x],[x,y]]) {
    const out=planBatch(batch,{now:new Date("2026-11-21T10:00:00Z")});
    assert.equal(out.state,Status.WAIT); assert.equal(out.code,"DUPLICATE_FILE_ID");
    assert.equal(out.processed,0); assert.equal(out.checkpoint,0); assert.deepEqual(out.plans,[]);
  }
});
