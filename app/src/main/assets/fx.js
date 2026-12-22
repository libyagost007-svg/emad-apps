(function(){
if(window.__fx){window.__fxLast='';window.__fxPost&&window.__fxPost();return;}
window.__fx=1;
function cl(s){return (s||'').replace(/[ \t\u00a0\u200f\u200e]+/g,' ').trim();}
function vis(e){if(!e)return false;var r=e.getBoundingClientRect();if(r.width<=0||r.height<=0)return false;var s=getComputedStyle(e);return s.visibility!='hidden'&&s.display!='none'&&s.opacity!='0';}
function chrome(e){return e.closest&&e.closest('nav,header,footer');}
function lines(e){return (e.innerText||'').split('\n').map(cl).filter(Boolean);}
var CAP='.cf-turnstile,.g-recaptcha,.h-captcha,iframe[src*="challenges.cloudflare.com"],iframe[src*="recaptcha"],iframe[src*="hcaptcha"]';
var TOK='[name="cf-turnstile-response"],[name="g-recaptcha-response"],[name="h-captcha-response"]';
function state(){
 var b=document.body;if(!b)return null;
 var root=document.querySelector('main')||b;
 var drop={};[].forEach.call(document.querySelectorAll('nav,header,footer'),function(h){lines(h).forEach(function(l){drop[l]=1;});});
 var ls=lines(root).filter(function(l){return !drop[l]&&l.charAt(0)!='©';});
 var fields=[].filter.call(document.querySelectorAll('input,select,textarea'),function(e){return e.type!='hidden'&&vis(e)&&!chrome(e);}).map(function(e){return {n:e.name||e.id||'',t:e.type||e.tagName.toLowerCase()};});
 var errs=[],seen={};
 [].forEach.call(document.querySelectorAll('[class*="text-red"],[class*="text-danger"],[role=alert],.invalid-feedback,.swal2-html-container,.swal2-title'),function(e){
   if(!vis(e)||chrome(e))return;var t=cl(e.innerText);if(!t||seen[t])return;seen[t]=1;
   var p=e.parentElement,f='';for(var i=0;i<3&&p&&!f;i++){var x=p.querySelector('input,select,textarea');if(x&&x.type!='hidden')f=x.name||x.id;p=p.parentElement;}
   errs.push({t:t,f:f});});
 var warns=[];[].forEach.call(document.querySelectorAll('[class*="bg-yellow"],[class*="bg-amber"],[class*="bg-orange"],[class*="bg-red"],[class*="text-yellow"],[class*="text-amber"]'),function(e){if(!vis(e)||chrome(e))return;var t=cl(e.innerText);if(t&&!seen[t]){seen[t]=1;warns.push(t);}});
 var links=[],hs={};[].forEach.call(root.querySelectorAll('a[href]'),function(a){if(chrome(a)||!vis(a)||a.host!=location.host)return;var t=lines(a).join('\n');if(!t||hs[a.href])return;hs[a.href]=1;links.push({t:t,h:a.href});});
 var lis=[].filter.call(root.querySelectorAll('li'),function(l){return vis(l)&&!chrome(l)&&!l.querySelector('a');}).map(function(l){return cl(l.innerText);}).filter(Boolean);
 var heads=[].filter.call(root.querySelectorAll('h1,h2,h3,h4'),vis).map(function(h){return cl(h.innerText);}).filter(Boolean);
 var cap=[].some.call(document.querySelectorAll(CAP),function(e){return true;});
 var tok=document.querySelector(TOK);
 var btns=[].filter.call(document.querySelectorAll('button,input[type=submit]'),function(x){return vis(x)&&!chrome(x);}).map(function(x){return {t:cl(x.innerText||x.value),d:!!x.disabled};}).filter(function(x){return x.t;});
 return {path:location.pathname,title:cl(document.title),lines:ls.slice(0,160),fields:fields,errs:errs,warns:warns,links:links.slice(0,80),lis:lis.slice(0,40),heads:heads,
   cap:cap,capDone:!!(tok&&tok.value),btns:btns,blocked:(b.innerText||'').indexOf('إلا من داخل دولة ليبيا')>=0};
}
window.__fxLast='';
window.__fxPost=function(){try{if(window.__skin&&!document.getElementById('jisr-skin'))fxSkin.apply(null,window.__skin);var s=state();if(!s)return;var j=JSON.stringify(s);if(j!=window.__fxLast){window.__fxLast=j;Fx.state(j);}}catch(e){}};
var t;new MutationObserver(function(){clearTimeout(t);t=setTimeout(window.__fxPost,350);}).observe(document.documentElement,{childList:true,subtree:true,characterData:true,attributes:true,attributeFilter:['class','style','disabled']});
setInterval(window.__fxPost,1200);
window.fxFill=function(m){for(var k in m){var e=document.querySelector('[name="'+k+'"]')||document.getElementById(k);if(!e)continue;
  if(e.type=='checkbox'){e.checked=!!m[k];e.dispatchEvent(new Event('change',{bubbles:true}));continue;}
  var pr=e.tagName=='TEXTAREA'?HTMLTextAreaElement.prototype:e.tagName=='SELECT'?HTMLSelectElement.prototype:HTMLInputElement.prototype;
  Object.getOwnPropertyDescriptor(pr,'value').set.call(e,m[k]);
  e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));e.dispatchEvent(new Event('blur',{bubbles:true}));}};
