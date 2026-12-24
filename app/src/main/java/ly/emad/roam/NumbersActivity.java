package ly.emad.roam;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** «أرقامي»: كل الخطوط بأرقامها، نسخ رقم واحد أو كل الأرقام دفعة وحدة. */
public class NumbersActivity extends Activity {
    private LinearLayout body;
    private TextView copyAll;
    private String editing;
    static volatile String lastCopied; // للاختبارات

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
        top.addView(new MainActivity.GoldTitle(this, "أرقامي"), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(top);
        TextView sub = Ui.text(this, "أرقام كل خطوطك في مكان واحد", 14, Ui.reg, Ui.MUTED);
        sub.setPadding(dp(6), dp(6), dp(6), dp(16));
        col.addView(sub);

        copyAll = Ui.text(this, "", 15, Ui.bold, Ui.INK);
        copyAll.setGravity(Gravity.CENTER);
        copyAll.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 18, GradientDrawable.Orientation.LEFT_RIGHT));
        MainActivity.press(copyAll);
        copyAll.setOnClickListener(v -> copyAll());
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, dp(54));
        cl.bottomMargin = dp(16);
        col.addView(copyAll, cl);

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        col.addView(body);

        TextView note = Ui.text(this, "يوفّر أندرويد الرقم فقط إذا كان مسجّلًا على الشريحة نفسها، وكثير من الشرائح بلا رقم مسجّل. أضف رقم الخط الذي لا يظهر رقمه مرة واحدة ليُحفظ.", 12, Ui.reg, 0xFF5D6A87);
        note.setPadding(dp(6), dp(16), dp(6), 0);
        col.addView(note);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    void render() {
        List<Lines.Line> ls = Lines.load(this);
        int n = Numbers.count(this, ls);
        copyAll.setText("⧉  نسخ كل الأرقام (" + n + ")");
        copyAll.setAlpha(n == 0 ? 0.5f : 1f);
        body.removeAllViews();
        for (Lines.Line l : ls) body.addView(row(l));
        if (ls.isEmpty()) {
            TextView e = Ui.text(this, "لا توجد خطوط بعد. افتح «بطاقاتي» واضغط تحديث القائمة.", 14, Ui.reg, Ui.MUTED);
            e.setPadding(dp(6), dp(20), dp(6), dp(20));
            body.addView(e);
        }
    }

    private View row(Lines.Line l) {
        Numbers.Num num = Numbers.of(this, l);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = Ui.grad(this, 0x14FFFFFF, 0x06FFFFFF, 18, GradientDrawable.Orientation.RIGHT_LEFT);
        bg.setStroke(dp(1), l.on() ? 0x55C79A3E : 0x332B3550);
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);

        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(new MainActivity.SimIcon(this, false, l.on()), new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(12), 0, dp(8), 0);
        t.addView(Ui.text(this, l.name + (l.esim ? "  · eSIM" : ""), 15, Ui.bold, Ui.TEXT));
        TextView nv;
        if (num.has()) {
            nv = Ui.text(this, num.number, 17, Ui.bold, Ui.GOLD1);
            nv.setTextDirection(View.TEXT_DIRECTION_LTR);
            nv.setTag("num:" + l.name);
        } else nv = Ui.text(this, num.why, 12, Ui.reg, Ui.MUTED);
        nv.setPadding(0, dp(3), 0, 0);
        t.addView(nv);
        if (num.has()) {
            TextView src = Ui.text(this, num.why, 11, Ui.reg, 0xFF5D6A87);
            t.addView(src);
        }
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (num.has()) {
            TextView cp = smallBtn("نسخ", true);
            cp.setOnClickListener(v -> copyOne(l.name, num.number));
            r.addView(cp);
        }
        TextView ed = smallBtn(num.has() ? "تعديل" : "أضف", !num.has());
        ed.setOnClickListener(v -> { editing = l.name.equals(editing) ? null : l.name; render(); });
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(-2, -2);
        el.setMarginStart(dp(6));
        r.addView(ed, el);
        card.addView(r);

        if (l.name.equals(editing)) card.addView(editor(l, num));
        return card;
    }

    private View editor(Lines.Line l, Numbers.Num num) {
        LinearLayout e = new LinearLayout(this);
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setPadding(0, dp(10), 0, 0);
        EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_PHONE);
        in.setTextColor(Ui.TEXT);
        in.setHintTextColor(0xFF5D6A87);
        in.setHint("09XXXXXXXX");
        in.setTextDirection(View.TEXT_DIRECTION_LTR);
        in.setText(Numbers.manual(this, l.name).isEmpty() ? (num.source == Numbers.NAME ? "" : num.number) : Numbers.manual(this, l.name));
        in.setBackground(Ui.round(this, 0x14FFFFFF, 0x44C79A3E, 1, 14));
        in.setPadding(dp(12), dp(8), dp(12), dp(8));
        in.setTag("edit:" + l.name);
        e.addView(in, new LinearLayout.LayoutParams(0, dp(46), 1));
        TextView save = smallBtn("حفظ", true);
        save.setTag("save:" + l.name);
        save.setOnClickListener(v -> save(l.name, in.getText().toString()));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.setMarginStart(dp(8));
        e.addView(save, sl);
        return e;
    }

    void save(String line, String number) {
        Numbers.setManual(this, line, number);
        editing = null;
        Ui.buzz(this, false);
        render();
    }

    private TextView smallBtn(String s, boolean primary) {
        TextView t = Ui.text(this, s, 13, Ui.bold, primary ? Ui.INK : 0xFFCDBB92);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        if (primary) t.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 14, GradientDrawable.Orientation.LEFT_RIGHT));
        else t.setBackground(Ui.round(this, 0x0DFFFFFF, 0x33FFFFFF, 1, 14));
        MainActivity.press(t);
        return t;
    }

    private void copyOne(String name, String number) {
        clip(number);
        Toast.makeText(this, "نُسخ رقم " + name, Toast.LENGTH_SHORT).show();
    }

    void copyAll() {
        String all = Numbers.allText(this, Lines.load(this));
        if (all.isEmpty()) { Toast.makeText(this, "لا توجد أرقام معروفة بعد — أضفها من «أضف»", Toast.LENGTH_SHORT).show(); return; }
        clip(all);
        Toast.makeText(this, "نُسخت كل الأرقام", Toast.LENGTH_SHORT).show();
    }

    private void clip(String s) {
        lastCopied = s;
        Ui.buzz(this, false);
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("أرقامي", s));
    }
}
