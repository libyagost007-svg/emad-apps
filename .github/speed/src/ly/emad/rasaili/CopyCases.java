package ly.emad.rasaili;

import android.app.Activity;
import android.app.UiAutomation;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.Telephony;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 1.24: نسخ أي رقم وقت البحث داخل المحادثة، بلمسات حقيقية على الشاشة. كل الأرقام والأسماء هنا مخترعة. */
final class CopyCases {
    static final String WHO = "0913334455", OTHER = "0921112233";
    static final String SENT_NEAR = "السلام عليكم، قيد 7654321\n\nالطلبية الثانية مازال", SENT_ALONE = "7654322", RECV_LONG = "مخزن النخلة\n081019876543210\nالجرد من 1/1/2026حتى اليوم",
            MANY = "قيد 804 و 7654323 و 7654324، الساعة 9:30 والقيمة 120.500 د.ل", ARABIC = "رقم القيد ٧٦٥٤٣٢٥ للتأكيد", PHONE = "كلمني على 0925556677 بعد العصر",
            ONE = "صالة 5 فقط", PLAIN = "لا أرقام في هذه الرسالة", LINK = "الموقع https://example.com/item/7654329 للاطلاع", CODE = "رمز التحقق 482913", CARD = "رقم الكرت: 1234 5678 9012 3456",
            FAILED = "قيد 7654326", OTHER_KINDS = "مرجع FT26365AB12 وكتاب 118/2026 واطلب *100#";
    private final SpeedProbe p; private final Context c;
    private Activity a; private ListView list; private List<?> items;

    CopyCases(SpeedProbe p, Context c) { this.p = p; this.c = c; }

    void check(boolean ok, String what) { p.say((ok ? "PASS: " : "FAIL: ") + what); }
    Object f(String n) throws Exception { return SpeedProbe.field(a, n); }

    void run(String mode) throws Exception {
        UiAutomation ua = p.getUiAutomation();
        android.accessibilityservice.AccessibilityServiceInfo si = ua.getServiceInfo();
        si.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS; ua.setServiceInfo(si);
        if (mode.equals("copy_before")) before();
        else if (mode.equals("copy_after")) after();
        else if (mode.equals("copy_shots")) shots();
        else cases();
    }

    // ---------------- التحديث فوق 1.23: كل شيء يقعد ----------------
    void before() throws Exception {
        add(WHO, "رسالة قديمة قبل التحديث", 1, 90);
        Sms.Msg m = Sms.messages(c, Sms.threadId(c, WHO)).get(0);
        Db d = Db.get(c); d.star(m, true); d.setFlag(WHO, "favorite", true);
        Prefs.get(c).edit().putInt(ChatActivity.UNDO_SECS, 7).putString("copy_test", "باقي").commit();
        check(d.isStarred(m.id), "1.23: star, favourite and settings written");
    }

    void after() throws Exception {
        List<Sms.Msg> l = Sms.messages(c, Sms.threadId(c, WHO)); Db d = Db.get(c); boolean star = false, msg = false;
        for (Sms.Msg m : l) { if (m.body.startsWith("رسالة قديمة")) msg = true; if (d.isStarred(m.id)) star = true; }
        check(msg && star && d.flags(WHO).favorite && Prefs.get(c).getInt(ChatActivity.UNDO_SECS, 0) == 7 && "باقي".equals(Prefs.get(c).getString("copy_test", "")), "update over 1.23 keeps messages, star, favourite and settings");
        Prefs.get(c).edit().remove("copy_test").putInt(ChatActivity.UNDO_SECS, 5).commit();
    }

    void add(String who, String body, int type, int minutesAgo) {
        long t = System.currentTimeMillis() - minutesAgo * 60000L;
        Uri u;
        if (type == 1) u = Sms.insertIncoming(c, who, body, t, t, -1, true);
        else {
            ContentValues v = new ContentValues(); v.put("address", who); v.put("body", body); v.put("date", t); v.put("read", 1); v.put("seen", 1); v.put("type", 2);
            u = c.getContentResolver().insert(Telephony.Sms.Sent.CONTENT_URI, v);
            if (type != 2) Sms.setType(c, u, type);
        }
        if (u == null) check(false, "message not stored: " + body);
    }

