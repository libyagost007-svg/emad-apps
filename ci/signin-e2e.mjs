// Real Firebase Auth SDK (the one in the app) against a real Firebase Auth server (local emulator), in Chromium.
// usage: node ci/signin-e2e.mjs <assets dir> [only]
import http from 'http'; import fs from 'fs'; import path from 'path'; import {createRequire} from 'module';
const require=createRequire(import.meta.url);
const {chromium}=require(process.env.PW||'playwright-core');
const dir=process.argv[2], only=process.argv[3]; const AUTH='http://127.0.0.1:9099'; const PASS='123456', PROJ='legal-9ff40';
const srv=http.createServer((q,r)=>{const f=path.join(dir,decodeURIComponent(q.url.split('?')[0]).replace(/^\/assets\//,''));fs.readFile(f,(e,b)=>{if(e){r.writeHead(404);return r.end();}r.writeHead(200,{'content-type':f.endsWith('.js')?'text/javascript':'text/html; charset=utf-8'});r.end(b);});}).listen(0);
const URL0=()=>`http://localhost:${srv.address().port}/assets/index.html`;
const api=(p,b,adm=true)=>fetch(AUTH+p,{method:'POST',headers:{'content-type':'application/json',...(adm?{authorization:'Bearer owner'}:{})},body:JSON.stringify(b)}).then(r=>r.json());
async function freshUser(EMAIL){const r=await api('/identitytoolkit.googleapis.com/v1/accounts:signUp?key=k',{email:EMAIL,password:PASS},false);if(!r.localId)throw Error(JSON.stringify(r));return r.localId;}
const upd=b=>api(`/identitytoolkit.googleapis.com/v1/projects/${PROJ}/accounts:update`,b);
const res=[];
async function scenario(name,want,fn){ if(only&&!name.startsWith(only))return; const PHONE='09'+String(Math.floor(Math.random()*1e8)).padStart(8,'1');const uid=await freshUser(PHONE+'@ledger-users.app');
  const dataDir=fs.mkdtempSync('/tmp/ld-');const native={};const st={net:'ok',fail:null,hits:0};
  const open=async()=>{const ctx=await chromium.launchPersistentContext(dataDir,{executablePath:process.env.CH||'/usr/bin/google-chrome',headless:true,args:['--no-sandbox',...(process.env.OLDHEADLESS?['--headless=old']:[]),'--disable-gpu']});
    await ctx.route(u=>!/^http:\/\/localhost/.test(u.href),async rt=>{const u=rt.request().url();
      if(/identitytoolkit|securetoken/.test(u)){ if(st.net==='off')return rt.abort('internetdisconnected'); st.hits++;
        if(st.fail){const f=st.fail(u);if(f)return rt.fulfill({status:f[0],headers:{'access-control-allow-origin':'*'},contentType:'application/json',body:JSON.stringify({error:{code:f[0],message:f[1]}})});}
        const q=rt.request();const r=await fetch(u.replace('https://',AUTH+'/'),{method:q.method(),headers:q.method()==='OPTIONS'?q.headers():{'content-type':q.headers()['content-type']||'application/json'},body:q.method()==='POST'?q.postData():undefined});
        return rt.fulfill({status:r.status,headers:{'access-control-allow-origin':'*','access-control-allow-headers':'*'},contentType:'application/json',body:await r.text()});}
      return rt.abort('failed');});
    await ctx.exposeBinding('__nat',(s,op,a)=>{if(op==='set')Object.assign(native,a);else if(op==='clear')for(const k of Object.keys(native))delete native[k];else if(op==='forget'||op==='forgetAll'){delete native.user;delete native.pass;if(op==='forgetAll'){delete native.refreshToken;delete native.record;}}});
    const page=ctx.pages()[0]||await ctx.newPage();
    const errs=[];page.on('pageerror',e=>errs.push(String(e)));page.__errs=errs;
    return {ctx,page};};
  const inject=()=>`(()=>{const n=${JSON.stringify(native)};window.Android=new Proxy({setSession:j=>{const o=JSON.parse(j);Object.assign(n,o);__nat('set',o)},clearSession:()=>{for(const k in n)delete n[k];__nat('clear')},saveLogin:(u,p)=>{n.user=u;n.pass=p;__nat('set',{user:u,pass:p})},forgetPassword:()=>{delete n.user;delete n.pass;__nat('forget')},forgetLogin:()=>{for(const k of ['user','pass','refreshToken','record'])delete n[k];__nat('forgetAll')},hasSavedLogin:()=>!!(n.refreshToken||n.pass),savedLogin:()=>JSON.stringify(n),hasBiometric:()=>false,appInfo:()=>JSON.stringify({variant:'t',version:'x'}),readiness:()=>'{}',driveStatus:()=>'{}'},{get:(t,k)=>k in t?t[k]:()=>undefined})})()`;
  let cur;const load=async()=>{cur.page.goto(URL0()).catch(()=>{});await cur.page.waitForLoadState('domcontentloaded').catch(()=>{});};
  const h={uid,native,st,upd,get page(){return cur.page},
    start:async()=>{cur=await open();await cur.page.addInitScript(inject());await load();},
    // swipe away: the process dies, the phone's files stay
    restart:async(before)=>{await cur.ctx.close();if(before)await before();cur=await open();await cur.page.addInitScript(inject());await load();},
    signIn:async()=>{await cur.page.waitForFunction(()=>window.fb===undefined?false:true,null,{timeout:1}).catch(()=>{});await cur.page.waitForSelector('#lUser',{timeout:15000});await cur.page.waitForFunction(()=>fb.ready,null,{timeout:15000});await cur.page.fill('#lUser',PHONE);await cur.page.fill('#lPass',PASS);await cur.page.click('#lBtn');await cur.page.waitForFunction(()=>me&&me.uid&&view.name==='home',null,{timeout:20000});await cur.page.waitForTimeout(1200);},
    wipe:async(what)=>cur.page.evaluate(async w=>{if(w!=='ls')await new Promise(ok=>{const q=indexedDB.open('firebaseLocalStorageDb');q.onsuccess=()=>{const d=q.result;const t=d.transaction('firebaseLocalStorage','readwrite');t.objectStore('firebaseLocalStorage').clear();t.oncomplete=()=>{d.close();ok();};};q.onerror=ok;});if(w!=='idb')localStorage.clear();},what),
    // settle: what does the phone show, and did the login card ever appear after this start
    end:async(ms=9000)=>{const t0=Date.now();let card=false,state='';while(Date.now()-t0<ms){const s=await cur.page.evaluate(()=>({card:!!document.getElementById('lUser'),me:!!(me&&me.uid),boot:!!document.querySelector('.boot-dots'),log:window.__bootLog,line:(document.getElementById('diagLine')||{}).textContent||''})).catch(()=>null);if(s){if(s.card||(s.log||[]).includes('login'))card=true;state=s.me?'IN':s.card?'LOGIN':s.boot?'WAIT':'?';h.line=s.line;if(state==='IN'&&Date.now()-t0>2500)break;}await cur.page.waitForTimeout(150);}return {state,card};}};
  let got;try{got=await fn(h);}catch(e){got={state:'ERR '+String(e).split('\n')[0]};}
  const g=typeof got==='string'?got:got.state+(got.card&&got.state!=='LOGIN'?' (login card flashed)':'');
  res.push([name,want,g,h.line||'']);console.log((g===want?'PASS ':'FAIL ')+name+' | want '+want+' | got '+g+(h.line&&g.startsWith('LOGIN')?' | '+h.line:'')+(cur&&cur.page.__errs.length?' | page errors: '+cur.page.__errs.slice(0,2).join(' ; '):''));
  try{await cur.ctx.close();}catch(e){} fs.rmSync(dataDir,{recursive:true,force:true});
}
const J=[
['01 plain restart','IN',async h=>{await h.start();await h.signIn();await h.restart();return h.end();}],
['02 saved sign-in vanished from the page storage','IN',async h=>{await h.start();await h.signIn();await h.page.goto('about:blank');await h.page.goto(URL0().replace('index.html','vendor/SHA256SUMS'));await h.wipe('idb');await h.restart();return h.end();}],
['03 all page storage vanished','IN',async h=>{await h.start();await h.signIn();await h.page.goto(URL0().replace('index.html','vendor/SHA256SUMS'));await h.wipe('all');await h.restart();return h.end();}],
['04 Google busy (503) at start','IN',async h=>{await h.start();await h.signIn();await h.restart(()=>{let n=0;h.st.fail=u=>/lookup|token/.test(u)&&n++<2?[503,'The service is currently unavailable.']:null;});return h.end(12000);}],
['05 Google quota (429) at start','IN',async h=>{await h.start();await h.signIn();await h.restart(()=>{let n=0;h.st.fail=u=>/lookup|token/.test(u)&&n++<2?[429,'RESOURCE_EXHAUSTED']:null;});return h.end(12000);}],
['06 server revoked the saved sign-in','IN',async h=>{await h.start();await h.signIn();await h.restart(async()=>{const r=await h.upd({localId:h.uid,validSince:String(Math.floor(Date.now()/1000)+1)});if(!r.localId)throw Error('revoke');await new Promise(r=>setTimeout(r,2000));});return h.end(12000);}],
['07 sign-in lost while the app is open','IN',async h=>{await h.start();await h.signIn();await h.page.evaluate(()=>{__bootLog.length=0});await h.wipe('idb');await h.page.waitForTimeout(2500);return h.end();}],
['08 vanished and no network','IN',async h=>{await h.start();await h.signIn();await h.page.goto(URL0().replace('index.html','vendor/SHA256SUMS'));await h.wipe('all');await h.restart(()=>{h.st.net='off';});return h.end();}],
['09 logout button','LOGIN',async h=>{await h.start();await h.signIn();await h.page.evaluate(()=>{logout()});await h.page.waitForSelector('#lUser',{timeout:20000});await h.restart();const r=await h.end(5000);if(Object.keys(h.native).length)return 'native data left: '+Object.keys(h.native);return r;}],
['10 password changed elsewhere','LOGIN',async h=>{await h.start();await h.signIn();await h.restart(async()=>{await h.upd({localId:h.uid,password:'999999'});h.st.fail=u=>/securetoken|lookup/.test(u)?[400,'TOKEN_EXPIRED']:null;});return h.end(8000);}],
['11 account disabled','LOGIN',async h=>{await h.start();await h.signIn();await h.restart(async()=>{await h.upd({localId:h.uid,disableUser:true});});return h.end(8000);}],
['12 first install','LOGIN',async h=>{await h.start();return h.end(4000);}],
['13 vanished, saved by 2.1.2 (no password kept)','IN',async h=>{await h.start();await h.signIn();await h.page.goto(URL0().replace('index.html','vendor/SHA256SUMS'));await h.wipe('all');await h.restart(()=>{delete h.native.user;delete h.native.pass;delete h.native.record;});return h.end();}],
['14 busy, saved by 2.1.2 (no password kept)','IN',async h=>{await h.start();await h.signIn();await h.restart(()=>{delete h.native.user;delete h.native.pass;delete h.native.record;let n=0;h.st.fail=u=>/lookup|token/.test(u)&&n++<2?[503,'UNAVAILABLE']:null;});return h.end(15000);}],
['15 server revoked it while the network was off, then back','IN',async h=>{await h.start();await h.signIn();await h.restart(()=>{h.st.net='off';h.st.fail=u=>/lookup|securetoken/.test(u)&&!h.again?[400,'TOKEN_EXPIRED']:(/signInWithPassword/.test(u)&&(h.again=1),null);});await h.page.waitForFunction(()=>typeof fb!=='undefined'&&fb.auth,null,{timeout:10000});await h.page.evaluate(()=>{const o=indexedDB.open('firebaseLocalStorageDb');return new Promise(r=>{o.onsuccess=()=>{const t=o.result.transaction('firebaseLocalStorage','readwrite');t.objectStore('firebaseLocalStorage').clear();t.oncomplete=()=>{o.result.close();r();};};});});await h.page.waitForTimeout(2500);h.st.net='ok';return h.end(12000);}],
['16 logout with no network','LOGIN',async h=>{await h.start();await h.signIn();h.st.net='off';await h.page.evaluate(()=>{logout()});await h.page.waitForSelector('#lUser',{timeout:20000});h.st.net='ok';await h.restart();const r=await h.end(5000);return Object.keys(h.native).length?'native data left':r;}],
['17 vanished three times in a row','IN',async h=>{await h.start();await h.signIn();let r;for(let i=0;i<3;i++){await h.page.goto(URL0().replace('index.html','vendor/SHA256SUMS'));await h.wipe('all');await h.restart();r=await h.end();if(r.state!=='IN'||r.card)return r;}return r;}],
['18 revoked and no password kept','LOGIN',async h=>{await h.start();await h.signIn();await h.restart(()=>{delete h.native.user;delete h.native.pass;h.st.fail=u=>/securetoken|lookup/.test(u)?[400,'TOKEN_EXPIRED']:null;});return h.end(8000);}],
['19 password changed in the app, then revoked','IN',async h=>{await h.start();await h.signIn();await h.page.evaluate(async()=>{const e=document.createElement('div');e.innerHTML='<input id="newPass" value="654321"><input id="newPass2" value="654321">';document.body.append(e);await changePassword();e.remove();});if(h.native.pass!=='654321')return 'new password not kept';await h.restart(()=>{h.st.fail=u=>/lookup|securetoken/.test(u)&&!h.again?[400,'TOKEN_EXPIRED']:(/signInWithPassword/.test(u)&&(h.again=1),null);});return h.end(12000);}],
['20 Google never answers right: waits, and he can type it himself','LOGIN',async h=>{await h.start();await h.signIn();await h.restart(()=>{h.st.fail=()=>[403,'FORBIDDEN'];});const r=await h.end(6000);if(r.state!=='WAIT'||r.card)return r;await h.page.waitForSelector('#healOut',{timeout:26000});await h.page.click('#healOut');return h.end(3000);}],
['21 phone key lost and page storage vanished','LOGIN',async h=>{await h.start();await h.signIn();await h.page.goto(URL0().replace('index.html','vendor/SHA256SUMS'));await h.wipe('all');await h.restart(()=>{for(const k of ['record','user'])delete h.native[k];h.native.pass='x';delete h.native.refreshToken;});return h.end(8000);}],
['22 wrong password typed on the card','LOGIN',async h=>{await h.start();await h.page.waitForFunction(()=>fb.ready);await h.page.fill('#lUser','0999999999');await h.page.fill('#lPass','000000');await h.page.click('#lBtn');await h.page.waitForTimeout(1500);return Object.keys(h.native).length?'kept a wrong password':h.end(3000);}],
];
for(const [n,w,f] of J.filter((_,i)=>!process.env.SHARD||i%+process.env.OF===+process.env.SHARD))await scenario(n,w,f);
srv.close();process.exit(res.every(r=>r[1]===r[2])?0:1);
