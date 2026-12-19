package ly.emad.cards;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** تنسيق رد «آخر ثلاث حركات»: صفوف تدخل بحركة، ثم لمعة تمر صفًا صفًا. */
final class TxList {

    static final class Tx {
        String type, amount, desc, date, bal;
        boolean debit;
    }

    /** يحلّل نص الرد المرقّم. يرجع null إذا لم تكن صيغة حركات مرقّمة. */
    static List<Tx> parse(String text) {
        if (text == null) return null;
        // يقسم عند «1)» «2)» ...
        String[] parts = text.split("(?=\\d\\s*\\))"); // يقسم عند «1)» «2)» فقط، لا عند التواريخ
        List<Tx> out = new ArrayList<>();
        for (String p : parts) {
            Matcher tp = Pattern.compile("(خصم|سحب|إضافة|اضافة|ايداع|إيداع)\\s*[:：]?\\s*([0-9][0-9.,]*)").matcher(p);
            if (!tp.find()) continue;
            Tx t = new Tx();
            t.type = tp.group(1);
            t.amount = tp.group(2);
            t.debit = t.type.contains("خصم") || t.type.contains("سحب");
            Matcher dt = Pattern.compile("(?:التاريخ|تاريخ)\\s*[:：]?\\s*([0-9\\-/]+)").matcher(p);
            if (dt.find()) t.date = dt.group(1);
            Matcher bl = Pattern.compile("(?:الرصيد|رصيد)\\s*[:：]?\\s*([0-9][0-9.,]*)").matcher(p);
            if (bl.find()) t.bal = bl.group(1);
            // الوصف: سطر لا يحتوي النوع/التاريخ/الرصيد
            for (String ln : p.split("\\n")) {
                String l = ln.trim();
                if (l.isEmpty()) continue;
                if (l.matches("(?s).*(خصم|سحب|إضافة|اضافة|التاريخ|تاريخ|الرصيد|رصيد|حركات).*")) continue;
                if (l.matches("\\d\\s*\\).*")) l = l.replaceFirst("\\d\\s*\\)\\s*", "");
                if (!l.isEmpty()) { t.desc = l; break; }
            }
            out.add(t);
        }
        return out.size() >= 1 ? out : null;
    }

    static void build(LinearLayout box, List<Tx> txs, Theme th, Typeface font, Typeface bold) {
        build(box, txs, th, font, bold, null);
    }

    static void build(LinearLayout box, List<Tx> txs, Theme th, Typeface font, Typeface bold, Sounds snd) {
        Context c = box.getContext();
        float d = c.getResources().getDisplayMetrics().density;
        box.removeAllViews();
        int debC = 0xFFF0897A, crC = 0xFF5BD39A, muted = 0xFF9FB6D4;
        for (int i = 0; i < txs.size(); i++) {
            Tx t = txs.get(i);
            int accent = t.debit ? debC : crC;
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, (int) (12 * d), 0, (int) (12 * d));
            if (i < txs.size() - 1) {
                View div = new View(c);
                // خط فاصل أسفل الصف يُضاف بعد إضافة الصف
                row.setTag("divider");
            }
            // أيقونة النوع
            TextView ic = new TextView(c);
            ic.setText(t.debit ? "\u2212" : "+");
            ic.setTextColor(accent);
            ic.setTypeface(bold);
            ic.setTextSize(20);
            ic.setGravity(Gravity.CENTER);
            GradientDrawable ib = new GradientDrawable();
            ib.setColor(t.debit ? 0x2EE05646 : 0x2E5BD39A);
            ib.setCornerRadius(12 * d);
            ic.setBackground(ib);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams((int) (38 * d), (int) (38 * d));
            ilp.setMarginEnd((int) (12 * d));
            row.addView(ic, ilp);
            // الوصف والتاريخ
            LinearLayout mid = new LinearLayout(c);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView desc = new TextView(c);
            desc.setText(t.desc != null ? t.desc : t.type);
            desc.setTextColor(Color.WHITE);
            desc.setTypeface(bold);
            desc.setTextSize(14.5f);
            mid.addView(desc);
            if (t.date != null) {
                TextView dt = new TextView(c);
                dt.setText(ltr(t.date));
                dt.setTextColor(muted);
                dt.setTextSize(12);
                mid.addView(dt);
            }
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
            // المبلغ والرصيد
            LinearLayout end = new LinearLayout(c);
            end.setOrientation(LinearLayout.VERTICAL);
            end.setGravity(Gravity.END);
            TextView amt = new TextView(c);
            amt.setText(ltr((t.debit ? "\u2212" : "+") + t.amount));
            amt.setTextColor(accent);
            amt.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            amt.setTextSize(15);
            end.addView(amt);
            if (t.bal != null) {
                TextView bal = new TextView(c);
                bal.setText("\u2066" + c.getString(R.string.tx_bal) + " " + t.bal + "\u2069");
                bal.setTextColor(muted);
                bal.setTextSize(11);
                end.addView(bal);
            }
            row.addView(end);

            box.addView(row);
            if (i < txs.size() - 1) {
                View div = new View(c);
                div.setBackgroundColor(0x14FFFFFF);
                box.addView(div, new LinearLayout.LayoutParams(-1, (int) Math.max(1, d)));
            }
            // دخول
            row.setAlpha(0f);
            row.setTranslationY(14 * d);
            row.animate().alpha(1f).translationY(0).setStartDelay(i * 120L).setDuration(380)
                    .setInterpolator(new DecelerateInterpolator()).start();
            // صوت نقرة عملة عند دخول كل صف
            if (snd != null) row.postDelayed(snd::coin, i * 120L + 150L);
            // لمعة صف صف بعد الدخول
            Shine shine = new Shine(d);
            row.setForeground(shine);
            long shineDelay = txs.size() * 120L + 150L + i * 220L;
            row.postDelayed(shine::play, shineDelay);
            if (snd != null) row.postDelayed(snd::coinShine, shineDelay + 90L);
        }
    }

    private static String ltr(String s) { return "\u2066" + s + "\u2069"; }


    /** لمعة ذهبية تمر على الصف مرة واحدة. */
    static final class Shine extends android.graphics.drawable.Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private float t = -1;
        private android.animation.ValueAnimator anim;

        Shine(float d) { this.d = d; p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)); }

        void play() {
            if (anim != null) anim.cancel();
            anim = android.animation.ValueAnimator.ofFloat(0, 1);
            anim.setDuration(700);
            anim.addUpdateListener(a -> { t = (float) a.getAnimatedValue(); invalidateSelf(); });
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) { t = -1; invalidateSelf(); }
            });
            anim.start();
        }

        @Override public void draw(Canvas c) {
            if (t < 0) return;
            android.graphics.Rect b = getBounds();
            float w = b.width(), band = w * .35f;
            float x = -band + (w + band) * t;
            p.setShader(new LinearGradient(x, 0, x + band, 0,
                    new int[]{0x00FFF5D2, 0x80FFF5D2, 0x00FFF5D2}, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(b.left, b.top, b.right, b.bottom, p);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
}