    void fill() {
        int t = 80;
        for (String[] m : new String[][]{{"1", PLAIN}, {"1", LINK}, {"2", FAILED, "5"}, {"1", CODE}, {"2", CARD}, {"1", OTHER_KINDS}, {"2", ONE}, {"1", PHONE}, {"2", ARABIC}, {"1", RECV_LONG}, {"2", SENT_NEAR}, {"2", SENT_ALONE}, {"1", MANY}})
            add(WHO, m[1], m.length > 2 ? 5 : Integer.parseInt(m[0]), t -= 5);
    }

    void open(String q) throws Exception {
        Intent i = new Intent(c, ChatActivity.class).putExtra("thread", Sms.threadId(c, WHO)).putExtra("address", WHO).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (q != null) i.putExtra("q", q);
        a = p.startActivitySync(i); list = (ListView) f("list"); items = (List<?>) f("items"); SystemClock.sleep(2500);
        // الكيبورد يطلع متأخر على محاكي مزحوم ويزحزح الرسائل: نستنوا القائمة تثبت، زي ما يستنى أي واحد قبل ما يلمس
        int h = -1; long since = 0, t0 = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - t0 < 20000) {
            if (list.getHeight() != h || !a.hasWindowFocus()) { h = list.getHeight(); since = SystemClock.elapsedRealtime(); }
            if (SystemClock.elapsedRealtime() - since > 2000) break;
            SystemClock.sleep(50);
        }
    }

    void close() { p.runOnMainSync(a::finish); SystemClock.sleep(700); }

    void query(String s) throws Exception { EditText e = (EditText) f("searchField"); p.runOnMainSync(() -> e.setText(s)); SystemClock.sleep(900); }

    // ---------------- لمس حقيقي ----------------
    TextView bubble(View v, String body) {
        if (v instanceof TextView && ((TextView) v).getText().toString().equals(body)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView t = bubble(((ViewGroup) v).getChildAt(i), body); if (t != null) return t; }
        return null;
    }

    /** مكان جزء من الرسالة على الشاشة، بعد ما نجيبوها لنص القائمة. */
    RectF where(String body, String part) {
        int[] pos = {-1};
        for (int i = 0; i < items.size(); i++) if (items.get(i) instanceof Sms.Msg && ((Sms.Msg) items.get(i)).body.equals(body)) pos[0] = i;
        if (pos[0] < 0) { check(false, "message not in the chat: " + body); return null; }
        p.runOnMainSync(() -> list.setSelectionFromTop(pos[0], list.getHeight() / 3)); SystemClock.sleep(350);
        RectF r = new RectF(); boolean[] ok = {false};
        p.runOnMainSync(() -> {
            TextView t = bubble(list, body); if (t == null) return;
            int s = body.indexOf(part); Layout l = t.getLayout(); Path h = new Path(); l.getSelectionPath(s, s + part.length(), h); h.computeBounds(r, true);
            int[] xy = new int[2]; t.getLocationOnScreen(xy); r.offset(xy[0] + t.getTotalPaddingLeft(), xy[1] + t.getTotalPaddingTop()); ok[0] = true;
        });
        if (!ok[0]) { check(false, "bubble not on screen: " + body); return null; }
        return r;
    }

    private long took; private int bad;
    void touch(float x, float y, long hold) {
        long t = SystemClock.uptimeMillis();
        MotionEvent d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0); d.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        p.getUiAutomation().injectInputEvent(d, true); SystemClock.sleep(hold); long u = t + hold; /* مدة الصبع نفسها، مش مدة توصيل المحاكي المزحوم للّمسة */ took = SystemClock.uptimeMillis() - t;
        MotionEvent e = MotionEvent.obtain(t, u, MotionEvent.ACTION_UP, x, y, 0); e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        p.getUiAutomation().injectInputEvent(e, true); SystemClock.sleep(450);
    }

    void tap(String body, String part) { RectF r = where(body, part); if (r != null) touch(r.centerX(), r.centerY(), 60); }

    String clip(boolean[] secret) {
        String[] s = {null};
        p.runOnMainSync(() -> {
            ClipData d = c.getSystemService(ClipboardManager.class).getPrimaryClip();
            if (d != null && d.getItemCount() > 0) { s[0] = "" + d.getItemAt(0).getText(); android.os.PersistableBundle x = d.getDescription().getExtras(); if (secret != null) secret[0] = x != null && x.getBoolean("android.content.extra.IS_SENSITIVE"); }
        });
        return s[0];
    }

    void wipe() { p.runOnMainSync(() -> c.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("x", "-"))); }

    String bar() throws Exception {
        View b = (View) f("copyBar"); TextView v = (TextView) f("copyValue"), l = (TextView) f("copyLabel"); String[] s = {null};
        p.runOnMainSync(() -> s[0] = b.isShown() ? l.getText() + "=" + v.getText() : null);
        return s[0];
    }

    void copies(String what, String body, String part, String want, String label) throws Exception {
        wipe(); tap(body, part); String got = clip(null), b = bar();
        boolean ok = want.equals(got) && ("تم نسخ " + label + "=" + want).equals(b);
        if (!ok) { p.say("touch took " + took + " ms, window focus " + a.hasWindowFocus() + ", searching " + f("searching") + ", list " + list.getHeight()); shot("fail-" + ++bad); }
        check(ok, what + ": one touch copies «" + want + "» (clipboard " + got + ", shown " + b + ")");
    }

    // ---------------- قراءة النوافذ (ورقة الخيارات، القائمة) ----------------
    AccessibilityNodeInfo node(AccessibilityNodeInfo n, String s) {
        if (n == null) return null;
        if (s.contentEquals(n.getText() == null ? "" : n.getText()) || s.contentEquals(n.getContentDescription() == null ? "" : n.getContentDescription())) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo r = node(n.getChild(i), s); if (r != null) return r; }
        return null;
    }

    AccessibilityNodeInfo see(String s, long max) {
        long t = SystemClock.elapsedRealtime();
        do {
            for (android.view.accessibility.AccessibilityWindowInfo w : p.getUiAutomation().getWindows()) { AccessibilityNodeInfo n = node(w.getRoot(), s); if (n != null) return n; }
            SystemClock.sleep(150);
        } while (SystemClock.elapsedRealtime() - t < max);
        return null;
    }

    void press(String s) { AccessibilityNodeInfo n = see(s, 3000); if (n == null) { check(false, "button missing: " + s); return; } n.refresh(); /* الزر ممكن تزحزح من بعد آخر قراءة */ Rect r = new Rect(); n.getBoundsInScreen(r); touch(r.centerX(), r.centerY(), 60); SystemClock.sleep(300); }

    /** «خيارات» بسرعة من مكانها على الشاشة (قراءة النوافذ على محاكي مزحوم ممكن تاخذ أكثر من الخمس ثواني). */
    void options() throws Exception {
        View v = (View) f("copyMore"); int[] xy = new int[2]; boolean[] on = {false};
        p.runOnMainSync(() -> { on[0] = v.isShown(); v.getLocationOnScreen(xy); xy[0] += v.getWidth() / 2; xy[1] += v.getHeight() / 2; });
        check(on[0], "«خيارات» is there to touch"); touch(xy[0], xy[1], 60); SystemClock.sleep(300);
    }

    void back() { p.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); SystemClock.sleep(700); }

    void shot(String name) throws Exception {
        SystemClock.sleep(350); Bitmap b = p.getUiAutomation().takeScreenshot(); if (b == null) return;
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(c.getExternalFilesDir(null), "shot-copy-" + name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    int spans(String body) {
        where(body, body.substring(0, 1)); int[] n = {0};
        p.runOnMainSync(() -> { TextView t = bubble(list, body); if (t != null && t.getText() instanceof Spanned) n[0] = ((Spanned) t.getText()).getSpans(0, t.length(), ClickableSpan.class).length; });
        return n[0];
    }

    void cases() throws Exception {
        fill(); open("قيد");
        TextView count = (TextView) f("navCount"); View nav = (View) f("navBar");
        check(count.getText().toString().equals("4 من 4") || count.getText().toString().endsWith("من 4"), "search opens with its results: " + count.getText());
        int h0 = nav.getHeight(), list0 = list.getHeight();
        copies("short number beside the search word, sent", SENT_NEAR, "7654321", "7654321", "الرقم");
        check(nav.getHeight() == h0 && list.getHeight() == list0, "the bar doesn't move the messages (" + h0 + "/" + nav.getHeight() + ")");
        shot("1-short");
        copies("number alone in a sent message", SENT_ALONE, "7654322", "7654322", "الرقم");
        copies("long number, received", RECV_LONG, "081019876543210", "081019876543210", "رقم حساب");
        copies("date stuck to a word", RECV_LONG, "1/1/2026", "1/1/2026", "التاريخ");
        copies("first of several numbers in a line", MANY, "804", "804", "الرقم");
        copies("second number", MANY, "7654323", "7654323", "الرقم");
        copies("third number", MANY, "7654324", "7654324", "الرقم");
        copies("time", MANY, "9:30", "9:30", "الوقت");
        copies("amount, without the currency", MANY, "120.500", "120.500", "مبلغ");
        copies("Arabic digits come out as 0-9", ARABIC, "٧٦٥٤٣٢٥", "7654325", "الرقم");
        copies("one digit", ONE, "5", "5", "الرقم");
        copies("reference with letters", OTHER_KINDS, "FT26365AB12", "FT26365AB12", "الرقم المرجعي");
        copies("number with a slash", OTHER_KINDS, "118/2026", "118/2026", "الرقم");
        copies("dial code", OTHER_KINDS, "*100#", "*100#", "رمز الطلب");
        copies("message that failed to send", FAILED, "7654326", "7654326", "الرقم");
        SystemClock.sleep(500); int still = 0; for (Sms.Msg m : Sms.messages(c, Sms.threadId(c, WHO))) if (m.body.equals(FAILED) && m.type == Sms.FAILED) still++;
        check(still == 1, "touching its number doesn't send it again");
        boolean[] sec = {false};
        copies("code", CODE, "482913", "482913", "الرقم"); clip(sec); check(sec[0], "a code is copied as sensitive, like its button");
        copies("card in a sent message", CARD, "1234 5678 9012 3456", "1234567890123456", "رقم الكرت"); sec[0] = false; clip(sec); check(sec[0], "a card is copied as sensitive");
        // لمسة جنب الرقم القصير، ولمسة على كلمة بعيدة
        wipe(); RectF r = where(ONE, "5"); float dp = c.getResources().getDisplayMetrics().density; touch(r.centerX(), r.bottom + 6 * dp, 60); check("5".equals(clip(null)), "a touch just under a small number still takes it");
        wipe(); tap(PLAIN, "الرسالة"); check("-".equals(clip(null)), "a touch on plain words copies nothing");
        wipe(); tap(SENT_NEAR, "مازال"); check("-".equals(clip(null)), "a touch on a word in a message with a number copies nothing");
        // الضغط المطوّل يبقى لقائمة الرسالة
        wipe(); r = where(SENT_NEAR, "7654321"); touch(r.centerX(), r.centerY(), 1000); check(see("نسخ النص", 3000) != null && "-".equals(clip(null)), "a long press still opens the message menu and copies nothing"); back();
        check(a.hasWindowFocus() && (Boolean) f("searching"), "back closes the menu and the search stays");
        // الرابط يقعد رابط
        check(spans(LINK) == 1, "a number inside a link stays part of the link (" + spans(LINK) + ")");
        // الهاتف: نسخ، وبعدها «خيارات» فيها اتصال
        copies("phone number", PHONE, "0925556677", "0925556677", "رقم هاتف"); shot("2-phone");
        TextView cv = (TextView) f("copyValue"); int[] cut = {0}; p.runOnMainSync(() -> cut[0] = cv.getLayout().getEllipsisCount(0)); check(cut[0] == 0, "a phone number shows whole at the bottom (screen " + Math.round(list.getWidth() / dp) + " dp)");
        options(); check(see("اتصال 0925556677", 3000) != null && see("مشاركة", 500) != null && see("حفظ 0925556677", 500) != null, "options of a phone number: call, message, save, share"); shot("3-options"); press("إغلاق");
        check(bar() == null && count.isShown(), "the results count is back after the options");
        // تختفي بروحها، ومع الأسهم، ومع الكتابة
        tap(SENT_ALONE, "7654322"); boolean shown = bar() != null; SystemClock.sleep(5300); check(shown && bar() == null && count.isShown(), "the copied line leaves by itself after 5 seconds");
        tap(SENT_ALONE, "7654322"); String before = "" + count.getText(); p.runOnMainSync(() -> { try { ((View) f("navUp")).performClick(); } catch (Exception e) { throw new RuntimeException(e); } }); SystemClock.sleep(500); check(bar() == null && !before.contentEquals(count.getText()), "an arrow moves to the next result and brings the count back (" + before + " > " + count.getText() + ")");
        // الرقم نفسه هو كلمة البحث، أو جزء منه
        query("7654321"); check((count.getText() + "").endsWith("من 2"), "searching for a number: " + count.getText()); copies("the number that is the search word", SENT_NEAR, "7654321", "7654321", "الرقم"); shot("4-number-search");
        query("654"); copies("part of a number searched, the whole number copied", MANY, "7654323", "7654323", "الرقم");
        query(""); copies("search open with nothing typed", SENT_ALONE, "7654322", "7654322", "الرقم");
        query("لايوجد"); copies("no results", SENT_ALONE, "7654322", "7654322", "الرقم");
        // رسالة وصلت والشريط ظاهر
        query("قيد"); tap(SENT_ALONE, "7654322"); add(WHO, "قيد جديد 7654330", 1, 0); p.runOnMainSync(() -> { try { java.lang.reflect.Method m = ChatActivity.class.getDeclaredMethod("load", boolean.class); m.setAccessible(true); m.invoke(a, false); } catch (Exception e) { throw new RuntimeException(e); } }); SystemClock.sleep(900);
        check("7654322".equals(clip(null)) && bar() != null, "a message that arrives doesn't touch what was copied"); copies("its number too", "قيد جديد 7654330", "7654330", "7654330", "الرقم");
        // الخروج من البحث: العرض العادي يفتح نافذة الرقم زي قبل
        p.runOnMainSync(() -> { try { java.lang.reflect.Method m = ChatActivity.class.getDeclaredMethod("exitSearch"); m.setAccessible(true); m.invoke(a); } catch (Exception e) { throw new RuntimeException(e); } }); SystemClock.sleep(900);
        check(bar() == null, "leaving the search takes the copied line away");
        wipe(); tap(SENT_ALONE, "7654322"); check(see("نسخ الرقم", 3000) != null && "-".equals(clip(null)), "ordinary view: a short number opens the copy window"); shot("5-ordinary"); press("نسخ الرقم"); check("7654322".equals(clip(null)), "ordinary view: «نسخ» copies it");
        wipe(); tap(RECV_LONG, "081019876543210"); check(see("نسخ رقم حساب", 3000) != null, "ordinary view: the long number opens its window as before"); press("إغلاق");
        check(spans(RECV_LONG) == 1 && spans(ONE) == 0 && spans(CODE) == 0 && spans(FAILED) == 0, "ordinary view: dates, tiny numbers, the code with its own button and failed messages stay plain");
        close();
        speed();
    }

    /** الثقل: تجهيز أرقام الرسالة ورسم الفقاعة. */
    void speed() throws Exception {
        String[] b = {SENT_NEAR, RECV_LONG, MANY, PHONE, CODE, CARD, "تم خصم 1,240.500 د.ل من حسابكم رقم ****217 بتاريخ 19-12-2026 02:19:37 لصالح متجر تجريبي. رصيدكم 905.000 د.ل"};
        for (int i = 0; i < 300; i++) Find.all(b[i % b.length], true, true);
        long t = System.nanoTime(); for (int i = 0; i < 700; i++) Find.items(b[i % b.length]); double old = (System.nanoTime() - t) / 1e6 / 700;
        t = System.nanoTime(); for (int i = 0; i < 700; i++) Find.all(b[i % b.length], true, true); double now = (System.nanoTime() - t) / 1e6 / 700;
        check(now < 2, "finding the numbers of one message takes " + Math.round(now * 1000) / 1000.0 + " ms (1.23: " + Math.round(old * 1000) / 1000.0 + ")");
    }

    /** نافذة معاينة النسخ متاع أندرويد: وين تاخذ اللمس على الشاشة (للعلم بس). */
    void cover() throws Exception {
        try (java.util.Scanner s = new java.util.Scanner(new java.io.FileInputStream(p.getUiAutomation().executeShellCommand("dumpsys input").getFileDescriptor()))) {
            while (s.hasNextLine()) { String l = s.nextLine(); if (l.contains("lipboard") && l.contains("ouchableRegion")) { p.say("system copy preview: " + l.trim().replaceAll("^(.{0,60}).*?((?:frame|touchableRegion)=.*?)(?:, ownerPid.*)?$", "$1 $2")); return; } if (l.contains("lipboardOverlay")) p.say("system copy preview: " + l.trim()); }
        }
    }

    void shots() throws Exception {
        open("قيد"); tap(SENT_NEAR, "7654321"); check("7654321".equals(clip(null)) && bar() != null, "copy works in this look (" + p.str("name", "") + ")");
        TextView v = (TextView) f("copyValue"), m = (TextView) f("copyLabel"); boolean[] cut = {false};
        p.runOnMainSync(() -> cut[0] = v.getLayout().getEllipsisCount(0) > 0 || m.getLayout().getEllipsisCount(0) > 0);
        check(!cut[0], "the copied number shows whole (" + p.str("name", "") + ", " + Math.round(list.getWidth() / c.getResources().getDisplayMetrics().density) + " dp)"); shot(p.str("name", "look"));
        tap(RECV_LONG, "081019876543210"); p.runOnMainSync(() -> cut[0] = v.getLayout().getEllipsisCount(0) > 0 || m.getLayout().getEllipsisCount(0) > 0);
        check("081019876543210".equals(clip(null)) && !cut[0], "a 15-digit number shows whole (" + p.str("name", "") + ", text " + Math.round(v.getTextSize() / c.getResources().getDisplayMetrics().scaledDensity) + " sp)"); shot(p.str("name", "look") + "-long");
        cover(); tap(RECV_LONG, "081019876543210");
        View up = (View) f("navUp"); RectF r = new RectF(); int[] xy = new int[2]; p.runOnMainSync(() -> { m.getLocationOnScreen(xy); r.set(xy[0], xy[1], xy[0] + m.getWidth(), xy[1] + m.getHeight()); }); touch(r.centerX(), r.centerY(), 60);
        check(see("نسخ رقم حساب", 3000) != null, "a touch on the copied number opens its options (" + p.str("name", "") + ")"); press("إغلاق");
        check(bar() == null && up.isShown(), "then the count and the arrows are back (" + p.str("name", "") + ")");
        tap(RECV_LONG, "081019876543210"); View more = (View) f("copyMore"); p.runOnMainSync(more::performClick); check(see("نسخ رقم حساب", 3000) != null, "«خيارات» opens them too (" + p.str("name", "") + ")"); press("إغلاق"); close();
    }
}
