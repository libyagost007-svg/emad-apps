package ly.emad.retry;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.util.TypedValue;
import android.widget.TextView;
import android.widget.ImageView;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.widget.Toast;
import java.util.List;

public class MainActivity extends Activity {
    static final String BUSY = "السائقين مشغولين، السائقون مشغولون، لا يوجد سائق متاح، لا يوجد سائقين متاحين، جميع السائقين مشغولين", BUTTON = "إعادة المحاولة، أعد المحاولة، حاول مرة أخرى",
            ACCEPT = "تم قبول، تم تأكيد، تم استلام طلبك، تم إرسال، قيد التحضير، جاري التحضير، قيد التجهيز، السائق في الطريق، تتبع الطلب، رقم الطلب";
    // كحلي وذهبي، ولون للتنبيه
    private static final int BG = 0xFF0B1220, CARD = 0xFF141E33, TILE = 0xFF1B2740, LINE = 0xFF2B3956,
            INK = 0xFFF6F1E6, SUB = 0xFFA9B4CB, GOLD = 0xFFE3BE77, WARN = 0xFFFFB38A, RED = 0xFFC2463A;
    static final int HOME = 0, TIME = 1, WORDS = 2, SETUP = 3;
    /** الأزمنة الجاهزة بالميلي ثانية. */
    static final int[] QUICK = {100, 200, 500, 1000, 2000, 5000, 10_000, 20_000};

    private final Handler h = new Handler(Looper.getMainLooper());
    private SharedPreferences sp;
    /** كل صفحة تملأ الشاشة بلا تمرير؛ التمرير احتياط للنافذة الصغيرة ونصف الشاشة ولوحة المفاتيح. */
    ScrollView root;
    int at = HOME;

    // الرئيسية
    private TextView state, detail, vChosen, vReal, vCount, how;
    private Tile tTime, tMode, tMax, tTries, tApp, tSetup;
    private Button go;
    private ImageView preview;
    // الزمن
    String typed = "";
    private boolean fresh;
    private TextView big, note;
    private Button saveTime;
    private final Button[] quick = new Button[QUICK.length];
    // النصوص والإعداد
    private EditText busy, button, accept;
    private TextView setup;
    private Button fix, locked;

