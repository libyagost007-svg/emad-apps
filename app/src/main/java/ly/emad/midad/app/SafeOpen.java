package ly.emad.midad.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import ly.emad.midad.core.Prefs;

/** «أيقونة فتح آمن» (تطبيقات البنوك): a home-screen icon that first switches the phone to its own keyboard, then opens the bank
 *  app, for apps that refuse other keyboards at launch. The icon opens PageActivity with extra "safe_open" = package. Owner: app. */
final class SafeOpen {
    private SafeOpen() { }

    static final String EXTRA = "safe_open";

    static boolean supported(Context c) {
        try { ShortcutManager sm = c.getSystemService(ShortcutManager.class); return sm != null && sm.isRequestPinShortcutSupported(); }
        catch (Throwable e) { return false; }
    }

    /** Asks the launcher to pin «<app> (فتح آمن)». */
    static void pin(Activity a, String pkg, String label) {
        boolean ok = false;
        try {
            PackageManager pm = a.getPackageManager();
            Drawable d = pm.getApplicationIcon(pkg);
            Bitmap b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            d.setBounds(0, 0, 192, 192);
            d.draw(cv);
            Intent i = new Intent(a, PageActivity.class).setAction(Intent.ACTION_VIEW).putExtra(EXTRA, pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            ShortcutInfo si = new ShortcutInfo.Builder(a, "safe_open_" + pkg).setShortLabel(label).setLongLabel(label + " (فتح آمن)")
                    .setIcon(Icon.createWithBitmap(b)).setIntent(i).build();
            ok = a.getSystemService(ShortcutManager.class).requestPinShortcut(si, null);
        } catch (Throwable ignored) { }
        if (!ok) Sheets.toast(a, "الشاشة الرئيسية لا تسمح بإضافة الأيقونة");
    }

    static boolean ourDefault(Context c) {
        String cur = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return cur != null && cur.startsWith(c.getPackageName() + "/");
    }

    /** Target keyboard: other_kb when still enabled, else the first other enabled keyboard. */
    static String target(Context c) {
        try {
            InputMethodManager imm = c.getSystemService(InputMethodManager.class);
            String want = Prefs.s(c, "other_kb", "");
            String first = null;
            for (InputMethodInfo i : imm.getEnabledInputMethodList()) {
                if (i.getPackageName().equals(c.getPackageName())) continue;
                if (i.getId().equals(want)) return want;
                if (first == null) first = i.getId();
            }
            return first;
        } catch (Throwable e) { return null; }
    }

    /** Runs in PageActivity (made see-through): switch keyboard, wait for it, then open the app and leave. */
    static void run(Activity a, String pkg) {
        Handler h = new Handler(Looper.getMainLooper());
        long start = SystemClock.uptimeMillis();
        Runnable open = () -> {
            try {
                Intent li = a.getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) a.startActivity(li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                else Sheets.toast(a, "التطبيق غير مثبّت");
            } catch (Throwable ignored) { }
            a.finish();
        };
        if (!ourDefault(a)) { open.run(); return; }
        try { ly.emad.midad.kb.BankSwitch.post(a); } catch (Throwable ignored) { }
        String id = target(a);
        InputMethodService ims = null;
        try {
            ly.emad.midad.core.Host host = ly.emad.midad.smart.SmartBus.host();
            if (host != null && host.ctx() instanceof InputMethodService) ims = (InputMethodService) host.ctx();
        } catch (Throwable ignored) { }
        boolean switched = false;
        if (id != null && ims != null) {
            try { ims.switchInputMethod(id); switched = true; } catch (Throwable ignored) { }
        }
        if (!switched) {
            // keyboard not running: let the user pick the phone keyboard, then open the app
            try { a.getSystemService(InputMethodManager.class).showInputMethodPicker(); } catch (Throwable ignored) { }
            h.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!ourDefault(a) || SystemClock.uptimeMillis() - start > 15000) open.run();
                    else h.postDelayed(this, 250);
                }
            }, 600);
            return;
        }
        h.postDelayed(new Runnable() {
            @Override public void run() {
                if (!ourDefault(a) || SystemClock.uptimeMillis() - start > 2500) open.run();
                else h.postDelayed(this, 50);
            }
        }, 50);
    }
}
