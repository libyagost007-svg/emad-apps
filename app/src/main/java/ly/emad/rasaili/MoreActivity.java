package ly.emad.rasaili;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** الشاشات الثانوية بشكل ضبط One UI: الضبط، المجدولة، السلة، المخفية، ملخص الحسابات، الردود السريعة، أزرار الشركات. */
public class MoreActivity extends Activity {
    private static final int REQ_BACKUP_FILE = 11, REQ_RESTORE_FILE = 12, REQ_TONE = 21, REQ_AUDIO = 22;
    private Uri pendingTone; private boolean pendingDef;
    private String toneKey;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String screen;
    int monthOffset;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        screen = getIntent().getStringExtra("screen");
        if (screen == null) screen = "settings";
    }

    @Override protected void onResume() {
        super.onResume();
        show();
        // رسالة وصلت أو انحذفت والصفحة مفتوحة: أرقامها تتحدث في مكانها. لا مراقبة بعد مغادرة الصفحة
        if (live.isEmpty() || watch != null) return;
        watch = new android.database.ContentObserver(ui) {
            @Override public void onChange(boolean self) { ui.removeCallbacks(again); ui.postDelayed(again, 400); }
        };
        try { getContentResolver().registerContentObserver(Sms.ALL, true, watch); } catch (Exception e) { watch = null; }
    }

    @Override protected void onPause() {
        super.onPause();
        if (watch != null) getContentResolver().unregisterContentObserver(watch);
        watch = null;
        ui.removeCallbacks(again);
    }

    // ---------------- بيانات الشاشات ----------------
    private volatile int gen;
    private final List<Runnable> live = new ArrayList<>();
    private final Runnable again = () -> { for (Runnable r : new ArrayList<>(live)) r.run(); };
    private android.database.ContentObserver watch;

    /** هل ما زال نفس الرسم على الشاشة؟ (لم تنقفل ولم يتغير الشهر). */
    java.util.function.BooleanSupplier alive() { int g = gen; return () -> g == gen && !isDestroyed(); }

    /** «جارٍ الحساب…» فقط لو طال الانتظار، حتى لا تومض مع كل فتح. */
    void waiting(LinearLayout host) {
        java.util.function.BooleanSupplier ok = alive();
        ui.postDelayed(() -> {
            if (!ok.getAsBoolean() || host.getChildCount() > 0) return;
            TextView t = Ui.text(this, "جارٍ الحساب…", 14, Ui.SUB, false);
            t.setPadding(Ui.dp(this, 28), Ui.dp(this, 6), Ui.dp(this, 28), Ui.dp(this, 6));
            host.addView(t);
        }, 120);
    }

    /** يقرأ خارج الواجهة ثم يعرض، ولا يعرض شيئاً لشاشة تركها المستخدم. */
    <T> void data(java.util.concurrent.Callable<T> read, java.util.function.Consumer<T> show) {
        java.util.function.BooleanSupplier ok = alive();
        Receivers.DATA.execute(() -> {
            if (!ok.getAsBoolean()) return;
            T r;
            try { r = read.call(); }
            catch (Exception e) {
                android.util.Log.w("Rasaili", "data screen " + screen, e);
                ui.post(() -> { if (ok.getAsBoolean()) Ui.toast(this, "تعذّرت قراءة الرسائل، افتح الصفحة من جديد"); });
                return;
            }
            ui.post(() -> { if (ok.getAsBoolean()) show.accept(r); });
        });
    }

    /** مثل data، ويتعاود لو تغيّرت الرسائل والصفحة مفتوحة. */
    <T> void live(java.util.concurrent.Callable<T> read, java.util.function.Consumer<T> show) {
        live.add(() -> data(read, show));
        data(read, show);
    }

    void show() {
        gen++;
        live.clear();
        switch (screen) {
            case "scheduled": scheduled(); break;
            case "trash": trash(); break;
            case "hidden": hidden(); break;
            case "summary": Money.summary(this); break;
            case "payee": Money.payee(this); break;
            case "excluded": Money.excluded(this); break;
            case "salary": Money.salary(this); break;
            case "lines": linesScreen(); break;
            case "counter": counterScreen(); break;
            case "reports": reportsScreen(); break;
            case "names": namesScreen(); break;
            case "quick": quick(); break;
            case "commands": commands(); break;
            case "chat": chatSettings(); break;
            case "extra": extraSettings(); break;
            case "cats": cats(); break;
            case "taborder": tabOrderScreen(); break;
            case "starred": starred(); break;
            case "blocked": blocked(); break;
            case "line": lineScreen(); break;
            case "lineicon": lineIconScreen(); break;
            case "dlog": DLogUi.list(this); break;
            case "callreply": callReplyScreen(); break;
            case "dlogitem": DLogUi.item(this, getIntent().getLongExtra("lid", -1), getIntent().getLongExtra("mid", -1)); break;
            default: settings();
        }
    }

    void go(String s) { startActivity(new Intent(this, MoreActivity.class).putExtra("screen", s)); }
    void go(String s, int sub) { startActivity(new Intent(this, MoreActivity.class).putExtra("screen", s).putExtra("sub", sub)); }

    // ---------------- الضبط: نفس ترتيب سامسونق، والمزايا الإضافية داخل «ضبط الدردشة» و«مزيد من الضبط» ----------------
    private void settings() {
        LinearLayout body = Ui.settingsScreen(this, "ضبط الرسائل");
        if (!Sms.isDefault(this)) {
            LinearLayout c0 = Ui.card(this);
            c0.addView(Ui.item(this, "تعيين رسائلي كتطبيق الرسائل الافتراضي", "مطلوب لاستقبال الرسائل وإرسالها وحذفها",
                    v -> startActivity(new Intent(this, MainActivity.class))));
            body.addView(c0);
        }
        LinearLayout c1 = Ui.card(this);
        c1.addView(Ui.item(this, "ضبط الدردشة", null, v -> go("chat")));
        body.addView(c1);
        LinearLayout c2 = Ui.card(this);
        c2.addView(Ui.toggle(this, "فئات المحادثة", null, Prefs.on(this, Prefs.CATS, true), v -> Prefs.set(this, Prefs.CATS, v), v -> go("cats")));
        c2.addView(Ui.divider(this));
        c2.addView(Ui.value(this, "ترتيب التبويبات", Tabs.summary(Prefs.get(this).getString(Tabs.ORDER, ""),
                Prefs.get(this).getString(Tabs.HIDDEN, ""), Db.get(this).customCategories(this)), v -> go("taborder")));
        body.addView(c2);
        LinearLayout c3 = Ui.card(this);
        c3.addView(Ui.toggle(this, "سلة المحذوفات", "احتفظ بالرسائل المحذوفة لمدة 30 يوماً.", Prefs.on(this, Prefs.TRASH, true), v -> Prefs.set(this, Prefs.TRASH, v), v -> go("trash")));
        body.addView(c3);
        LinearLayout c4 = Ui.card(this);
        List<Sims.Line> lines = Sims.lines(this);
        if (lines.isEmpty()) c4.addView(Ui.item(this, "الإشعارات", null, v -> go("line", -1)));
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) c4.addView(Ui.divider(this));
            final int sub = lines.get(i).id;
            c4.addView(Ui.item(this, "الإشعارات (" + lines.get(i).name + ")", null, v -> go("line", sub)));
        }
        c4.addView(Ui.divider(this));
        c4.addView(Ui.item(this, "سجل التسليم", "كل الرسائل المرسلة بوقت الإرسال والحالة ووقت التسليم", v -> { DLogUi.reset(); go("dlog"); }));
        c4.addView(Ui.divider(this));
        String crState = !Prefs.on(this, CallReply.ON, true) ? "متوقف" : CallReply.ready(this) ? "يعمل · مع تقرير تسليم" : "يحتاج أذونات";
        c4.addView(Ui.item(this, "رفض المكالمات برسالة", "زر فوق المكالمة الواردة يرفضها ويرسل الرد من رسائلي · " + crState, v -> go("callreply")));
        c4.addView(Ui.divider(this));
        c4.addView(Ui.item(this, "التقارير والإحصائيات", "المرسلة والواردة والفاشلة لكل خط وكل فئة وكل يوم", v -> go("reports")));
        c4.addView(Ui.divider(this));
        c4.addView(Ui.item(this, "أسماء الخطوط", "سمِّ كل خط داخل رسائلي فقط، وتبقى أسماء الجوال كما هي", v -> go("names")));
        c4.addView(Ui.divider(this));
        c4.addView(Ui.item(this, "رصيد الخطوط", "الرصيد والباقات وتذكير قبل انتهائها", v -> go("lines")));
        c4.addView(Ui.divider(this));
        c4.addView(Ui.item(this, "حظر الأرقام والأرقام العشوائية", null, v -> {
            try { startActivity(((android.telecom.TelecomManager) getSystemService(TELECOM_SERVICE)).createManageBlockedNumbersIntent()); }
            catch (Exception e) { Ui.toast(this, "غير متاح"); }
        }));
        c4.addView(Ui.divider(this));
        c4.addView(Ui.item(this, "مزيد من الضبط", null, v -> go("extra")));
        c4.addView(Ui.divider(this));
        c4.addView(Ui.item(this, "سجل التحذير الطارئ", null, v -> {
            Intent[] tries = {new Intent("android.telephony.action.SHOW_EMERGENCY_ALERTS"),
                    new Intent().setClassName("com.google.android.cellbroadcastreceiver", "com.android.cellbroadcastreceiver.CellBroadcastListActivity"),
                    new Intent().setClassName("com.android.cellbroadcastreceiver", "com.android.cellbroadcastreceiver.CellBroadcastListActivity"),
                    new Intent("android.settings.WIRELESS_SETTINGS")};
            for (Intent t : tries) { try { startActivity(t); return; } catch (Exception ignored) { } }
            Ui.toast(this, "غير متاح على هذا الجهاز");
        }));
        body.addView(c4);
        body.addView(Ui.section(this, "الخصوصية"));
        LinearLayout c5 = Ui.card(this);
        c5.addView(Ui.item(this, "الأذونات", null, v -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) { }
        }));
        body.addView(c5);
        LinearLayout c6 = Ui.card(this);
        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        c6.addView(Ui.item(this, "حول الرسائل", "رسائلي " + ver, null));
        body.addView(c6);
    }

    private void notifSettings() {
        startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    /** ضبط الدردشة: الخط، الجدولة، الردود السريعة، الفقاعات. */
    private void chatSettings() {
        LinearLayout body = Ui.settingsScreen(this, "ضبط الدردشة");
        LinearLayout c3 = Ui.card(this);
        c3.addView(Ui.item(this, "خط الإرسال الافتراضي", Sims.name(this, Sims.roamingLine(this)), v -> {
            List<Sims.Line> lines = Sims.lines(this);
            if (lines.isEmpty()) { Ui.toast(this, "لا توجد خطوط أو لم يُمنح إذن الهاتف"); return; }
            String[] n = new String[lines.size()];
            for (int i = 0; i < n.length; i++) n[i] = lines.get(i).name;
            Ui.choose(this, "خط الإرسال الافتراضي", n, i -> { Prefs.get(this).edit().putInt("roam_sub", lines.get(i).id).apply(); show(); });
        }));
        c3.addView(Ui.divider(this));
        c3.addView(Ui.item(this, "الرسائل المجدولة", "مرة واحدة، أو تتكرر كل يوم وأسبوع وشهر وسنة، وبالهجري", v -> go("scheduled")));
        c3.addView(Ui.divider(this));
        c3.addView(Ui.item(this, "الردود السريعة", "تظهر في الإشعار وفي زر + داخل المحادثة", v -> go("quick")));
        c3.addView(Ui.divider(this));
        c3.addView(Ui.item(this, "إرسال جماعي", "رسالة واحدة لعدة أشخاص، كل واحد على حدة", v -> startActivity(new Intent(this, ComposeActivity.class).putExtra("bulk", true))));
        body.addView(c3);
        body.addView(Ui.section(this, "الإرسال والتسليم"));
        LinearLayout cs = Ui.card(this);
        cs.addView(Ui.toggle(this, "تأكيد الخط قبل الإرسال", "تظهر لك قائمة الخطوط قبل كل رسالة لتختار منها", Prefs.on(this, Tones.CONFIRM, true), v -> Prefs.set(this, Tones.CONFIRM, v)));

        cs.addView(Ui.divider(this));
        cs.addView(Ui.toggle(this, "تقارير التسليم", "لتعرف إذا وصلت رسالتك إلى الطرف الآخر", Prefs.on(this, Tones.DELIVERY, true), v -> Prefs.set(this, Tones.DELIVERY, v)));
        cs.addView(Ui.divider(this));
        int undo = Prefs.get(this).getInt(ChatActivity.UNDO_SECS, 5);
        cs.addView(Ui.value(this, "مهلة التراجع عن الإرسال", undo <= 0 ? "بدون" : undo + " ثوانٍ", v ->
                Ui.choose(this, "مهلة التراجع عن الإرسال", new String[]{"بدون", "3 ثوانٍ", "5 ثوانٍ", "10 ثوانٍ"}, k -> {
                    Prefs.get(this).edit().putInt(ChatActivity.UNDO_SECS, new int[]{0, 3, 5, 10}[k]).apply();
                    show();
                })));
        for (int sub : Tones.subsOrAll(this)) {
            cs.addView(Ui.divider(this));
            String nm = sub >= 0 ? Sims.name(this, sub) : null;
            cs.addView(Ui.item(this, nm == null ? "النغمات والإشعارات" : "النغمات والإشعارات (" + nm + ")",
                    "نغمة الواردة والإرسال والتسليم" + (sub >= 0 ? "، وأيقونة الخط" : ""), v -> go("line", sub)));
        }
        body.addView(cs);

        LinearLayout c4 = Ui.card(this);
        c4.addView(Ui.toggle(this, "فقاعات عائمة", "المحادثات الجديدة تظهر كفقاعة فوق التطبيقات", Prefs.on(this, Prefs.BUBBLES, false), v -> Prefs.set(this, Prefs.BUBBLES, v)));
        body.addView(c4);
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_AUDIO || toneKey == null || pendingTone == null) return;
        boolean ok = res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (ok && Tones.onPicked(this, toneKey, pendingTone, pendingDef) == Tones.PICK_OK) Ui.toast(this, "تم حفظ النغمة");
        else Ui.toast(this, "تعذّرت قراءة هذه النغمة. اختر نغمة أخرى.");
        pendingTone = null;
        show();
    }

    void pickTone(String key, String title) {
        toneKey = key;
        try { startActivityForResult(Tones.picker(this, key, title), REQ_TONE); }
        catch (Exception e) { Ui.toast(this, "قائمة النغمات غير متاحة"); }
    }

    // ---------------- إشعارات الخط (نفس فكرة صفحة الخط في رسائل سامسونق) ----------------
    private int subExtra() { return getIntent().getIntExtra("sub", -1); }

    private void lineScreen() {
        final int sub = subExtra();
        final String nm = sub >= 0 ? Sims.name(this, sub) : null;
        LinearLayout body = Ui.settingsScreen(this, nm == null ? "الإشعارات" : "الإشعارات (" + nm + ")");

        LinearLayout c1 = Ui.card(this);
        c1.addView(Ui.toggle(this, "إظهار الإشعارات", nm == null ? null : "للرسائل الواردة على " + nm, Tones.notifOn(this, sub), v -> Tones.setNotifOn(this, sub, v)));
        body.addView(c1);

        body.addView(Ui.section(this, nm == null ? "الرسائل الواردة" : "الرسائل الواردة على " + nm));
        LinearLayout c2 = Ui.card(this);
        boolean own = Prefs.get(this).contains(Tones.inKey(sub));
        c2.addView(Ui.value(this, "نغمة الإشعار", own ? Tones.toneName(this, Tones.inKey(sub)) : "نغمة الجوال الافتراضية",
                v -> pickTone(Tones.inKey(sub), "نغمة الرسائل الواردة" + (nm == null ? "" : " (" + nm + ")"))));
        c2.addView(Ui.divider(this));
        c2.addView(Ui.toggle(this, "الاهتزاز", null, Tones.vibOn(this, sub), v -> { Tones.setVib(this, sub, v); if (v) Tones.vibrate(this, Tones.vibPattern(this, sub)); }));
        c2.addView(Ui.divider(this));
        c2.addView(Ui.value(this, "نمط الاهتزاز", Tones.VIB_NAMES[Tones.vibPattern(this, sub)], v ->
                Ui.choose(this, "نمط الاهتزاز", Tones.VIB_NAMES, i -> { Tones.setVibPattern(this, sub, i); Tones.vibrate(this, i); show(); })));
        body.addView(c2);

        body.addView(Ui.section(this, nm == null ? "الرسائل الصادرة" : "الرسائل الصادرة من " + nm));
        LinearLayout c3 = Ui.card(this);
        c3.addView(Ui.value(this, "نغمة الإرسال", Tones.sendName(this, sub), v -> sendToneDialog(sub, nm)));
        c3.addView(Ui.divider(this));
        c3.addView(Tones.volumeRow(this, sub, vol -> {
            Tones.setSendVolume(this, sub, vol);
            Tones.play(this, Tones.sendType(this, sub), Prefs.get(this).getString(Tones.sendUriKey(sub), null), vol, false);
        }));
        body.addView(c3);

        body.addView(Ui.section(this, "تقرير التسليم"));
        LinearLayout c4 = Ui.card(this);
        c4.addView(Ui.value(this, "نغمة التسليم", Tones.deliveryToneName(this, sub), v -> pickTone(Tones.dKey(sub), "نغمة التسليم")));
        c4.addView(Ui.divider(this));
        c4.addView(Ui.toggle(this, "إشعار «تقرير التوصيل»", "في شريط الإشعارات بعد تسليم رسالتك", Tones.deliveryNotifOn(this, sub), v -> Tones.setDeliveryNotif(this, sub, v)));
        c4.addView(Ui.divider(this));
        c4.addView(Ui.value(this, "شكل إشعار التسليم", Tones.STYLE_NAMES[Tones.deliveryStyle(this) - 1] + " · لكل الخطوط", v -> {
            String[] n = new String[3];
            for (int i = 0; i < 3; i++) n[i] = (i + 1) + ". " + Tones.STYLE_NAMES[i];
            Ui.choose(this, "شكل إشعار التسليم", n, i -> {
                Tones.setDeliveryStyle(this, i + 1);
                show();
                Receivers.FAST.execute(() -> Tones.deliveredNotice(this, 0, "تجربة", sub));
                Ui.toast(this, "اسحب شريط الإشعارات لأسفل وشاهد الشكل " + (i + 1));
            });
        }));
        c4.addView(Ui.divider(this));
        c4.addView(Ui.item(this, "معاينة إشعار التسليم", "يظهر لك إشعار تجريبي بنغمة وشكل التسليم", v -> {
            Receivers.FAST.execute(() -> Tones.deliveredNotice(this, 0, "تجربة", sub));
            Ui.toast(this, "اسحب شريط الإشعارات لأسفل وشاهد الإشعار");
        }));
        body.addView(c4);

        if (sub >= 0) {
            body.addView(Ui.section(this, "الخط"));
            LinearLayout c5 = Ui.card(this);
            c5.addView(Ui.valueWithIcon(this, "أيقونة الخط ولونها", LineIcon.describe(this, sub), LineIcon.of(this, sub),
                    "أيقونة الخط", v -> go("lineicon", sub)));
            c5.addView(Ui.divider(this));
            c5.addView(Ui.value(this, "اسم الخط", nm, v -> rename(sub)));
            c5.addView(Ui.divider(this));
            String num = Sims.number(this, sub);
            c5.addView(Ui.value(this, "رقم الخط", num.isEmpty() ? "غير ظاهر · المس لكتابته" : num, v -> renumber(sub)));
            body.addView(c5);
        }

        LinearLayout c6 = Ui.card(this);
        c6.addView(Ui.item(this, "إعدادات الإشعارات في النظام", "صفحة سامسونج لإشعارات التطبيق", v -> notifSettings()));
        body.addView(c6);
    }

    /** نغمة الإرسال: الصوت 1، الصوت 2، من نغمات الجوال، بدون — ومستوى الصوت وزر تسمعها. */
    private void sendToneDialog(int sub, String nm) {
        LinearLayout box = Ui.col(this);
        int[] pick = {Tones.sendType(this, sub)};
        int[] order = {1, 2, 3, 0};
        String[] subs = {"انسياب خفيف", "نقرة قصيرة", "أي نغمة موجودة في جوالك", null};
        java.util.List<View> dots = new java.util.ArrayList<>();
        for (int k = 0; k < order.length; k++) {
            final int type = order[k];
            LinearLayout r = Ui.row(this);
            r.setGravity(android.view.Gravity.CENTER_VERTICAL);
            r.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));
            View dot = new View(this);
            dots.add(dot);
            r.addView(dot, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
            LinearLayout tx = Ui.col(this);
            tx.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
            String title = type == 3 && pick[0] == 3 ? "من نغمات الجوال: " + Tones.sendName(this, sub) : type == 3 ? "من نغمات الجوال…" : Tones.SEND_NAMES[type].replace(" (انسياب)", "").replace(" (نقرة)", "");
            tx.addView(Ui.text(this, title, 16.5f, Ui.TEXT, false));
            if (subs[k] != null) tx.addView(Ui.text(this, subs[k], 12.5f, Ui.SUB, false));
            r.addView(tx, Ui.lpw(1));
            r.setContentDescription(title);
            Ui.ripple(r, true);
            r.setOnClickListener(v -> {
                pick[0] = type;
                paintDots(dots, order, type);
                if (type == 3) { toneKey = Tones.sendUriKey(sub); pickTone(Tones.sendUriKey(sub), "نغمة الإرسال"); }
                else Tones.play(this, type, null, Tones.sendVolume(this, sub), false);
            });
            box.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        paintDots(dots, order, pick[0]);
        Ui.dialog(this, "نغمة الإرسال" + (nm == null ? "" : " (" + nm + ")"), box, "تم", () -> {
            if (pick[0] != 3) Tones.setSendType(this, sub, pick[0]);
            show();
        }, "إلغاء");
    }

    private void paintDots(java.util.List<View> dots, int[] order, int sel) {
        for (int k = 0; k < dots.size(); k++) {
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            boolean on = order[k] == sel;
            g.setStroke(Ui.dp(this, on ? 6 : 2), on ? Ui.TOGGLE_ON : 0xFF8E8E93);
            g.setColor(on ? 0xFFFFFFFF : 0x00000000);
            dots.get(k).setBackground(g);
        }
    }

    /** أسماء الخطوط: كل خط باسمه في رسائلي واسم الشريحة في الجوال تحته. الاسم مربوط بالشريحة نفسها مش بالمنفذ. */
    private void namesScreen() {
        LinearLayout body = Ui.settingsScreen(this, "أسماء الخطوط");
        List<Sims.Line> lines = Sims.lines(this);
        LinearLayout c = Ui.card(this);
        if (lines.isEmpty()) c.addView(Ui.item(this, "لا توجد خطوط فعّالة", "ركّب شريحة أو امنح إذن الهاتف", null));
        for (int i = 0; i < lines.size(); i++) {
            Sims.Line l = lines.get(i);
            if (i > 0) c.addView(Ui.divider(this));
            String num = Sims.number(this, l.id);
            String sim = "اسمها في الجوال: " + l.simName + (num.isEmpty() ? "" : " · " + Tones.lineSubtitle(num));
            View row = Ui.valueWithIcon(this, l.name, sim, LineIcon.of(this, l.id), "أيقونة " + l.name, v -> rename(l.id));
            row.setContentDescription("اسم الخط " + l.name + "، " + sim + "، المس لتغييره");
            c.addView(row);
        }
        body.addView(c);
        TextView note = Ui.start(Ui.text(this, "يظهر الاسم في قائمة الخطوط وفي المحادثات والإشعارات والتقارير. أسماء الشرائح في ضبط الجوال لا تتغير. إذا مسحت الاسم يعود اسم الشريحة.", 12.5f, Ui.SUB, false));
        note.setPadding(Ui.dp(this, 28), Ui.dp(this, 2), Ui.dp(this, 28), Ui.dp(this, 12));
        body.addView(note);
    }

    private void rename(int sub) {
        EditText e = field("اسم الخط (مثلاً: ليبيانا شخصي)");
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(Sims.NAME_MAX)});
        e.setSingleLine(true);
        e.setText(Prefs.get(this).getString("li_name_" + sub, ""));
        Ui.dialog(this, "اسم الخط في رسائلي", e, "حفظ", () -> {
            String t = Sims.cleanName(e.getText().toString());
            java.util.Map<Integer, String> others = new java.util.HashMap<>();
            for (Sims.Line l : Sims.lines(this)) if (l.id != sub) others.put(l.id, l.name);
            String err = Sims.nameError(t, others);
            if (err != null) { Ui.toast(this, err); return; }
            if (t.isEmpty()) Prefs.get(this).edit().remove("li_name_" + sub).apply();
            else Prefs.get(this).edit().putString("li_name_" + sub, t).apply();
            Tones.renameChannels(this, sub);
            show();
        }, "إلغاء");
    }

    /** رقم الخط يبان في «الإرسال بأي خط؟». الشريحة ممكن ما تعطيهوش، فالمستخدم يكتبه مرة وحدة. */
    private void renumber(int sub) {
        EditText e = field("رقم الخط (مثلاً: 0925123456)");
        e.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        e.setText(Prefs.get(this).getString("li_num_" + sub, ""));
        Ui.dialog(this, "رقم الخط", e, "حفظ", () -> {
            String t = e.getText().toString().trim();
            if (t.isEmpty()) Prefs.get(this).edit().remove("li_num_" + sub).apply();
            else Prefs.get(this).edit().putString("li_num_" + sub, t).apply();
            show();
        }, "إلغاء");
    }

    // ---------------- أيقونة الخط: الشكل وما بداخلها واللون ----------------
    private void lineIconScreen() {
        final int sub = subExtra();
        final String nm = Sims.name(this, sub);
        LinearLayout body = Ui.settingsScreen(this, "أيقونة الخط (" + nm + ")");
        LineIcon.Style st = LineIcon.style(this, sub);
        int number = LineIcon.slotOf(this, sub) + 1;

        LinearLayout pc = Ui.card(this);
        pc.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        pc.setPadding(Ui.dp(this, 18), Ui.dp(this, 22), Ui.dp(this, 18), Ui.dp(this, 18));
        View big = new View(this);
        big.setBackground(LineIcon.of(this, sub));
        big.setContentDescription("أيقونة الخط: " + st.describe(number, nm));
        pc.addView(big, new LinearLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 64)));
        TextView t = Ui.text(this, nm, 17, Ui.TEXT, true);
        t.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        pc.addView(t);
        TextView where = Ui.text(this, "تظهر في رأس المحادثة، وبجانب وقت كل رسالة، وفي قائمة الخطوط قبل الإرسال", 12.5f, Ui.SUB, false);
        where.setGravity(android.view.Gravity.CENTER);
        pc.addView(where);
        body.addView(pc);

        body.addView(Ui.section(this, "الشكل"));
        LinearLayout sc = Ui.card(this);
        sc.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12));
        LinearLayout rowL = null;
        for (int i = 0; i < LineIcon.SHAPES.length; i++) {
            if (i % 4 == 0) { rowL = Ui.row(this); sc.addView(rowL, Ui.lp(Ui.MATCH, Ui.WRAP)); }
            final int shape = i;
            boolean sel = st.shape == i;
            LinearLayout cell = Ui.col(this);
            cell.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            android.widget.FrameLayout tile = new android.widget.FrameLayout(this);
            android.graphics.drawable.GradientDrawable bg = Ui.round(sel ? (Ui.dark ? 0xFF1E2A45 : 0xFFEEF3FF) : (Ui.dark ? 0xFF2E2E31 : 0xFFF2F2F5), Ui.dp(this, 18));
            if (sel) bg.setStroke(Ui.dp(this, 2.5f), Ui.TOGGLE_ON);
            tile.setBackground(bg);
            View ic = new View(this);
            ic.setBackground(new LineIcon(i, sel ? st.color : 0xFF9A9AA2, st.content == LineIcon.PLANE, st.label(number, nm)));
            android.widget.FrameLayout.LayoutParams ip = new android.widget.FrameLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 34), android.view.Gravity.CENTER);
            tile.addView(ic, ip);
            cell.addView(tile, new LinearLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60)));
            TextView lb = Ui.text(this, LineIcon.SHAPES[i], 12.5f, sel ? Ui.TEXT : Ui.SUB, sel);
            lb.setPadding(0, Ui.dp(this, 5), 0, 0);
            cell.addView(lb);
            cell.setContentDescription("شكل " + LineIcon.SHAPES[i]);
            Ui.ripple(cell, true);
            cell.setOnClickListener(v -> { st.shape = shape; LineIcon.save(this, sub, st); show(); });
            rowL.addView(cell, Ui.lpw(1));
        }
        body.addView(sc);

        body.addView(Ui.section(this, "داخل الأيقونة"));
        LinearLayout cc = Ui.card(this);
        cc.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        String[] labels = {"الرقم " + number, "حرف «" + LineIcon.firstLetter(nm) + "»", "طائرة ✈",
                st.content == LineIcon.CUSTOM && st.text != null && !st.text.isEmpty() ? "نص: " + st.text : "نص مخصص"};
        LinearLayout chipRow = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % 2 == 0) { chipRow = Ui.row(this); cc.addView(chipRow, Ui.lp(Ui.MATCH, Ui.WRAP)); }
            final int content = i;
            boolean sel = st.content == i;
            TextView ch = Ui.text(this, labels[i], 14.5f, sel ? 0xFFFFFFFF : Ui.TEXT, sel);
            ch.setGravity(android.view.Gravity.CENTER);
            ch.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            ch.setBackground(Ui.round(sel ? Ui.TOGGLE_ON : (Ui.dark ? 0xFF2E2E31 : 0xFFEFEFF3), Ui.dp(this, 20)));
            Ui.ripple(ch, true);
            ch.setOnClickListener(v -> {
                if (content == LineIcon.CUSTOM) {
                    EditText e = field("حرف أو رقمين (مثلاً: ت أو 2)");
                    e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2)});
                    e.setText(st.text == null ? "" : st.text);
                    Ui.dialog(this, "النص داخل الأيقونة", e, "حفظ", () -> {
                        st.text = e.getText().toString().trim();
                        st.content = st.text.isEmpty() ? LineIcon.NUMBER : LineIcon.CUSTOM;
                        LineIcon.save(this, sub, st);
                        show();
                    }, "إلغاء");
                } else { st.content = content; LineIcon.save(this, sub, st); show(); }
            });
            LinearLayout.LayoutParams lp = Ui.lpw(1);
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            chipRow.addView(ch, lp);
        }
        body.addView(cc);

        body.addView(Ui.section(this, "اللون"));
        LinearLayout colC = Ui.card(this);
        colC.setPadding(Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14));
        LinearLayout colRow = null;
        for (int i = 0; i < LineIcon.COLORS.length; i++) {
            if (i % 6 == 0) { colRow = Ui.row(this); colC.addView(colRow, Ui.lp(Ui.MATCH, Ui.dp(this, 54))); }
            final int color = LineIcon.COLORS[i];
            boolean sel = st.color == color;
            android.widget.FrameLayout f = new android.widget.FrameLayout(this);
            TextView sw = Ui.text(this, sel ? "✓" : "", 16, 0xFFFFFFFF, true);
            sw.setGravity(android.view.Gravity.CENTER);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(color);
            if (sel) g.setStroke(Ui.dp(this, 3), Ui.dark ? 0xFFFFFFFF : 0xFFFCFCFE);
            sw.setBackground(g);
            if (sel) {
                android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
                ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                ring.setStroke(Ui.dp(this, 2), color);
                f.setBackground(ring);
            }
            f.addView(sw, new android.widget.FrameLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36), android.view.Gravity.CENTER));
            f.setContentDescription("لون " + LineIcon.COLOR_NAMES[i] + (sel ? "، مختار" : ""));
            f.setOnClickListener(v -> { st.color = color; LineIcon.save(this, sub, st); show(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46));
            android.widget.FrameLayout holder = new android.widget.FrameLayout(this);
            holder.addView(f, new android.widget.FrameLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46), android.view.Gravity.CENTER));
            colRow.addView(holder, Ui.lpw(1));
        }
        body.addView(colC);

        body.addView(Ui.section(this, "الاسم"));
        LinearLayout nc = Ui.card(this);
        nc.addView(Ui.value(this, "اسم الخط في التطبيق", nm, v -> rename(sub)));
        body.addView(nc);
    }

    /** مزيد من الضبط: كل المزايا الإضافية. */
    private void extraSettings() {
        LinearLayout body = Ui.settingsScreen(this, "مزيد من الضبط");
        body.addView(Ui.section(this, "الأكواد والمصارف"));
        LinearLayout c2 = Ui.card(this);
        c2.addView(Ui.toggle(this, "تمرير الرمز إلى لوحة مِداد", "يظهر رمز التحقق في شريط لوحة مِداد لتكتبه بلمسة، ويُحذف بعد استعماله أو بعد 5 دقائق", Prefs.on(this, OtpShare.ON, true), v -> { Prefs.set(this, OtpShare.ON, v); if (!v) OtpShare.clear(true); }));
        c2.addView(Ui.toggle(this, "نسخ رمز التحقق تلقائياً", "يُنسخ الرمز فور وصوله، لتلصقه في أي تطبيق", Prefs.on(this, Prefs.AUTO_COPY, true), v -> Prefs.set(this, Prefs.AUTO_COPY, v)));
        c2.addView(Ui.toggle(this, "حذف الرموز بعد 24 ساعة", "تُحذف رسائل رموز التحقق القديمة تلقائياً", Prefs.on(this, Prefs.PURGE_CODES, false), v -> Prefs.set(this, Prefs.PURGE_CODES, v)));
        c2.addView(Ui.toggle(this, "إخفاء محتوى إشعارات المصرف", "يظهر «رسالة جديدة من المصرف» فقط", Prefs.on(this, Prefs.HIDE_BANK, true), v -> Prefs.set(this, Prefs.HIDE_BANK, v)));
        float limit = Prefs.get(this).getFloat("big_limit", 500f);
        c2.addView(Ui.toggle(this, "تنبيه المبالغ الكبيرة", "إشعار مميز لأي خصم من " + Ui.money(limit) + " د.ل فما فوق", Prefs.on(this, Prefs.BIG_ALERT, true), v -> Prefs.set(this, Prefs.BIG_ALERT, v)));
        c2.addView(Ui.item(this, "حد المبلغ الكبير", Ui.money(limit) + " د.ل", v -> {
            EditText e = new EditText(this);
            e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            e.setText(String.valueOf((int) limit));
            e.setTextColor(Ui.TEXT);
            Ui.dialog(this, "حد المبلغ الكبير (د.ل)", e, "حفظ", () -> {
                try { Prefs.get(this).edit().putFloat("big_limit", Float.parseFloat(e.getText().toString())).apply(); } catch (Exception ignored) { }
                show();
            }, "إلغاء");
        }));
        c2.addView(Ui.item(this, "ملخص الحسابات", "الدخل والمصروف لكل شهر، والمصروف حسب الجهة، وآخر رصيد لكل مصرف", v -> go("summary")));
        c2.addView(Ui.item(this, "الراتب", "إشعار عند وصوله، والفرق عن الشهر الماضي", v -> go("salary")));
        c2.addView(Ui.item(this, "أزرار الشركات", "استعلام رصيد وشراء باقات بلمسة", v -> go("commands")));
        body.addView(c2);

        body.addView(Ui.section(this, "الخصوصية"));
        LinearLayout c4 = Ui.card(this);
        c4.addView(Ui.toggle(this, "كتم رسائل العروض", "رسائل العروض والتقييم تنتقل لتبويب «العروض» بدون صوت", Prefs.on(this, Prefs.MUTE_PROMO, true), v -> Prefs.set(this, Prefs.MUTE_PROMO, v)));
        c4.addView(Ui.item(this, "المحادثات المخفية", "تفتح برمز خاص بك", v -> Lock.pin(this, () -> go("hidden"))));
        c4.addView(Ui.item(this, "تغيير رمز المحادثات المخفية", null, v -> {
            if (!Prefs.get(this).contains("hidden_pin")) { Lock.pin(this, () -> Ui.toast(this, "تم حفظ الرمز")); return; }
            Lock.pin(this, () -> { Prefs.get(this).edit().remove("hidden_pin").apply(); Lock.pin(this, () -> Ui.toast(this, "تم تغيير الرمز")); });
        }));
        body.addView(c4);

        body.addView(Ui.section(this, "النسخ الاحتياطي"));
        LinearLayout c5 = Ui.card(this);
        long at = Prefs.get(this).getLong("backup_at", 0);
        boolean hasFile = Prefs.get(this).getString("backup_uri", null) != null;
        c5.addView(Ui.item(this, hasFile ? "نسخ احتياطي الآن" : "اختيار مكان النسخة الاحتياطية",
                hasFile ? (at > 0 ? "آخر نسخة: " + Rows.when(this, at) + " " + Rows.time(at) : "لم تُنسخ بعد") : "اختر Google Drive من نافذة الحفظ",
                v -> {
                    if (hasFile) backupNow(Uri.parse(Prefs.get(this).getString("backup_uri", "")));
                    else pickBackupFile();
                }));
        c5.addView(Ui.toggle(this, "نسخ احتياطي تلقائي يومي", "يحدّث نفس الملف كل يوم", Prefs.on(this, Prefs.BACKUP_AUTO, false), v -> {
            Prefs.set(this, Prefs.BACKUP_AUTO, v);
            if (v && Prefs.get(this).getString("backup_uri", null) == null) pickBackupFile();
        }));
        if (hasFile) c5.addView(Ui.item(this, "تغيير مكان الملف", null, v -> pickBackupFile()));
        c5.addView(Ui.item(this, "استرجاع من نسخة", "يضيف الرسائل غير الموجودة فقط", v -> {
            if (!Sms.isDefault(this)) { Ui.toast(this, "الاسترجاع يحتاج أن يكون رسائلي التطبيق الافتراضي"); return; }
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_RESTORE_FILE);
        }));
        body.addView(c5);
    }

    /** تعديل الفئات: إضافة وحذف الفئات الخاصة. */
    private void cats() {
        LinearLayout body = Ui.settingsScreen(this, "تعديل الفئات");
        TextView note = Ui.text(this, "الفئات التلقائية (المصارف، الأكواد، الشركات، الأشخاص، العروض) تظهر دائماً. أضف فئاتك، ثم اضغط مطولاً على أي محادثة ← نقل إلى فئة.", 13, Ui.SUB, false);
        note.setPadding(Ui.dp(this, 28), 0, Ui.dp(this, 28), Ui.dp(this, 12));
        body.addView(note);
        LinearLayout c = Ui.card(this);
        List<String> cats = Db.get(this).customCategories(this);
        for (String cat : cats) c.addView(Ui.item(this, cat, null, v -> Ui.dialog(this, "حذف الفئة «" + cat + "»؟", Ui.text(this, "تعود المحادثات إلى صندوق الوارد.", 15, Ui.SUB, false), "حذف", () -> {
            List<String> n = new ArrayList<>(cats); n.remove(cat);
            Prefs.get(this).edit().putString("custom_cats", String.join("\n", n)).apply();
            show();
        }, "إلغاء")));
        c.addView(Ui.item(this, "+ فئة جديدة", null, v -> {
            EditText e = field("اسم الفئة");
            Ui.dialog(this, "فئة جديدة", e, "إضافة", () -> {
                String n = e.getText().toString().trim().replace("\n", " ");
                if (n.isEmpty()) return;
                String cur = Prefs.get(this).getString("custom_cats", "");
                Prefs.get(this).edit().putString("custom_cats", cur + (cur.isEmpty() ? "" : "\n") + n).apply();
                show();
            }, "إلغاء");
        }));
        body.addView(c);
    }

    // ---------------- ترتيب التبويبات (1.16) ----------------
    private final Map<String, TextView> tabSubs = new LinkedHashMap<>();
    private Map<String, Integer> tabCounts;

    /** ترتيب التبويبات: اسحب ≡ للترتيب، والمفتاح يظهّر أو يخفي. صندوق الوارد دايماً ظاهر، ومحادثات المخفي تقعد فيه. */
    private void tabOrderScreen() {
        LinearLayout body = Ui.settingsScreen(this, "ترتيب التبويبات");
        android.content.SharedPreferences p = Prefs.get(this);
        TextView note = Ui.text(this, "اسحب ≡ لترتيب التبويبات، والمفتاح يُظهر التبويب أو يخفيه. السحب يميناً ويساراً في الشاشة الرئيسية يتبع نفس الترتيب، وتجد محادثات التبويب المخفي في «صندوق الوارد».", 13, Ui.SUB, false);
        note.setPadding(Ui.dp(this, 28), 0, Ui.dp(this, 28), Ui.dp(this, 12));
        body.addView(note);
        if (!Prefs.on(this, Prefs.CATS, true)) {
            LinearLayout c0 = Ui.card(this);
            c0.addView(Ui.toggle(this, "فئات المحادثة", "عند إيقافها: تعرض الشاشة الرئيسية «صندوق الوارد» فقط. فعّلها لتظهر التبويبات بهذا الترتيب.", false,
                    v -> { Prefs.set(this, Prefs.CATS, v); show(); }));
            body.addView(c0);
        }
        List<String> customs = Db.get(this).customCategories(this);
        List<String> keys = Tabs.order(p.getString(Tabs.ORDER, ""), customs);
        LinearLayout list = Ui.card(this);
        tabSubs.clear();
        for (String k : keys) list.addView(tabCell(list, keys, k));
        tabDividers(list);
        body.addView(list);

        body.addView(Ui.section(this, "يفتح التطبيق على"));
        LinearLayout c2 = Ui.card(this);
        boolean last = "last".equals(p.getString(Tabs.OPEN, "first"));
        LinearLayout r1 = choiceRow("أول تبويب في الترتيب", !last), r2 = choiceRow("آخر تبويب فتحته", last);
        r1.setOnClickListener(v -> { p.edit().putString(Tabs.OPEN, "first").apply(); setChoice(r1, true); setChoice(r2, false); });
        r2.setOnClickListener(v -> { p.edit().putString(Tabs.OPEN, "last").apply(); setChoice(r1, false); setChoice(r2, true); });
        c2.addView(r1);
        c2.addView(Ui.divider(this));
        c2.addView(r2);
        body.addView(c2);

        TextView reset = Ui.text(this, "استعادة الترتيب الأصلي", 16, Ui.dark ? 0xFF7DA6FF : Ui.TOGGLE_ON, true);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 14));
        Ui.ripple(reset, true);
        reset.setOnClickListener(v -> Ui.dialog(this, "استعادة الترتيب الأصلي؟", Ui.text(this, "تعود التبويبات إلى مكانها الأصلي وتظهر جميعها.", 15, Ui.SUB, false), "استعادة", () -> {
            p.edit().remove(Tabs.ORDER).remove(Tabs.HIDDEN).apply();
            show();
        }, "إلغاء"));
        body.addView(reset, Ui.lp(Ui.MATCH, Ui.WRAP));

        // عدد المحادثات في كل تبويب: يتحسب في الخلفية ويتحط تحت الأسماء
        if (tabCounts != null) showTabCounts();
        Receivers.FAST.execute(() -> {
            Map<String, Integer> m = new LinkedHashMap<>();
            try {
                for (Sms.Thread t : Sms.threads(this)) {
                    if (t.flags != null && t.flags.hidden) continue;
                    String k = Tabs.keyOf(t.category);
                    if (k != null) m.put(k, m.getOrDefault(k, 0) + 1);
                    if (t.flags != null && t.flags.cat != null && !t.flags.cat.isEmpty()) m.put("c:" + t.flags.cat, m.getOrDefault("c:" + t.flags.cat, 0) + 1);
                }
            } catch (Exception e) { return; }
            ui.post(() -> { tabCounts = m; showTabCounts(); });
        });
    }

    private void showTabCounts() {
        String hidden = Prefs.get(this).getString(Tabs.HIDDEN, "");
        for (Map.Entry<String, TextView> e : tabSubs.entrySet()) {
            String k = e.getKey();
            e.getValue().setText(Tabs.sub(k, Tabs.hidden(hidden, k), tabCounts == null ? -1 : tabCounts.getOrDefault(k, 0)));
        }
    }

    /** صف تبويب: الاسم والوصف، المفتاح (أو «دايماً ظاهر» لصندوق الوارد)، ومقبض السحب ≡. */
    private View tabCell(LinearLayout list, List<String> keys, String k) {
        android.content.SharedPreferences p = Prefs.get(this);
        LinearLayout cell = Ui.col(this);
        cell.setTag(k);
        cell.addView(Ui.divider(this));
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 22), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        r.setMinimumHeight(Ui.dp(this, 62));
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tx = Ui.col(this);
        boolean hid = Tabs.hidden(p.getString(Tabs.HIDDEN, ""), k);
        TextView name = Ui.start(Ui.text(this, Tabs.name(k), 16.5f, hid ? Ui.SUB : Ui.TEXT, false));
        TextView sub = Ui.start(Ui.text(this, Tabs.sub(k, hid, -1), 12.5f, Ui.SUB, false));
        tabSubs.put(k, sub);
        tx.addView(name);
        tx.addView(sub);
        r.addView(tx, Ui.lpw(1));
        if (Tabs.INBOX.equals(k)) {
            TextView always = Ui.text(this, "ظاهر دائماً", 12.5f, Ui.SUB, false);
            always.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
            r.addView(always, Ui.lp(Ui.WRAP, Ui.WRAP));
        } else {
            Ui.Toggle t = new Ui.Toggle(this, !hid);
            r.addView(t, Ui.lp(Ui.dp(this, 62), Ui.dp(this, 44)));
            Ui.ripple(r, true);
            r.setOnClickListener(v -> {
                t.set(!t.on);
                boolean nowHidden = !t.on;
                p.edit().putString(Tabs.HIDDEN, Tabs.setHidden(p.getString(Tabs.HIDDEN, ""), k, nowHidden)).apply();
                name.setTextColor(nowHidden ? Ui.SUB : Ui.TEXT);
                sub.setText(Tabs.sub(k, nowHidden, tabCounts == null ? -1 : tabCounts.getOrDefault(k, 0)));
            });
        }
        Icons h = new Icons(this, Icons.HANDLE, Ui.SUB);
        int pd = Ui.dp(this, 11);
        h.setPadding(pd, pd, pd, pd);
        h.setContentDescription("اسحب لترتيب " + Tabs.name(k));
        r.addView(h, Ui.lp(Ui.dp(this, 48), Ui.dp(this, 48)));
        dragByHandle(h, cell, list, keys);
        cell.addView(r);
        return cell;
    }

    /** الخط الفاصل فوق كل صف إلا الأول (يتعاود بعد كل سحب). */
    private static void tabDividers(LinearLayout list) {
        for (int i = 0; i < list.getChildCount(); i++)
            ((LinearLayout) list.getChildAt(i)).getChildAt(0).setVisibility(i == 0 ? View.GONE : View.VISIBLE);
    }

    /**
     * السحب من المقبض ≡: الصف يتبع الإصبع، ولما يعدّي نص الصف اللي جنبه يتبدلوا (والثاني يتزحلق لمكانه).
     * عند الإفلات يتحفظ الترتيب كامل (حتى المخفي) وترجع الخطوط الفاصلة لمكانها.
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void dragByHandle(View handle, LinearLayout cell, LinearLayout list, List<String> keys) {
        final float[] lastY = new float[1];
        handle.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    lastY[0] = e.getRawY();
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    cell.animate().cancel();
                    cell.setBackground(Ui.round(Ui.CARD, Ui.dp(this, 18)));
                    cell.setTranslationZ(Ui.dp(this, 8));
                    cell.getChildAt(0).setVisibility(View.INVISIBLE);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float dy = e.getRawY() - lastY[0];
                    lastY[0] = e.getRawY();
                    float ty = cell.getTranslationY() + dy;
                    int i = list.indexOfChild(cell);
                    if (ty > 0 && i < list.getChildCount() - 1) {
                        View next = list.getChildAt(i + 1);
                        if (ty > next.getHeight() / 2f) {
                            list.removeView(next);
                            list.addView(next, i);
                            java.util.Collections.swap(keys, i, i + 1);
                            ty -= next.getHeight();
                            next.setTranslationY(cell.getHeight());
                            next.animate().translationY(0).setDuration(140).start();
                        }
                    } else if (ty < 0 && i > 0) {
                        View prev = list.getChildAt(i - 1);
                        if (-ty > prev.getHeight() / 2f) {
                            list.removeView(prev);
                            list.addView(prev, i);
                            java.util.Collections.swap(keys, i - 1, i);
                            ty += prev.getHeight();
                            prev.setTranslationY(-cell.getHeight());
                            prev.animate().translationY(0).setDuration(140).start();
                        }
                    }
                    cell.setTranslationY(ty);
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    Prefs.get(this).edit().putString(Tabs.ORDER, Tabs.join(keys)).apply();
                    cell.animate().translationY(0).translationZ(0).setDuration(150).withEndAction(() -> {
                        cell.setBackground(null);
                        tabDividers(list);
                    }).start();
                    tabDividers(list);
                    cell.getChildAt(0).setVisibility(list.indexOfChild(cell) == 0 ? View.GONE : View.INVISIBLE);
                    return true;
            }
            return false;
        });
    }

    /** صف اختيار بدائرة One UI. */
    private LinearLayout choiceRow(String title, boolean on) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 22), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        r.setMinimumHeight(Ui.dp(this, 54));
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.start(Ui.text(this, title, 16.5f, Ui.TEXT, false)), Ui.lpw(1));
        r.addView(new Dot(this, on), Ui.lp(Ui.dp(this, 34), Ui.dp(this, 34)));
        Ui.ripple(r, true);
        setChoice(r, on);
        return r;
    }

    private static void setChoice(LinearLayout r, boolean on) {
        ((Dot) r.getChildAt(1)).set(on);
        r.getChildAt(0).setSelected(on);
        r.setSelected(on);
    }

    /** دائرة الاختيار: زرقاء ومعبّاية لما تكون مختارة. */
    private static final class Dot extends View {
        private boolean on;
        private final android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Dot(android.content.Context c, boolean on) { super(c); this.on = on; }
        void set(boolean v) { on = v; invalidate(); }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            pt.setStyle(android.graphics.Paint.Style.STROKE);
            pt.setStrokeWidth(Ui.dp(getContext(), 2));
            pt.setColor(on ? Ui.TOGGLE_ON : 0xFF9A9AA0);
            c.drawCircle(cx, cy, Ui.dp(getContext(), 9), pt);
            if (on) {
                pt.setStyle(android.graphics.Paint.Style.FILL);
                c.drawCircle(cx, cy, Ui.dp(getContext(), 5), pt);
            }
        }
    }

    /** الرسائل المميزة بعلامة النجمة. */
    private void starred() {
        LinearLayout body = Ui.settingsScreen(this, "الرسائل المميزة");
        data(() -> {
            Contacts.preload(this);
            List<String[]> l = new ArrayList<>();
            try (Cursor cur = Db.get(this).getReadableDatabase().query("starred", null, null, null, null, null, "date DESC")) {
                while (cur.moveToNext()) l.add(new String[]{cur.getString(1), cur.getString(2), cur.getString(3), Contacts.display(this, cur.getString(2)) + " · " + Rows.when(this, cur.getLong(4))});
            }
            return l;
        }, l -> {
            if (l.isEmpty()) { body.addView(empty("لا توجد رسائل مميزة.\nاضغط مطولاً على رسالة ← تمييز بنجمة")); return; }
            LinearLayout c = Ui.card(this);
            body.addView(c);
            Ui.rows(c, l.size(), false, alive(), i -> {
                String[] m = l.get(i);
                return Ui.item(this, m[3], m[2],
                        v -> startActivity(new Intent(this, ChatActivity.class).putExtra("thread", Long.parseLong(m[0])).putExtra("address", m[1])));
            });
        });
    }

    /** رسائل الأرقام المحظورة: تُحفظ هنا بدون إشعار. */
    private void blocked() {
        LinearLayout body = Ui.settingsScreen(this, "الرسائل المحظورة");
        data(() -> {
            List<String[]> l = new ArrayList<>();
            try (Cursor cur = Db.get(this).getReadableDatabase().query("blocked", null, null, null, null, null, "date DESC", "300")) {
                while (cur.moveToNext()) l.add(new String[]{cur.getString(0), cur.getString(1), cur.getString(2), cur.getString(1) + " · " + Rows.when(this, cur.getLong(3))});
            }
            return l;
        }, l -> {
            if (l.isEmpty()) { body.addView(empty("لا توجد رسائل محظورة")); return; }
            LinearLayout c = Ui.card(this);
            body.addView(c);
            Ui.rows(c, l.size(), false, alive(), i -> {
                String[] m = l.get(i);
                String addr = m[1];
                return Ui.item(this, m[3], m[2], v -> Ui.choose(this, addr, new String[]{"حذف", "إلغاء الحظر"}, k -> {
                    if (k == 1) { try { android.provider.BlockedNumberContract.unblock(this, addr); } catch (Exception ignored) { } }
                    Db.get(this).getWritableDatabase().delete("blocked", "_id=" + m[0], null);
                    show();
                }));
            });
        });
    }

    private void pickBackupFile() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "rasaili-backup.json");
        startActivityForResult(i, REQ_BACKUP_FILE);
    }

    private void backupNow(Uri u) {
        Ui.toast(this, "جارٍ النسخ…");
        Receivers.BG.execute(() -> {
            String msg;
            try { msg = "تم نسخ " + Backup.write(this, u) + " رسالة"; } catch (Exception e) { msg = "تعذّر النسخ: اختر الملف من جديد"; }
            final String m = msg;
            ui.post(() -> { Ui.toast(this, m); show(); });
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d);
        if (req == REQ_TONE) {
            if (res == RESULT_OK && d != null && toneKey != null) {
                Uri t = d.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                boolean def = t != null && android.media.RingtoneManager.isDefault(t);
                if (Tones.onPicked(this, toneKey, t, def) == Tones.PICK_NEEDS_PERMISSION) {
                    // النغمة في ملفات الجوال: نطلب إذن قراءة الملفات الصوتية ثم نعيد النسخ
                    pendingTone = t; pendingDef = def;
                    requestPermissions(new String[]{android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO"
                            : "android.permission.READ_EXTERNAL_STORAGE"}, REQ_AUDIO);
                    return;
                }
                if (toneKey.startsWith("send_uri_")) {
                    int sub = Integer.parseInt(toneKey.substring(9));
                    Tones.play(this, Tones.sendType(this, sub), Prefs.get(this).getString(toneKey, null), Tones.sendVolume(this, sub), false);
                }
                Ui.toast(this, "تم حفظ النغمة");
                show();
            }
            return;
        }
        if (res != RESULT_OK || d == null || d.getData() == null) return;
        Uri u = d.getData();
        if (req == REQ_BACKUP_FILE) {
            try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); } catch (Exception ignored) { }
            Prefs.get(this).edit().putString("backup_uri", u.toString()).apply();
            backupNow(u);
        } else if (req == REQ_RESTORE_FILE) {
            Receivers.BG.execute(() -> {
                String msg;
                try { msg = "تمت إضافة " + Backup.restore(this, u) + " رسالة"; } catch (Exception e) { msg = "الملف غير صالح"; }
                final String m = msg;
                ui.post(() -> Ui.toast(this, m));
            });
        }
    }

    // ---------------- الرسائل المجدولة ----------------
    private void scheduled() {
        LinearLayout body = Ui.settingsScreen(this, "الرسائل المجدولة");
        LinearLayout c = Ui.card(this);
        c.addView(Ui.item(this, "+ رسالة مجدولة جديدة", "لشخص أو أكثر", v -> startActivity(new Intent(this, ComposeActivity.class).putExtra("bulk", true))));
        body.addView(c);
        data(() -> {
            Contacts.preload(this);
            List<Db.Sched> l = Db.get(this).scheduled();
            List<String[]> t = new ArrayList<>();
            for (Db.Sched s : l) {
                List<String> names = new ArrayList<>();
                for (String a : s.addresses.split(",")) names.add(Contacts.display(this, a.trim()));
                String hij = s.repeat == Repeat.HIJRI ? " · " + HijriIcu.label(s.at) : "";
                t.add(new String[]{String.join("، ", names), (s.repeat == Repeat.ONCE ? "" : "القادمة: ") + Money.whenTime(this, s.at) + hij
                        + " · " + Repeat.SHORT[Math.max(0, Math.min(Repeat.SHORT.length - 1, s.repeat))] + "\n" + s.body, String.valueOf(s.id)});
            }
            return t;
        }, l -> {
            if (l.isEmpty()) { body.addView(empty("لا توجد رسائل مجدولة")); return; }
            LinearLayout c2 = Ui.card(this);
            body.addView(c2);
            Ui.rows(c2, l.size(), false, alive(), i -> {
                String[] m = l.get(i);
                long id = Long.parseLong(m[2]);
                return Ui.item(this, m[0], m[1], v -> Ui.dialog(this, "حذف الرسالة المجدولة؟", null, "حذف", () -> {
                    Receivers.cancel(this, id); Db.get(this).deleteSched(id); show();
                }, "إلغاء"));
            });
        });
    }

    // ---------------- سلة المحذوفات ----------------
    private void trash() {
        LinearLayout body = Ui.settingsScreen(this, "سلة المحذوفات");
        TextView note = Ui.text(this, "تُحذف نهائياً بعد 30 يوماً. المس رسالة لإرجاعها.", 13, Ui.SUB, false);
        note.setPadding(Ui.dp(this, 28), 0, Ui.dp(this, 28), Ui.dp(this, 10));
        body.addView(note);
        data(() -> {
            Contacts.preload(this);
            List<Object[]> l = new ArrayList<>();
            try (Cursor cur = Db.get(this).getReadableDatabase().query("trash", null, null, null, null, null, "deleted DESC", "300")) {
                while (cur.moveToNext()) l.add(new Object[]{cur.getLong(0), cur.getString(1), cur.getString(2), cur.getLong(3), cur.getInt(4), cur.getInt(5), Contacts.display(this, cur.getString(1))});
            }
            return l;
        }, l -> {
            if (l.isEmpty()) { body.addView(empty("السلة فارغة")); return; }
            LinearLayout c = Ui.card(this);
            body.addView(c);
            Ui.rows(c, l.size(), false, alive(), i -> {
                Object[] m = l.get(i);
                return Ui.item(this, (String) m[6], (String) m[2], v -> Ui.choose(this, "الرسالة", new String[]{"إرجاع", "حذف نهائي"}, k -> {
                    if (k == 0) {
                        if (!Sms.isDefault(this)) { Ui.toast(this, "الإرجاع يحتاج أن يكون رسائلي التطبيق الافتراضي"); return; }
                        Sms.restore(this, (String) m[1], (String) m[2], (Long) m[3], (Integer) m[4], (Integer) m[5]);
                    }
                    Db.get(this).getWritableDatabase().delete("trash", "_id=" + m[0], null);
                    show();
                }));
            });
            LinearLayout c2 = Ui.card(this);
            c2.addView(Ui.item(this, "إفراغ السلة", null, v -> Ui.dialog(this, "إفراغ السلة؟", Ui.text(this, "لا يمكن التراجع عن هذا.", 15, Ui.SUB, false), "إفراغ", () -> {
                Db.get(this).getWritableDatabase().delete("trash", null, null); show();
            }, "إلغاء")));
            body.addView(c2);
        });
    }

    // ---------------- المحادثات المخفية ----------------
    private void hidden() {
        LinearLayout body = Ui.settingsScreen(this, "المحادثات المخفية");
        LinearLayout c = Ui.card(this);
        data(() -> {
            List<Sms.Thread> l = new ArrayList<>();
            for (Sms.Thread t : Sms.threads(this)) if (t.flags.hidden) l.add(t);
            return l;
        }, l -> {
            {
                if (l.isEmpty()) { body.addView(empty("لا توجد محادثات مخفية")); return; }
                for (Sms.Thread t : l) {
                    View row = Rows.threadRow(this);
                    Rows.bind(this, row, t);
                    row.setClickable(true);
                    row.setOnClickListener(v -> startActivity(new Intent(this, ChatActivity.class).putExtra("thread", t.id).putExtra("address", t.address)));
                    row.setOnLongClickListener(v -> {
                        Ui.choose(this, t.name, new String[]{"إظهار في القائمة"}, k -> { Db.get(this).setFlag(t.address, "hidden", false); show(); });
                        return true;
                    });
                    c.addView(row);
                }
                body.addView(c);
                TextView hint = Ui.text(this, "اضغط مطولاً على محادثة لإظهارها.", 13, Ui.SUB, false);
                hint.setPadding(Ui.dp(this, 28), 0, Ui.dp(this, 28), 0);
                body.addView(hint);
            }
        });
    }

    // ---------------- رفض المكالمات برسالة ----------------
    private static final int REQ_CALL_PERM = 41, REQ_CALL_ROLE = 42;

    private void callReplyScreen() {
        LinearLayout body = Ui.settingsScreen(this, "رفض المكالمات برسالة");
        LinearLayout c1 = Ui.card(this);
        c1.addView(Ui.toggle(this, "زر «رفض مع رسالة» أثناء المكالمة", "يظهر فوق شاشة المكالمة الواردة",
                Prefs.on(this, CallReply.ON, true), v -> Prefs.set(this, CallReply.ON, v)));
        body.addView(c1);

        body.addView(Ui.section(this, "الأذونات (مرة واحدة)"));
        LinearLayout c2 = Ui.card(this);
        c2.addView(permRow("معرّف المتصل", "لمعرفة رقم المتصل في اللحظة نفسها", CallReply.screeningRole(this), () -> {
            try {
                android.app.role.RoleManager rm = getSystemService(android.app.role.RoleManager.class);
                startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_CALL_SCREENING), REQ_CALL_ROLE);
            } catch (Exception e) { Ui.toast(this, "الجوال لا يدعم معرّف المتصل"); }
        }));
        c2.addView(Ui.divider(this));
        c2.addView(permRow("المكالمات", "لرفض المكالمة", CallReply.canReject(this),
                () -> requestPermissions(new String[]{android.Manifest.permission.ANSWER_PHONE_CALLS}, REQ_CALL_PERM)));
        c2.addView(Ui.divider(this));
        c2.addView(permRow("الظهور فوق التطبيقات", "لإظهار الزر فوق شاشة المكالمة", CallReply.canOverlay(this), () -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { Ui.toast(this, "افتح الإعدادات ← التطبيقات ← رسائلي ← الظهور فوق التطبيقات"); }
        }));
        body.addView(c2);

        body.addView(Ui.section(this, "الردود الجاهزة"));
        LinearLayout c3 = Ui.card(this);
        List<String> replies = CallReply.replies(this);
        for (int i = 0; i < replies.size(); i++) {
            final int k = i;
            View r = Ui.item(this, replies.get(i), null, v -> editReply(k));
            r.setContentDescription("الرد الجاهز: " + replies.get(i));
            c3.addView(r);
            c3.addView(Ui.divider(this));
        }
        TextView add = Ui.start(Ui.text(this, "+ إضافة رد", 16.5f, Ui.TOGGLE_ON, true));
        add.setPadding(Ui.dp(this, 22), Ui.dp(this, 15), Ui.dp(this, 22), Ui.dp(this, 15));
        Ui.ripple(add, true);
        add.setOnClickListener(v -> editReply(-1));
        c3.addView(add);
        body.addView(c3);

        body.addView(Ui.section(this, "الخط"));
        LinearLayout c4 = Ui.card(this);
        c4.addView(Ui.value(this, "يرد من", "نفس الخط الذي وردت عليه المكالمة", null));
        body.addView(c4);
        TextView note = Ui.start(Ui.text(this, "مكان الزر: اسحبه لأعلى أو لأسفل أثناء المكالمة، ويحفظ مكانه. يبقى «رفض مع رسالة» الخاص بشاشة الاتصال كما هو، "
                + "لكن الجوال يرسله دون طلب تقرير تسليم.", 12.5f, Ui.SUB, false));
        note.setPadding(Ui.dp(this, 28), Ui.dp(this, 6), Ui.dp(this, 28), Ui.dp(this, 12));
        body.addView(note);
    }

    /** صف إذن: «✓ مسموح» بالأخضر، أو زر «اسمح». */
    private View permRow(String title, String sub, boolean ok, Runnable ask) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 22), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12));
        r.setMinimumHeight(Ui.dp(this, 60));
        LinearLayout t = Ui.col(this);
        t.addView(Ui.start(Ui.text(this, title, 16.5f, Ui.TEXT, false)));
        t.addView(Ui.start(Ui.text(this, sub, 12.5f, Ui.SUB, false)));
        r.addView(t, Ui.lpw(1));
        TextView b;
        if (ok) {
            b = Ui.text(this, "✓ مسموح", 14, Ui.dark ? 0xFF5FD38D : 0xFF1F9D55, true);
        } else {
            b = Ui.text(this, "اسمح", 14, Color.WHITE, true);
            b.setBackground(Ui.round(Ui.TOGGLE_ON, Ui.dp(this, 16)));
            b.setPadding(Ui.dp(this, 16), Ui.dp(this, 7), Ui.dp(this, 16), Ui.dp(this, 7));
            Ui.ripple(b, true);
            b.setOnClickListener(v -> ask.run());
        }
        b.setContentDescription("إذن " + title + ": " + (ok ? "مسموح" : "اسمح"));
        r.addView(b);
        return r;
    }

    /** تعديل رد جاهز (k >= 0) أو إضافة رد جديد (k = -1). */
    private void editReply(int k) {
        List<String> replies = CallReply.replies(this);
        android.widget.EditText in = new android.widget.EditText(this);
        in.setText(k >= 0 ? replies.get(k) : "");
        in.setHint("الرد");
        in.setTextColor(Ui.TEXT);
        in.setContentDescription("نص الرد");
        LinearLayout box = Ui.col(this);
        box.addView(in, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView del = null;
        if (k >= 0) {
            del = Ui.start(Ui.text(this, "حذف الرد", 15, Ui.RED, true));
            del.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 4));
            box.addView(del);
        }
        android.app.AlertDialog d = Ui.dialog(this, k >= 0 ? "تعديل الرد" : "رد جديد", box, "حفظ", () -> {
            String s = in.getText().toString().trim();
            if (s.isEmpty()) return;
            if (k >= 0) replies.set(k, s); else replies.add(s);
            CallReply.saveReplies(this, replies);
            show();
        }, "إلغاء");
        if (del != null) {
            Ui.ripple(del, true);
            del.setOnClickListener(v -> {
                d.dismiss();
                replies.remove(k);
                CallReply.saveReplies(this, replies);
                show();
            });
        }
    }

    // ---------------- رصيد الخطوط ----------------
    private void linesScreen() {
        LinearLayout body = Ui.settingsScreen(this, "رصيد الخطوط");
        LinearLayout host = Ui.col(this);
        body.addView(host);
        java.util.function.Consumer<List<Lines.L>> fill = l -> {
            {
                host.removeAllViews();
                if (l.isEmpty()) { host.addView(empty("لا توجد خطوط، أو لم يُمنح إذن الهاتف")); return; }
                for (Lines.L x : l) host.addView(Lines.card(this, x, this::show));
                TextView note = Ui.start(Ui.text(this, "تتحدّث تلقائياً من رسائل ليبيانا والمدار التي تصلك. وتجدها أعلى تبويب «الشركات».", 12.5f, Ui.SUB, false));
                note.setPadding(Ui.dp(this, 28), Ui.dp(this, 2), Ui.dp(this, 28), Ui.dp(this, 12));
                host.addView(note);
            }
        };
        List<Lines.L> had = Lines.last;
        if (had != null) fill.accept(had); else waiting(host);
        live(() -> Lines.compute(this), fill);
    }

    // ---------------- التقارير والإحصائيات ----------------
    /** كل الأرقام في مكان واحد: المجموع، كل خط، كل فئة، وكل يوم في الشهر المختار. */
    private void reportsScreen() {
        LinearLayout body = Ui.settingsScreen(this, "التقارير والإحصائيات");
        Calendar month = Calendar.getInstance();
        month.add(Calendar.MONTH, monthOffset);
        body.addView(Money.monthNav(this, month));
        LinearLayout host = Ui.col(this);
        body.addView(host);
        waiting(host);
        final long from = Lines.monthStart(monthOffset), to = Lines.monthStart(monthOffset + 1);
        live(() -> {
            Stats.Summary s = Stats.load(this, from, to);
            s.roam = Sims.roamingLine(this);
            for (Stats.Row r : s.lines) if (r.sub >= 0) s.nums.put(r.sub, Sims.number(this, r.sub));
            return s;
        }, s -> {
            {
                host.removeAllViews();
                // المجموع
                LinearLayout total = Ui.card(this);
                total.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
                total.addView(Ui.start(Ui.text(this, "مجموع الشهر · " + Rows.latinDigits(String.valueOf(s.sent + s.recv + s.failed)) + " رسالة", 15, Ui.SUB, false)));
                LinearLayout tr = Ui.row(this);
                tr.setPadding(0, Ui.dp(this, 10), 0, 0);
                tr.addView(stat("مرسلة", String.valueOf(s.sent), Ui.TEXT), Ui.lpw(1));
                tr.addView(stat("واردة", String.valueOf(s.recv), Ui.TEXT), Ui.lpw(1));
                tr.addView(stat("فشلت", String.valueOf(s.failed), s.failed > 0 ? Ui.RED : Ui.TEXT), Ui.lpw(1));
                total.addView(tr);
                total.setContentDescription("مجموع الشهر: مرسلة " + s.sent + "، واردة " + s.recv + "، فشلت " + s.failed);
                host.addView(total);
                // الخطوط
                host.addView(Ui.section(this, "الخطوط"));
                for (Stats.Row r : s.lines) {
                    String nm = r.name;
                    String num = r.sub >= 0 ? s.nums.get(r.sub) : null;
                    if (num != null && !num.isEmpty()) nm = nm + "  \u2066" + num + "\u2069";
                    host.addView(counterCard(nm, r.sub, r.sub == s.roam, new int[]{r.sent, r.recv, r.failed}));
                }
                // الفئات
                host.addView(Ui.section(this, "الفئات"));
                LinearLayout cc = Ui.card(this);
                cc.addView(tableHead());
                for (Stats.Row r : s.cats) {
                    if (r.total() == 0 && r.key.startsWith("c:")) continue;
                    cc.addView(Ui.divider(this));
                    cc.addView(tableRow(r.name, r));
                }
                host.addView(cc);
                // حسب اليوم
                host.addView(Ui.section(this, "حسب اليوم"));
                LinearLayout dc = Ui.card(this);
                if (s.days.isEmpty()) dc.addView(empty("لا توجد رسائل في هذا الشهر"));
                else {
                    dc.addView(tableHead());
                    java.text.SimpleDateFormat in = new java.text.SimpleDateFormat("yyyy/MM/dd", java.util.Locale.ENGLISH);
                    java.text.SimpleDateFormat out = new java.text.SimpleDateFormat("EEEE d/M", new java.util.Locale("ar"));
                    for (Stats.Row r : s.days) {
                        String label = r.name;
                        try { label = Rows.latinDigits(out.format(in.parse(r.name))); } catch (Exception ignored) { }
                        dc.addView(Ui.divider(this));
                        dc.addView(tableRow(label, r));
                    }
                }
                host.addView(dc);
                TextView note = Ui.start(Ui.text(this, "فئة الرسالة هي فئة محادثتها، مثل التبويبات. الرسالة الموجودة في إحدى فئاتك تُحسب فيها وفي فئتها الأصلية.", 12.5f, Ui.SUB, false));
                note.setPadding(Ui.dp(this, 28), Ui.dp(this, 2), Ui.dp(this, 28), Ui.dp(this, 16));
                host.addView(note);
            }
        });
    }

    private View tableHead() {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 6));
        r.addView(Ui.start(Ui.text(this, "", 13, Ui.SUB, false)), Ui.lpw(2.2f));
        for (String h : new String[]{"مرسلة", "واردة", "فشلت"}) {
            TextView t = Ui.text(this, h, 12.5f, Ui.SUB, false);
            t.setGravity(android.view.Gravity.CENTER);
            r.addView(t, Ui.lpw(1));
        }
        r.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return r;
    }

    private View tableRow(String label, Stats.Row v) {
        LinearLayout r = Ui.row(this);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12));
        r.addView(Ui.start(Ui.text(this, label, 15.5f, Ui.TEXT, false)), Ui.lpw(2.2f));
        int[] n = {v.sent, v.recv, v.failed};
        for (int i = 0; i < 3; i++) {
            TextView t = Ui.text(this, Rows.latinDigits(String.valueOf(n[i])), 15.5f, i == 2 && n[i] > 0 ? Ui.RED : n[i] == 0 ? Ui.SUB : Ui.TEXT, n[i] > 0);
            t.setGravity(android.view.Gravity.CENTER);
            r.addView(t, Ui.lpw(1));
        }
        r.setContentDescription(label + ": مرسلة " + v.sent + "، واردة " + v.recv + "، فشلت " + v.failed);
        return r;
    }

    // ---------------- عدّاد الرسائل ----------------
    private void counterScreen() {
        LinearLayout body = Ui.settingsScreen(this, "عدّاد الرسائل");
        Calendar month = Calendar.getInstance();
        month.add(Calendar.MONTH, monthOffset);
        body.addView(Money.monthNav(this, month));
        LinearLayout host = Ui.col(this);
        body.addView(host);
        waiting(host);
        final long from = Lines.monthStart(monthOffset), to = Lines.monthStart(monthOffset + 1);
        live(() -> new Object[]{Sims.lines(this), Lines.counts(this, from, to), Sims.roamingLine(this)}, got -> {
            @SuppressWarnings("unchecked") List<Sims.Line> lines = (List<Sims.Line>) got[0];
            @SuppressWarnings("unchecked") java.util.Map<Integer, int[]> m = (java.util.Map<Integer, int[]>) got[1];
            int roam = (Integer) got[2];
            {
                host.removeAllViews();
                int[] unknown = m.get(-1);
                for (Sims.Line l : lines) {
                    int[] v = m.get(l.id);
                    if (v == null) v = new int[3];
                    if (lines.size() == 1 && unknown != null) { v = new int[]{v[0] + unknown[0], v[1] + unknown[1], v[2] + unknown[2]}; }
                    host.addView(counterCard(l.name, l.id, l.id == roam, v));
                }
                if (lines.size() != 1 && unknown != null && (unknown[0] + unknown[1] + unknown[2]) > 0) host.addView(counterCard("خط غير معروف", -1, false, unknown));
                if (lines.isEmpty() && unknown == null) host.addView(empty("لا توجد رسائل في هذا الشهر"));
                TextView note = Ui.start(Ui.text(this, "المرسلة والواردة والفاشلة لكل خط في الشهر.", 12.5f, Ui.SUB, false));
                note.setPadding(Ui.dp(this, 28), Ui.dp(this, 2), Ui.dp(this, 28), Ui.dp(this, 12));
                host.addView(note);
            }
        });
    }

    private View counterCard(String name, int sub, boolean roam, int[] v) {
        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        LinearLayout head = Ui.row(this);
        if (sub >= 0) {
            View ic = new View(this);
            ic.setBackground(LineIcon.of(this, sub));
            head.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 22)));
        }
        TextView nm = Ui.text(this, name, 17, Ui.TEXT, true);
        nm.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        head.addView(nm);
        card.addView(head);
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dp(this, 10), 0, 0);
        r.addView(stat("مرسلة", String.valueOf(v[0]), Ui.TEXT), Ui.lpw(1));
        r.addView(stat("واردة", String.valueOf(v[1]), Ui.TEXT), Ui.lpw(1));
        r.addView(stat("فشلت", String.valueOf(v[2]), v[2] > 0 ? Ui.RED : Ui.TEXT), Ui.lpw(1));
        card.addView(r);
        card.setContentDescription(name + ": مرسلة " + v[0] + "، واردة " + v[1] + "، فشلت " + v[2]);
        return card;
    }

    View stat(String label, String value, int color) {
        LinearLayout c = Ui.col(this);
        c.setGravity(Gravity.CENTER);
        c.addView(Ui.text(this, label, 12.5f, Ui.SUB, false));
        TextView v = Ui.text(this, value, value.length() <= 5 ? 21 : 15, color, true);
        v.setTextDirection(View.TEXT_DIRECTION_LTR);
        c.addView(v);
        return c;
    }

    // ---------------- الردود السريعة ----------------
    private void quick() {
        LinearLayout body = Ui.settingsScreen(this, "الردود السريعة");
        List<String> q = Db.get(this).quick();
        LinearLayout c = Ui.card(this);
        for (int i = 0; i < q.size(); i++) {
            final int idx = i;
            c.addView(Ui.item(this, q.get(i), null, v -> Ui.dialog(this, "حذف الرد؟", Ui.text(this, q.get(idx), 15, Ui.TEXT, false), "حذف", () -> {
                List<String> n = new ArrayList<>(q); n.remove(idx); Db.get(this).setQuick(n); show();
            }, "إلغاء")));
        }
        c.addView(Ui.item(this, "+ إضافة رد", null, v -> {
            EditText e = new EditText(this);
            e.setTextColor(Ui.TEXT);
            Ui.dialog(this, "رد سريع جديد", e, "إضافة", () -> {
                String s = e.getText().toString().trim();
                if (s.isEmpty()) return;
                List<String> n = new ArrayList<>(q); n.add(s); Db.get(this).setQuick(n); show();
            }, "إلغاء");
        }));
        body.addView(c);
    }

    // ---------------- أزرار الشركات ----------------
    private void commands() {
        LinearLayout body = Ui.settingsScreen(this, "أزرار الشركات");
        TextView note = Ui.text(this, "أضف أزراراً تظهر في تبويب «الشركات»: رسالة لرقم (مثل استعلام رصيد أو شراء باقة)، أو كود يبدأ بـ * يُفتح في لوحة الاتصال.", 13.5f, Ui.SUB, false);
        note.setPadding(Ui.dp(this, 28), 0, Ui.dp(this, 28), Ui.dp(this, 12));
        body.addView(note);
        LinearLayout c = Ui.card(this);
        for (Db.Cmd m : Db.get(this).commands())
            c.addView(Ui.item(this, m.label, m.number + (m.text == null || m.text.isEmpty() ? "" : " ← «" + m.text + "»"),
                    v -> Ui.dialog(this, "حذف الزر؟", null, "حذف", () -> { Db.get(this).deleteCommand(m.id); show(); }, "إلغاء")));
        c.addView(Ui.item(this, "+ زر جديد", null, v -> {
            LinearLayout f = Ui.col(this);
            EditText label = field("اسم الزر (مثلاً: رصيد ليبيانا)"), num = field("الرقم أو الكود (مثلاً 1515 أو *111#)"), text = field("نص الرسالة (اتركه فارغاً للكود)");
            f.addView(label); f.addView(num); f.addView(text);
            Ui.dialog(this, "زر جديد", f, "إضافة", () -> {
                String l = label.getText().toString().trim(), n = num.getText().toString().trim();
                if (l.isEmpty() || n.isEmpty()) { Ui.toast(this, "الاسم والرقم مطلوبان"); return; }
                Db.get(this).addCommand(l, n, text.getText().toString().trim());
                show();
            }, "إلغاء");
        }));
        body.addView(c);
    }

    EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Ui.SUB);
        e.setTextColor(Ui.TEXT);
        e.setTextSize(15);
        return e;
    }

    View empty(String s) {
        TextView t = Ui.text(this, s, 15, Ui.SUB, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 40), 0, Ui.dp(this, 40));
        return t;
    }
}
