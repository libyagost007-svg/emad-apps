package ly.emad.rasaili;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import ly.emad.rasaili.v122.Ref;

/** قياس كل شاشة فيها بيانات من لحظة اللمس لين تكمل، على أي نسخة مركبة، ونسخ كل نصوصها للمقارنة بين النسختين. */
final class MoneyProbe {
    static final String[][] SCREENS = { // الشاشة، والعلامة اللي تبان مع أول أرقامها
            {"summary", "مجموع الشهر"}, {"salary", "طريقة التعرّف"}, {"excluded", " · مكررة"}, {"payee", "−"}, {"lines", "تعبئة كرت"}, {"reports", "مجموع الشهر"},
            {"counter", "مرسلة"}, {"dlog", "أُرسلت"}, {"starred", " · "}, {"trash", "إفراغ السلة"}, {"blocked", " · "}, {"scheduled", "القادمة: "}, {"hidden", "لا توجد محادثات"}};

    final SpeedProbe p; final Context c;
    MoneyProbe(SpeedProbe p, Context c) { this.p = p; this.c = c; }

    static void prefs(Context c) { Prefs.get(c).edit().putString("own_list", MoneyData.OWN).remove("salary_bank").remove("salary_words").apply(); }

    static List<Ref.M> all(Context c) {
        List<Ref.M> l = new ArrayList<>();
        for (Sms.Msg m : Sms.all(c, true)) { String n = Contacts.name(c, m.address); l.add(new Ref.M(m.id, m.thread, m.date, m.address, m.body, m.sub, n != null, n != null ? n : m.address)); }
        return l;
    }

