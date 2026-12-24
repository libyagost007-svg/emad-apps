// The page alone, two Chrome "phones". usage: node ci/ring/page.mjs <assets dir> <tries> [filter]
import {lab,sleep} from './common.mjs';import fs from 'fs';
const [,,dir,tries='1',only='']=process.argv;const L=lab('lab-'+process.pid,dir);const {get}=L;
const tap=(p,id,act)=>p.page.evaluate(([id,act])=>handleIncomingCallNotification(id,'audio','x',act),[id,act]);
const look=p=>p.page.evaluate(()=>({ring:!!__ringing(),sheet:/مكالمة واردة/.test(document.getElementById('sheet').innerText)&&document.getElementById('shade').classList.contains('on')}));
const reopen=async h=>{h.b=await L.chrome(h.b.num,h.b.d);await L.boot(h.b,false);};
const talking=async(h,id)=>{let s,c;for(let i=0;i<60;i++){s=await get('calls/'+id);c=await L.sees(h.a);if(c.conn==='connected'||(!c.live&&i>8))break;await sleep(300);}await sleep(1500);s=await get('calls/'+id);c=await L.sees(h.a);const r=await look(h.b);
  return {ok:s.status==='active'&&!s.endedReason&&c.conn==='connected'&&!r.ring,got:`call=${s.status}${s.endedReason?' ended by «'+s.endedReason+'»':''}; caller ${c.conn} «${c.notice}»; still ringing=${r.ring}`};};
const S={
 'open: rings':async h=>{const {callId:id}=await L.call(h.a,h.w);await sleep(3000);const r=await look(h.b),s=await get('calls/'+id);return {ok:r.ring&&r.sheet&&s.status==='ringing',got:JSON.stringify({...r,call:s.status})};},
 'open: caller hangs up, ring stops':async h=>{const {callId:id}=await L.call(h.a,h.w);await sleep(2500);const r=await look(h.b);await h.a.page.evaluate(()=>{endCall('hangup')});await sleep(2000);const q=await look(h.b);return {ok:r.ring&&!q.ring&&!q.sheet,got:JSON.stringify({before:r,after:q})};},
 'background: answer from the notification':async h=>{const {callId:id}=await L.call(h.a,h.w);await sleep(2500);await tap(h.b,id,'accept');return talking(h,id);},
 'closed: answer from the notification':async h=>{await h.b.ctx.close();const {callId:id}=await L.call(h.a,h.w);await sleep(2000);await reopen(h);await sleep(250);await tap(h.b,id,'accept');return talking(h,id);},
 'closed: opened from the icon while it rings':async h=>{await h.b.ctx.close();const {callId:id}=await L.call(h.a,h.w);await sleep(1500);await reopen(h);await L.isIn(h.b);let r;for(let i=0;i<50;i++){r=await look(h.b);if(r.sheet)break;await sleep(300);}await sleep(2500);r=await look(h.b);const s=await get('calls/'+id);return {ok:s.status==='ringing'&&r.sheet,got:JSON.stringify({...r,call:s.status,endedBy:s.endedReason})};},
 'closed: a dead call from before is cleaned':async h=>{await h.b.ctx.close();await L.put('calls/old1',{callerUid:h.b.num===h.w.nm?h.w.uo:h.w.um,calleeUid:h.b.num===h.w.nm?h.w.um:h.w.uo,status:'ringing',mode:'audio',created:Date.now()-600000,accountId:h.w.acc,callerName:'x'});await reopen(h);await L.isIn(h.b);let s;for(let i=0;i<60;i++){s=await get('calls/old1');if(s.status!=='ringing')break;await sleep(300);}const r=await look(h.b);return {ok:!r.ring&&!r.sheet&&s.status!=='ringing',got:JSON.stringify({...r,call:s.status})};},
};
let bad=0;
for(const [name,fn] of Object.entries(S)){if(only&&!name.includes(only))continue;for(const role of ['owner','manager'])for(let i=1;i<=+tries;i++){
  const w=await L.world(),h={w};let r;
  try{h.a=await L.chrome(role==='owner'?w.nm:w.no);h.b=await L.chrome(role==='owner'?w.no:w.nm);await Promise.all([L.signIn(h.a),L.signIn(h.b)]);r=await fn(h);}catch(e){r={ok:false,got:'ERR '+String(e).split('\n').slice(0,2).join(' ')};}
  if(!r.ok)bad++;console.log((r.ok?'PASS ':'FAIL ')+name+' | '+role+' | '+r.got+((h.b?.page?.__e||[]).length?' | page errors '+h.b.page.__e.slice(0,2):''));
  for(const p of [h.a,h.b]){await p?.ctx?.close().catch(()=>{});try{fs.rmSync(p.d,{recursive:true,force:true});}catch(e){}}}}
L.close();process.exit(bad?1:0);
