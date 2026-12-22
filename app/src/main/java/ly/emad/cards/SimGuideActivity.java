package ly.emad.cards;

import android.Manifest;
import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Rational;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

/**
 * «ورّيني وين أضغط»: محاكاة حيّة لشاشة الإعدادات بهالة نابضة فوق المكان الصح خطوة بخطوة،
 * ثم تفتح الإعدادات الحقيقية مع نافذة عائمة (PiP) تطفو فوقها بنفس التوجيه.
 */
public final class SimGuideActivity extends android.app.Activity {

    private static final int ASK = 72;
    private float d;
    private Theme th;
    private DeviceGuide.Family fam;
    private DeviceGuide g;
    private int step = 0;

    private View root;
    private PhoneMock mock;
    private PipHintView pip;
    private TextView caption, counter, nextBtn;

    private boolean wentToSettings, launchSettingsOnPip;
    private final Handler poll = new Handler(Looper.getMainLooper());
    private Runnable watcher;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = getResources().getDisplayMetrics().density;
        th = Theme.of(getIntent().getStringExtra("bank"));
        g = DeviceGuide.detect(this);
        fam = g.family;
        getWindow().setStatusBarColor(th.deep);
        getWindow().setNavigationBarColor(0xFF0E1116);
        pip = new PipHintView(this, th, fam);
        buildRoot();
        setContentView(root);
        applyStep();
    }

    private void buildRoot() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFF0E1116);
        col.setPadding(pad(16), pad(16), pad(16), pad(16));

        // رأس
        TextView title = txt("ورّيني وين أضغط بالضبط", 19, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        col.addView(title);
        TextView sub = txt(g.deviceName + " · " + g.osLabel, 13, 0xFF9AA3AE, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, pad(3), 0, pad(2));
        col.addView(sub);

        // ملاحظة المسار لبعض الواجهات (الوصول لمعلومات التطبيق)
        String route = routeHint();
        if (route != null) {
            TextView r = txt(route, 12.5f, 0xFFB9C1CC, false);
            r.setGravity(Gravity.CENTER);
            r.setPadding(pad(8), pad(8), pad(8), pad(8));
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(0xFF1A2129);
            rb.setCornerRadius(pad(12));
            r.setBackground(rb);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = pad(10);
            col.addView(r, rlp);
        }

        // المحاكاة (تملأ المساحة)
        mock = new PhoneMock(this, th, fam);
        mock.setOnTap(this::next);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, 0, 1f);
        mlp.topMargin = pad(12);
        mlp.bottomMargin = pad(12);
        col.addView(mock, mlp);

        // الشرح
        caption = txt("", 14.5f, Color.WHITE, true);
        caption.setGravity(Gravity.CENTER);
        caption.setLineSpacing(pad(3), 1f);
        caption.setPadding(pad(10), pad(12), pad(10), pad(12));
        GradientDrawable cb = new GradientDrawable();
        cb.setColor(0xFF1A2129);
        cb.setCornerRadius(pad(14));
        caption.setBackground(cb);
        col.addView(caption);

        // عدّاد + أزرار
        counter = txt("", 12.5f, 0xFF9AA3AE, false);
        counter.setGravity(Gravity.CENTER);
        counter.setPadding(0, pad(10), 0, pad(10));
        col.addView(counter);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView prev = pill("السابق", false);
        prev.setOnClickListener(v -> prevStep());
        nextBtn = pill("التالي", true);
        nextBtn.setOnClickListener(v -> next());
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -2, 1f);
        p1.setMarginEnd(pad(8));
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, -2, 1f);
        p2.setMarginStart(pad(8));
        btns.addView(prev, p1);
        btns.addView(nextBtn, p2);
        col.addView(btns);

        // زر الإعدادات الحقيقية
        TextView go = pill("افتح الإعدادات الحقيقية وفعّلها", true);
        go.setOnClickListener(v -> openRealSettings());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
        glp.topMargin = pad(10);
        col.addView(go, glp);

        // بديل: الشاشة المقسومة (شرح يدوي)
        TextView split = txt("أو: الشاشة المقسومة (شرح)", 13.5f, 0xFF9AA3AE, true);
        split.setGravity(Gravity.CENTER);
        split.setPadding(0, pad(12), 0, pad(2));
        split.setOnClickListener(v -> showInfo("الشاشة المقسومة",
                "افتح «آخر التطبيقات» (زر المربعات أو السحب للأعلى والتثبيت)، اضغط مطوّلًا على أيقونة جسر فوق النافذة ← «فتح في عرض الشاشة المنقسمة» ← اختر «الإعدادات». وقتها جسر فوق بالهالة والإعدادات تحت على نفس الشاشة — بدون أي إذن."));
        col.addView(split);

        root = col;
    }

    private String routeHint() {
        switch (fam) {
            case XIAOMI: return "للوصول هنا: الإعدادات ← التطبيقات ← إدارة التطبيقات ← جسر";
            case OPPO:   return "للوصول هنا: الإعدادات ← إدارة التطبيقات ← جسر";
            case VIVO:   return "للوصول هنا: الإعدادات ← التطبيقات ← إدارة التطبيقات ← جسر";
            case TRANSSION: return "للوصول هنا: الإعدادات ← التطبيقات ← جسر";
            default: return null;
        }
    }

    private void applyStep() {
        mock.setStep(step);
        String menu = (fam == DeviceGuide.Family.SAMSUNG)
                ? "«مزيد» في أعلى الصفحة (الزاوية العليا اليسرى في الواجهة العربية)"
                : "⋮ (ثلاث نقاط) في أعلى الصفحة";
        String[] caps = {
                "اضغط " + menu + " — الهالة فوقه.",
                "من القائمة، اختر «السماح بالإعدادات المقيّدة» — الهالة فوقه.",
                "اضغط «السماح»، وبعدها فعّل إذن الرسائل. خلصنا!"
        };
        caption.setText(caps[step]);
        counter.setText("الخطوة " + ar(step + 1) + " من " + ar(mock.stepCount()));
        nextBtn.setText(step == mock.stepCount() - 1 ? "من البداية" : "التالي");
    }

    private void next() {
        step = (step + 1) % mock.stepCount();
        applyStep();
    }

    private void prevStep() {
        step = (step - 1 + mock.stepCount()) % mock.stepCount();
        applyStep();
    }

    private void openRealSettings() {
        wentToSettings = true;
        boolean ok = false;
        if (hasPip()) {
            try {
                PictureInPictureParams.Builder bld = new PictureInPictureParams.Builder()
                        .setAspectRatio(new Rational(3, 2));
                if (android.os.Build.VERSION.SDK_INT >= 31) bld.setAutoEnterEnabled(true);
                launchSettingsOnPip = true;           // نفتح الإعدادات بعد ما تدخل النافذة
                ok = enterPictureInPictureMode(bld.build());
            } catch (Exception e) { ok = false; }
        }
        if (!ok) {                                    // الجهاز مانع النافذة العائمة
            launchSettingsOnPip = false;
            openSettingsNow();
            pipFallbackHint();
        }
    }

    /** يفتح صفحة إعدادات جسر في مهمة مستقلة فتبقى النافذة العائمة طافية فوقها. */
    private void openSettingsNow() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    private boolean hasPip() {
        return getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    private void pipFallbackHint() {
        showInfo("لتظهر الهالة فوق الإعدادات",
                "جهازك ما طلّعش النافذة العائمة. عندك خيارين:\n\n"
                + "• فعّل «نافذة داخل نافذة» لجسر:\n"
                + "  الإعدادات ← التطبيقات ← جسر ← نافذة داخل نافذة\n"
                + "  (أو: الإعدادات ← التطبيقات ← الوصول الخاص ← نافذة داخل نافذة ← جسر).\n\n"
                + "• أو الشاشة المقسومة يدويًا:\n"
                + "  افتح «آخر التطبيقات»، اضغط مطوّلًا على أيقونة جسر ← «فتح في عرض الشاشة المنقسمة» ← اختر الإعدادات.");
    }

    private void showInfo(String title, String msg) {
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
                .setTitle(title).setMessage(msg)
                .setPositiveButton("تمام", null).create();
        d.show();
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPip, android.content.res.Configuration cfg) {
        super.onPictureInPictureModeChanged(inPip, cfg);
        if (inPip) {
            setContentView(pip);
            startWatch();
            if (launchSettingsOnPip) {               // دخلنا النافذة، توا نفتح الإعدادات تحتها
                launchSettingsOnPip = false;
                poll.postDelayed(this::openSettingsNow, 250);
            }
        } else {
            stopWatch();
            setContentView(root);
            applyStep();
        }
    }

    private void startWatch() {
        stopWatch();
        watcher = new Runnable() {
            @Override public void run() {
                if (granted()) { done(); return; }
                poll.postDelayed(this, 1400);
            }
        };
        poll.postDelayed(watcher, 1400);
    }

    private void stopWatch() {
        if (watcher != null) { poll.removeCallbacks(watcher); watcher = null; }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (granted()) { done(); return; }
        if (wentToSettings && !isInPictureInPictureMode()) {
            wentToSettings = false;
            requestPermissions(new String[]{Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS}, ASK);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, @NonNull String[] names, @NonNull int[] res) {
        super.onRequestPermissionsResult(code, names, res);
        if (code == ASK && granted()) done();
    }

    @Override
    protected void onDestroy() {
        stopWatch();
        super.onDestroy();
    }

    private boolean granted() {
        return checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    private void done() {
        stopWatch();
        Toast.makeText(this, "تم التفعيل ✓ جسر جاهز", Toast.LENGTH_LONG).show();
        setResult(RESULT_OK);
        finish();
    }

    // ===== أدوات =====
    private TextView pill(String s, boolean filled) {
        TextView t = txt(s, 15, filled ? Color.WHITE : 0xFFB9C1CC, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(pad(14), pad(13), pad(14), pad(13));
        GradientDrawable bg = new GradientDrawable();
        if (filled) {
            bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{th.acc, th.deep});
        } else {
            bg.setColor(0xFF232B34);
        }
        bg.setCornerRadius(pad(26));
        t.setBackground(bg);
        return t;
    }

    private TextView txt(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? getResources().getFont(R.font.tajawal_bold)
                : getResources().getFont(R.font.tajawal));
        return t;
    }

    private String ar(int n) {
        String s = String.valueOf(n);
        StringBuilder out = new StringBuilder();
        for (char c : s.toCharArray())
            out.append(c >= '0' && c <= '9' ? (char) ('٠' + (c - '0')) : c);
        return out.toString();
    }

    private int pad(float dp) { return (int) (dp * d); }
}
