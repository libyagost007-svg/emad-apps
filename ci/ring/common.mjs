// Shared by the ring tests: test Firestore/Auth servers, the app's own page in Chrome as the other phone, invented users only.
import http from 'http';import fs from 'fs';import path from 'path';import {createRequire} from 'module';
const require=createRequire(import.meta.url);const {chromium}=require(process.env.PW||'playwright-core');
export const PASS='482913',AUTH='http://127.0.0.1:9099';
export const sleep=ms=>new Promise(r=>setTimeout(r,ms));
export function lab(PROJ,dir){
  const FS=`http://127.0.0.1:8080/v1/projects/${PROJ}/databases/(default)/documents/`;
  const srv=http.createServer((q,r)=>{const f=path.join(dir,decodeURIComponent(q.url.split('?')[0]).replace(/^\/assets\//,''));fs.readFile(f,(e,b)=>{if(e){r.writeHead(404);return r.end();}r.writeHead(200,{'content-type':f.endsWith('.js')?'text/javascript':'text/html; charset=utf-8'});r.end(f.endsWith('index.html')?String(b).replace('projectId: "legal-9ff40"',`projectId: "${PROJ}"`):b);});}).listen(0);
  const H={'content-type':'application/json',authorization:'Bearer owner'};
  const val=x=>x===null?{nullValue:null}:typeof x==='boolean'?{booleanValue:x}:typeof x==='number'?{integerValue:String(x)}:Array.isArray(x)?{arrayValue:{values:x.map(val)}}:typeof x==='object'?{mapValue:{fields:F(x)}}:{stringValue:x};
  const F=o=>Object.fromEntries(Object.entries(o).map(([k,v])=>[k,val(v)]));
  const put=(p,o)=>fetch(FS+p,{method:'PATCH',headers:H,body:JSON.stringify({fields:F(o)})}).then(r=>r.json());
  const get=p=>fetch(FS+p,{headers:H}).then(r=>r.json()).then(d=>Object.fromEntries(Object.entries(d.fields||{}).map(([k,v])=>[k,Object.values(v)[0]])));
  const rnd=()=>'09'+String(Math.floor(Math.random()*1e8)).padStart(8,'3');
  const user=async n=>(await fetch(AUTH+'/identitytoolkit.googleapis.com/v1/accounts:signUp?key=k',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({email:n+'@ledger-users.app',password:PASS})}).then(r=>r.json())).localId;
  async function world(){const nm=rnd(),no=rnd(),um=await user(nm),uo=await user(no);
    await put('meta/admin',{uid:um,managerCallName:'مدير تجريبي',managerCallSubtitle:''});await put('users/'+uo,{calls:true,private:true});
    const acc='acc'+um.slice(0,8);await put('accounts/'+acc,{name:'حساب تجريبي',created:1,tx:[],viewerUid:uo,viewerUids:[uo],username:no,viewerUsers:[{uid:uo,username:no,in:true,out:true}],permissions:{calls:true,private:true}});
    return {nm,no,um,uo,acc};}
  const open=[];
  async function chrome(num,saved){const d=saved||fs.mkdtempSync('/tmp/pl-');const ctx=await chromium.launchPersistentContext(d,{executablePath:process.env.CH||'/usr/bin/google-chrome',headless:true,args:['--no-sandbox','--disable-gpu','--use-fake-device-for-media-stream','--use-fake-ui-for-media-stream','--autoplay-policy=no-user-gesture-required']});
    open.push(ctx);const page=ctx.pages()[0]||await ctx.newPage();page.on('pageerror',e=>(page.__e=page.__e||[]).push(String(e)));return {d,ctx,page,num};}
  const boot=async(p,unlocked)=>{await p.page.addInitScript(INIT,{num:p.num,pass:PASS,unlocked});await p.page.goto(`http://localhost:${srv.address().port}/assets/index.html`);};
  const isIn=p=>p.page.waitForFunction(()=>typeof me!=='undefined'&&me&&me.uid&&roleReady,null,{timeout:30000});
  async function signIn(p){await boot(p,true);await p.page.waitForFunction(()=>typeof fb!=='undefined'&&fb.ready,null,{timeout:30000});
    await p.page.evaluate(([n,w])=>fb.auth.signInWithEmailAndPassword(n+'@ledger-users.app',w),[p.num,PASS]);await isIn(p);await p.page.waitForTimeout(1200);}
  // the caller presses the call button; returns the call id once the page asked the notification server to push
  async function call(caller,w,mode='audio'){await caller.page.waitForFunction(id=>!!acc(id),w.acc,{timeout:20000});const n=await caller.page.evaluate(()=>__worker.length);
    await caller.page.evaluate(([a,u,m])=>{try{closeSheet()}catch(e){}openMediaCallPanel(a,m,u)},[w.acc,caller.num===w.nm?w.uo:undefined,mode]);
    await caller.page.waitForFunction(n=>__worker.slice(n).some(x=>x.type==='call'),n,{timeout:25000});return caller.page.evaluate(()=>__worker.filter(x=>x.type==='call').pop());}
  const sees=p=>p.page.evaluate(()=>({live:liveCall(),conn:callPc?callPc.connectionState:'none',notice:(document.getElementById('sheet').innerText||'').split('\n')[0]}));
  return {open,put,get,world,chrome,boot,isIn,signIn,call,sees,close:()=>srv.close()};
}
// runs in the Chrome "phone" before the page: test servers instead of the real ones, and a stand-in for the Android bridge
const INIT=(cfg)=>{
  const f=window.fetch;const wk=[];window.__worker=wk;
  window.fetch=function(u,o){const s=String(u&&u.url||u);if(/^https:\/\/(identitytoolkit|securetoken)\.googleapis\.com\//.test(s))return f.call(window,'http://127.0.0.1:9099/'+s.slice(8),Object.assign({},o,{referrerPolicy:'no-referrer'}));
    if(/workers\.dev/.test(s)){const b=JSON.parse(o.body);wk.push({t:Date.now(),...b,idToken:undefined});return Promise.resolve(new Response(b.type==='ice'?'{"iceServers":[{"urls":"stun:127.0.0.1:9"}]}':'{"ok":true}',{status:200}));}return f.apply(window,arguments);};
  let v;Object.defineProperty(window,'firebase',{configurable:true,get:()=>v,set:x=>{v=x;const i=x.initializeApp;x.initializeApp=function(){const a=i.apply(this,arguments);if(arguments.length<2)try{x.firestore().useEmulator('127.0.0.1',8080);}catch(e){console.log('EMU',e.message);}return a;};}});
  const log=[];window.__nat=log;let ringing=null;const off=()=>{if(ringing)log.push(['ringtone-off',Date.now()]);ringing=null;};
  const impl={requestMediaPermissions:cb=>setTimeout(()=>window[cb](true),30),getFcmToken:cb=>setTimeout(()=>window.receiveFcmToken&&receiveFcmToken('tok-'+cfg.num),50),lockInfo:()=>JSON.stringify({number:cfg.num+'@ledger-users.app',hasPass:true,digits:true}),isUnlocked:()=>!!cfg.unlocked,checkPassword:p=>p===cfg.pass,readiness:()=>'{}',appInfo:()=>'{}',driveState:()=>'{}',savedLogin:()=>'{}',hasSavedLogin:()=>false,hasBiometric:()=>false,inNativeCall:()=>false,hasRecordAudioPermission:()=>true,
    startCallRingtone:id=>{ringing=id;log.push(['ringtone-on',Date.now()])},incomingCall:id=>{ringing=id;log.push(['ringtone-on',Date.now()])},stopCallRingtone:off,stopRinging:off};
  window.__ringing=()=>ringing;
  window.Android=new Proxy(impl,{get:(t,k)=>k in t?t[k]:(...a)=>{log.push([String(k),Date.now()]);}});
};
