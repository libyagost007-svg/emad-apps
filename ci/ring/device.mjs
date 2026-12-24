// The real app on an Android emulator, called by the app's own page in Chrome. The push is delivered the way Google Play services does it
// (com.google.android.c2dm.intent.RECEIVE from a privileged sender; a high-priority push also gets the short permission to start a foreground service).
// usage: node ci/ring/device.mjs <manager|owner> <assets dir> [filter]
import http from 'http';import fs from 'fs';import {spawnSync} from 'child_process';import {createRequire} from 'module';
import {lab,sleep,PASS} from './common.mjs';
const require=createRequire(import.meta.url);const WS=require(process.env.WSLIB||'ws');
const [,,role,dir,only='']=process.argv;const PKG=role==='owner'?'ly.ledger.app.owner':'ly.ledger.app';const OUT=`ring-out/${role}`;fs.mkdirSync(OUT,{recursive:true});
const L=lab('legal-9ff40',dir);
const sh=(...a)=>{const r=spawnSync('adb',['shell',...a],{encoding:'utf8',timeout:60000});return (r.stdout||'')+(r.stderr||'');};
const adb=(...a)=>{const r=spawnSync('adb',a,{encoding:'utf8',timeout:120000});return (r.stdout||'')+(r.stderr||'');};
const API=+sh('getprop ro.build.version.sdk').trim();
// the notification server of the test: remembers what the app asked, delivers nothing by itself
const asked=[];http.createServer((q,r)=>{const h={'access-control-allow-origin':'*','access-control-allow-headers':'*','content-type':'application/json'};if(q.method==='OPTIONS'){r.writeHead(204,h);return r.end();}let b='';q.on('data',d=>b+=d);q.on('end',()=>{let j={};try{j=JSON.parse(b);}catch(e){}delete j.idToken;asked.push(j);r.writeHead(200,h);r.end(j.type==='ice'?'{"iceServers":[{"urls":"stun:127.0.0.1:9"}]}':'{"ok":true}');});}).listen(8787);
http.createServer((q,r)=>{const h={...q.headers};delete h.host;const m=h['x-http-method-override']||q.method;delete h['x-http-method-override'];const u=http.request({host:'127.0.0.1',port:8080,path:q.url,method:m,headers:h},x=>{r.writeHead(x.statusCode,x.headers);x.pipe(r);});u.on('error',()=>{r.writeHead(502);r.end();});q.pipe(u);}).listen(8081);
const link=()=>{adb('root');sleepSync(1500);adb('wait-for-device');sh('settings put global heads_up_notifications_enabled 1');for(const p of [8080,8081,9099,8787])adb('reverse','tcp:'+p,'tcp:'+p);sh('setprop debug.ledger.lab 1');};
function sleepSync(ms){Atomics.wait(new Int32Array(new SharedArrayBuffer(4)),0,0,ms);}
let mid=0;
function push(data,{priority='high',sent=Date.now(),notification=null}={}){
  if(priority==='high')sh(`cmd deviceidle tempwhitelist -d 10000 ${PKG}`);
  const e=[];const s=(k,v)=>e.push('--es',k,`'${String(v).replace(/'/g,'')}'`);
  for(const [k,v] of Object.entries(data))if(v!==undefined&&v!=='')s(k,v);
  s('from','572574929154');s('google.message_id','lab-'+Date.now()+'-'+(++mid));s('google.delivered_priority',priority);s('google.original_priority',priority);e.push('--el','google.sent_time',String(sent),'--ei','google.ttl','45');
  if(notification){s('gcm.n.e','1');s('gcm.notification.e','1');s('gcm.n.title',notification.title);s('gcm.n.body',notification.body);s('gcm.notification.title',notification.title);s('gcm.notification.body',notification.body);}
  // Google Play services never wakes an app that was force stopped
  return sh(`am broadcast -f ${priority==='high'?'0x10000010':'0x10'} -a com.google.android.c2dm.intent.RECEIVE -p ${PKG} ${e.join(' ')}`);
}
const uid=()=>(sh(`cmd package list packages -U ${PKG}`).split('\n').find(l=>l.startsWith('package:'+PKG+' '))||'').match(/uid:(\d+)/)?.[1];
const pid=()=>sh(`pidof ${PKG}`).trim();
function look(){
  const au=sh('dumpsys audio');const U=uid();
  const rings=au.split('\n').filter(l=>/AudioPlaybackConfiguration/.test(l)&&/USAGE_NOTIFICATION_RINGTONE/.test(l)&&/state:started/.test(l)&&(l.includes('u/pid:'+U+'/')||true));
  const mine=rings.filter(l=>l.includes('u/pid:'+U+'/')).length;
  const live=sh('cmd notification list').split('\n').map(x=>x.trim()).filter(k=>k.split('|')[1]===PKG);
  const nt=sh('dumpsys notification --noredact');const recs=nt.split(/NotificationRecord\(/).slice(1).filter(r=>live.some(k=>r.includes(k)));
  const ch=[...new Set(recs.map(r=>(r.match(/channel=([\w-]+)/)||r.match(/mId='([\w-]+)'/)||[])[1]).filter(Boolean))];
  const vib=/mCurrentVibration:\s*(?!null)\S|Current vibration:\s*\n\s*(?!null)\S|CurrentVibration:\s*\n\s*(?!null)\S/.test(sh('dumpsys vibrator_manager'));
  const top=(sh('dumpsys activity activities').match(/(?:topResumedActivity|mTopResumedActivity|ResumedActivity)[=:]\s*ActivityRecord\{\S+ \S+ ([^ }]+)/)||[])[1]||'';
  const sv=sh(`dumpsys activity services ${PKG}`);const svc=/RingService/.test(sv)?(/RingService[\s\S]*?isForeground=true/.test(sv)?'fg':'plain'):'no';
  const awake=/mWakefulness=Awake/.test(sh('dumpsys power'));
  return {ringing:mine,otherRing:rings.length-mine,vib,notif:ch.join('+')||'none',top:top.replace(PKG,'').replace('ly.ledger.app','')||'-',svc,awake};
}
const shot=n=>{const f=fs.openSync(`${OUT}/${n}.png`,'w');spawnSync('adb',['exec-out','screencap','-p'],{stdio:['ignore',f,'ignore'],timeout:30000});fs.closeSync(f);};
async function tapText(re,ms=8000){const t=Date.now();while(Date.now()-t<ms){sh('uiautomator dump /sdcard/u.xml');const x=sh('cat /sdcard/u.xml');for(const n of x.match(/<node [^>]*>/g)||[]){const tx=(n.match(/ text="([^"]*)"/)||[])[1]||'',cd=(n.match(/content-desc="([^"]*)"/)||[])[1]||'';if(re.test(tx)||re.test(cd)){const b=n.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/);sh(`input tap ${(+b[1]+ +b[3])>>1} ${(+b[2]+ +b[4])>>1}`);return true;}}await sleep(400);}return false;}
// the app's page on the emulator, through the debug build's own inspector
async function js(expr){const p=pid();if(!p)return undefined;adb('forward','tcp:9333',`localabstract:webview_devtools_remote_${p.split(' ')[0]}`);
  let t;try{t=await fetch('http://127.0.0.1:9333/json').then(r=>r.json());}catch(e){return undefined;}const u=t.find(x=>x.type==='page'&&/index\.html/.test(x.url))?.webSocketDebuggerUrl;if(!u)return undefined;
  return new Promise(ok=>{const w=new WS(u);const k=setTimeout(()=>{w.terminate();ok(undefined);},8000);w.on('open',()=>w.send(JSON.stringify({id:1,method:'Runtime.evaluate',params:{expression:expr,awaitPromise:true,returnByValue:true}})));w.on('message',m=>{const d=JSON.parse(m);if(d.id===1){clearTimeout(k);w.close();ok(d.result?.result?.value);}});w.on('error',()=>{clearTimeout(k);ok(undefined);});});}
