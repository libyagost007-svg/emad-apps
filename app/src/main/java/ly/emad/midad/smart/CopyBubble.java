package ly.emad.midad.smart;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ly.emad.midad.core.Prefs;

/** «زر عائم للترجمة عند النسخ»: after text in another language is copied, a small round button sits on the screen's edge for a
 *  few seconds; tapping it shows the translation in a card over the app (copy / close). Needs «الظهور فوق التطبيقات».
 *  Works while مِداد is the phone's keyboard (the keyboard service hears clipboard changes). Our own drawing. */
public final class CopyBubble {
    private CopyBubble() { }

    private static final long SHOW_MS = 5000;
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static View bubble, card;
    private static Runnable hideBubble;

    /** Called (any thread) when text was copied. */
    public static void onCopied(Context c, String text) {
        if (c == null || text == null) return;
        Context ac = c.getApplicationContext();
        if (!Prefs.b(ac, "copy_bubble", false) || !Settings.canDrawOverlays(ac)) return;
        String t = text.trim();
        if (t.length() < 2 || t.length() > 3000 || !foreign(ac, t)) return;
        UI.post(() -> show(ac, t));
    }

    /** Text "in a language other than yours": letters, and none of them in the language we translate into. */
    static boolean foreign(Context c, String t) {
        if (t.matches("(?s)\\s*(https?://|www\\.)\\S+\\s*") || t.matches("\\S+@\\S+\\.\\S+")) return false;
        int letters = 0, arabic = 0;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (Character.isLetter(ch)) { letters++; if (ch >= 0x0600 && ch <= 0x06FF || ch >= 0xFB50 && ch <= 0xFEFF) arabic++; }
        }
        if (letters < 2) return false;
        String mine = myLang(c);
        boolean mostlyArabic = arabic * 2 >= letters;
        return "ar".equals(mine) ? !mostlyArabic : mostlyArabic;
    }

    /** The user's language: Arabic unless the translation target says otherwise. */
    static String myLang(Context c) {
        String to = Prefs.s(c, "tr_to", "en");
        String from = Prefs.s(c, "tr_from", "auto");
        if ("ar".equals(to) || "ar".equals(from) || "auto".equals(from)) return "ar";
        return from;
    }

    static WindowManager wm(Context c) { return c.getSystemService(WindowManager.class); }

    static WindowManager.LayoutParams lp(int w, int h, boolean focusOutside) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | (focusOutside ? WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH : 0)
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        return p;
    }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static void show(Context c, String text) {
        removeBubble(c);
        removeCard(c);
        TextView b = new TextView(c);
        b.setText("文A");
        b.setTextColor(Color.WHITE);
        b.setTextSize(13);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription("ترجمة المنسوخ");
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF3B5BDB, 0xFF0E2EA5});
        g.setShape(GradientDrawable.OVAL);
        g.setStroke(dp(c, 2), 0x55FFFFFF);
        b.setBackground(g);
        b.setElevation(dp(c, 6));
        int size = dp(c, 46);
        WindowManager.LayoutParams p = lp(size, size, false);
        p.gravity = Gravity.END | Gravity.TOP;
        p.x = dp(c, 6);
        p.y = c.getResources().getDisplayMetrics().heightPixels * 2 / 5;
        b.setOnClickListener(v -> { removeBubble(c); showCard(c, text); });
        try { wm(c).addView(b, p); } catch (Exception e) { return; }
        bubble = b;
        b.setAlpha(0f);
        b.setScaleX(0.6f);
        b.setScaleY(0.6f);
        b.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start();
        hideBubble = () -> removeBubble(c);
        UI.postDelayed(hideBubble, SHOW_MS);
    }

    static void removeBubble(Context c) {
        if (hideBubble != null) UI.removeCallbacks(hideBubble);
        hideBubble = null;
        if (bubble != null) { try { wm(c).removeView(bubble); } catch (Exception ignored) { } bubble = null; }
    }

    static void removeCard(Context c) {
        if (card != null) { try { wm(c).removeView(card); } catch (Exception ignored) { } card = null; }
    }

    static void showCard(Context c, String text) {
        removeCard(c);
        boolean night = (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int bg = night ? 0xF2181A22 : 0xF7FFFFFF, fg = night ? 0xFFF1F1F4 : 0xFF15161A, sub = night ? 0xFFA5AAC4 : 0xFF5D6170, acc = 0xFF3B5BDB;
        FrameLayout root = new FrameLayout(c) {
            @Override public boolean dispatchTouchEvent(MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_OUTSIDE) { removeCard(c); return true; }
                return super.dispatchTouchEvent(e);
            }
        };
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pd = dp(c, 16);
        box.setPadding(pd, pd, pd, dp(c, 8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(c, 22));
        g.setStroke(1, night ? 0x22FFFFFF : 0x22000000);
        box.setBackground(g);
        box.setElevation(dp(c, 10));
        TextView orig = new TextView(c);
        orig.setText(text.length() > 300 ? text.substring(0, 300) + "…" : text);
        orig.setTextColor(sub);
        orig.setTextSize(13);
        orig.setMaxLines(4);
        orig.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        box.addView(orig);
        TextView out = new TextView(c);
        out.setText("جارٍ الترجمة…");
        out.setTextColor(fg);
        out.setTextSize(17);
        out.setTextIsSelectable(false);
        out.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        out.setPadding(0, dp(c, 10), 0, dp(c, 6));
        ScrollView sv = new ScrollView(c);
        sv.addView(out);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout btns = new LinearLayout(c);
        btns.setGravity(Gravity.END);
        TextView copy = button(c, "نسخ", acc);
        TextView close = button(c, "إغلاق", sub);
        btns.addView(copy);
        btns.addView(close);
        box.addView(btns);
        close.setOnClickListener(v -> removeCard(c));
        final String[] result = {null};
        copy.setOnClickListener(v -> {
            if (result[0] == null) return;
            SmartBus.copy(c, "ترجمة", result[0], false);
            android.widget.Toast.makeText(c, "نُسخت الترجمة", android.widget.Toast.LENGTH_SHORT).show();
            removeCard(c);
        });
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int w = Math.min(dm.widthPixels - dp(c, 32), dp(c, 420));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(w, -2, Gravity.CENTER);
        root.addView(box, bl);
        box.setMinimumHeight(dp(c, 120));
        WindowManager.LayoutParams p = lp(w, WindowManager.LayoutParams.WRAP_CONTENT, true);
        p.gravity = Gravity.CENTER;
        p.y = -dm.heightPixels / 8;
        try { wm(c).addView(root, p); } catch (Exception e) { return; }
        card = root;
        box.setAlpha(0f);
        box.setTranslationY(dp(c, 16));
        box.animate().alpha(1f).translationY(0).setDuration(200).start();
        String target = "ar".equals(myLang(c)) ? "ar" : myLang(c);
        if (PanelUi.hasArabic(text) && "ar".equals(target)) target = Prefs.s(c, "tr_to", "en");
        Translator.translate(c, text, "auto", target, false, false, new Translator.Done() {
            @Override public void ok(String t, String engine, String detected, String note) { result[0] = t; out.setText(t); }
            @Override public void err(String msg) { out.setText(msg == null ? "تعذّرت الترجمة" : msg); out.setTextColor(0xFFE5484D); }
        });
    }

    static TextView button(Context c, String s, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(15);
        t.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        return t;
    }
}