    private final Runnable refresh = new Runnable() {
        @Override public void run() { update(); h.postDelayed(this, 1000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("s", MODE_PRIVATE);
        if (sp.getString("pkg", "").isEmpty()) guess();
        root = new ScrollView(this);
        root.setFillViewport(true);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        setContentView(root);
        show(b == null ? HOME : b.getInt("at"));
        if (b != null && at == TIME) { typed = b.getString("typed", typed); fresh = b.getBoolean("fresh"); drawTime(); }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("at", at); b.putString("typed", typed); b.putBoolean("fresh", fresh);
    }

    @Override protected void onResume() { super.onResume(); h.post(refresh); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(refresh); save(); }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { if (at != HOME) show(HOME); else super.onBackPressed(); }

    void show(int page) {
        save();
        at = page;
        busy = button = accept = null;
        root.removeAllViews();
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(10), dp(16), dp(12));
        root.addView(p, new FrameLayout.LayoutParams(-1, -2));
        root.scrollTo(0, 0);
        if (page == TIME) timePage(p); else if (page == WORDS) wordsPage(p); else if (page == SETUP) setupPage(p); else homePage(p);
        update();
    }

    // ---------- الرئيسية: البيانات فوق، والأزرار في متناول الإبهام ----------

    private void homePage(LinearLayout p) {
        p.addView(text("مُعاوِد", 24, GOLD, true));
        LinearLayout c = banner(p);
        c.addView(state = text("", 21, INK, true));
        c.addView(detail = text("", 14, SUB, false));
        LinearLayout r = row(c, 10);
        vChosen = stat(r, "الزمن المختار");
        vReal = stat(r, "المعدّل الفعلي");
        vCount = stat(r, "المحاولات");

        FrameLayout mid = flex(p, 56);
        how = text("", 14, SUB, false);
        how.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        how.setGravity(Gravity.CENTER);
        how.setPadding(dp(6), dp(6), dp(6), dp(6));
        how.setAutoSizeTextTypeUniformWithConfiguration(9, 16, 1, TypedValue.COMPLEX_UNIT_DIP);
        mid.addView(how, new FrameLayout.LayoutParams(-1, -1));
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setPadding(0, dp(8), 0, dp(4));
        preview.setContentDescription("معاينة الشاشة المخفية");
        mid.addView(preview, new FrameLayout.LayoutParams(-1, -1));

        r = row(p, 0);
        tTime = tile(r, "الزمن بين المحاولات", v -> { if (idle()) show(TIME); });
        tMode = tile(r, "طريقة العمل", v -> { if (idle()) pickMode(); });
        r = row(p, 8);
        tMax = tile(r, "أقصى مدة", v -> { if (idle()) pick("أقصى مدة", "max", new int[]{15, 30, 60, 120}, " دقيقة"); });
        tTries = tile(r, "عدد المحاولات", v -> { if (idle()) askTries(); });
        r = row(p, 8);
        tApp = tile(r, "التطبيق", v -> { if (idle()) pickApp(); });
        tSetup = tile(r, "الإعداد", v -> show(SETUP));
        Button w = btn("نصوص الرسالة والزر", 0, v -> { if (idle()) show(WORDS); });
        w.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(14));
        w.setMinHeight(0); w.setMinimumHeight(0);
        p.addView(w, lp(compact() ? 40 : 46, 8));
        p.addView(go = btn("", GOLD, v -> toggle()), lp(compact() ? 50 : 60, 8));
        go.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(19));
    }

    /** الخيارات لا تتغيّر أثناء المحاولات. */
    private boolean idle() {
        if (RunnerService.running) toast("أوقف المحاولات أولًا، ثم غيّر الخيارات");
        return !RunnerService.running;
    }

    private void update() {
        if (at == SETUP) { updateSetup(); return; }
        if (at != HOME) return;
        boolean hid = hidden(), j = jump(), ready = hid && RunnerService.hiddenReady(this), on = RunnerService.running, can = can();
        int ms = RunnerService.interval(sp);
        long real = on ? RunnerService.real : sp.getInt("real_for", 0) == ms ? sp.getLong("real", 0) : 0;
        state.setText(on ? "يعمل الآن" : !can ? "يحتاج إلى إعداد" : sp.getString("pkg", "").isEmpty() ? "اختر التطبيق أولًا"
                : RunnerService.line.isEmpty() ? "جاهز" : "انتهت المحاولات");
        detail.setText(!RunnerService.line.isEmpty() ? RunnerService.line
                : "إذا نجحت محاولة فقد يتأكد الطلب ويُخصم ثمنه، فلا تشغّله إلا على طلب تريده.");
        vChosen.setText(Gap.label(ms));
        vReal.setText(real > 0 ? Gap.label(real) : "—");
        vReal.setTextColor(real > 0 && Gap.slower(real, ms) ? WARN : INK);
        vCount.setText(RunnerService.attempts > 0 ? String.valueOf(RunnerService.attempts) : "—");
        boolean slow = on && real > 0 && Gap.slower(real, ms);
        how.setTextColor(slow ? WARN : SUB);
        how.setText(slow ? why(RunnerService.jumping, RunnerService.late)
                : hid ? (ready ? "أوصل التطبيق إلى رسالة الانشغال، ثم ارجع واضغط تشغيل. ينتقل التطبيق إلى شاشة مخفية وتستعمل هاتفك، ثم يعود عند الانتهاء. يعمل التصحيح اللاسلكي وقت المحاولات فقط."
                    : "الطريقة المخفية تحتاج إلى واي فاي واقتران من «الإعداد». حتى تجهز، يعمل بالقفز تحت الغطاء.")
                : j ? "اضغط تشغيل وأوصل التطبيق إلى رسالة الانشغال، ثم استعمل هاتفك. ينتقل إليه كل 12 ثانية تحت الغطاء، ويضغط، ويعيدك. اترك الشاشة مفتوحة."
                : "اضغط تشغيل، وأبقِ التطبيق ظاهرًا في نافذة عائمة أو نصف الشاشة. يبدأ الضغط عند ظهور رسالة الانشغال.");
        tTime.value.setText(Gap.label(ms));
        tMode.value.setText(hid ? ready ? "مخفي كامل" : "مخفي، والقفز مؤقتًا" : j ? "القفز تحت الغطاء" : "نافذة أو نصف شاشة");
        tMax.value.setText(sp.getInt("max", 60) + " دقيقة");
        int t = sp.getInt("tries", 0);
        tTries.value.setText(t == 0 ? "بلا حد" : String.valueOf(t));
        tApp.value.setText(sp.getString("label", "اختر"));
        boolean full = hid ? setupState() == 0 : can;
        tSetup.value.setText(full ? "جاهز ✓" : can ? "ينقصه الاقتران" : "ابدأ من هنا");
        tSetup.value.setTextColor(full ? INK : WARN);
        go.setText(on ? "إيقاف" : can ? "تشغيل" : "ابدأ الإعداد");
        paint(go, on ? RED : GOLD);
        Bitmap shot = on && hid ? RunnerService.shot : null;
        preview.setImageBitmap(shot);
        how.setVisibility(shot != null && !slow ? View.INVISIBLE : View.VISIBLE);
        preview.setVisibility(slow ? View.INVISIBLE : View.VISIBLE);
        if (on && hid) RunnerService.send("preview");
    }

    /** لماذا المعدّل الفعلي أبطأ من المختار؟ */
    static String why(boolean jump, boolean late) {
        return jump ? "المعدّل أبطأ من الزمن المختار، لأن القفز يحدث كل 12 ثانية حتى يبقى هاتفك صالحًا للاستعمال، ويتكرر الضغط بزمنك داخل كل قفزة."
                : late ? "المعدّل أبطأ من الزمن المختار، لأن التطبيق لا يُظهر الزر من جديد إلا بعد أن يصله الرد."
                : "المعدّل أبطأ من الزمن المختار، لأن قراءة الشاشة والضغط يأخذان هذا الوقت على هاتفك.";
    }

    private boolean can() { return hidden() && setupState() == 0 || ClickService.self != null; }

    private void toggle() {
        if (RunnerService.running) { startService(new Intent(this, RunnerService.class).setAction(RunnerService.STOP)); return; }
        if (!can()) { show(SETUP); return; }
        if (sp.getString("pkg", "").isEmpty()) { pickApp(); return; }
        startForegroundService(new Intent(this, RunnerService.class));
        if (hidden() && RunnerService.hiddenReady(this)) return;
        Intent t = getPackageManager().getLaunchIntentForPackage(sp.getString("pkg", ""));
        int fl = Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED;
        if (!jump() && !hidden()) fl |= Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT;
        if (t != null) startActivity(t.setPackage(null).addFlags(fl));
    }

    // ---------- الزمن بين المحاولات ----------

    private void timePage(LinearLayout p) {
        typed = Gap.num(RunnerService.interval(sp));
        fresh = true;
        p.addView(text("الزمن بين المحاولات", 20, GOLD, true));
        LinearLayout c = banner(p);
        big = text("", 34, INK, true);
        big.setMaxLines(1);
        big.setGravity(Gravity.CENTER_VERTICAL);
        big.setAutoSizeTextTypeUniformWithConfiguration(18, 60, 1, TypedValue.COMPLEX_UNIT_DIP);
        flex(c, 50).addView(big, new FrameLayout.LayoutParams(-1, -1));
        note = text("", 13, SUB, false);
        note.setPadding(0, 0, 0, 0);
        note.setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1, TypedValue.COMPLEX_UNIT_DIP);
        LinearLayout.LayoutParams grow = new LinearLayout.LayoutParams(-1, -2, 1);
        grow.topMargin = dp(4);
        c.setLayoutParams(grow);
        flex(c, 66).addView(note, new FrameLayout.LayoutParams(-1, -1));

        for (int i = 0; i < QUICK.length; i += 4) {
            LinearLayout r = row(p, 8);
            for (int k = i; k < i + 4; k++) {
                int v = QUICK[k];
                Button q = quick[k] = btn(Gap.num(v), 0, x -> { typed = Gap.num(v); fresh = true; drawTime(); });
                q.setContentDescription(Gap.label(v));
                cell(r, q, 40);
            }
        }
        // الأرقام من اليسار إلى اليمين كلوحة الهاتف
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫"};
        for (int i = 0; i < 12; i += 3) {
            LinearLayout r = row(p, i == 0 ? 12 : 6);
            r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            for (int k = i; k < i + 3; k++) {
                String s = keys[k];
                Button b = btn(s, TILE, x -> key(s));
                b.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(21));
                b.setContentDescription(s.equals("⌫") ? "مسح" : s.equals(".") ? "فاصلة عشرية" : s);
                cell(r, b, 44);
            }
        }
        LinearLayout r = row(p, 10);
        cell(r, saveTime = btn("حفظ", GOLD, v -> {
            sp.edit().putInt("interval_ms", Gap.parse(typed)).apply();
            show(HOME);
        }), 54);
        cell(r, btn("رجوع", 0, v -> show(HOME)), 54);
        drawTime();
    }

    private void key(String s) {
        if (s.equals("⌫")) typed = fresh || typed.isEmpty() ? "" : typed.substring(0, typed.length() - 1);
        else {
            if (fresh) typed = "";
            if (s.equals(".")) { if (typed.indexOf('.') < 0) typed += typed.isEmpty() ? "0." : "."; }
            else if (typed.equals("0")) typed = s;
            else if (typed.length() < 7 && (typed.indexOf('.') < 0 || typed.length() - typed.indexOf('.') <= 2)) typed += s;
        }
        fresh = false;
        drawTime();
    }

    private void drawTime() {
        if (big == null || at != TIME) return;
        int ms = Gap.parse(typed);
        boolean ok = ms >= Gap.MIN && ms <= Gap.MAX;
        big.setText(typed.isEmpty() ? "اكتب الزمن" : fresh && ok ? Gap.label(ms) : typed + " ثانية");
        boolean jump = jump() || hidden() && !RunnerService.hiddenReady(this);
        String s;
        if (typed.isEmpty()) s = "بالثواني. للجزء من الثانية اكتب مثلًا 0.5";
        else if (!ok) s = ms > Gap.MAX ? "أطول زمن ساعة واحدة (3600 ثانية)." : "أقصر زمن يعمل به مُعاوِد هو 0.1 ثانية.";
        else {
            s = ms < 60_000 ? "حتى " + Math.round(60_000f / ms) + " محاولة في الدقيقة، ولا يضغط إلا والزر ظاهر." : "لا يضغط إلا والزر ظاهر.";
            long real = sp.getInt("real_for", 0) == ms ? sp.getLong("real", 0) : 0;
            if (jump && ms < ClickService.MIN_GAP) s += "\n" + "طريقتك الآن القفز: قفزة كل 12 ثانية، ويتكرر الضغط بزمنك داخلها.";
            else if (real > 0 && Gap.slower(real, ms)) s += "\n" + "الفعلي في آخر تشغيل: " + Gap.every(real) + ".";
            if (ms < Gap.FAST) s += "\n" + "تنبيه: الضغط السريع قد يكرر الطلب إن تأخر رد التطبيق، وقد يجعله يرفض محاولاتك أو يقيّد حسابك.";
        }
        note.setText(s);
        note.setTextColor(ok && ms >= Gap.FAST || typed.isEmpty() ? SUB : WARN);
        saveTime.setEnabled(ok);
        saveTime.setAlpha(ok ? 1f : .4f);
        for (int i = 0; i < QUICK.length; i++) {
            boolean sel = ok && QUICK[i] == ms;
            paint(quick[i], sel ? GOLD : 0);
            quick[i].setSelected(sel);
        }
    }

    // ---------- النصوص ----------

    private void wordsPage(LinearLayout p) {
        p.addView(text("نصوص الرسالة والزر", 20, GOLD, true));
        LinearLayout c = banner(p);
        c.addView(text("يضغط مُعاوِد عندما يرى رسالة الانشغال ومعها الزر. افصل بين الصيغ بفاصلة.", 14, SUB, false));
        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setGravity(Gravity.CENTER_VERTICAL);
        p.addView(in, new LinearLayout.LayoutParams(-1, -2, 1));
        in.addView(text("رسالة الانشغال", 13, GOLD, false));
        in.addView(busy = field(sp.getString("busy", BUSY)));
        in.addView(text("الزر الذي يُضغط", 13, GOLD, false));
        in.addView(button = field(sp.getString("button", BUTTON)));
        in.addView(text("كلمات تدل على قبول الطلب", 13, GOLD, false));
        in.addView(accept = field(sp.getString("accept", ACCEPT)));
        LinearLayout r = row(p, 8);
        cell(r, btn("حفظ", GOLD, v -> show(HOME)), 54);
        cell(r, btn("النصوص الأصلية", 0, v -> { busy.setText(BUSY); button.setText(BUTTON); accept.setText(ACCEPT); }), 54);
    }

    private void save() {
        if (busy == null) return;
        String b = busy.getText().toString().trim(), k = button.getText().toString().trim(),
                a = accept.getText().toString().trim();
        sp.edit().putString("busy", b.isEmpty() ? BUSY : b).putString("button", k.isEmpty() ? BUTTON : k)
                .putString("accept", a.isEmpty() ? ACCEPT : a).apply();
    }

    // ---------- الإعداد ----------

    private void setupPage(LinearLayout p) {
        p.addView(text("الإعداد", 20, GOLD, true));
        LinearLayout c = banner(p);
        c.addView(text(hidden() ? "الطريقة: مخفي كامل" : jump() ? "الطريقة: القفز تحت الغطاء" : "الطريقة: نافذة أو نصف شاشة", 17, INK, true));
        c.addView(setup = text("", 15, SUB, false));
        p.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        p.addView(locked = btn("الخيار رمادي ولا يُفعَّل؟", 0, v -> unlock()), lp(50, 8));
        p.addView(fix = btn("", GOLD, v -> doSetup()), lp(54, 8));
        p.addView(btn("رجوع", 0, v -> show(HOME)), lp(50, 8));
    }

    private void updateSetup() {
        boolean access = ClickService.self != null;
        locked.setVisibility(!access && (!hidden() || setupState() == 0) && Build.VERSION.SDK_INT >= 33 ? View.VISIBLE : View.GONE);
        if (hidden()) { showHiddenSetup(access); return; }
        setup.setText(access ? "جاهز ✓ إذن «إمكانية الوصول» مفعّل." : "فعّل إذن «إمكانية الوصول» لمُعاوِد مرة واحدة. لا يحتاج إلى خيارات المطور.");
        fix.setVisibility(access ? View.GONE : View.VISIBLE);
        fix.setText("تفعيل الإذن");
    }

    private void unlock() {
        new AlertDialog.Builder(this).setTitle("السماح بالإعدادات المقيّدة")
                .setMessage("يقفل أندرويد هذا الإذن للتطبيقات المثبتة من خارج المتجر. جرّب تفعيله مرة أولًا، ثم افتح معلومات التطبيق، ومن النقاط الثلاث ⋮ اختر «السماح بالإعدادات المقيّدة»، وارجع لتفعيله.")
                .setPositiveButton("فتح معلومات التطبيق", (d, i) -> startActivity(
                        new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))))
                .setNegativeButton("إغلاق", null).show();
    }

    private boolean hidden() { return sp.getBoolean("hidden", true); }
    private boolean jump() { return !hidden() && sp.getBoolean("jump", false); }

    private void pickMode() {
        dialog("طريقة العمل").setItems(new String[]{
                "مخفي كامل: يعمل في الخلفية ولا ترى شيئًا، وهو الأسرع. يشغّل التصحيح اللاسلكي وقت المحاولات فقط ثم يطفئه (يحتاج إلى واي فاي).",
                "القفز تحت الغطاء: بلا تصحيح لاسلكي. كل 12 ثانية يغطي الشاشة بضع ثوانٍ، ويضغط، ويعيدك.",
                "نافذة عائمة أو نصف الشاشة: بلا تصحيح لاسلكي. يبقى التطبيق ظاهرًا أمامك."},
                (d, i) -> { sp.edit().putBoolean("hidden", i == 0).putBoolean("jump", i == 1).apply(); update(); }).show();
    }

    private AlertDialog.Builder dialog(String title) { return new AlertDialog.Builder(this).setTitle(title); }

    // 0 جاهز، 1 خيارات المطور مغلقة، 2 بلا اقتران
    private int setupState() {
        return !Adb.developer(this) ? 1 : sp.getBoolean("paired", false) ? 0 : 2;
    }

    private void hiddenSetup() {
        if (setupState() == 1) {
            toast("اضغط «رقم الإصدار» 7 مرات ثم ارجع إلى مُعاوِد");
            startActivity(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS));
            return;
        }
        if (!getSystemService(NotificationManager.class).areNotificationsEnabled()) {
            toast("اسمح بإشعارات مُعاوِد أولًا، فالرمز يُكتب في الإشعار");
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            return;
        }
        startForegroundService(new Intent(this, PairService.class));
        Bundle args = new Bundle();
        args.putString(":settings:fragment_args_key", "toggle_adb_wireless");
        Intent i = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                .putExtra(":settings:fragment_args_key", "toggle_adb_wireless").putExtra(":settings:show_fragment_args", args);
        try { startActivity(i); } catch (ActivityNotFoundException e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
    }

    private void showHiddenSetup(boolean access) {
        int s = setupState();
        String hint = PairService.line;
        setup.setText((s == 0 ? (Adb.canToggle(this) ? "جاهز ✓ يشغّل التصحيح اللاسلكي وقت المحاولات فقط ثم يطفئه. يلزم أن تكون على واي فاي."
                        : "مقترن ✓ فعّل «تصحيح الأخطاء اللاسلكي» بنفسك قبل التشغيل.")
                : s == 1 ? "فعّل «خيارات المطور» مرة واحدة: حول الهاتف، ثم اضغط «رقم الإصدار» 7 مرات."
                : hint.isEmpty() ? "إعداد لمرة واحدة: اتصل بالواي فاي، ثم اكتب رمزًا من 6 أرقام في إشعار مُعاوِد." : hint)
                + (access ? "\n\nإذن «إمكانية الوصول» مفعّل ✓ فيكمل بالقفز إن تعذرت الطريقة المخفية." : ""));
        fix.setVisibility(s == 0 && Adb.canToggle(this) ? View.GONE : View.VISIBLE);
        fix.setText(s == 0 ? "إعادة الإعداد" : s == 1 ? "فتح «حول الهاتف»" : "ابدأ الاقتران");
        locked.setVisibility(View.GONE);
    }

    private void doSetup() {
        if (hidden()) { hiddenSetup(); return; }
        toast("اختر مُعاوِد من التطبيقات المثبتة ثم فعّله");
        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    private List<ResolveInfo> apps() {
        return getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
    }

    private void guess() {
        for (ResolveInfo r : apps()) {
            String l = String.valueOf(r.loadLabel(getPackageManager())).toLowerCase();
            if (l.contains("بريستو") || l.contains("presto")) { choose(r); return; }
        }
    }

    private void choose(ResolveInfo r) {
        sp.edit().putString("pkg", r.activityInfo.packageName)
                .putString("comp", r.activityInfo.packageName + "/" + r.activityInfo.name)
                .putString("label", String.valueOf(r.loadLabel(getPackageManager()))).apply();
    }

    private void pickApp() {
        List<ResolveInfo> l = apps();
        l.removeIf(r -> r.activityInfo.packageName.equals(getPackageName()));
        l.sort((a, b) -> String.valueOf(a.loadLabel(getPackageManager())).compareToIgnoreCase(String.valueOf(b.loadLabel(getPackageManager()))));
        String[] n = new String[l.size()];
        for (int i = 0; i < n.length; i++) n[i] = String.valueOf(l.get(i).loadLabel(getPackageManager()));
        new AlertDialog.Builder(this).setTitle("اختر التطبيق").setItems(n, (d, i) -> { choose(l.get(i)); update(); }).show();
    }

    private void pick(String title, String key, int[] v, String unit) {
        String[] n = new String[v.length];
        for (int i = 0; i < n.length; i++) n[i] = v[i] + unit;
        new AlertDialog.Builder(this).setTitle(title).setItems(n, (d, i) -> { sp.edit().putInt(key, v[i]).apply(); update(); }).show();
    }

    private void askTries() {
        askNumber("عدد المحاولات", "يتوقف عند هذا العدد أو عند انتهاء أقصى مدة، أيهما أسبق.", "tries", 0, 1, 9999, "بلا حد");
    }

    /** رقم يكتبه المستخدم؛ الزر الأوسط يعيد القيمة الافتراضية. */
    private void askNumber(String title, String msg, String key, int def, int min, int max, String defLabel) {
        int now = sp.getInt(key, def);
        EditText e = field(now == 0 ? "" : String.valueOf(now));
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        e.setGravity(Gravity.CENTER);
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setView(e)
                .setPositiveButton("حفظ", (d, i) -> {
                    String s = e.getText().toString().trim();
                    int v = s.isEmpty() ? def : Math.max(min, Math.min(max, Integer.parseInt(s)));
                    sp.edit().putInt(key, v).apply();
                    update();
                })
                .setNeutralButton(defLabel, (d, i) -> { sp.edit().putInt(key, def).apply(); update(); })
                .setNegativeButton("إلغاء", null).show();
    }

    // ---------- عناصر الواجهة ----------
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private boolean compact() { return getResources().getConfiguration().screenHeightDp < 700; }
    /** حجم الخط يتبع إعداد الهاتف حتى حد يبقي كل صفحة في شاشة واحدة. */
    private float px(float v) { return dp(v) * Math.min(compact() ? 1f : 1.15f, getResources().getConfiguration().fontScale); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private static final class Tile { TextView value; }

    private LinearLayout.LayoutParams lp(int height, int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, dp(height));
        l.topMargin = dp(top);
        return l;
    }

    private GradientDrawable shape(int color, int line, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(r));
        if (line != 0) g.setStroke(dp(1), line);
        return g;
    }

    private LinearLayout banner(LinearLayout p) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(10), dp(16), dp(12));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF1C2946, CARD});
        g.setCornerRadius(dp(22)); g.setStroke(dp(1), 0x66E3BE77);
        c.setBackground(g);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(4);
        p.addView(c, l);
        return c;
    }

    private LinearLayout row(LinearLayout p, int top) {
        LinearLayout r = new LinearLayout(this);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(top);
        p.addView(r, l);
        return r;
    }

    /** مساحة تأخذ ما يتبقى من الشاشة، ولا تطلب لنفسها أكثر من حد أدنى. */
    private FrameLayout flex(LinearLayout p, int least) {
        FrameLayout f = new FrameLayout(this) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? h : MeasureSpec.makeMeasureSpec(dp(least), MeasureSpec.EXACTLY));
            }
        };
        p.addView(f, new LinearLayout.LayoutParams(-1, -2, 1));
        return f;
    }

    private void cell(LinearLayout r, View v, int height) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(height), 1);
        if (r.getChildCount() > 0) l.setMarginStart(dp(8));
        r.addView(v, l);
    }

    private TextView stat(LinearLayout r, String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(title, 12, SUB, false), v = text("—", 16, INK, true);
        t.setPadding(0, 0, 0, 0); v.setPadding(0, 0, 0, 0);
        v.setMaxLines(1);
        v.setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1, TypedValue.COMPLEX_UNIT_DIP);
        c.addView(t);
        c.addView(v, new LinearLayout.LayoutParams(-1, dp(24)));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
        if (r.getChildCount() > 0) l.setMarginStart(dp(6));
        r.addView(c, l);
        return v;
    }

    private Tile tile(LinearLayout r, String title, View.OnClickListener l) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(14), dp(compact() ? 3 : 6), dp(14), dp(compact() ? 3 : 6));
        c.setBackground(ripple(shape(TILE, LINE, 16)));
        c.setOnClickListener(l);
        Tile t = new Tile();
        TextView k = text(title, 12, SUB, false);
        k.setPadding(0, 0, 0, 0); k.setSingleLine(true);
        t.value = text("", 16, INK, true);
        t.value.setPadding(0, 0, 0, 0); t.value.setMaxLines(1); // لا setSingleLine، فهو يمنع تصغير الخط ليناسب العرض
        t.value.setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1, TypedValue.COMPLEX_UNIT_DIP);
        c.addView(k);
        c.addView(t.value, new LinearLayout.LayoutParams(-1, dp(compact() ? 22 : 24)));
        cell(r, c, compact() ? 50 : 58);
        return t;
    }

    private RippleDrawable ripple(GradientDrawable g) { return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), g, null); }

    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size)); t.setTextColor(color);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setPadding(0, dp(3), 0, dp(3));
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button btn(String s, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(16)); b.setAllCaps(false); b.setStateListAnimator(null);
        b.setPadding(dp(4), 0, dp(4), 0); b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0);
        b.setMaxLines(1);
        b.setOnClickListener(l);
        paint(b, color);
        return b;
    }

    private void paint(Button b, int color) {
        b.setBackground(ripple(shape(color == 0 ? CARD : color, color == 0 || color == TILE ? LINE : 0, 16)));
        b.setTextColor(color == GOLD ? BG : color == 0 ? GOLD : INK);
        b.setTypeface(color == 0 ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
    }

    private EditText field(String s) {
        EditText e = new EditText(this);
        e.setText(s); e.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(15)); e.setTextColor(INK);
        e.setMaxLines(3);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setBackground(shape(TILE, LINE, 14));
        return e;
    }
}