async function waitJs(expr,ms){const t=Date.now();let v;while(Date.now()-t<ms){v=await js(expr);if(v)return v;await sleep(500);}return v;}
const launch=()=>sh(`am start -n ${PKG}/ly.ledger.app.MainActivity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER`);
const tasks=()=>[...sh('dumpsys activity recents').matchAll(/Task\{\S+ #(\d+)[^\n]*?A=\d+:(\S+)/g)].filter(m=>m[2].startsWith(PKG)||m[2].includes(PKG)).map(m=>m[1]);
const swipe=async()=>{sh('input keyevent HOME');await sleep(800);for(const t of new Set(tasks()))sh(`am stack remove ${t}`);await sleep(1200);sh(`am kill ${PKG}`);await sleep(600);};
const PERMS=['POST_NOTIFICATIONS','RECORD_AUDIO','CAMERA'];
const labCall=(m,a)=>sh(`content call --uri content://${PKG}.lab --method ${m}${a===undefined?'':` --arg '${a}'`}`);
// the ring switch, through the volume keys' own path; returns what the phone says
function ringer(want){const get=()=>(sh('dumpsys audio').match(/mode \(internal\) = (\w+)/)||[])[1];sh(`cmd audio set-ringer-mode ${want}`);if(get()===want)return get();
  sh(`cmd notification allow_dnd ${PKG}`);labCall('ringer',{SILENT:0,VIBRATE:1,NORMAL:2}[want]);sh(`cmd notification disallow_dnd ${PKG}`);sh(`am kill ${PKG}`);sleepSync(600);return get();}
async function normal(){ // everything allowed, nothing left from the test before, app closed (swiped away), screen on and unlocked
  sh('dumpsys deviceidle unforce');sh('dumpsys battery reset');sh('input keyevent WAKEUP');sh('wm dismiss-keyguard');sh('cmd statusbar collapse');
  sh(`cmd appops set ${PKG} RUN_ANY_IN_BACKGROUND allow`);sh(`am set-standby-bucket ${PKG} active`);sh('cmd notification set_dnd off');ringer('NORMAL');sh('settings put global low_power 0');
  for(const p of PERMS)sh(`pm grant ${PKG} android.permission.${p}`);sh(`cmd appops set ${PKG} USE_FULL_SCREEN_INTENT allow`);
  sh(`am force-stop ${PKG}`);labCall('clear');launch();await sleep(1500);
  await swipe();sh(`cmd deviceidle tempwhitelist -r ${PKG}`);await sleep(300);
}
let A,W;const ext={};
async function ring(opt={}){const p=await L.call(A,W,opt.mode);const d={type:'call',callId:p.callId,mode:p.mode,callerName:p.callerName,callName:p.callName,managerCallName:p.managerCallName,accountId:p.accountId};if(!opt.noPush)ext.sentOut=push(d,opt);await sleep(opt.wait??3500);return {id:p.callId,d};}
const hang=async()=>{await A.page.evaluate(()=>{if(liveCall())return endCall('hangup')}).catch(()=>{});await sleep(300);await A.page.evaluate(()=>{try{closeSheet()}catch(e){}}).catch(()=>{});};
async function talking(id,ms=25000){let s,c;const t=Date.now();while(Date.now()-t<ms){s=await L.get('calls/'+id);c=await L.sees(A);if(c.conn==='connected'||(!c.live&&Date.now()-t>1500))break;await sleep(400);}await sleep(1500);s=await L.get('calls/'+id);c=await L.sees(A);const l=look();return {ok:s.status==='active'&&!s.endedReason&&c.live&&l.ringing===0,txt:`call=${s.status}${s.endedReason?' ended by «'+s.endedReason+'»':''}, caller ${c.conn} «${c.notice}», still ringing=${l.ringing}, ${((Date.now()-t)/1000).toFixed(0)}s`};}
const answer=()=>tapText(/^(Answer|رد|الرد)$/);
const one=l=>l.ringing===1&&l.otherRing===0;
const T={
 'open: rings once with the call screen':async()=>{launch();await waitJs('!!(me&&me.uid&&roleReady)',40000);await sleep(1500);await ring();const l=look();const sheet=await js("/مكالمة واردة/.test(document.getElementById('sheet').innerText)");shot('open');return [one(l)&&!!sheet,l,'call screen='+sheet];},
 'Google Play services restarts while the app is open: the app stays':async()=>{launch();await waitJs('!!(me&&me.uid&&roleReady)',40000);await sleep(3000);const a=pid();const g=sh('pidof com.google.android.gms.persistent').trim();const uses=/fonts/i.test((sh(`dumpsys activity processes ${PKG}`).match(/conProviders[\s\S]*?(?=\n {4}\*|$)/)||[''])[0]);sh(`kill -9 ${g}`);await sleep(4000);const b=pid();return [API<35&&a!==b?'info':!!a&&a===b,null,`Google's process killed=${!!g}, app alive=${a===b}, app holds Google's font provider=${uses}`];},
 'the 4-digit screen shows: ring, answer, still locked after':async()=>{launch();await waitJs("!!document.getElementById('lockScreen')&&lockMode()==='pin'",30000);const {id}=await ring();const l=look();const t=await tapText(/^قبول$/);const r=await talking(id);await hang();await sleep(2500);const st=await js("JSON.stringify({locked,mode:lockMode(),shows:!!document.getElementById('lockScreen')})");await js("closeSheet();''");await js("[...'4827'].forEach(d=>lockKey(d));''");await sleep(1500);const open=await js('!locked');shot('pin-after-call');return [one(l)&&t&&r.ok&&/"locked":true,"mode":"pin","shows":true/.test(st)&&open===true,l,`tapped=${t}, ${r.txt}; after the call ${st}, digits open it=${open}`];},
 'background: rings once':async()=>{launch();await waitJs('!!(me&&me.uid&&roleReady)',40000);sh('input keyevent HOME');await sleep(2000);await ring();const l=look();shot('background');return [one(l)&&/ring/.test(l.notif),l];},
 'background: answer':async()=>{launch();await waitJs('!!(me&&me.uid&&roleReady)',40000);sh('input keyevent HOME');await sleep(2000);const {id}=await ring();sh('cmd statusbar expand-notifications');await sleep(900);const t=await answer();const r=await talking(id);shot('background-answered');return [t&&r.ok,null,'tapped='+t+', '+r.txt];},
 'closed: rings once, call notification':async()=>{const dead=!pid();await ring();const l=look();shot('closed');return [dead&&one(l)&&l.svc==='fg'&&/ring/.test(l.notif),l,'process gone before='+dead];},
 'closed: answer':async()=>{const {id}=await ring();sh('cmd statusbar expand-notifications');await sleep(900);const t=await answer();const r=await talking(id);shot('closed-answered');return [t&&r.ok,null,'tapped='+t+', '+r.txt];},
 'closed: decline tells the caller':async()=>{const {id}=await ring();sh('cmd statusbar expand-notifications');await sleep(900);const t=await tapText(/^(Decline|رفض|الرفض)$/);await sleep(3000);const s=await L.get('calls/'+id),c=await L.sees(A),l=look();return [t&&/^(declined|ended)$/.test(s.status)&&/رفض/.test(c.notice)&&l.ringing===0&&!/ring|missed/.test(l.notif),l,`call=${s.status}, caller «${c.notice}»`];},
 'closed: caller hangs up, ring stops, missed call':async()=>{await ring();const b=look();await hang();await sleep(4500);const l=look();return [b.ringing===1&&l.ringing===0&&/missed/.test(l.notif)&&!/ring/.test(l.notif),l,'before='+b.ringing];},
 'closed: opened from the icon while ringing':async()=>{const {id}=await ring();launch();await waitJs('!!(me&&me.uid&&roleReady)',30000);await sleep(5000);const s=await L.get('calls/'+id),l=look();const sheet=await js("/مكالمة واردة/.test(document.getElementById('sheet').innerText)");return [s.status==='ringing'&&(!!sheet||/ring/.test(l.notif))&&l.ringing<=1,l,`call=${s.status}${s.endedReason?' ended by «'+s.endedReason+'»':''}, call screen=${sheet}`];},
 'closed, screen off: full screen and answer':async()=>{sh('input keyevent SLEEP');await sleep(1500);const {id}=await ring();const l=look();shot('screen-off');const t=await tapText(/^رد$/);const r=await talking(id);return [one(l)&&l.awake&&/IncomingCall/.test(l.top)&&t&&r.ok,l,'tapped='+t+', '+r.txt];},
 'deep sleep (Doze), high priority':async()=>{sh('input keyevent SLEEP');sh('dumpsys battery unplug');await sleep(800);const d=sh('dumpsys deviceidle force-idle').trim();await ring();const l=look();shot('doze');return [one(l)&&l.awake,l,d];},
 'normal-priority push':async()=>{await ring({priority:'normal'});const l=look();const long=await sleep(14000).then(look);return [/ring/.test(l.notif)&&(l.ringing+l.otherRing)>0&&(long.ringing+long.otherRing)>0,l,'after 17s still ringing='+(long.ringing+long.otherRing)];},
 'normal-priority push: caller hangs up':async()=>{await ring({priority:'normal'});await hang();await sleep(5000);const l=look();return [!/ring/.test(l.notif)&&l.ringing+l.otherRing===0,l];},
 'battery «Restricted» for the app':async()=>{sh(`cmd appops set ${PKG} RUN_ANY_IN_BACKGROUND ignore`);await sleep(500);await ring();const l=look();shot('restricted');return [/ring/.test(l.notif)&&l.ringing+l.otherRing>0,l];},
 'rarely used app (standby «restricted»)':async()=>{sh(`am set-standby-bucket ${PKG} restricted`);await sleep(500);await ring();const l=look();return [one(l)&&/ring/.test(l.notif),l,sh(`am get-standby-bucket ${PKG}`).trim()];},
 'phone on silent':async()=>{const m=ringer('SILENT');await sleep(500);await ring();const l=look();return [m==='SILENT'&&l.ringing===0&&!l.vib&&/ring/.test(l.notif),l,'mode='+m];},
 'phone on vibrate':async()=>{const m=ringer('VIBRATE');await sleep(500);await ring();const l=look();return [m==='VIBRATE'&&l.ringing===0&&l.vib&&/ring/.test(l.notif),l,'mode='+m];},
 'Do Not Disturb, no calls allowed':async()=>{sh('cmd notification set_dnd none');await sleep(500);await ring();const l=look();return [l.ringing===0&&/ring/.test(l.notif),l,'no sound expected'];},
 'Do Not Disturb, calls from anyone allowed':async()=>{sh(`cmd notification allow_dnd ${PKG}`);labCall('dndCallsFromAnyone');sh(`am kill ${PKG}`);sh(`cmd notification disallow_dnd ${PKG}`);sh('cmd notification set_dnd priority');await sleep(700);await ring();const l=look();return [l.ringing+l.otherRing===1&&/ring/.test(l.notif),l,(sh('dumpsys notification --noredact').match(/priorityCallSenders=\w+/)||[''])[0]];},
 'Do Not Disturb, only starred contacts':async()=>{sh(`cmd notification allow_dnd ${PKG}`);labCall('dndStarred');sh(`am kill ${PKG}`);sh(`cmd notification disallow_dnd ${PKG}`);sh('cmd notification set_dnd priority');await sleep(700);await ring();const l=look();return [l.ringing+l.otherRing===0&&/ring/.test(l.notif),l];},
 'Battery Saver on':async()=>{sh('dumpsys battery unplug');sh('settings put global low_power 1');await sleep(800);await ring();const l=look();return [one(l)&&/ring/.test(l.notif),l];},
 'open, then he leaves the app while it rings':async()=>{launch();await waitJs('!!(me&&me.uid&&roleReady)',40000);await sleep(1500);await ring();const a=look();sh('input keyevent HOME');await sleep(2500);const l=look();return [one(a)&&one(l)&&/ring/.test(l.notif),l,'before='+JSON.stringify(a)];},
 'answered on another phone: ring stops, not a missed call':async()=>{const {id}=await ring();const b=look();await fetch(`http://127.0.0.1:8080/v1/projects/legal-9ff40/databases/(default)/documents/calls/${id}?updateMask.fieldPaths=status`,{method:'PATCH',headers:{authorization:'Bearer owner','content-type':'application/json'},body:JSON.stringify({fields:{status:{stringValue:'active'}}})});await sleep(3500);const l=look();return [one(b)&&l.ringing===0&&l.notif==='none',l];},
 'caller hangs up and calls again at once':async()=>{await ring({wait:1500});await hang();const {id}=await ring({wait:5000});const l=look();return [one(l)&&/ring/.test(l.notif),l];},
 'new push address while closed is registered':async()=>{const t='lab:tok-'+Date.now();const n=asked.length;labCall('newToken',t);await sleep(4000);const d=await fetch(`http://127.0.0.1:8080/v1/projects/legal-9ff40/databases/(default)/documents/fcmTokens/${role==='owner'?W.uo:W.um}`,{headers:{authorization:'Bearer owner'}}).then(r=>r.text());const told=asked.slice(n).some(x=>x.type==='registerToken'&&x.token===t);return [d.includes(t)&&told,null,`saved=${d.includes(t)}, server told=${told}`];},
 'notifications refused':async()=>{sh(`pm revoke ${PKG} android.permission.POST_NOTIFICATIONS`);await sleep(1500);await ring();const l=look();shot('no-notifications');return ['info',l];},
 'full screen refused, screen off':async()=>{sh(`cmd appops set ${PKG} USE_FULL_SCREEN_INTENT ignore`);sh('input keyevent SLEEP');await sleep(1200);await ring();const l=look();shot('no-fullscreen');return [one(l)&&/ring/.test(l.notif),l];},
 'network back late: push of a call that ended':async()=>{const p=await L.call(A,W);await sleep(500);await hang();const d={type:'call',callId:p.callId,mode:p.mode,callerName:p.callerName};push(d,{sent:Date.now()-120000});let max=0;const t=Date.now();while(Date.now()-t<5000){const l=look();max=Math.max(max,l.ringing+l.otherRing);}const l=look();return [max===0&&/missed/.test(l.notif),l,'rang for a dead call='+(max>0)];},
 'network back in time: 15 s late, still ringing':async()=>{const p=await L.call(A,W);await sleep(12000);push({type:'call',callId:p.callId,mode:p.mode,callerName:p.callerName},{sent:Date.now()-12000});await sleep(3000);const l=look();return [one(l),l];},
 'push that carries a ready-made notification':async()=>{const p=await L.call(A,W);push({type:'call',callId:p.callId,mode:p.mode,callerName:p.callerName},{notification:{title:'incoming',body:'call'}});await sleep(3500);const l=look();return [one(l)&&/ring/.test(l.notif),l];},
 'second push of the same call':async()=>{const {d}=await ring();push(d);await sleep(2500);const l=look();return [one(l),l];},
 'force stopped (Android delivers nothing)':async()=>{sh(`am force-stop ${PKG}`);await sleep(800);const st=/stopped=true/.test(sh(`dumpsys package ${PKG}`));await ring();const l=look();return [st&&l.ringing===0&&l.notif==='none',l,`stopped=${st}: Android itself delivers nothing`];},
 'after a restart of the phone, app never opened':async()=>{await sleep(12000);sh('svc power reboot');await sleep(9000);adb('wait-for-device');for(let i=0;i<90&&sh('getprop sys.boot_completed').trim()!=='1';i++)await sleep(2000);link();await sleep(12000);sh('input keyevent WAKEUP');sh('wm dismiss-keyguard');const dead=!pid(),st=/stopped=true/.test(sh(`dumpsys package ${PKG}`));await ring();const l=look();shot('after-restart');return [dead&&one(l)&&/ring/.test(l.notif),l,`app not started by itself=${dead}, stopped=${st}, push: ${ext.sentOut.trim().split('\n').pop()}`];},
};
// ---- start ----
link();W=await L.world();A=await L.chrome(role==='owner'?W.nm:W.no);const mynum=role==='owner'?W.no:W.nm;
await L.signIn(A);
for(const p of PERMS)sh(`pm grant ${PKG} android.permission.${p}`);
launch();const card=await waitJs("typeof fb!=='undefined'&&fb.ready",60000);
const inn=await js(`fb.auth.signInWithEmailAndPassword('${mynum}@ledger-users.app','${PASS}').then(()=>{locked=false;Android.setUnlocked(true);Android.saveLogin('${mynum}@ledger-users.app','${PASS}');Android.setPin&&Android.setPin('4827');return 'ok'}).catch(e=>String(e))`);
const me=await waitJs('!!(me&&me.uid&&roleReady)',40000);await sleep(2500);console.log(`API ${API} ${PKG} page ready=${card} sign-in=${inn} in=${me} asked=${asked.map(x=>x.type)}`);
if(!me){shot('setup-failed');console.log(sh('logcat -d -t 200'));process.exit(2);}
const rows=[];let bad=0;
const plan=Object.entries(T);for(let k=0;k<+(process.env.AGAIN||0);k++)for(const n of ['background: rings once','background: answer','closed: rings once, call notification','closed: answer'])plan.splice(plan.length-2,0,[n+' (again '+(k+1)+')',T[n]]);
for(const [name,fn] of plan){if(only&&!name.includes(only))continue;let r;const t=Date.now();
  try{await normal();sh('logcat -c');r=await fn();}catch(e){r=[false,null,'ERR '+String(e).split('\n').slice(0,2).join(' ')];}
  const v=r[0]==='info'?'INFO':r[0]?'PASS':'FAIL';if(v==='FAIL'){bad++;const U=uid();console.log('---- phone log of: '+name+'\n'+sh('logcat -d -v time,uid').split('\n').filter(l=>/ledger|Ledger|RingService|FirebaseMess|FATAL|AndroidRuntime|InstanceId/.test(l)&&!/ColorBuffer|OpenGL/.test(l)).slice(-90).map(l=>l.slice(0,260)).join('\n')+'\n---- end');}
  const line=`${v} | ${name} | ${r[1]?JSON.stringify(r[1]):''} ${r[2]||''} (${((Date.now()-t)/1000).toFixed(0)}s)`;rows.push(line);console.log(line);
  await hang();
}
fs.writeFileSync(`${OUT}/result.txt`,rows.join('\n')+'\n');await A.ctx.close();process.exit(bad&&process.env.STRICT?1:0);
