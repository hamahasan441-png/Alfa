import fs from 'node:fs'
import os from 'node:os'
import {execFileSync} from 'node:child_process'
import {resolve} from 'node:path'
import {pathToFileURL} from 'node:url'
const {runTries}=await import(pathToFileURL(resolve('tries.js')))
const dir=fs.mkdtempSync(resolve(os.tmpdir(),'alpha-'))
try {
const cwd=resolve(dir,'project')
fs.mkdirSync(cwd)
const git=(...args)=>execFileSync('git',args,{cwd})
git('init','-q')
fs.writeFileSync(resolve(cwd,'answer'),'0')
git('add','answer')
git('-c','user.name=Demo','-c','user.email=demo@example.org','commit','-qm','seed')
const r=await runTries({cwd,dataDir:dir,tries:2,task:'Set answer to 1 and write documentation',check:'grep -q 1 answer',runAttempt:async({cwd})=>{
fs.writeFileSync(resolve(cwd,'answer'),'1')
return {timedOut:true,exitCode:1}
}})
if(!r.ok)throw Error(r.reason)
const {winner,applied,baseline,attempts}=r.summary
console.log(JSON.stringify({winner,applied,baseline,agent:attempts[0].agent,check:attempts[0].check,docsWritten:fs.existsSync(resolve(cwd,'README.md'))},null,2))
}finally{fs.rmSync(dir,{recursive:true,force:true})}
