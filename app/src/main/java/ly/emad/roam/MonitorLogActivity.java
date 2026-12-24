package ly.emad.roam;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** سجل الانقطاعات كامل (تبويب «المراقبة» يعرض آخر 4 بس عشان يقعد في الشاشة بدون سكرول). */
public class MonitorLogActivity extends Activity {
    private LinearLayout list;

    private int dp(float v) { return Ui.dpi(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(new MainActivity.BgView(this));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(24), dp(16), dp(40));
        sv.addView(col);
        root.addView(sv);
        setContentView(root);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView backBtn = Ui.text(this, "›", 30, Ui.bold, Ui.GOLD2);
        backBtn.setPadding(dp(6), 0, dp(12), dp(4));
        backBtn.setOnClickListener(v -> finish());
        top.addView(backBtn);
        top.addView(new MainActivity.GoldTitle(this, "سجل الانقطاعات"), new LinearLayout.LayoutParams(0, -2, 1));
        TextView clr = Ui.text(this, "مسح", 14, Ui.med, Ui.GOLD2);
        clr.setPadding(dp(10), dp(4), dp(10), dp(4));
        clr.setOnClickListener(v -> { Ui.buzz(this, false); MonitorStore.clear(this); build(); });
        top.addView(clr);
        col.addView(top);
        TextView sub = Ui.text(this, "كل مرة انقطعت فيها التغطية ثم عادت", 14, Ui.reg, Ui.MUTED);
        sub.setPadding(dp(6), dp(6), dp(6), dp(14));
        col.addView(sub);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);
        build();
    }

    private void build() {
        list.removeAllViews();
        List<MonitorStore.Event> log = MonitorStore.log(this);
        if (log.isEmpty()) {
            TextView e = Ui.text(this, "لا انقطاعات مسجّلة", 14, Ui.reg, Ui.MUTED);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, dp(24), 0, dp(24));
            e.setBackground(Ui.round(this, 0x0AFFFFFF, 0x12FFFFFF, 1, 20));
            list.addView(e);
            return;
        }
        for (MonitorStore.Event e : log) list.addView(row(e));
    }

    private View row(MonitorStore.Event e) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), dp(10), dp(12), dp(10));
        r.setBackground(Ui.round(this, 0x14000000, 0, 0, 12));
        View bar = new View(this);
        GradientDrawable b = new GradientDrawable(); b.setColor(e.loss ? Ui.RED1 : Ui.GREEN); b.setCornerRadius(dp(2));
        bar.setBackground(b);
        r.addView(bar, new LinearLayout.LayoutParams(dp(3), dp(30)));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(10), 0, 0, 0);
        tx.addView(Ui.text(this, (e.loss ? "⬇ انقطعت التغطية" : "⬆ عادت التغطية") + " · " + e.line, 13, Ui.med, e.loss ? 0xFFFFB3BD : Ui.GREEN));
        String when = android.text.format.DateFormat.format("d MMM h:mm a", e.at).toString() + (e.loss ? "" : " · بعد " + dur(e.durSec));
        tx.addView(Ui.text(this, when, 11, Ui.reg, Ui.MUTED));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(6);
        r.setLayoutParams(lp);
        return r;
    }

    private static String dur(long sec) {
        if (sec < 60) return sec + " ثانية";
        long m = sec / 60, s = sec % 60;
        return s == 0 ? m + " دقيقة" : m + ":" + String.format(java.util.Locale.US, "%02d", s) + " دقيقة";
    }
}