window.fxClick=function(txt,sub){var c=[].filter.call(document.querySelectorAll('button,input[type=submit],a,[role=button]'),vis);
  for(var i=0;i<c.length;i++){var s=cl(c[i].innerText||c[i].value);if(s==txt){c[i].click();return true;}}
  for(var i=0;i<c.length;i++){var s=cl(c[i].innerText||c[i].value);if(s&&s.indexOf(txt)>=0){c[i].click();return true;}}
  if(!sub)return false;var f=document.querySelector('main form')||document.querySelector('form');if(f&&f.requestSubmit){f.requestSubmit();return true;}return false;};
window.fxSkin=function(a,d,l){window.__skin=[a,d,l];var e=document.getElementById('jisr-skin');if(e)return;
 function rgba(h,o){var n=parseInt(h.slice(1),16);return 'rgba('+(n>>16)+','+((n>>8)&255)+','+(n&255)+','+o+')';}
 var css="@font-face{font-family:JisrT;src:url(/__jisr/f400.ttf);font-weight:400}@font-face{font-family:JisrT;src:url(/__jisr/f700.ttf);font-weight:700 900}"
 +"html,body,input,button,select,textarea,a,p,span,div,h1,h2,h3,h4,label,td,th{font-family:JisrT,sans-serif!important}"
 +"body{background:#F2F3F5!important}*{accent-color:"+a+"}"
 +"main{animation:jIn .4s cubic-bezier(.2,.8,.2,1) both}@keyframes jIn{from{opacity:0;transform:translateY(16px)}to{opacity:1;transform:none}}"
 +"[class*='bg-stone-800'],[class*='bg-stone-900'],[class*='bg-stone-700'],[class*='bg-black'],button[type=submit]{background:linear-gradient(135deg,"+a+","+d+")!important;color:#fff!important;border-color:transparent!important;box-shadow:0 6px 16px "+rgba(a,.30)+"!important}"
 +"button,a,[role=button]{transition:transform .15s ease,box-shadow .2s ease,background-color .2s}button:active,a:active,[role=button]:active{transform:scale(.97)}"
 +"main a:not([class*='bg-']),[class*='text-blue'],[class*='text-indigo'],[class*='text-sky']{color:"+a+"!important}"
 +"main [class*='rounded-lg'],main [class*='rounded-xl'],main [class*='rounded-md'][class*='border']{border-radius:16px!important}"
 +"main [class*='shadow']{box-shadow:0 2px 10px rgba(27,34,43,.06)!important}"
 +"input:not([type=checkbox]):not([type=radio]):not([type=file]):not([type=hidden]),textarea{transition:border-color .2s,box-shadow .25s,transform .2s,background-size .3s ease!important;background-image:linear-gradient("+a+","+a+")!important;background-repeat:no-repeat!important;background-position:right bottom!important;background-size:0% 3px!important;border-radius:14px!important}"
 +"select{transition:border-color .2s,box-shadow .25s!important;border-radius:14px!important}"
 +"input:focus,select:focus,textarea:focus{border-color:"+a+"!important;box-shadow:0 0 0 4px "+rgba(a,.18)+"!important;outline:none!important;transform:scale(1.01)}"
 +".jisr-ok{border-color:#2E7D4F!important;box-shadow:0 0 0 3px rgba(46,125,79,.14)!important}"
 +"input[class*='border-red'],select[class*='border-red'],textarea[class*='border-red']{box-shadow:0 0 0 4px rgba(192,57,43,.16)!important;animation:jShake .42s}"
 +"@keyframes jShake{0%,100%{transform:translateX(0)}20%{transform:translateX(8px)}40%{transform:translateX(-7px)}60%{transform:translateX(5px)}80%{transform:translateX(-3px)}}"
 +"[class*='text-red']{animation:jDrop .25s ease both}@keyframes jDrop{from{opacity:0;transform:translateY(-5px)}to{opacity:1;transform:none}}";
 var st=document.createElement('style');st.id='jisr-skin';st.textContent=css;(document.head||document.documentElement).appendChild(st);
 if(!window.__jisrIn){window.__jisrIn=1;document.addEventListener('input',function(ev){var t=ev.target;if(!t||!t.tagName||t.tagName=='SELECT'||t.type=='checkbox'||t.type=='radio'||t.type=='file')return;
   var n=(t.value||'').length,m=t.maxLength>0?t.maxLength:12,p=Math.min(1,n/m);t.style.setProperty('background-size',(p*100)+'% 3px','important');
   t.classList.toggle('jisr-ok',t.maxLength>0&&n==t.maxLength);},true);}
};
window.fxLogout=function(){var f=[].filter.call(document.querySelectorAll('form'),function(x){return /logout/i.test(x.action||'');})[0];
 if(f){if(f.requestSubmit)f.requestSubmit();else f.submit();return true;}
 var c=[].filter.call(document.querySelectorAll('button,a,[role=button],[wire\\:click]'),function(x){var t=cl(x.innerText||x.textContent||x.value);return t.indexOf('تسجيل الخروج')>=0||/logout/i.test(x.getAttribute('wire:click')||'')||/logout/i.test(x.getAttribute('href')||'');});
 if(c.length){c[c.length-1].click();return true;}return false;};