    // ---------------- قراءة الشاشة ----------------
    static void texts(View v, List<String> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) { out.add(((TextView) v).getText().toString()); return; }
        if (v.getContentDescription() != null) out.add("[" + v.getContentDescription() + "]");
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), out);
    }

    List<String> read(Activity a) { List<String> l = new ArrayList<>(); p.runOnMainSync(() -> texts(a.getWindow().getDecorView(), l)); return l; }

    static final class R { long first = -1, done = -1; int views; List<String> texts; String frames; }

    static boolean waiting(List<String> l) { for (String s : l) if (s.startsWith("جار")) return true; return false; }

    /** يتابع الشاشة من t0: متى تبان العلامة، ومتى يقف آخر تغيير (ثابتة 1.2 ثانية). */
    R watch(Activity a, long t0, String mark, List<String> not, long max) {
        R r = new R(); SpeedProbe.Frames f = p.frames(); List<String> prev = null; long changed = 0;
        while (SystemClock.elapsedRealtime() - t0 < max) {
            List<String> now = read(a); long t = SystemClock.elapsedRealtime() - t0;
            boolean has = false; for (String s : now) if (s.contains(mark)) { has = true; break; }
            if (has && (not == null || !now.equals(not)) && !waiting(now)) { if (r.first < 0) r.first = t; } else { prev = null; changed = 0; SystemClock.sleep(10); continue; }
            if (!now.equals(prev)) { prev = now; changed = t; }
            else if (t - changed > 1200) break;
            SystemClock.sleep(now.size() > 400 ? 40 : 12);
        }
        f.on = false; r.frames = "worst frame " + f.max + " ms, >100ms " + f.over100;
        if (r.first >= 0) { r.done = changed; r.texts = prev; r.views = prev == null ? 0 : prev.size(); }
        return r;
    }

    Activity last;
    R open(String screen, String mark, String key) {
        Instrumentation.ActivityMonitor mon = p.addMonitor(MoreActivity.class.getName(), null, false);
        Intent i = new Intent(c, MoreActivity.class).putExtra("screen", screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (key != null) i.putExtra("key", key).putExtra("month", -1);
        if (screen.equals("excluded")) i.putExtra("month", -1);
        if (screen.equals("dlog")) { DLogUi.reset(); DLogUi.quick = -1; }
        long t0 = SystemClock.elapsedRealtime(); c.startActivity(i);
        while (mon.getLastActivity() == null && SystemClock.elapsedRealtime() - t0 < 20000) SystemClock.sleep(4);
        last = mon.getLastActivity(); p.removeMonitor(mon);
        return watch(last, t0, mark, null, 90000);
    }

    void close() { p.runOnMainSync(last::finish); SystemClock.sleep(500); }

    View byText(View v, String s) {
        if (v instanceof TextView && ((TextView) v).getText().toString().equals(s) && v.isShown()) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = byText(((ViewGroup) v).getChildAt(i), s); if (x != null) return x; }
        return null;
    }

    boolean tap(Activity a, String s) { boolean[] ok = {false}; p.runOnMainSync(() -> { View v = byText(a.getWindow().getDecorView(), s); if (v != null) ok[0] = v.performClick(); }); return ok[0]; }

    static String line(R r) { return "first figures " + r.first + " ms, whole page " + r.done + " ms, " + r.views + " texts, " + r.frames; }

    Activity main() {
        Instrumentation.ActivityMonitor mon = p.addMonitor(MainActivity.class.getName(), null, false);
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Activity m = p.waitForMonitorWithTimeout(mon, 20000); p.removeMonitor(mon); return m;
    }

    String payeeKey() { long[] r = Money.monthRange(-1); for (String s : Ref.money(all(c), MoneyData.OWN, "راتب\nمرتب\nرواتب\nمرتبات", "", new long[][]{r})) if (s.startsWith("P ")) return ArSearch.key("سوق المدينة"); return ""; }

    // ---------------- الأوضاع ----------------
    void run(String mode) throws Exception {
        prefs(c);
        if (mode.equals("money_micro")) micro();
        else if (mode.equals("money_ui")) ui();
        else if (mode.equals("money_cold")) cold();
        else if (mode.equals("money_dump")) dump();
        else if (mode.equals("money_cases")) new MoneyCases(this).run();
        else if (mode.equals("money_boot")) new MoneyCases(this).afterReboot();
        else if (mode.equals("money_noperm")) new MoneyCases(this).noPermission();
    }

    void micro() {
        Contacts.preload(c); long[] r = Money.monthRange(0);
        for (int k = 0; k < 3; k++) {
            long t = System.nanoTime(); List<Sms.Msg> raw = Sms.all(c, true); long read = (System.nanoTime() - t) / 1000000;
            List<Ref.M> l = new ArrayList<>(); for (Sms.Msg m : raw) { String n = Contacts.name(c, m.address); l.add(new Ref.M(m.id, m.thread, m.date, m.address, m.body, m.sub, n != null, n != null ? n : m.address)); }
            t = System.nanoTime(); int ids = 0; try (android.database.Cursor q = c.getContentResolver().query(Sms.ALL, new String[]{"_id", "date"}, "type=1", null, "_id ASC")) { while (q.moveToNext()) ids += q.getLong(0) > 0 && q.getLong(1) > 0 ? 1 : 0; } long small = (System.nanoTime() - t) / 1000000;
            t = System.nanoTime(); Ref.lines(l, new int[]{1}); long ln = (System.nanoTime() - t) / 1000000;
            t = System.nanoTime(); Sms.threads(c); long th = (System.nanoTime() - t) / 1000000;
            t = System.nanoTime(); Stats.load(c, r[0], r[1]); long st = (System.nanoTime() - t) / 1000000;
            p.say("MICRO inbox " + raw.size() + ": read every message " + read + " ms, " + String.join(", ", Ref.micro(l, MoneyData.OWN, "راتب\nمرتب\nرواتب\nمرتبات", r[0], r[1])) + " | numbers and dates only (" + ids + ") " + small + " ms | line balances " + ln + " ms | chats list " + th + " ms | statistics " + st + " ms");
        }
    }

    void ui() throws Exception {
        String key = payeeKey();
        Activity m = main(); SystemClock.sleep(15000); // تهدأ تجهيزات البداية
        for (String[] s : SCREENS) {
            long[] a = new long[3], b = new long[3]; R r = null; long worst = 0;
            for (int k = 0; k < 3; k++) { r = open(s[0], s[1], s[0].equals("payee") ? key : null); a[k] = r.first; b[k] = r.done; close(); SystemClock.sleep(700); }
            p.say("UI " + s[0] + ": first figures " + Arrays.toString(a) + " ms, whole page " + Arrays.toString(b) + " ms, " + r.views + " texts, " + r.frames);
        }
        // تغيير الشهر
        R r = open("summary", "مجموع الشهر", null);
        for (int k = 0; k < 3; k++) { List<String> was = r.texts; long t0 = SystemClock.elapsedRealtime(); tap(last, "‹ السابق"); r = watch(last, t0, "مجموع الشهر", was, 60000); p.say("UI summary, one month back: " + line(r)); }
        List<String> was = r.texts; long t0 = SystemClock.elapsedRealtime(); for (int k = 0; k < 6; k++) { tap(last, "‹ السابق"); SystemClock.sleep(120); } t0 = SystemClock.elapsedRealtime() - 120;
        r = watch(last, t0, "مجموع الشهر", was, 60000); p.say("UI summary, six quick presses back, from the last one: " + line(r)); close();
        r = open("reports", "مجموع الشهر", null); was = r.texts; t0 = SystemClock.elapsedRealtime(); tap(last, "‹ السابق"); r = watch(last, t0, "مجموع الشهر", was, 60000); p.say("UI reports, one month back: " + line(r)); close();
        // تبويب المصارف والشركات، ثم الملخص على طول
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); SystemClock.sleep(4000);
        for (String[] x : new String[][]{{"المصارف", "خصم الشهر"}, {"الشركات", " د.ل"}}) for (int k = 0; k < 2; k++) {
            tap(m, "صندوق الوارد"); SystemClock.sleep(2500); t0 = SystemClock.elapsedRealtime(); boolean ok = tap(m, x[0]); r = watch(m, t0, x[1], null, 60000); p.say("UI tab «" + x[0] + "» cards (" + ok + "): " + line(r));
        }
        tap(m, "المصارف"); SystemClock.sleep(300); r = open("summary", "مجموع الشهر", null); p.say("UI summary straight from the banks tab: " + line(r)); close();
        Runtime.getRuntime().gc(); SystemClock.sleep(500); Runtime rt = Runtime.getRuntime(); p.say("UI heap " + ((rt.totalMemory() - rt.freeMemory()) >> 20) + " MB");
    }

    /** على طول بعد فتح التطبيق من الصفر: أول شاشة. */
    void cold() {
        String s = p.str("screen", "summary"), mark = ""; for (String[] x : SCREENS) if (x[0].equals(s)) mark = x[1];
        main(); SystemClock.sleep(p.num("gap", 900)); R r = open(s, mark, null); p.say("COLD " + s + " right after the app starts: " + line(r)); close();
    }

    /** كل نصوص كل شاشة في ملف: يتقارن بين 1.22 والجديدة سطر بسطر. */
    void dump() throws Exception {
        String key = payeeKey(); main(); SystemClock.sleep(8000);
        try (Writer w = new OutputStreamWriter(new FileOutputStream(new File(c.getExternalFilesDir(null), "dump-" + p.str("name", "x") + ".txt")), "UTF-8")) {
            for (String[] s : SCREENS) { R r = open(s[0], s[1], s[0].equals("payee") ? key : null); w.write("=== " + s[0] + "\n"); if (r.texts != null) for (String t : r.texts) w.write(t.replace("\n", "\\n") + "\n"); close(); }
            for (String s : new String[]{"summary", "reports"}) { R r = open(s, "مجموع الشهر", null); for (int k = 1; k <= 14; k++) { List<String> was = r.texts; long t0 = SystemClock.elapsedRealtime(); tap(last, "‹ السابق"); r = watch(last, t0, "مجموع الشهر", was, 60000); w.write("=== " + s + " -" + k + "\n"); if (r.texts != null) for (String t : r.texts) w.write(t.replace("\n", "\\n") + "\n"); } close(); }
            Activity m = main(); SystemClock.sleep(3000);
            for (String[] x : new String[][]{{"المصارف", "خصم الشهر"}, {"الشركات", " د.ل"}}) { tap(m, x[0]); SystemClock.sleep(9000); w.write("=== tab " + x[0] + "\n"); for (String t : cards(m)) w.write(t.replace("\n", "\\n") + "\n"); }
        }
        p.say("dump written");
    }

    /** نصوص رأس القائمة (البطاقات) من غير صفوف المحادثات. */
    List<String> cards(Activity m) { List<String> l = new ArrayList<>(); p.runOnMainSync(() -> { try { texts((View) SpeedProbe.field(m, "extras"), l); } catch (Exception e) { l.add(e.toString()); } }); return l; }
}
