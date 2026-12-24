package ly.emad.midad.clip;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ly.emad.midad.core.Prefs;

/** «زر ترجمة عايم يظهر مجرد مايتم نسخ»: right after text is copied anywhere (while مِداد is the keyboard), a small round button
 *  shows near the top of the screen for about 6 s. Tap = translate to {@code translate_to} (ML Kit, source detected) in a small
 *  card with «نسخ» and «سكّر». Needs «الظهور فوق التطبيقات»; without it nothing shows. */
public final class CopyBubble {
    private CopyBubble() { }

    static final long SHOW_MS = 10000;
    static int GOLD = 0xFF0A84FF;
    static final int NAVY = 0xF5101B33, TEXT = 0xFFF3F1EA, SUB = 0xFFB4B9C9;

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static View bubble, card;
    private static Context app;
    private static String ownCopy;          // our own «نسخ» of a translation: no bubble for it
    private static final Runnable HIDE = CopyBubble::removeBubble;

    /** SPEC: called by MidadIME's clipboard listener after every copy (any thread). */
    public static void onCopied(Context c, String text, Prefs.Src src) {
        GOLD = ly.emad.midad.core.Style.accent(src);
        if (c == null || text == null || src == null) return;
        if (!src.b(Prefs.FLOAT_TRANSLATE, false)) return;
        Context ac = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        if (!Settings.canDrawOverlays(ac)) return;
        final String t = text.trim();
        if (t.equals(ownCopy)) { ownCopy = null; return; }
        if (!hasLetter(t)) return;
        final String to = Translate.target(src);
        UI.post(() -> show(ac, t, to));
    }

