package ly.emad.cards;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

/**
 * شاشة «خطوة أخيرة» — فك الإعدادات المقيّدة بتصميم فخم داكن:
 * زر ذهبي يفتح صفحة معلومات جسر مباشرة (أقصى ما يسمح به أندرويد شرعيًا)،
 * ثم المستخدم يعمل: ⋮ ← «السماح بالإعدادات المقيّدة». ما فيش ضغط آلي على زر النظام.
 */
public final class GuideActivity extends android.app.Activity {

    private static final int ASK = 71;
    // لوحة ألوان فخمة ثابتة (نفس المعاينة المعتمدة)
    private static final int NAVY1 = 0xFF1A2D52, NAVY2 = 0xFF0B1019, NAVY3 = 0xFF070B12;
    private static final int GOLD = 0xFFC9A55B, GOLD_LT = 0xFFE6D6B0, GOLD_DK = 0xFF8C7446;
    private static final int INK = 0xFFEAEEF5, MUTED = 0xFF9FB0C6;
    private static final int CARD = 0xFF151D2A, CARD_LINE = 0xFF2A3545;
    private float d;
    private boolean wentToSettings;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(NAVY2);
        getWindow().setNavigationBarColor(NAVY3);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{NAVY1, NAVY2, NAVY3});
        sv.setBackground(bg);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad(22), pad(26), pad(22), pad(30));
        sv.addView(col);

        // شارة القفل
        LinearLayout lockWrap = new LinearLayout(this);
        lockWrap.setGravity(Gravity.CENTER);
        GradientDrawable lb = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF1D2635, 0xFF121A26});
        lb.setCornerRadius(pad(18));
        lb.setStroke(Math.max(1, pad(1)), 0xFF2F3B4D);
        lockWrap.setBackground(lb);
        ImageView lock = new ImageView(this);
        lock.setImageResource(R.drawable.ic_lock);
        lock.setColorFilter(GOLD);
        LinearLayout.LayoutParams liLp = new LinearLayout.LayoutParams(pad(30), pad(30));
        lockWrap.addView(lock, liLp);
        LinearLayout.LayoutParams lwLp = new LinearLayout.LayoutParams(pad(62), pad(62));
        lwLp.gravity = Gravity.CENTER_HORIZONTAL;
        lwLp.bottomMargin = pad(14);
        col.addView(lockWrap, lwLp);

        // العنوان + الوصف
        TextView title = txt("خطوة أخيرة", 22, GOLD_LT, true);
        title.setGravity(Gravity.CENTER);
        col.addView(title);
        TextView sub = txt("عشان جسر يقرا رسالة المصرف تلقائيًا، أندرويد يطلب تفعيل «الإعدادات المقيّدة» مرة وحدة. اتبع الخطوات:",
                13.5f, MUTED, false);
        sub.setGravity(Gravity.CENTER);
        sub.setLineSpacing(pad(5), 1f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = pad(8);
        subLp.bottomMargin = pad(20);
        subLp.leftMargin = pad(6); subLp.rightMargin = pad(6);
        col.addView(sub, subLp);

        // بطاقة الخطوات الثلاث
        LinearLayout steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.VERTICAL);
        steps.setBackground(cardBg());
        steps.setPadding(pad(16), pad(4), pad(16), pad(4));
        steps.addView(stepRow(1, "اضغط الزر تحت",
                "تفتح صفحة معلومات جسر على طول — بدون تنقيب في الإعدادات.", true));
        steps.addView(stepRow(2, "اضغط قائمة النقاط الثلاث ⋮ فوق على اليمين",
                "هي في أعلى صفحة معلومات التطبيق.", true));
        steps.addView(stepRow(3, "اختر «السماح بالإعدادات المقيّدة»",
                "ضغطة وحدة — وبعدها ارجع لجسر واضغط «السماح» على إذن الرسائل.", false));
        col.addView(steps);

        // محاكاة قائمة ⋮ — توضيح أين تهبط الخطوة
        col.addView(menuMock());

        // الزر الذهبي — يفتح صفحة معلومات جسر مباشرة
        TextView btn = txt("↗   افتح صفحة معلومات جسر", 16.5f, 0xFF2A1E07, true);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(0, pad(17), 0, pad(17));
        GradientDrawable gb = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{GOLD_LT, GOLD, GOLD_DK});
        gb.setCornerRadius(pad(16));
        btn.setBackground(gb);
        btn.setOnClickListener(v -> openSettings());
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-1, -2);
        btnLp.topMargin = pad(22);
        col.addView(btn, btnLp);

        // سطر تلميح
        TextView hint = txt("الزر يوصّلك مباشرة للشاشة الصح · الضغطتين الأخيرة منك انت", 12.5f, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(pad(4), 1f);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-1, -2);
        hLp.topMargin = pad(12);
        col.addView(hint, hLp);

        setContentView(sv);
    }

    /** صف خطوة: دائرة ذهبية + عنوان + وصف. */
    private LinearLayout stepRow(int n, String t, String desc, boolean divider) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, pad(15), 0, pad(15));

        TextView num = new TextView(this);
        num.setText(String.valueOf(n));
        num.setTextColor(0xFF1B140A);
        num.setTypeface(bold());
        num.setTextSize(14);
        num.setGravity(Gravity.CENTER);
        GradientDrawable nb = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{GOLD_LT, GOLD_DK});
        nb.setShape(GradientDrawable.OVAL);
        num.setBackground(nb);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(pad(30), pad(30));
        nLp.setMarginEnd(pad(13));
        row.addView(num, nLp);

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView tt = txt(t, 14.5f, INK, true);
        tt.setLineSpacing(pad(3), 1f);
        tx.addView(tt);
        TextView td = txt(desc, 12.5f, MUTED, false);
        td.setLineSpacing(pad(3), 1f);
        LinearLayout.LayoutParams tdLp = new LinearLayout.LayoutParams(-1, -2);
        tdLp.topMargin = pad(3);
        tx.addView(td, tdLp);
        LinearLayout.LayoutParams txLp = new LinearLayout.LayoutParams(0, -2, 1f);
        row.addView(tx, txLp);

        // غلاف يحمل الصف + خط فاصل سفلي
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.addView(row);
        if (divider) {
            View line = new View(this);
            line.setBackgroundColor(0x12FFFFFF);
            holder.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, pad(0.7f))));
        }
        return holder;
    }

    /** بطاقة محاكاة قائمة ⋮ مع تظليل البند المطلوب. */
    private LinearLayout menuMock() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable mb = new GradientDrawable();
        mb.setColor(0xFF1B2330);
        mb.setCornerRadius(pad(14));
        mb.setStroke(Math.max(1, pad(1)), 0xFF333F52);
        box.setBackground(mb);
        box.setPadding(pad(8), pad(8), pad(8), pad(8));

        TextView cap = txt("قائمة ⋮ في صفحة جسر", 11.5f, MUTED, false);
        cap.setGravity(Gravity.CENTER);
        cap.setPadding(0, 0, 0, pad(6));
        box.addView(cap);

        TextView mi1 = txt("إلغاء التثبيت", 13, 0xFFC7D2E0, false);
        mi1.setPadding(pad(12), pad(11), pad(12), pad(11));
        box.addView(mi1);

        TextView mi2 = txt("السماح بالإعدادات المقيّدة  ✓", 13, 0xFF201707, true);
        mi2.setPadding(pad(12), pad(11), pad(12), pad(11));
        GradientDrawable hot = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{GOLD, GOLD_DK});
        hot.setCornerRadius(pad(9));
        mi2.setBackground(hot);
        LinearLayout.LayoutParams mi2Lp = new LinearLayout.LayoutParams(-1, -2);
        mi2Lp.topMargin = pad(2);
        box.addView(mi2, mi2Lp);

        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(-1, -2);
        boxLp.topMargin = pad(14);
        box.setLayoutParams(boxLp);
        return box;
    }

    private void openSettings() {
        wentToSettings = true;
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (granted()) { done(); return; }
        if (wentToSettings) {
            wentToSettings = false;
            requestPermissions(new String[]{Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS}, ASK);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, @NonNull String[] names, @NonNull int[] res) {
        super.onRequestPermissionsResult(code, names, res);
        if (code != ASK) return;
        if (granted()) done();
        else Toast.makeText(this, "فعّل «الرسائل» من الأذونات ثم ارجع لجسر", Toast.LENGTH_LONG).show();
    }

    private boolean granted() {
        return checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    private void done() {
        Toast.makeText(this, "تم التفعيل ✓", Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    private GradientDrawable cardBg() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF151D2A, 0xFF111824});
        g.setCornerRadius(pad(20));
        g.setStroke(Math.max(1, pad(1)), CARD_LINE);
        return g;
    }

    private TextView txt(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? bold() : regular());
        return t;
    }

    private Typeface regular() { return getResources().getFont(R.font.tajawal); }
    private Typeface bold() { return getResources().getFont(R.font.tajawal_bold); }
    private int pad(float dp) { return (int) (dp * d); }
}
