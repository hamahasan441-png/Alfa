// Measures what `forge agent` sends, with a scripted local model. No network, no key.
// Token figures are request characters / 4. Runs in new temporary folders.
//   node docs/android-master-plan/evidence/agent-probe.mjs <repo root> fix|big|reads|persist
//   ARGS="--auto" selects the run mode, SHOW=1 prints the end of the output.
// persist: the model first makes a wrong edit and claims success, then repairs it.
import http from "node:http";import fs from "node:fs";import os from "node:os";import path from "node:path";import {spawn} from "node:child_process"
const [,,ROOT,scen]=process.argv
const tc=(n,a)=>({tool:n,args:a})
const S={
 persist:{task:"fix add in lib.js so the test passes",steps:[tc("read_file",{path:"lib.js"}),tc("edit_file",{path:"lib.js",old:"a - b",new:"a * b"}),tc("bash",{command:"node test.js"}),"DONE",tc("read_file",{path:"lib.js"}),tc("edit_file",{path:"lib.js",old:"a * b",new:"a + b"}),tc("bash",{command:"node test.js"}),"DONE"]},
 fix:{task:"fix add in lib.js so the test passes",steps:[tc("read_file",{path:"lib.js"}),tc("bash",{command:"node test.js"}),tc("edit_file",{path:"lib.js",old:"a - b",new:"a + b"}),tc("bash",{command:"node test.js"})]},
 big:{task:"run the generator ten times and tell me what it prints",steps:Array.from({length:10},(_,i)=>tc("bash",{command:`node gen.js ${i}`}))},
 reads:{task:"explain how the modules in this project fit together",steps:Array.from({length:20},(_,i)=>tc("read_file",{path:`m${i}.js`}))},
}[scen]
const H=fs.mkdtempSync(path.join(os.tmpdir(),"fh-")),P=fs.mkdtempSync(path.join(os.tmpdir(),"pr-"))
const w=(f,s)=>fs.writeFileSync(path.join(P,f),s)
w("lib.js","exports.add = (a, b) => a - b\n");w("test.js","const {add}=require('./lib.js');if(add(1,2)!==3){console.error('FAIL add');process.exit(1)}console.log('1 passed, 0 failed')\n")
w("gen.js","for(let i=0;i<400;i++)console.log('line '+process.argv[2]+' '+i+' value='+(i*7919%1000)+' status=ok')\n")
w("package.json",'{"name":"x","version":"1.0.0","scripts":{"test":"node test.js"}}');for(let i=0;i<20;i++)w(`m${i}.js`,Array.from({length:40},(_,k)=>`exports.f${i}_${k} = (x) => x * ${k} + ${i}`).join("\n"))
const reqs=[];let k=0
const srv=http.createServer((q,r)=>{let b="";q.on("data",c=>b+=c);q.on("end",()=>{
 if(!b){r.writeHead(200,{"content-type":"application/json"});return r.end('{"data":[{"id":"stub"}]}')}
 const j=JSON.parse(b);const tools=JSON.stringify(j.tools||[]).length
 reqs.push({chars:JSON.stringify(j.messages||[]).length+tools,tools,n:(j.tools||[]).length,sys:JSON.stringify((j.messages||[]).filter(m=>m.role==="system")).length})
 const st=(j.tools||[]).length?S.steps[k]:null; if(st)k++
 if(st==="DONE"){globalThis.dones=(globalThis.dones||0)+1}
 const isT=st&&st!=="DONE"; const msg=isT?{role:"assistant",content:null,tool_calls:[{index:0,id:"c"+k,type:"function",function:{name:st.tool,arguments:JSON.stringify(st.args)}}]}:{role:"assistant",content:"Done. The work is complete."}
 const fr=isT?"tool_calls":"stop"
 if(j.stream){r.writeHead(200,{"content-type":"text/event-stream"});r.write("data: "+JSON.stringify({choices:[{index:0,delta:msg,finish_reason:null}]})+"\n\n");r.write("data: "+JSON.stringify({choices:[{index:0,delta:{},finish_reason:fr}]})+"\n\n");return r.end("data: [DONE]\n\n")}
 r.writeHead(200,{"content-type":"application/json"});r.end(JSON.stringify({id:"x",choices:[{index:0,message:msg,finish_reason:fr}],usage:{prompt_tokens:1,completion_tokens:1}}))})})
await new Promise(r=>srv.listen(0,"127.0.0.1",r));const url=`http://127.0.0.1:${srv.address().port}/v1`
fs.writeFileSync(path.join(H,"config.json"),JSON.stringify({activeProvider:"stub",providers:{stub:{protocol:"openai",baseUrl:url,model:"stub-model",apiKey:"k"}},tools:{autoApprove:true}}))
const env={PATH:process.env.PATH,HOME:H,FORGE_HOME:H,NO_PROXY:"127.0.0.1",STUB_API_KEY:"k"}
const t=Date.now();let out=""
const c=spawn(process.execPath,[path.join(ROOT,"forge.js"),"agent",...(process.env.ARGS||"").split(" ").filter(Boolean),S.task],{cwd:P,env,stdio:["ignore","pipe","pipe"]});c.stdout.on("data",d=>out+=d);c.stderr.on("data",d=>out+=d)
const kill=setTimeout(()=>c.kill("SIGKILL"),110000);const code=await new Promise(r=>c.on("close",r));clearTimeout(kill)
const sum=f=>reqs.reduce((a,x)=>a+x[f],0)
console.log(JSON.stringify({root:path.basename(ROOT),scen,exit:code,reqs:reqs.length,stepsUsed:k+"/"+S.steps.length,estTok:Math.round(sum("chars")/4),toolTok:Math.round(sum("tools")/4),firstTools:reqs[0]?.n,firstSys:reqs[0]?.sys,maxTools:Math.max(0,...reqs.map(x=>x.n)),ms:Date.now()-t,lib:fs.readFileSync(path.join(P,"lib.js"),"utf8").includes("a + b")}))
if(process.env.SHOW||!reqs.length)console.log(out.slice(-1500))
srv.closeAllConnections();srv.close();process.exit(0)
