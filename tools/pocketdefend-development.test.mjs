import assert from 'node:assert/strict';
import { test } from 'node:test';
import {roles, planBacklog, nextStep} from './pocketdefend-development.mjs';
function scenarios(assert) {
  const a="a".repeat(40),b="b".repeat(40);
  const receipt=(status="PASS",extra={})=>({sha:a,ref:"synthetic:test",status,...extra});
  const checks=Object.fromEntries(["unit","lint","apk","signature","security","license","manifest","ci","device","quality"].map(k=>[k,receipt()]));
  checks.quality.actor="reviewer";
  const s={sourceSha:b,headSha:a,repairs:0,hold:false,budgetEur:0,scopeChecked:true,builderId:"builder",evidence:{plan:receipt(),code:receipt(),checks}};
  const cases=[
    ["complete shape only",s,"IMPROVE"],
    ["hold",{...s,hold:true},"BLOCKED"],
    ["budget",{...s,budgetEur:1},"BLOCKED"],
    ["scope",{...s,scopeChecked:false},"BLOCKED"],
    ["bad SHA",{...s,headSha:"main"},"BLOCKED"],
    ["plan",{...s,evidence:{}},"PLAN"],
    ["implementation",{...s,evidence:{plan:receipt()}},"EXECUTE"],
    ["missing device",{...s,evidence:{...s.evidence,checks:{...checks,device:undefined}}},"REVIEW"],
    ["stale CI",{...s,evidence:{...s.evidence,checks:{...checks,ci:receipt("PASS",{sha:b})}}},"REVIEW"],
    ["self review",{...s,builderId:"reviewer"},"REVIEW"],
    ["failed check",{...s,evidence:{...s.evidence,checks:{...checks,unit:receipt("FAIL")}}},"EXECUTE"],
    ["repair cap",{...s,repairs:2,evidence:{...s.evidence,checks:{...checks,unit:receipt("FAIL")}}},"BLOCKED"],
    ["invalid repair count",{...s,repairs:3},"BLOCKED"]
  ];
  for(const [name,input,expected] of cases){
    const result=nextStep(input);
    assert(result.stage===expected,name);
    assert(result.authorization==="NONE" && result.effects.length===0,name+" effects");
  }
  const task=(id,priority,dependencies=[],state="OPEN")=>({id,priority,dependencies,state,impact:3,effort:2});
  const r=planBacklog([task("b",1),task("a",0,["missing"]),task("c",0,[],"HOLD"),task("d",2)]);
  assert(r.candidate==="b" && r.blocked.join(",")==="a,c" && r.authorization==="NONE","dependency and hold");
  assert(planBacklog([task("z",0),task("a",0)]).candidate==="a","deterministic tie");
  assert(planBacklog([task("a",0,["b"]),task("b",0,["a"])]).candidate===null,"cycle");
  assert(planBacklog([task("a",0,["b"]),task("b",0,[],"VERIFIED")]).candidate==="a","completed dependency");
  let rejected=false;try{planBacklog([task("a",0),task("a",1)])}catch{rejected=true}
  assert(rejected,"duplicate IDs");
  assert(Object.keys(roles).length===12,"12 roles");
  return cases.length+6;
}
test('synthetic workflow and fail-closed regression scenarios',()=>{scenarios((ok,name)=>assert.ok(ok,name));});
