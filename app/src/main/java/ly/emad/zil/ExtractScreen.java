package ly.emad.zil;

import android.app.Activity;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * نافذة صغيرة تطلع الأرقام من أي نص: من قائمة التحديد («استخراج الرقم») في أي تطبيق،
 * من «مشاركة»، أو من الحافظة عبر زر الإعدادات السريعة.
 */
public class ExtractScreen extends Activity {
    LinearLayout box;
    boolean fromClip, done;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Ui.init(this);
        Prefs.apply(this);
        LinearLayout root = Ui.col(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 16));
        root.setBackground(Ui.round(this, Ui.BG, Ui.LINE, 24));
        root.addView(Ui.text(this, "الأرقام في النص", 18, Ui.bold, Ui.GOLD_HI));
        ScrollView sc = new ScrollView(this);
        box = Ui.col(this);
        box.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        sc.addView(box);
        root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView close = Ui.button(this, "إغلاق", Ui.FIELD, Ui.TEXT, Ui.LINE);
        close.setOnClickListener(v -> finish());
        root.addView(close, Ui.lp(-1, -2));
        setContentView(root);
        getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92),
                (int) (getResources().getDisplayMetrics().heightPixels * 0.6));
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        Intent i = getIntent();
        CharSequence text = null;
        if (Intent.ACTION_PROCESS_TEXT.equals(i.getAction())) text = i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        else if (Intent.ACTION_SEND.equals(i.getAction())) text = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        else if (i.hasExtra("text")) text = i.getCharSequenceExtra("text");
        else fromClip = true;
        if (text != null) show(text);
    }

    /** الحافظة تنقرى بس والنافذة ظاهرة قدامك (قانون أندرويد 10+). */
    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has && fromClip && !done) {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            CharSequence t = null;
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0)
                t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            show(t == null ? "" : t);
        }
    }

    void show(CharSequence text) {
        done = true;
        box.removeAllViews();
        List<Extract.Hit> hits = Extract.find(text);
        if (hits.isEmpty()) {
            TextView e = Ui.text(this, text.length() == 0 ? "الحافظة فارغة. انسخ نصًا فيه رقم ثم جرّب." : "لم يُعثر على رقم هاتف أو حساب في النص.", 15, Ui.reg, Ui.MUTED);
            e.setGravity(Gravity.CENTER);
            box.addView(e);
            return;
        }
        for (Extract.Hit h : hits) box.addView(Chat.hitRow(this, h), Ui.margins(this, -1, -2, 0, 0, 0, 8));
        if (hits.size() > 1) {
            TextView all = Ui.button(this, "نسخ الكل", Ui.GOLD, Ui.INK, 0);
            all.setOnClickListener(v -> Ui.copy(this, "أرقام", Extract.joinAll(hits)));
            box.addView(all, Ui.margins(this, -1, -2, 0, 4, 0, 0));
        }
    }
}
