package ly.ledger.app;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** Test builds: with "adb shell setprop debug.ledger.lab 1" the app uses the test servers on the computer (adb reverse), never the real ones. */
final class Lab {
    private static Boolean on;
    private Lab() {}

    static synchronized boolean on() {
        if (on == null) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(Runtime.getRuntime().exec(new String[]{"getprop", "debug.ledger.lab"}).getInputStream()))) { on = "1".equals(r.readLine()); }
            catch (Exception e) { on = false; }
        }
        return on;
    }

    static String url(String u) {
        if (!on()) return u;
        return u.replace("https://firestore.googleapis.com/", "http://127.0.0.1:8080/")
                .replace("https://securetoken.googleapis.com/", "http://127.0.0.1:9099/securetoken.googleapis.com/")
                .replace("https://ledger-notify.emadbkkar85.workers.dev", "http://127.0.0.1:8787/");
    }

    static String pageScript() {
        if (!on()) return null;
        return "(()=>{const f=window.fetch;window.fetch=function(u,o){const s=String(u&&u.url||u);"
                + "if(/^https:\\/\\/(identitytoolkit|securetoken)\\.googleapis\\.com\\//.test(s))return f.call(window,'http://127.0.0.1:9099/'+s.slice(8),Object.assign({},o,{referrerPolicy:'no-referrer'}));"
                + "if(/workers\\.dev/.test(s))return f.call(window,'http://127.0.0.1:8787/',o);return f.apply(window,arguments);};"
                + "let v;Object.defineProperty(window,'firebase',{configurable:true,get:()=>v,set:x=>{v=x;const i=x.initializeApp;x.initializeApp=function(){const a=i.apply(this,arguments);"
                + "if(arguments.length<2)try{x.firestore().useEmulator('127.0.0.1',8080);}catch(e){console.log('EMU '+e.message);}return a;};}});})()";
    }
}
