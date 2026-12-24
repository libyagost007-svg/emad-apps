package ly.ledger.app;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** Test builds: with "adb shell setprop debug.ledger.lab 1" the app uses the test servers on the computer (adb reverse), never the real ones. */
public final class Lab extends android.content.ContentProvider {
    private static Boolean on;

    /** Runs before the app itself starts, on every start of the process. */
    @Override public boolean onCreate() {
        if (on()) { Session.testUrl = Lab::url; MainActivity.pageStartScript = pageScript(); }
        return true;
    }
    @Override public android.database.Cursor query(android.net.Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(android.net.Uri u) { return null; }
    @Override public android.net.Uri insert(android.net.Uri u, android.content.ContentValues v) { return null; }
    @Override public int delete(android.net.Uri u, String s, String[] a) { return 0; }
    @Override public int update(android.net.Uri u, android.content.ContentValues v, String s, String[] a) { return 0; }

    /** adb shell content call --uri content://PKG.lab --method ... (the provider is not exported: only the test computer can). */
    @Override public android.os.Bundle call(String method, String arg, android.os.Bundle x) {
        android.app.NotificationManager nm = getContext().getSystemService(android.app.NotificationManager.class);
        if ("clear".equals(method)) nm.cancelAll();
        if ("dndCallsFromAnyone".equals(method)) nm.setNotificationPolicy(new android.app.NotificationManager.Policy(android.app.NotificationManager.Policy.PRIORITY_CATEGORY_CALLS, android.app.NotificationManager.Policy.PRIORITY_SENDERS_ANY, 0));
        if ("dndStarred".equals(method)) nm.setNotificationPolicy(new android.app.NotificationManager.Policy(android.app.NotificationManager.Policy.PRIORITY_CATEGORY_CALLS, android.app.NotificationManager.Policy.PRIORITY_SENDERS_STARRED, 0));
        if ("ringer".equals(method)) getContext().getSystemService(android.media.AudioManager.class).setRingerMode(Integer.parseInt(arg));
        if ("newToken".equals(method)) MainActivity.tokenArrived(getContext(), arg);
        return new android.os.Bundle();
    }

    static synchronized boolean on() {
        if (on == null) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(Runtime.getRuntime().exec(new String[]{"getprop", "debug.ledger.lab"}).getInputStream()))) { on = "1".equals(r.readLine()); }
            catch (Exception e) { on = false; }
        }
        return on;
    }

    static String url(String u) {
        if (!on()) return u;
        return u.replace("https://firestore.googleapis.com/", "http://127.0.0.1:8081/")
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
