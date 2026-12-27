// Page logic tests for Ledger 2.0: syntax, duplicate names, bridge methods, the call-audio fixes, and the pure helpers.
import fs from 'fs'; import crypto from 'crypto'; import vm from 'vm'; import assert from 'assert/strict';
const html = fs.readFileSync('app/src/main/assets/index.html', 'utf8');
const java = fs.readFileSync('app/src/main/java/ly/ledger/app/MainActivity.java', 'utf8');
let pass = 0, fail = 0;
function t(name, fn) { try { fn(); pass++; console.log('PASS ' + name); } catch (e) { fail++; console.log('FAIL ' + name + '\n    ' + (e.message || e).toString().split('\n').slice(0, 6).join('\n    ')); } }

const scripts = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)].map(m => m[1]);
const all = scripts.join('\n');
const fnBody = name => { const i = all.search(new RegExp('function ' + name + '\\s*\\(')); assert.ok(i >= 0, name + ' missing'); const r = all.slice(i + 8).search(/\n(?:async\s+)?function\s/); return all.slice(i, r < 0 ? i + 4000 : i + 8 + r); };

t('every page script parses', () => { scripts.forEach((s, i) => new vm.Script(s, { filename: 'script' + i })); assert.ok(scripts.length >= 1); });
t('no function defined twice', () => {
  const n = {}; for (const m of all.matchAll(/^\s*(?:async\s+)?function\s+([A-Za-z_$][\w$]*)\s*\(/gm)) n[m[1]] = (n[m[1]] || 0) + 1;
  assert.deepEqual(Object.entries(n).filter(([, v]) => v > 1), []);
});
t('no top-level name declared twice', () => {
  const n = {}; for (const m of all.matchAll(/^(?:let|const|var)\s+([A-Za-z_$][\w$]*)/gm)) n[m[1]] = (n[m[1]] || 0) + 1;
  assert.deepEqual(Object.entries(n).filter(([, v]) => v > 1), []);
});
t('every Android.x the page calls exists in the app', () => {
  const used = new Set([...all.matchAll(/Android\??\.([A-Za-z_]\w*)/g)].map(m => m[1]));
  const have = new Set([...java.matchAll(/@JavascriptInterface\s+public\s+[\w<>]+\s+(\w+)\s*\(/g)].map(m => m[1]));
  const missing = [...used].filter(x => !have.has(x));
  assert.deepEqual(missing, [], 'missing bridge methods: ' + missing.join(', '));
});
t('version matches the build file', () => { const v = fs.readFileSync('app/build.gradle', 'utf8').match(/versionName "([^"]+)"/)[1]; assert.ok(html.includes(`APP_BUILD_VERSION='${v}'`), 'page says another version than ' + v); });
// 2.0.1: saving an edit after the private section locked crashed with "reading 'tx'".
t('locking the private section closes its open form', () => assert.match(fnBody('lockPrivate'), /closePrivateSheet\(\)/));
t('closing on lock never hides a live call', () => assert.match(fnBody('closePrivateSheet'), /liveCall\(\)\|\|incomingPromptId/));
t('no form reads the current account without a check', () => {
  const bad = [];
  for (const m of all.matchAll(/acc\(view\.id\)/g)) { const k = all.lastIndexOf('function ', m.index); const name = all.slice(k + 9, all.indexOf('(', k)); if (!['render', 'renderList', 'curAcc', 'pubOpen', 'goHome'].includes(name)) bad.push(name); }
  assert.deepEqual(bad, [], 'unchecked: ' + bad.join(', '));
});
t('every form action checks the account first', () => { for (const f of ['openTxForm', 'saveTx', 'delTx', 'openStatement', 'printStatement', 'shareLink']) assert.match(fnBody(f), /const a=curAcc\(\);if\(!a\)return;/, f); });

// The bug he hit: phone left in call audio mode. Every way out of a call must go through nativeCallEnd.
t('endCall gives the audio back', () => assert.match(fnBody('endCall'), /nativeCallEnd\(\)/));
t('a failed call setup gives the audio back', () => assert.match(fnBody('callSetupFailure'), /releaseFailedCall\(\)/));
t('releaseFailedCall ends native audio', () => assert.match(fnBody('releaseFailedCall'), /nativeCallEnd\(\)/));
t('nativeCallEnd resets audio and stops the call service', () => { const b = fnBody('nativeCallEnd'); assert.match(b, /callEnded/); assert.match(b, /callAudio\?*\.?\(false\)|callAudio\(false\)/); });
t('mute never touches the audio mode', () => assert.equal((all.match(/Android\.callAudio\(false\)/g) || []).length, 0));
t('idle logout never runs during a call and keeps the push token', () => { const b = fnBody('idleLogout'); assert.match(b, /liveCall\(\)\)return/); assert.doesNotMatch(b, /deleteFcmToken/); });
t('network drop triggers reconnect', () => { assert.match(all, /function scheduleIceRestart/); assert.match(all, /function handleRestartSignals/); assert.match(fnBody('onCallConnectionState'), /disconnected/); });
t('callee watches the call doc (knows when the caller hangs up)', () => assert.match(all, /callDoc\s*=\s*ref/));
t('ICE servers cached 30 minutes, not 24 hours', () => assert.doesNotMatch(all, /24\s*\*\s*60\s*\*\s*60\s*\*\s*1000/));
t('receipts never saved inside the account doc', () => assert.doesNotMatch(all, /receipt(Data|B64|Base64)\s*:/));
t('restore merges and never deletes accounts', () => assert.doesNotMatch(fnBody('doRestore'), /\.delete\(\)/));


// 2.0.2: sign in once, then the 4-digit code only; no 3-second wait or flicker.
t('signing in keeps the session on this phone', () => { const b = fnBody('login'); assert.match(b, /Persistence\.LOCAL/); assert.doesNotMatch(b, /Persistence\.NONE/); assert.doesNotMatch(all, /id="rememberMe"/); });
t('remembered role: no server wait before the first screen', () => { const b = fnBody('onUser'); assert.match(b, /ledger_role_/); assert.match(b, /if\(cachedRole===null\)\{/); assert.match(b, /location\.reload\(\)/); });
t('wrong code 5 times locks for a minute', () => assert.match(fnBody('submitPinGate'), /pinAttempts>=5\)\{pinLockedUntil=Date\.now\(\)\+60000/));
t('forgot code needs the account password', () => assert.match(fnBody('forgotPrivatePin'), /reauthenticateWithCredential/));
t('signing out forgets the remembered role', () => assert.match(fnBody('logout'), /removeItem\('ledger_role_'/));


// 2.1 effects: light, only on screen, none with reduced motion.
t('effects: all nine are wired in', () => {
  for (const f of ['fxAfterRender', 'fxNum', 'fxSaved', 'fxPinInput', 'fxPinBad', 'fxChat', 'fxOff']) assert.match(all, new RegExp('function ' + f + '\\('), f);
  assert.match(fnBody('saveTx'), /FX\.newTx=\{id:saved\.id/); assert.match(fnBody('saveTx'), /fxSaved\(\)/);
  assert.match(fnBody('submitPinGate'), /FX\.unlocked=true/); assert.match(fnBody('submitPinGate'), /fxPinBad\(\)/);
  assert.match(fnBody('renderChatMessages'), /fxChat\(l\)/);
  assert.match(fnBody('go'), /FX\.dir='fwd'/); assert.match(fnBody('goHome'), /FX\.dir='back'/);
  assert.match(fnBody('balanceChartHTML'), /class="fx-line" pathLength="1"/);
  assert.match(fnBody('accountHTML'), /fx-pulse/);
  for (const k of ['data-bal="total"', 'data-bal="acc:', 'data-bal="row:', 'data-tx="', 'data-m="', 'id="pinDots"']) assert.ok(all.includes(k), k);
});
t('effects: nothing runs on a timer or in the background', () => {
  const fx = all.slice(all.indexOf('/* ===================== 2.1 effects'));
  assert.doesNotMatch(fx, /setInterval/);
  assert.match(fnBody('fxNum'), /if\(k<1\)requestAnimationFrame\(step\)/);
  assert.match(fnBody('fxNum'), /if\(!span\.isConnected\)/);
});
t('effects: reduced motion turns every animation off', () => {
  assert.match(html, /@media \(prefers-reduced-motion: reduce\)\{#app\.page-enter,\.fx-rise,\.row\.fx-new,\.msg\.fx-pop/);
  assert.match(fnBody('fxNum'), /if\(fxOff\(\)\|\|from===to\)/);
  assert.match(fnBody('fxSaved'), /if\(fxOff\(\)\)return/);
});
t('effects: a refresh from the server does not replay the page animation', () => assert.match(fnBody('fxAfterRender'), /if\(key===FX\.view&&!FX\.unlocked\)\{app\.classList\.remove\('page-enter'/));
t('effects: the code screen still hides after unlock (id changes at once)', () => assert.match(fnBody('closePinGate'), /e\.id='pinGateOut'/));


// 2.1: the app opens with no code at all; only «القسم الخاص» asks its own code, when its tab is pressed.
t('opening the app never asks the private code', () => { assert.doesNotMatch(all, /autoGate|[^n]lockApp/); const b = fnBody('onUser'); assert.doesNotMatch(b, /ensurePrivatePin/); assert.match(b, /booting=false;try\{diagSignedIn\(\);\}catch\(e\)\{\}render\(\);if\(RO&&!holderCanCalls\(\)&&holderCanPrivate\(\)\)openPrivateSection\(\)/); });
t('the app never locks or signs out by itself', () => { assert.equal(fnBody('startSessionTimer').trim().replace(/\s+/g,''), 'functionstartSessionTimer(){clearInterval(sessionTimer);sessionTimer=null;}'); });
t('coming back to the app does not ask for a code', () => assert.match(all, /document\.addEventListener\('visibilitychange',\(\)=>\{if\(!document\.hidden\)resetIdleCallState\(\);else lockPrivate\('background'\);\}\);/));
t('the private code shows only from its tab', () => { const calls = [...all.matchAll(/openPrivateSection\(\)/g)].length; assert.ok(calls <= 6, 'openPrivateSection used ' + calls + ' times'); assert.match(fnBody('bottomNav'), /onclick="openPrivateSection\(\)"/); });
t('the code screen never covers an incoming or live call', () => { const z = +fnBody('pinGateHTML').match(/z-index:(\d+)/)[1]; const zs = sel => +html.match(new RegExp('\\.' + sel + '\\{[^}]*?z-index:(\\d+)'))[1]; assert.ok(z < zs('shade') && z < 9999 && z > zs('calls-bottom'), 'gate z ' + z); });
t('cold start: the saved sign-in shows the app frame, never the login card', () => { assert.match(all, /let booting = CLOUD && \(!!localStorage\.getItem\('ledger_last_uid'\) \|\| /); assert.match(fnBody('render'), /if\(booting&&!lockOther\)\{app\.innerHTML=bootHTML\(\)/); assert.match(fnBody('onUser'), /if\(!heal\)\{diagExplain\(\)\.catch\(\(\)=>\{\}\);localStorage\.removeItem\('ledger_last_uid'\);\} booting=heal;/); });
t('in the background with no call the page stops drawing', () => { const j = fs.readFileSync('app/src/main/java/ly/ledger/app/MainActivity.java','utf8'); assert.match(j, /onStop\(\) \{ if \(web != null && !CallService\.isRunning\(\)\) \{ web\.onPause\(\)/); assert.match(j, /onStart\(\) \{ super\.onStart\(\); if \(web != null && webPaused\) \{ web\.onResume\(\)/); });
t('2.1.6: opening the app never ends the call that is ringing', () => { assert.match(html, /if\(field==='calleeUid'&&ringingNow\(doc\.id,doc\.data\(\)\)\)return;/); assert.match(html, /ch\.type!=='removed'&&d\.status==='ringing'/); });
t('2.1.6: a call push always reaches our own ringing', () => { const j = fs.readFileSync('app/src/main/java/ly/ledger/app/LedgerMessagingService.java','utf8'); assert.match(j, /void handleIntent\(Intent i\)/); assert.match(j, /MainActivity\.offerCall/); });
t('no white frame before the page draws', () => assert.match(fs.readFileSync('app/src/main/java/ly/ledger/app/MainActivity.java','utf8'), /web\.setBackgroundColor\(0xFFF5F7FB\)/));
t('public / private: a choice on every account, old accounts stay private', () => {
  assert.match(fnBody('openAccountForm'), /id="fScope"/); assert.match(fnBody('saveAccount'), /x\.scope=scope/); assert.match(fnBody('saveAccount'), /alertPct,scope\}/);
  assert.match(fnBody('isPublic'), /a\.scope==='public'/);
  assert.match(fnBody('saveAccount'), /افتح القسم الخاص أولًا لإخراجه منه/);
});
t('public accounts open without the code, private ones stay behind it', () => { const r = fnBody('render'); assert.ok(r.indexOf('pubOpen()') < r.indexOf("app.innerHTML=callsHTML(); return;"), 'public check before the lock'); assert.match(fnBody('lockPrivate'), /const keep=pubOpen\(\)/); });


// 2.1.1: a signed-in phone never sees the login card because of a weak or missing network.
t('Firebase ships inside the app (no download at start)', () => {
  assert.match(fnBody('cloudInit'), /const base='vendor\/'/); assert.doesNotMatch(html, /gstatic\.com/);
  const sums = fs.readFileSync('app/src/main/assets/vendor/SHA256SUMS', 'utf8').trim().split('\n');
  assert.equal(sums.length, 5);
  for (const line of sums) { const [h, f] = line.split(/\s+/); const got = crypto.createHash('sha256').update(fs.readFileSync(f)).digest('hex'); assert.equal(got, h, f); }
});
t('slow start keeps the app frame, never falls back to the login card', () => { const i = all.indexOf('if(booting)setTimeout('); const line = all.slice(i, all.indexOf('\n', i)); assert.doesNotMatch(line, /booting=false/); assert.match(line, /bootMsg/); });
t('everything the app says is Modern Standard Arabic, no dialect (page, notifications, errors)', () => {
  const files = ['app/src/main/assets/index.html', ...fs.readdirSync('app/src/main/java/ly/ledger/app').map(f => 'app/src/main/java/ly/ledger/app/' + f)];
  const bad = /(?<![ء-ي])(مش|مو|فيش|باش|توا|بس|لو|اللي|هال[ء-ي]+|الجوال|النت|نت|[تي]?ستنى|و?عاود|بروح[ء-ي]+|ولا البصمة|و?اختار|السر|غلط|ثاني|وين|لين|و?شوف|[يت]قعد[ء-ي]*|كاش|كمّل|انحفظ[ء-ي]*|انمسح[ء-ي]*|انقفل|مقفول[ء-ي]*|يبي[ء-ي]*|تبي[ء-ي]*|جوجل|فايربيس|جرّب|سكّر[ء-ي]*|تمام|صلّح|ارجع|نكمل|لما|انضاف[ء-ي]*|انخصم|ما [يتناقف][ء-ي]+ش|ن[ء-ي]+وا)(?![ء-ي])/;
  const hits = [];
  for (const f of files) fs.readFileSync(f, 'utf8').split('\n').forEach((l, i) => { if (/^\s*(\/\/|\/?\*)/.test(l)) return; for (const m of l.matchAll(/[^'"`<>{}\\|]*[ء-ي][^'"`<>{}\\|]*/g)) if (bad.test(m[0])) hits.push(f.split('/').pop() + ':' + (i + 1) + ' ' + m[0].trim()); });
  assert.deepEqual(hits, []);
});
t('Firebase does not read the phone storage every 0.8 s, and its own names still exist', () => {
  assert.match(all, /setPersistence\(firebase\.auth\.Auth\.Persistence\.LOCAL\)\.catch\(\(\)=>\{\}\)\.then\(\(\)=>\{quietAuth\(\);/);
  const v = fs.readFileSync('app/src/main/assets/vendor/firebase-auth-compat.js', 'utf8');
  assert.match(v, /startPolling\(\)\{this\.stopPolling\(\),this\.pollTimer=setInterval\(async\(\)=>this\._poll\(\),800\)\}/); assert.match(v, /persistenceManager/);
});
t('login hint matches 2.1.4 (number once, then the password)', () => { assert.doesNotMatch(all, /يفتح بالرمز السري/); assert.match(all, /يُكتب الرقم مرة واحدة فقط، وبعدها تكفي كلمة المرور/); });


// 2.1.2: the reason line on the login card.
t('reason line: every case has its own code and Arabic text', () => {
  for (const c of ['FIRST_SIGNIN', 'NOT_SAVED', 'GONE_BEFORE_START', 'LOGOUT_BUTTON', 'STORAGE_UNAVAILABLE', 'ORIGIN_CHANGED', 'GOOGLE_OK']) assert.ok(all.includes(c + ":'"), c);
  const e = fnBody('diagExplain'); for (const c of ['STORAGE_UNAVAILABLE', 'ORIGIN_CHANGED', 'LOGOUT_BUTTON', 'FIRST_SIGNIN', 'NOT_SAVED', 'GONE_BEFORE_START']) assert.ok((e + fnBody('diagMissing')).includes("'" + c + "'"), c);
  assert.match(e, /diagAskGoogle\(pre\.sts\)/);
});
t('reason line: the saved sign-in is read before Firebase starts', () => { const c = fnBody('cloudInit'); assert.ok(c.indexOf('diagPre=await diagReadSaved()') > 0 && c.indexOf('diagPre=await diagReadSaved()') < c.indexOf('firebase.initializeApp(FIREBASE_CONFIG)')); });
t('reason line: no token, phone or user id shown or kept', () => {
  const r = fnBody('diagRender'); assert.doesNotMatch(r, /uid|refreshToken|email|phone|me\./);
  const g = fnBody('diagAskGoogle'); assert.doesNotMatch(g, /diagSet|localStorage/); assert.match(g, /return 'GOOGLE_OK'/);
  assert.doesNotMatch(fnBody('diagSignedIn') + fnBody('diagExplain'), /uid|refreshToken|email/);
});
t('reason line: logout button and fresh sign-in are recorded', () => { assert.match(fnBody('logout'), /diagSet\(\{logoutAt:Date\.now\(\)\}\)/); assert.match(fnBody('login'), /diagFresh=true/); });

// 2.1.3: the sign-in comes back by itself (the real sign-in runs are in ci/signin-e2e.mjs and ci/device.sh).
t('signed out without the button: the app signs in again, never asks', () => { const b = fnBody('onUser'); assert.match(b, /const heal=!u&&hasPhoneLogin\(\)/); assert.match(b, /if\(heal\)\{healSignIn\(\);if\(liveCall\(\)\)return;\}/); });
t('the phone copy goes back before Firebase starts', () => { const c = fnBody('cloudInit'); const i = c.indexOf('restoreFromPhone()'); assert.ok(i > 0 && i < c.indexOf('firebase.initializeApp(FIREBASE_CONFIG)')); });
t('the logout button erases the phone copy first and nothing writes it back', () => { const b = fnBody('logout'); assert.ok(b.indexOf('loggingOut=true') < b.indexOf('clearSession') && b.indexOf('clearSession') < b.indexOf('signOut()')); assert.match(fnBody('shareNativeSession'), /\|\|loggingOut\)return/); });
t('trying again never runs in the background', () => assert.match(fnBody('healWait'), /if\(!document\.hidden\|\|ms<1500\)t=setTimeout/));
t('the sign-in is never written to the page storage or logs', () => { assert.doesNotMatch(all, /localStorage\.setItem\([^)]*pass/i); assert.doesNotMatch(fnBody('healLog') + fnBody('healLine'), /user|pass|uid|refreshToken/); });
t('the kept sign-in stays out of Android backup and out of the logs', () => { assert.match(fs.readFileSync('app/src/main/AndroidManifest.xml', 'utf8'), /android:allowBackup="false"/); assert.doesNotMatch(fs.readFileSync('app/src/main/java/ly/ledger/app/Session.java', 'utf8'), /Log\./); });
t('the release app never points sign-in at a test server', () => { assert.doesNotMatch(html, /useEmulator|127\.0\.0\.1|localhost/); assert.ok(!fs.existsSync('app/src/release')); assert.doesNotMatch(fs.readFileSync('app/src/main/AndroidManifest.xml', 'utf8'), /networkSecurityConfig|usesCleartextTraffic/); });

// 2.1.4: closed or signed out -> the password only, the number is remembered.
t('nothing of the accounts is drawn before the password', () => { const r = fnBody('render'); const i = r.indexOf('(!me||locked)'); assert.ok(i > 0 && i < r.indexOf('__bootLog.push(view.name)')); });
t('the password screen: no number, no number box, no «رقم ثاني»', () => { const b = fnBody('lockHTML'); assert.doesNotMatch(b, /lUser|lockNumber|\bnum\b|\.number|رقم ثاني|رقمك/); assert.match(b, /lockForgot\(\)/); });
t('forgotten password: the phone lock opens only a live sign-in; another account is in the settings', () => { assert.match(all, /phoneUnlocked=function\(\)\{if\(!locked\|\|!\(hasPhoneLogin\(\)/); assert.match(fnBody('openBackup'), /switchAccount\(\)/); assert.match(fnBody('openBackup'), /askLogout\(\)/); });
t('things that open by themselves wait for the password', () => { for (const f of ['openPrivateSection', 'maybeShowReadiness']) assert.match(fnBody(f), /if\(locked\)\{afterUnlock\.push/, f); assert.match(all, /openChatFromNotification=function\(id\)\{if\(locked\)/); });
const sess = fs.readFileSync('app/src/main/java/ly/ledger/app/Session.java', 'utf8'), jm = n => sess.slice(sess.indexOf(n), sess.indexOf('\n    }\n', sess.indexOf(n)));
t('signing out locks and keeps the number, and the password only under the four digits', () => { assert.match(fnBody('logout'), /locked=true/); const c = jm('void clear(Context c)'); assert.match(c, /edit\(\)\.clear\(\)/); assert.match(c, /\{"lu", "ps", "pv", "pw"\}/); assert.doesNotMatch(c, /"lp"|"rt"|"rec"/); });
t('four digits: made with a keystore key, the try is written before the check, erased at five', () => {
  const u = jm('JSONObject pinUnlock('); assert.ok(u.indexOf('putInt("pf", used + 1).commit()') > 0 && u.indexOf('putInt("pf", used + 1).commit()') < u.indexOf('mac("check"')); assert.match(u, /left == 0\) dropPin\(p\.edit\(\)\)\.putBoolean\("pb", true\)/);
  assert.match(jm('byte[] mac('), /AndroidKeyStore/); assert.match(sess, /PIN_TRIES = 5;/); assert.match(jm('boolean setPin('), /\\\\d\{4\}/); });
t('four digits never reach Google, the page storage or a log', () => {
  for (const f of ['pinSubmit', 'lockNewDigits', 'pinChangeNext']) { const b = fnBody(f); assert.doesNotMatch(b, /localStorage|sessionStorage|console\.|diagSet|updatePassword|WithEmailAndPassword\([^)]*\bp\b/, f); }
  assert.match(fnBody('pinSubmit'), /signInWithEmailAndPassword\(r\.user,r\.pass\)/); assert.doesNotMatch(jm('JSONObject pinUnlock(') + jm('boolean setPin('), /Log\.|println/); });
t('the account password stays 6 digits at Google', () => { assert.match(all, /كلمة المرور يجب أن تكون 6 أرقام بالضبط/); assert.match(fnBody('changePassword'), /okPass\(p\)/); });
t('easy digits are refused', () => { const c = vm.createContext({}); vm.runInContext(fnBody('pinEasy') + ';this.e=pinEasy', c); for (const p of ['0000', '1111', '9999', '1234', '6789', '4321', '3210']) assert.equal(c.e(p), true, p); for (const p of ['2580', '1235', '1122', '7391', '9012', '1212']) assert.equal(c.e(p), false, p); });
t('the opening screens show no technical code', () => { assert.doesNotMatch(fnBody('diagRender'), /\$\{|diagCopy|r\.store/); assert.match(fnBody('openReadiness'), /diagFull\(\)/); });
t('5 wrong passwords wait a minute, also after reopening', () => assert.match(fnBody('lockWrong'), /n>=5;try\{localStorage\.setItem\(LOCK_KEY/));
t('the page never gets the kept password to compare it', () => { assert.match(fnBody('lockSubmit'), /Android\?\.checkPassword\?\.\(p\)/); assert.doesNotMatch(fnBody('lockSubmit') + fnBody('lockInfo'), /savedLogin/); });

// 2.1.7 receipts (the whole way is in ci/receipts/receipts.mjs and DeviceTest n1..n4).
t('receipts: no file storage is needed, and the file never goes inside the account document', () => { const b = fnBody('uploadReceiptFile'); assert.doesNotMatch(b, /fb\.storage/); assert.match(b, /Blob\.fromUint8Array/); assert.doesNotMatch(b, /t\.(data|b64)=/); });
t('receipts: "uploaded" is said only after the server answered', () => { const b = fnBody('uploadReceiptFile'); assert.ok(b.indexOf('await Promise.all(') > 0 && b.indexOf('await Promise.all(') < b.indexOf("toast('تم رفع الإيصال')")); assert.equal((all.match(/toast\('تم رفع الإيصال'\)/g) || []).length, 1); });
t('receipts: the accounts list and the nightly backup leave them out', () => { assert.match(all, /unsub=accountDocs\(\)\.onSnapshot\(applySnap/); assert.match(fnBody('accountDocs'), /endBefore\('~'\)/); const b = fs.readFileSync('app/src/main/java/ly/ledger/app/BackupWorker.java', 'utf8'); assert.match(b, /Session\.accounts\(c\)/); });
t('choosing a file is not leaving the app, for 5 minutes at most', () => { assert.match(fnBody('lockPrivate'), /if\(picking\(\)\)/); assert.match(all, /PICK_HOLD=5\*60000/); assert.match(java, /ACTION_MAIN\.equals\(i\.getAction\(\)\)\) js\("window\.pickLeft/); });
t('locking and the back button close an open receipt first', () => { assert.match(fnBody('lockPrivate'), /rcViewClose\(\);closePrivateSheet\(\)/); assert.match(all, /onBack=function\(\)\{ if\(rcViewClose\(\)\)return true;/); });

// 2.2: one app with two roles, and the chat's pictures, files and voice (the whole way is in ci/unified).
t('chat files need no file storage, and "uploaded" is said only after the message reached the server', () => { assert.doesNotMatch(all, /fb\.storage\.ref/); const b = fnBody('cmUp'); assert.ok(b.indexOf('await step(ref.set(msg))') > b.indexOf('await step(cmPart(')); assert.ok(b.indexOf("toast('تم رفع '") > b.indexOf('await step(ref.set(msg))')); });
t('the parts of a file have no time, so no list of messages loads them', () => { assert.doesNotMatch(all.match(/cmPart\(j\.accountId,j\.id,i\)\.set\(\{[^}]*\}/)[0], /ts:/); });
t('a holder never adds or changes a transaction, whatever the account says', () => { assert.match(fnBody('accountPerm'), /return v\?\{view:true,in:false,out:false/); assert.doesNotMatch(all, /<input[^>]*name="(uIn|uOut|eIn|eOut)"/); });
t('server rules: only the manager writes accounts, users and the log, and no collection is open to everyone', () => { const r = fs.readFileSync('firebase/firestore.rules', 'utf8'); for (const c of ['users/{uid}', 'accounts/{id}', 'audit/{id}']) assert.match(r.slice(r.indexOf('match /' + c)).split('match /')[1], /allow (read, )?write: if isAdmin\(\);/, c); assert.doesNotMatch(r, /if true|allow [a-z, ]+;/); assert.doesNotMatch(r, /\{document=\*\*\}/); });
t('both copies are the same code: only the id, the name and the icon differ', () => { for (const f of ['manager', 'owner']) assert.deepEqual(fs.readdirSync('app/src/' + f).filter(x => x !== 'res'), []); });

// Pure helpers
const pureSrc = html.slice(html.indexOf('/*PURE-BEGIN*/'), html.indexOf('/*PURE-END*/'));
const ctx = { module: { exports: null }, TextEncoder, Uint8Array, Uint32Array, Math, Date, String, Number, Set, Object, Array, JSON };
vm.createContext(ctx); vm.runInContext(pureSrc, ctx);
const P = ctx.module.exports;
const D = (y, m, d) => new Date(y, m - 1, d, 12).getTime();
const tx = [
  { type: 'in', amount: 1000, ts: D(2026, 10, 5) },
  { type: 'out', amount: 300, ts: D(2026, 11, 2) },
  { type: 'in', amount: 500, ts: D(2026, 11, 20) },
  { type: 'out', amount: 1500, ts: D(2026, 12, 3) },
];
t('waPhone: Libyan numbers to WhatsApp format', () => {
  assert.equal(P.waPhone('0912345678'), '218912345678'); assert.equal(P.waPhone('+218 91-234-5678'), '218912345678');
  assert.equal(P.waPhone('00218912345678'), '218912345678'); assert.equal(P.waPhone('912345678'), '218912345678');
});
t('statement: running balance counts everything, filter only hides rows', () => {
  const all = P.statement(tx, D(2026, 11, 1), D(2026, 11, 30), 'all');
  assert.equal(all.open, 1000); assert.equal(all.close, 1200); assert.equal(all.rows.length, 2); assert.equal(all.tin, 500); assert.equal(all.tout, 300);
  const ins = P.statement(tx, D(2026, 11, 1), D(2026, 11, 30), 'in');
  assert.equal(ins.rows.length, 1); assert.equal(ins.rows[0].run, 1200); assert.equal(ins.tout, 0); assert.equal(ins.close, 1200);
  const outs = P.statement(tx, D(2026, 11, 1), D(2026, 11, 30), 'out');
  assert.equal(outs.rows.length, 1); assert.equal(outs.rows[0].run, 700); assert.equal(outs.tin, 0);
});
t('chart: month-end balances', () => {
  const b = P.monthlyBalances(tx, D(2026, 12, 20), 6);
  assert.equal(JSON.stringify(b.map(x => x.balance)), '[1000,1200,-300]'); assert.equal(b[0].key, 202610);
  assert.equal(P.monthlyBalances([], D(2026, 12, 20), 6).length, 0);
});
t('monthly summary totals', () => {
  const m = P.monthTotals([{ id: 'a', accountName: 'معتز', tx }, { id: 'b', name: 'سالم', tx: [] }], 202611);
  assert.equal(m.tin, 500); assert.equal(m.tout, 300); assert.equal(m.rows[0].count, 2); assert.equal(m.rows[1].count, 0);
});
t('month keys across the year end', () => { assert.equal(P.nextMonth(202612), 202701); assert.equal(P.prevMonth(202701), 202612); assert.equal(P.ym(D(2026, 12, 3)), 202612); });
t('limit: off, near, over', () => {
  assert.equal(P.limitState(-500, 0).on, false);
  const near = P.limitState(-850, 1000, 80); assert.ok(near.on && near.near && !near.over); assert.equal(near.pct, 85);
  const over = P.limitState(-1200, 1000, 80); assert.ok(over.over); assert.equal(over.overBy, 200);
  assert.equal(P.limitState(300, 1000, 80).used, 0);
});
t('excel file is a valid zip with RTL sheets', () => {
  const u = P.xlsx([{ name: 'الحسابات', rows: [['الاسم', 'الرصيد'], ['معتز', 1200.5], ['سالم', -300]] }, { name: 'الحركات/12', rows: [['التاريخ', 'المبلغ'], ['2026-12-03', 1500]] }]);
  assert.ok(u.length > 500); assert.equal(u[0], 0x50); assert.equal(u[1], 0x4b);
  fs.mkdirSync('build-web', { recursive: true }); fs.writeFileSync('build-web/test.xlsx', Buffer.from(u));
  const s = Buffer.from(u).toString('utf8');
  assert.match(s, /rightToLeft="1"/); assert.match(s, /\[Content_Types\]\.xml/); assert.match(s, /xl\/workbook\.xml/);
});
t('crc32 matches the standard value', () => assert.equal(P.crc32(new TextEncoder().encode('123456789')), 0xCBF43926));

console.log(`\n${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
