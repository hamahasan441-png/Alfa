// Run from the Alfa repository root with Node 20+.
import {pathToFileURL} from 'node:url'
import {resolve} from 'node:path'
const load = name => import(pathToFileURL(resolve(name)))
const {classifyTask,repositoryAuditDeliverable}=await load('classify.js')
const {looksLikeCheck}=await load('checkcmd.js')
const {attemptPassed}=await load('tries.js')
const {EVAL_TASKS}=await load('evalbench.js')
const prompts=['Audit the entire repository and write a PDF report','هەموو ڕیپۆکە بپشکنە و ڕاپۆرتێکی PDF بنووسە']
const checks=['docker run --rm -e CI=1 node:20 npm test','docker run --rm --memory-reservation 512m node:20 npm test']
const attempts=[{agent:{status:'COMPLETED',exitCode:0}},{agent:{status:'TIMED_OUT',exitCode:1},check:{ok:true}}]
const {detectFailureShape}=await load("verifyledger.js")
const formats=["# pass 1 # fail 0","ℹ pass 1 ℹ fail 0","ℹ pass 0 ℹ fail 1"].map(text=>({text,shape:detectFailureShape(text)}))
console.log(JSON.stringify({formats,tasks:EVAL_TASKS.length,prompts:prompts.map(text=>({text,audit:repositoryAuditDeliverable(text),...classifyTask(text)})),checks:checks.map(command=>({command,recognized:looksLikeCheck(command)})),attempts:attempts.map(a=>({...a,checkUsable:!!a.check,accepted:attemptPassed(a,{checkUsable:!!a.check})}))},null,2))
