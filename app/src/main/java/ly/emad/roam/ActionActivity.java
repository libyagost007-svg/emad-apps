package ly.emad.roam;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** يستقبل ضغطة الزر/الاختصار ويسلّمها لخدمة الحارس. يطلب تأكيدًا إن كان الزر مضبوطًا على ذلك. */
public class ActionActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        overridePendingTransition(0, 0);
        Intent i = getIntent();
        String target = i.getStringExtra("target");
        int op = i.getIntExtra("op", GuardService.TOGGLE);
        if (op == GuardService.SET_NET) {        // من إشعار «تغيّر نوع الشبكة»
            String mode = i.getStringExtra("mode");
            if (target != null && mode != null) goNet(target, mode); else finish();
            return;
        }
        if (target == null) target = Lines.target(this);
        if (target == null) {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish(); return;
        }
        if (i.getBooleanExtra("confirm", false)) {
            askThen(target, op);
        } else {
            go(target, op);   // go() ينهي النشاط بنفسه بعد ظهور الغطاء
        }
    }

    private void go(String target, int op) {
        GuardService g = GuardService.self;
        if (g == null || !GuardService.enabled(this)) {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        g.run(target, op, null, true);          // الغطاء يظهر أولًا
        final android.content.Context c = this;
        new android.os.Handler(getMainLooper()).postDelayed(() -> { GuardService.openSettingsFrom(c); finish(); }, 50); // الغطاء معتم من أول إطار، فلا داعي لانتظار أطول
    }

    /** يرجّع نوع الشبكة المثبّت، تحت الغطاء زي أي ضغطة في حارس. */
    private void goNet(String target, String mode) {
        GuardService g = GuardService.self;
        if (g == null || !GuardService.enabled(this)) {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        g.select(target, GuardService.SET_NET, "MODE_" + mode, null, true);
        final android.content.Context c = this;
        new android.os.Handler(getMainLooper()).postDelayed(() -> { GuardService.openSettingsFrom(c, GuardService.SET_NET); finish(); }, 50);
    }

    /** نافذة تأكيد صغيرة بأسلوب التطبيق. */
    private void askThen(String target, int op) {
        Ui.init(this);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        getWindow().setDimAmount(0.6f);

        Lines.Line l = Lines.find(this, target);
        boolean willLock = l == null || l.on();
        int dp = (int) (getResources().getDisplayMetrics().density);

        FrameLayout root = new FrameLayout(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(24 * dp, 22 * dp, 24 * dp, 18 * dp);
        card.setBackground(Ui.grad(this, 0xFF1B1A22, 0xFF0D0E14, 26, android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM));
        TextView t = Ui.text(this, (willLock ? "قفل " : "تفعيل ") + target + "؟", 19, Ui.bold, Ui.GOLD1);
        t.setGravity(Gravity.CENTER);
        card.addView(t);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, 18 * dp, 0, 0);
        TextView yes = btn(willLock ? "قفل" : "تفعيل", true);
        yes.setOnClickListener(v -> go(target, op));
        TextView no = btn("إلغاء", false);
        no.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 46 * dp, 1);
        lp.setMargins(4 * dp, 0, 4 * dp, 0);
        row.addView(yes, lp);
        row.addView(no, new LinearLayout.LayoutParams(0, 46 * dp, 1) {{ setMargins(4 * dp, 0, 4 * dp, 0); }});
        card.addView(row);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        cl.setMargins(30 * dp, 0, 30 * dp, 0);
        root.addView(card, cl);
        setContentView(root);
    }

    private TextView btn(String s, boolean primary) {
        TextView t = Ui.text(this, s, 15, Ui.bold, primary ? Ui.INK : 0xFFCDBB92);
        t.setGravity(Gravity.CENTER);
        if (primary) t.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 16, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT));
        else t.setBackground(Ui.round(this, 0x0DFFFFFF, 0x33FFFFFF, 1, 16));
        MainActivity.press(t);
        return t;
    }
}