    static boolean hasLetter(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.isLetter(s.charAt(i))) return true;
        return false;
    }

    static boolean hasArabic(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= 0x0600 && ch <= 0x06FF || ch >= 0x0750 && ch <= 0x077F || ch >= 0xFB50 && ch <= 0xFDFF || ch >= 0xFE70 && ch <= 0xFEFF)
                return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ windows
    private static WindowManager wm() { return app.getSystemService(WindowManager.class); }

    private static WindowManager.LayoutParams lp(int w, int h, boolean outside) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | (outside ? WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH : 0),
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.END;
        return p;
    }

    private static int dp(float v) { return Math.round(v * app.getResources().getDisplayMetrics().density); }

    private static int topInset() {
        int id = app.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? app.getResources().getDimensionPixelSize(id) : dp(24);
    }

    static void show(Context c, String text, String to) {
        app = c;
        removeBubble();
        removeCard();
        TextView b = new TextView(c);
        b.setText("ترجم");
        b.setTextColor(GOLD);
        b.setTextSize(12);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription("ترجمة المنسوخ");
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(NAVY);
        g.setStroke(dp(2), GOLD);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(((0x55 << 24) | (GOLD & 0xFFFFFF))), g, null));
        b.setElevation(dp(6));
        int size = dp(50);
        WindowManager.LayoutParams p = lp(size, size, false);
        p.x = dp(14);
        p.y = topInset() + dp(10);
        b.setOnClickListener(v -> { removeBubble(); showCard(text, to); });
        try { wm().addView(b, p); } catch (Throwable e) { Log.w("Midad", "bubble", e); return; }
        bubble = b;
        b.setAlpha(0f);
        b.setScaleX(0.6f);
        b.setScaleY(0.6f);
        b.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start();
        UI.removeCallbacks(HIDE);
        UI.postDelayed(HIDE, SHOW_MS);
        Log.i("MidadTest", "bubble shown");
    }

    static void removeBubble() {
        UI.removeCallbacks(HIDE);
        if (bubble != null) { try { wm().removeView(bubble); } catch (Throwable ignored) { } bubble = null; }
    }

    static void removeCard() {
        if (card != null) { try { wm().removeView(card); } catch (Throwable ignored) { } card = null; }
    }

    static void showCard(String text, String to) {
        removeCard();
        Context c = app;
        FrameLayout root = new FrameLayout(c) {
            @Override public boolean dispatchTouchEvent(MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_OUTSIDE) { removeCard(); return true; }
                return super.dispatchTouchEvent(e);
            }
        };
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(16), dp(14), dp(16), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(NAVY);
        g.setCornerRadius(dp(20));
        g.setStroke(dp(1), ((0x66 << 24) | (GOLD & 0xFFFFFF)));
        box.setBackground(g);
        box.setElevation(dp(10));

        TextView head = new TextView(c);
        head.setText("الترجمة");
        head.setTextColor(GOLD);
        head.setTextSize(13);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        // 3.1.3: «تلقائي: العربي ← الإنجليزي»; a tap on it shows the languages to translate into instead, for this copy only
        LinearLayout headRow = new LinearLayout(c);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        headRow.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView dir = new TextView(c);
        dir.setTextColor(TEXT);
        dir.setTextSize(12.5f);
        dir.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable dg = new GradientDrawable();
        dg.setCornerRadius(dp(12));
        dg.setColor(0x22FFFFFF);
        dir.setBackground(dg);
        dir.setContentDescription("لغة الترجمة");
        headRow.addView(dir, new LinearLayout.LayoutParams(-2, -2));
        box.addView(headRow, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout pick = new LinearLayout(c);
        pick.setVisibility(View.GONE);
        pick.setPadding(0, dp(6), 0, 0);
        box.addView(pick, new LinearLayout.LayoutParams(-1, -2));

        TextView orig = new TextView(c);
        orig.setText(text.length() > 300 ? text.substring(0, 300) + "…" : text);
        orig.setTextColor(SUB);
        orig.setTextSize(13);
        orig.setMaxLines(3);
        orig.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        orig.setPadding(0, dp(6), 0, 0);
        box.addView(orig);

        TextView out = new TextView(c);
        out.setText("جارٍ الترجمة…");
        out.setTextColor(TEXT);
        out.setTextSize(17);
        out.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        out.setPadding(0, dp(10), 0, dp(6));
        out.setContentDescription("نص الترجمة");
        ScrollView sv = new ScrollView(c);
        sv.addView(out);
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout btns = new LinearLayout(c);
        btns.setGravity(Gravity.END);
        TextView copy = button("نسخ", true);
        TextView close = button("إغلاق", false);
        btns.addView(copy);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
        cl.setMarginStart(dp(8));
        btns.addView(close, cl);
        box.addView(btns, new LinearLayout.LayoutParams(-1, -2));

        final String[] result = {null};
        copy.setEnabled(false);
        copy.setAlpha(0.5f);
        close.setOnClickListener(v -> removeCard());
        copy.setOnClickListener(v -> {
            if (result[0] == null) return;
            ownCopy = result[0].trim();
            try {
                ClipboardManager cm = c.getSystemService(ClipboardManager.class);
                cm.setPrimaryClip(ClipData.newPlainText("ترجمة", result[0]));
            } catch (Throwable ignored) { }
            copy.setText("نُسخ ✓");
            UI.postDelayed(CopyBubble::removeCard, 700);
        });

        int w = Math.min(dm.widthPixels - dp(24), dp(420));
        // the card never grows past half the screen: long translations scroll inside it
        int maxH = dm.heightPixels / 2;
        root.addView(box, new FrameLayout.LayoutParams(w, -2, Gravity.TOP));
        WindowManager.LayoutParams p = lp(w, WindowManager.LayoutParams.WRAP_CONTENT, true);
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        p.y = topInset() + dp(10);
        sv.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (bt - t > maxH * 2 / 3) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) sv.getLayoutParams();
                if (lp.height != maxH * 2 / 3) { lp.height = maxH * 2 / 3; sv.setLayoutParams(lp); }
            }
        });
        try { wm().addView(root, p); } catch (Throwable e) { Log.w("Midad", "card", e); return; }
        card = root;
        box.setAlpha(0f);
        box.setTranslationY(-dp(12));
        box.animate().alpha(1f).translationY(0).setDuration(180).start();

        Translate tr = Translate.get();
        if (tr == null) { out.setText("الترجمة غير متاحة في هذه النسخة"); return; }
        final String[] from = {null};
        final int[] runNo = {0};
        final Runnable[] go = new Runnable[1];
        final String[] want = {to};
        go[0] = () -> {
            final int my = ++runNo[0];
            result[0] = null;
            copy.setEnabled(false);
            copy.setAlpha(0.5f);
            out.setTextColor(TEXT);
            out.setText("جارٍ الترجمة…");
            tr.run(c, text, want[0], new Translate.Cb() {
                @Override public void progress(String line) { if (card == root && my == runNo[0]) out.setText(line); }

                @Override public void langs(String f, String t) {
                    if (card != root || my != runNo[0]) return;
                    from[0] = f;
                    dir.setText(("auto".equals(want[0]) ? "تلقائي: " : "") + Translate.name(f) + " ← " + Translate.name(t) + " ▾");
                    Log.i("MidadTest", "translate " + f + " " + t);
                }

                @Override public void ok(String t) {
                    if (card != root || my != runNo[0]) return;
                    result[0] = t;
                    out.setText(t);
                    copy.setEnabled(true);
                    copy.setAlpha(1f);
                }

                @Override public void err(String msg) {
                    if (card != root || my != runNo[0]) return;
                    out.setText(msg);
                    out.setTextColor(0xFFFF8A80);
                }
            });
        };
        dir.setOnClickListener(v -> {
            if (pick.getVisibility() == View.VISIBLE) { pick.setVisibility(View.GONE); return; }
            pick.removeAllViews();
            for (String code : new String[]{"ar", "en", "fr", "it", "tr"}) {
                if (code.equals(from[0])) continue;
                TextView ch = button(Translate.name(code), false);
                ch.setTextSize(13);
                ch.setPadding(dp(10), dp(5), dp(10), dp(5));
                ch.setContentDescription("ترجم إلى" + Translate.name(code));
                ch.setOnClickListener(x -> { want[0] = code; pick.setVisibility(View.GONE); go[0].run(); });
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
                l.setMarginEnd(dp(6));
                pick.addView(ch, l);
            }
            pick.setVisibility(View.VISIBLE);
        });
        go[0].run();
    }

    private static TextView button(String s, boolean gold) {
        TextView t = new TextView(app);
        t.setText(s);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(gold ? 0xFF101B33 : TEXT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(18), dp(8), dp(18), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        g.setColor(gold ? GOLD : 0x22FFFFFF);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), g, null));
        t.setContentDescription(s);
        return t;
    }
}
