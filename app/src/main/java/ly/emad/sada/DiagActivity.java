package ly.emad.sada;

import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

/** شاشة محلّل الأخطاء: تعرض سجل أحداث التسجيل وتتيح مشاركته. */
public class DiagActivity extends AppCompatActivity {

    private TextView log;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ContextCompat.getColor(this, R.color.bg));
        int p = dp(20);
        root.setPadding(p, p, p, p);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView title = new TextView(this);
        title.setText("محلّل الأخطاء");
        title.setTextColor(ContextCompat.getColor(this, R.color.gold));
        title.setTextSize(24);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText("سجّل مكالمة ثم ارجع هنا. «أعلى_صوت» قريب من صفر = المايك مكتوم أثناء المكالمة.");
        hint.setTextColor(ContextCompat.getColor(this, R.color.sub));
        hint.setTextSize(12);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = dp(4); hlp.bottomMargin = dp(10);
        hint.setLayoutParams(hlp);
        root.addView(hint);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        log = new TextView(this);
        log.setTextColor(ContextCompat.getColor(this, R.color.ink));
        log.setTextSize(13);
        log.setTextDirection(View.TEXT_DIRECTION_LTR);
        log.setPadding(dp(12), dp(12), dp(12), dp(12));
        log.setBackgroundResource(R.drawable.bg_card);
        sv.addView(log);
        root.addView(sv);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = dp(12);
        row.setLayoutParams(rlp);

        Button refresh = btn("تحديث", R.color.card, R.color.gold);
        refresh.setOnClickListener(v -> load());
        Button share = btn("مشاركة السجل", R.color.gold, R.color.bg);
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(0, -2, 1f);
        sp2.leftMargin = dp(8); sp2.rightMargin = dp(8);
        share.setLayoutParams(sp2);
        share.setOnClickListener(v -> share());
        Button clear = btn("مسح", R.color.card, R.color.red);
        clear.setOnClickListener(v -> { Diag.clear(this); load(); });

        row.addView(refresh);
        row.addView(share);
        row.addView(clear);
        root.addView(row);

        final Button probe = btn("فحص native (اضغط أثناء مكالمة)", R.color.gold, R.color.bg);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = dp(10);
        probe.setLayoutParams(plp);
        probe.setOnClickListener(v -> {
            probe.setEnabled(false);
            probe.setText("جارٍ الفحص... أبقِ المكالمة قائمة");
            new Thread(() -> {
                String r;
                try { r = NativeProbe.runDuringCall(this); }
                catch (Throwable t) { r = "فشل الفحص: " + t; }
                final String out = r;
                Diag.log(this, "NATIVE", "\n" + out);
                runOnUiThread(() -> {
                    probe.setEnabled(true);
                    probe.setText("فحص native (اضغط أثناء مكالمة)");
                    load();
                });
            }).start();
        });
        root.addView(probe);

        setContentView(root);
        load();
    }

    private void load() { log.setText(Diag.read(this)); }

    private void share() {
        Intent it = new Intent(Intent.ACTION_SEND);
        it.setType("text/plain");
        it.putExtra(Intent.EXTRA_TEXT, Diag.read(this));
        startActivity(Intent.createChooser(it, "مشاركة سجل التشخيص"));
    }

    private Button btn(String text, int bg, int fg) {
        Button bt = new Button(this);
        bt.setText(text);
        bt.setTextColor(ContextCompat.getColor(this, fg));
        bt.setBackgroundTintList(ContextCompat.getColorStateList(this, bg));
        return bt;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
