package ly.emad.rasaili;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/**
 * ورقة «رفض مع رسالة»: تطلع من الزر اللي فوق المكالمة، حتى والجوال مقفول (من غير ما تفتح القفل).
 * تختار رد جاهز أو تكتب رد، فيرفض التطبيق المكالمة ويبعت الرد بتقرير تسليم.
 */
public class CallReplyActivity extends Activity {
    private static WeakReference<CallReplyActivity> current = new WeakReference<>(null);
    private String number;
    private int sub;

    static void closeAll() {
        CallReplyActivity a = current.get();
        if (a != null && !a.isFinishing()) a.finish();
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        current = new WeakReference<>(this);
        number = getIntent().getStringExtra("number");
        sub = getIntent().getIntExtra("sub", -1);
        if (number == null) { finish(); return; }
        Ui.init(this);

        Window w = getWindow();
        // أشرطة النظام تقعد ظاهرة: شاشة المكالمة تحتنا تخبيها، ولو ورثنا هذا يطلع تنبيه «عرض بملء الشاشة»
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(true);
            try { w.getInsetsController().show(android.view.WindowInsets.Type.systemBars()); } catch (Exception ignored) { }
        }
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable sky = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF22384C, 0xFF121B25, 0xFF0B1016});
        root.setBackground(sky);
        root.setOnClickListener(v -> finish());

        // فوق: مين يتصل (شاشة المكالمة تحتنا)
        LinearLayout caller = Ui.col(this);
        caller.setGravity(Gravity.CENTER_HORIZONTAL);
        caller.setPadding(0, Ui.dp(this, 64), 0, 0);
        String who0 = Contacts.display(this, number);
        TextView ring = Ui.text(this, "مكالمة واردة · ترن الآن", 14, 0xFFB9C6D3, false);
        ring.setGravity(Gravity.CENTER);
        caller.addView(ring, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView av = Ui.text(this, who0.isEmpty() ? "؟" : who0.substring(0, 1), 34, Color.WHITE, true);
        av.setGravity(Gravity.CENTER);
        av.setBackground(Ui.oval(0xFF1AAB93));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(Ui.dp(this, 80), Ui.dp(this, 80));
        al.topMargin = Ui.dp(this, 18);
        al.bottomMargin = Ui.dp(this, 14);
        caller.addView(av, al);
        TextView nm = Ui.text(this, who0, 26, Color.WHITE, true);
        nm.setGravity(Gravity.CENTER);
        caller.addView(nm);
        if (!who0.equals(number)) {
            TextView nb = Ui.text(this, number, 15, 0xFFCFD8E2, false);
            nb.setTextDirection(View.TEXT_DIRECTION_LTR);
            nb.setGravity(Gravity.CENTER);
            caller.addView(nb, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        root.addView(caller, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP));

        LinearLayout sheet = Ui.col(this);
        sheet.setClickable(true);
        int r = Ui.dp(this, 26);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.CARD);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(bg);
        sheet.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 18));

        View handle = new View(this);
        handle.setBackground(Ui.round(Ui.TOGGLE_OFF, Ui.dp(this, 3)));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 5));
        hl.gravity = Gravity.CENTER_HORIZONTAL;
        hl.bottomMargin = Ui.dp(this, 12);
        sheet.addView(handle, hl);

        TextView title = Ui.text(this, "رفض مع رسالة", 21, Ui.TEXT, true);
        title.setGravity(Gravity.START);
        sheet.addView(title);
        String who = Contacts.display(this, number);
        String line = sub >= 0 ? Sims.name(this, sub) : null;
        TextView to = Ui.text(this, "إلى " + who + (line != null && !line.isEmpty() ? " · من خط " + line : ""), 14, Ui.SUB, false);
        to.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 12));
        sheet.addView(to);

        LinearLayout list = Ui.col(this);
        LinearLayout card = Ui.col(this);
        card.setBackground(Ui.round(Ui.dark ? 0xFF242426 : 0xFFF2F1F4, Ui.dp(this, 20)));
        boolean first = true;
        for (String reply : CallReply.replies(this)) {
            if (!first) card.addView(Ui.divider(this));
            first = false;
            TextView t = Ui.text(this, reply, 16, Ui.TEXT, false);
            t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            t.setMinHeight(Ui.dp(this, 54));
            t.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12));
            t.setContentDescription("الرد: " + reply);
            Ui.ripple(t, true);
            t.setOnClickListener(v -> send(reply));
            card.addView(t);
        }
        list.addView(card);

        LinearLayout own = Ui.row(this);
        own.setBackground(Ui.round(Ui.dark ? 0xFF242426 : 0xFFF2F1F4, Ui.dp(this, 26)));
        own.setPadding(Ui.dp(this, 16), Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2));
        EditText input = new EditText(this);
        input.setHint("اكتب رداً…");
        input.setHintTextColor(Ui.SUB);
        input.setTextColor(Ui.TEXT);
        input.setTextSize(16);
        input.setBackground(null);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMaxLines(3);
        input.setContentDescription("اكتب رداً");
        own.addView(input, Ui.lpw(1));
        Icons go = new Icons(this, Icons.SEND, Color.WHITE);
        go.setBackground(Ui.oval(0xFF1AAB93));
        go.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        go.setContentDescription("إرسال الرد");
        go.setOnClickListener(v -> {
            String s = input.getText().toString().trim();
            if (!s.isEmpty()) send(s);
        });
        own.addView(go, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        LinearLayout.LayoutParams ol = Ui.lp(Ui.MATCH, Ui.WRAP);
        ol.topMargin = Ui.dp(this, 12);
        list.addView(own, ol);

        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        sheet.addView(sv, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));

        TextView note = Ui.text(this, "تُرفض المكالمة ويُرسل الرد من رسائلي مع طلب تقرير تسليم", 12.5f, Ui.SUB, false);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 6));
        sheet.addView(note);

        TextView cancel = Ui.text(this, "إلغاء", 16, Ui.TEXT, true);
        cancel.setGravity(Gravity.CENTER);
        cancel.setMinHeight(Ui.dp(this, 48));
        Ui.ripple(cancel, true);
        cancel.setOnClickListener(v -> finish());
        sheet.addView(cancel, Ui.lp(Ui.MATCH, Ui.WRAP));

        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM);
        int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.82f);
        sheet.setMinimumHeight(0);
        root.addView(sheet, sl);
        sheet.post(() -> {
            if (sheet.getHeight() > maxH) { sl.height = maxH; sheet.setLayoutParams(sl); }
        });
        setContentView(root);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            root.post(() -> { try { w.getInsetsController().show(android.view.WindowInsets.Type.systemBars()); } catch (Exception ignored) { } });
        }
    }

    private boolean sent;

    private void send(String text) {
        sent = true;
        CallReply.rejectAndReply(this, number, sub, text);
        finish();
    }

    @Override protected void onDestroy() {
        if (current.get() == this) current = new WeakReference<>(null);
        if (!sent) CallReply.sheetClosed(this);
        super.onDestroy();
    }
}