window.fxOtpSubmit=function(code){
 var e=document.querySelector('[name="otp"]')||document.getElementById('otp');if(!e)return false;
 Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(e,code);
 e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));e.dispatchEvent(new Event('blur',{bubbles:true}));
 setTimeout(function(){
  var f=e.closest('form'),scope=f||e.closest('main')||document;
  var c=[].filter.call(scope.querySelectorAll('button,input[type=submit],[role=button]'),function(x){return vis(x)&&!chrome(x)&&!x.disabled;});
  var pick=null;
  for(var i=0;i<c.length&&!pick;i++){var t=cl(c[i].innerText||c[i].value);if(/تأكيد|تحقق|دخول|متابعة|إرسال/.test(t)&&!/إعادة|خروج|رجوع/.test(t))pick=c[i];}
  if(!pick&&f){var sb=f.querySelector('button[type=submit],input[type=submit]');if(sb&&!sb.disabled)pick=sb;}
  if(pick){pick.click();return;}
  if(f&&f.requestSubmit)f.requestSubmit(); /* نموذج الرمز نفسه فقط، مش أي نموذج في الصفحة */
 },250);
 return true;};
window.fxCapFit=function(){var e=document.querySelector('.cf-turnstile,.g-recaptcha,.h-captcha')||document.querySelector(CAP);if(!e)return null;var r=e.getBoundingClientRect();if(r.height<10){var f=e.querySelector('iframe');if(f)r=f.getBoundingClientRect();}document.documentElement.style.scrollBehavior='auto';window.scrollTo(r.left+scrollX-(innerWidth-r.width)/2,r.top+scrollY-(innerHeight-r.height)/2);return {w:Math.round(r.width),h:Math.round(r.height)};};
window.fxCap=function(){var e=document.querySelector(CAP);if(e)e.scrollIntoView({block:'center'});};
window.__fxPost();
})();
