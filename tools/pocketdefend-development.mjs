// PocketDefend development-only advisory planner. No credentials, network, scheduler or execution authority.
export const roles = Object.freeze({
  "ARCHITECT": "PRODUCT",
  "BUILDER": "PRODUCT",
  "RESEARCHER": "TRUST",
  "QUANT_ANALYST": "PRODUCT",
  "CREATOR": "PRODUCT",
  "OPERATOR": "PLATFORM",
  "MARKETER": "GROWTH",
  "SALES": "MARKET",
  "MEMORY": "PLATFORM",
  "CRITIC": "INDEPENDENT_QUALITY",
  "EVOLVER": "PLATFORM",
  "GUARDIAN": "TRUST"
});
export function planBacklog(tasks) {
  if (!Array.isArray(tasks)) throw new TypeError("tasks");
  const ids=new Set();
  for(const t of tasks){
    if(!t || typeof t.id!=="string" || !/^[A-Za-z0-9._-]{1,80}$/.test(t.id) || ids.has(t.id) || !Array.isArray(t.dependencies) || !t.dependencies.every(x=>typeof x==="string") || !["OPEN","VERIFIED","HOLD"].includes(t.state) || !Number.isInteger(t.priority) || t.priority<0 || t.priority>2 || !Number.isInteger(t.impact) || t.impact<0 || t.impact>5 || !Number.isInteger(t.effort) || t.effort<1 || t.effort>5) throw new TypeError("invalid or duplicate task");
    ids.add(t.id);
  }
  const done=new Set(tasks.filter(t=>t.state==="VERIFIED").map(t=>t.id));
  const candidates=tasks.filter(t=>t.state==="OPEN" && t.dependencies.every(d=>done.has(d))).sort((a,b)=>a.priority-b.priority || b.impact-a.impact || a.effort-b.effort || (a.id<b.id?-1:a.id>b.id?1:0));
  return {candidate:candidates[0]?.id??null,blocked:tasks.filter(t=>t.state==="HOLD" || (t.state==="OPEN" && !t.dependencies.every(d=>done.has(d)))).map(t=>t.id),authorization:"NONE"};
}
export function nextStep(s) {
  const sha=x=>typeof x==="string" && /^[0-9a-f]{40}$/.test(x);
  const out=(stage,reason,roles=[])=>({stage,reason,roles,authorization:"NONE",effects:[]});
  if(!s || !sha(s.sourceSha) || !sha(s.headSha) || !Number.isInteger(s.repairs) || s.repairs<0 || s.repairs>2) return out("BLOCKED","INVALID_CHECKPOINT");
  if(s.hold!==false || s.budgetEur!==0 || s.scopeChecked!==true) return out("BLOCKED","HOLD_OR_SCOPE_OR_BUDGET");
  const e=s.evidence;
  const valid=(r)=>r && r.sha===s.headSha && typeof r.ref==="string" && r.ref.trim().length>0 && ["PASS","FAIL"].includes(r.status);
  if(!valid(e?.plan) || e.plan.status!=="PASS") return out("PLAN","PLAN_EVIDENCE_REQUIRED",["ARCHITECT","RESEARCHER","GUARDIAN"]);
  if(!valid(e?.code) || e.code.status!=="PASS") return out("EXECUTE","IMPLEMENTATION_EVIDENCE_REQUIRED",["BUILDER","CREATOR"]);
  const checks=["unit","lint","apk","signature","security","license","manifest","ci","device","quality"];
  if(!e?.checks || checks.some(k=>!valid(e.checks[k]))) return out("REVIEW","EXACT_HEAD_CHECKS_REQUIRED",["OPERATOR","GUARDIAN","CRITIC","QUANT_ANALYST"]);
  if(checks.some(k=>e.checks[k].status==="FAIL")) return s.repairs<2?out("EXECUTE","REPAIR_CANDIDATE_ONLY",["BUILDER","GUARDIAN"]):out("BLOCKED","REPAIR_LIMIT");
  if(typeof s.builderId!=="string" || !s.builderId.trim() || typeof e.checks.quality.actor!=="string" || !e.checks.quality.actor.trim() || e.checks.quality.actor===s.builderId) return out("REVIEW","INDEPENDENT_REVIEW_REQUIRED",["CRITIC"]);
  return out("IMPROVE","EVIDENCE_SHAPE_COMPLETE_EXTERNAL_VERIFICATION_REQUIRED",["MEMORY","EVOLVER","QUANT_ANALYST","MARKETER","SALES"]);
}
