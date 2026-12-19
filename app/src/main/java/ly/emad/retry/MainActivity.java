package ly.emad.retry;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

public class MainActivity extends Activity {
    static final String BUSY = "السائقين مشغولين", BUTTON = "إعادة المحاولة",
            ACCEPT = "تم قبول، تم تأكيد، تم استلام طلبك، تم إرسال، قيد التحضير، جاري التحضير، قيد التجهيز، السائق في الطريق، تتبع الطلب، رقم الطلب";
    private static final int INK = 0xFF1D2B28, SUB = 0xFF66736F, GREEN = 0xFF0E6B5C, RED = 0xFFB3402E, BG = 0xFFF5F3EE;

    private final Handler h = new Handler(Looper.getMainLooper());
    private SharedPreferences sp;
    private LinearLayout page;
    private TextView setup, status, how;
    private Button fix, locked, mode, target, interval, max, tries, go;
    private EditText busy, button, accept;
    private ImageView preview;

    private final Runnable refresh = new Runnable() {
        @Override public void run() { update(); h.postDelayed(this, 1000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("s", MODE_PRIVATE);
        if (sp.getString("pkg", "").isEmpty()) guess();

        ScrollView sc = new ScrollView(this);
        sc.setBackgroundColor(BG);
        sc.setFitsSystemWindows(true);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        page.setPadding(dp(20), dp(24), dp(20), dp(32));
        sc.addView(page);
        setContentView(sc);

        page.addView(text("مُعاوِد", 30, INK, true));
        page.addView(text("يعيد محاولة طلبك في الخلفية وينبّهك عندما يتغيّر.", 15, SUB, false));

        LinearLayout c = card("1. الإعداد لأول مرة");
        c.addView(setup = text("", 15, INK, false));
        c.addView(fix = btn("", GREEN, v -> doSetup()));
        c.addView(locked = btn("الخيار رمادي ولا يُفعَّل؟", 0, v -> unlock()));

        c = card("2. الخيارات");
        c.addView(mode = btn("", 0, v -> pickMode()));
        c.addView(target = btn("", 0, v -> pickApp()));
        c.addView(interval = btn("", 0, v -> askInterval()));
        c.addView(max = btn("", 0, v -> pick("أقصى مدة", "max", new int[]{15, 30, 60, 120}, " دقيقة")));
        c.addView(tries = btn("", 0, v -> askTries()));
        c.addView(text("نص رسالة الانشغال", 13, SUB, false));
        c.addView(busy = field(sp.getString("busy", BUSY)));
        c.addView(text("نص الزر الذي يُضغط", 13, SUB, false));
        c.addView(button = field(sp.getString("button", BUTTON)));
        c.addView(text("كلمات تدل على قبول الطلب (بينها فاصلة)", 13, SUB, false));
        c.addView(accept = field(sp.getString("accept", ACCEPT)));

        c = card("3. التشغيل");
        c.addView(how = text("", 14, SUB, false));
        c.addView(text("إذا نجحت محاولة فقد يتأكد الطلب ويُخصم ثمنه، فلا تشغّله إلا على طلب تريده.", 14, SUB, false));
        c.addView(go = btn("", GREEN, v -> toggle()));
        c.addView(status = text("", 15, INK, true));
        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setContentDescription("معاينة شاشة الخلفية");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL; lp.topMargin = dp(12);
        c.addView(preview, lp);

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    @Override protected void onResume() { super.onResume(); h.post(refresh); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(refresh); save(); }

    private void save() {
        String b = busy.getText().toString().trim(), k = button.getText().toString().trim(),
                a = accept.getText().toString().trim();
        sp.edit().putString("busy", b.isEmpty() ? BUSY : b).putString("button", k.isEmpty() ? BUTTON : k)
                .putString("accept", a.isEmpty() ? ACCEPT : a).apply();
    }

    // 0 جاهز، 1 خيارات المطور مغلقة، 2 بلا اقتران
    private int setupState() {
        return !Adb.developer(this) ? 1 : sp.getBoolean("paired", false) ? 0 : 2;
    }

    private boolean hidden() { return sp.getBoolean("hidden", false); }

    private void pickMode() {
        new AlertDialog.Builder(this).setTitle("طريقة العمل").setItems(new String[]{
                "نافذة عائمة أو نصف الشاشة (بلا خيارات مطور)", "خلفية كاملة مخفية (تحتاج خيارات المطور)"},
                (d, i) -> { if (!RunnerService.running) sp.edit().putBoolean("hidden", i == 1).apply(); update(); }).show();
    }

    private void unlock() {
        new AlertDialog.Builder(this).setTitle("السماح بالإعدادات المقيّدة")
                .setMessage("أندرويد يقفل هذا الإذن للتطبيقات المثبتة من خارج المتجر. جرّب تفعيله مرة أولًا، ثم افتح معلومات التطبيق ← النقاط الثلاث ⋮ ← «السماح بالإعدادات المقيّدة»، وارجع لتفعيله.")
                .setPositiveButton("فتح معلومات التطبيق", (d, i) -> startActivity(
                        new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))))
                .setNegativeButton("إغلاق", null).show();
    }

    private void doSetup() {
        if (!hidden()) {
            toast("اختر مُعاوِد من التطبيقات المثبتة ثم فعّله");
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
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

    private void update() {
        boolean hid = hidden(), can = hid ? setupState() == 0 : ClickService.self != null;
        mode.setText(hid ? "الطريقة: خلفية كاملة مخفية" : "الطريقة: نافذة عائمة أو نصف الشاشة");
        how.setText(hid ? "افتح التطبيق المختار وأوصله إلى رسالة الانشغال، ثم ارجع هنا واضغط تشغيل."
                : "اضغط تشغيل، ثم أبقِ التطبيق المختار ظاهرًا في نافذة عائمة أو نصف الشاشة واستعمل هاتفك في الباقي. يبدأ الضغط وحده عند ظهور رسالة الانشغال، والشاشة تبقى مفتوحة.");
        locked.setVisibility(!hid && !can && Build.VERSION.SDK_INT >= 33 ? View.VISIBLE : View.GONE);
        if (hid) showHiddenSetup();
        else {
            setup.setText(can ? "جاهز ✓ إذن «إمكانية الوصول» مفعّل." : "فعّل إذن «إمكانية الوصول» لمُعاوِد مرة واحدة. لا يحتاج خيارات المطور.");
            fix.setVisibility(can ? View.GONE : View.VISIBLE);
            fix.setText("تفعيل الإذن");
        }
        target.setText("التطبيق: " + sp.getString("label", "اختر"));
        interval.setText("بين كل ضغطة: " + sp.getInt("interval", 20) + " ثانية");
        max.setText("أقصى مدة: " + sp.getInt("max", 60) + " دقيقة");
        int t = sp.getInt("tries", 0);
        tries.setText("عدد المحاولات: " + (t == 0 ? "بلا حد" : t));
        boolean on = RunnerService.running;
        go.setText(on ? "إيقاف" : hid ? "تشغيل في الخلفية" : "تشغيل");
        paint(go, on ? RED : GREEN);
        go.setEnabled(on || can);
        go.setAlpha(go.isEnabled() ? 1f : .4f);
        status.setText(RunnerService.line);
        preview.setImageBitmap(on ? RunnerService.shot : null);
        if (on && hid) RunnerService.send("preview");
    }

    private void showHiddenSetup() {
        int s = setupState();
        String hint = PairService.line;
        setup.setText(s == 0 ? (Adb.canToggle(this) ? "جاهز ✓ يشغّل التصحيح اللاسلكي وقت العمل فقط ثم يطفئه."
                        : "مقترن ✓ فعّل «تصحيح الأخطاء اللاسلكي» بنفسك قبل التشغيل.")
                : s == 1 ? "فعّل «خيارات المطور» مرة واحدة: حول الهاتف ← اضغط «رقم الإصدار» 7 مرات."
                : hint.isEmpty() ? "إعداد لمرة واحدة: اتصل بالواي فاي، ثم اكتب رمزًا من 6 أرقام في إشعار مُعاوِد." : hint);
        fix.setVisibility(s == 0 && Adb.canToggle(this) ? View.GONE : View.VISIBLE);
        fix.setText(s == 0 ? "إعادة الإعداد" : s == 1 ? "فتح «حول الهاتف»" : "ابدأ الإعداد");
    }

    private void toggle() {
        if (RunnerService.running) { startService(new Intent(this, RunnerService.class).setAction(RunnerService.STOP)); return; }
        if (sp.getString("pkg", "").isEmpty()) { pickApp(); return; }
        save();
        startForegroundService(new Intent(this, RunnerService.class));
        if (hidden()) return;
        Intent t = getPackageManager().getLaunchIntentForPackage(sp.getString("pkg", ""));
        if (t != null) startActivity(t.setPackage(null).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
                | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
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

    private void askInterval() {
        askNumber("الثواني بين كل ضغطة", "اكتب من 3 إلى 3600 ثانية. الفاصل القصير جدًا قد يجعل التطبيق يقيّد حسابك.", "interval", 20, 3, 3600, "20 ثانية");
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
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFFFFFFF); g.setCornerRadius(dp(18));
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(16);
        page.addView(c, lp);
        c.addView(text(title, 18, INK, true));
        return c;
    }

    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setPadding(0, dp(6), 0, dp(4));
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button btn(String s, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setTextSize(16); b.setAllCaps(false); b.setStateListAnimator(null);
        b.setMinHeight(dp(50)); b.setOnClickListener(l);
        paint(b, color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private void paint(Button b, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(color == 0 ? 0xFFEDF3F1 : color);
        b.setBackground(g);
        b.setTextColor(color == 0 ? GREEN : 0xFFFFFFFF);
    }

    private EditText field(String s) {
        EditText e = new EditText(this);
        e.setText(s); e.setTextSize(16); e.setSingleLine(true); e.setTextColor(INK);
        return e;
    }
}
