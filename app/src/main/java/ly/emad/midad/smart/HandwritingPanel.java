package ly.emad.midad.smart;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Handwriting pad: strokes → ML Kit Digital Ink → candidates; tap a candidate to type it. */
public class HandwritingPanel extends FrameLayout {
    final Host h;
    final KTheme t;
    final Context c;
    String tag;
    LinearLayout cands;
    InkView ink;
    TextView langChip;
    FrameLayout overlay;
    final List<List<float[]>> strokes = new ArrayList<>();
    List<String> current = new ArrayList<>();
    int seq;
    final Runnable recognize = this::recognize;
    /** Stroke times are kept relative to this so they fit a float. */
    final long t0 = System.currentTimeMillis();

    public HandwritingPanel(Host h) {
        super(h.ctx());
        this.h = h;
        this.c = h.ctx();
        this.t = h.theme();
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        tag = tagFor(Prefs.s(c, "hw_lang", h.lang() == null ? "ar" : h.lang()));
        build();
        checkModel();
    }

    static String tagFor(String lang) { return lang != null && lang.startsWith("en") ? "en-US" : "ar"; }

    void build() {
        LinearLayout col = PanelUi.col(c);
        col.setPadding(PanelUi.dp(c, 8), PanelUi.dp(c, 4), PanelUi.dp(c, 8), PanelUi.dp(c, 6));
        cands = PanelUi.row(c);
        col.addView(PanelUi.hscroll(c, cands), PanelUi.lp(-1, PanelUi.dp(c, 42)));
        ink = new InkView(c);
        ink.setBackground(PanelUi.round(c, PanelUi.a(t.key, 0.85f), 16));
        col.addView(ink, PanelUi.margins(new LinearLayout.LayoutParams(-1, 0, 1), c, 0, 4, 0, 6));
        LinearLayout bottom = PanelUi.row(c);
        int s = PanelUi.dp(c, 42);
        bottom.addView(PanelUi.iconButton(c, t, "keyboard", false, v -> h.closePanel()), PanelUi.lp(s, s));
        langChip = PanelUi.chip(c, t, tag.equals("ar") ? "العربية" : "English", false, v -> {
            tag = tag.equals("ar") ? "en-US" : "ar";
            Prefs.put(c, "hw_lang", tag.equals("ar") ? "ar" : "en");
            langChip.setText(tag.equals("ar") ? "العربية" : "English");
            clear();
            checkModel();
        });
        bottom.addView(langChip, PanelUi.margins(PanelUi.lp(-2, -2), c, 6, 0, 6, 0));
        bottom.addView(PanelUi.button(c, t, "مسافة", false, v -> { if (!current.isEmpty()) pick(current.get(0)); h.commit(" "); }), PanelUi.lpw(1));
        bottom.addView(PanelUi.iconButton(c, t, "close", false, v -> clear()), PanelUi.margins(PanelUi.lp(s, s), c, 6, 0, 6, 0));
        bottom.addView(PanelUi.iconButton(c, t, "undo", false, v -> { if (!strokes.isEmpty()) { strokes.remove(strokes.size() - 1); ink.rebuild(); schedule(); } else h.deleteBefore(1); }), PanelUi.lp(s, s));
        col.addView(bottom);
        addView(col, new LayoutParams(-1, -1));
    }

    void checkModel() {
        if (overlay != null) { removeView(overlay); overlay = null; }
        MlBridge ml = Ml.get();
        if (ml == null) { showOverlay(Ml.MISSING, null); return; }
        ml.inkReady(c, tag, new MlBridge.Cb<Boolean>() {
            @Override public void ok(Boolean v) { if (!v) showOverlay("نزّل نموذج اللغة مرة واحدة لتستخدم الكتابة بخط اليد بدون إنترنت", "تنزيل"); }
            @Override public void err(String msg) { showOverlay("هذه اللغة غير متاحة للكتابة بخط اليد", null); }
        });
    }

    void showOverlay(String msg, String btn) {
        overlay = new FrameLayout(c);
        overlay.setBackground(PanelUi.round(c, PanelUi.a(t.bg, 0.92f), 16));
        overlay.setClickable(true);
        LinearLayout m = PanelUi.message(c, t, "الكتابة بخط اليد", msg, btn, btn == null ? null : v -> download());
        overlay.addView(m, new LayoutParams(-1, -1, Gravity.CENTER));
        addView(overlay, new LayoutParams(-1, -1));
    }

    void download() {
        removeView(overlay);
        overlay = new FrameLayout(c);
        overlay.setBackground(PanelUi.round(c, PanelUi.a(t.bg, 0.92f), 16));
        overlay.setClickable(true);
        LinearLayout m = PanelUi.col(c);
        m.setGravity(Gravity.CENTER);
        m.addView(PanelUi.spinner(c, t), PanelUi.lp(PanelUi.dp(c, 36), PanelUi.dp(c, 36)));
        m.addView(PanelUi.text(c, t, "جارٍ تنزيل نموذج اللغة…", 14, t.hint, false));
        overlay.addView(m, new LayoutParams(-1, -1));
        addView(overlay, new LayoutParams(-1, -1));
        Ml.get().inkDownload(c, tag, new MlBridge.Cb<Boolean>() {
            @Override public void ok(Boolean v) { removeView(overlay); overlay = null; h.toast("نُزّل نموذج اللغة"); }
            @Override public void err(String msg) { removeView(overlay); showOverlay("تعذّر تنزيل النموذج. تأكد من الإنترنت ثم حاول مجدداً", "تنزيل"); }
        });
    }

    void clear() {
        strokes.clear();
        ink.rebuild();
        current.clear();
        cands.removeAllViews();
        seq++;
    }

    void schedule() {
        Net.cancel(recognize);
        if (strokes.isEmpty()) { cands.removeAllViews(); current.clear(); return; }
        Net.uiLater(recognize, 450);
    }

    void recognize() {
        MlBridge ml = Ml.get();
        if (ml == null || strokes.isEmpty()) return;
        final int my = ++seq;
        List<List<float[]>> copy = new ArrayList<>();
        for (List<float[]> s : strokes) copy.add(new ArrayList<>(s));
        String pre = h.textBefore(20);
        ml.inkRecognize(c, tag, copy, ink.getWidth(), ink.getHeight(), pre == null ? "" : pre, new MlBridge.Cb<List<String>>() {
            @Override public void ok(List<String> v) { if (my == seq) showCands(v); }
            @Override public void err(String msg) { if (my == seq) { cands.removeAllViews(); cands.addView(PanelUi.text(c, t, "لم يُتعرّف على الكتابة", 13, t.hint, false)); } }
        });
    }

    void showCands(List<String> v) {
        current = v == null ? new ArrayList<>() : v;
        cands.removeAllViews();
        for (int i = 0; i < Math.min(8, current.size()); i++) {
            String s = current.get(i);
            TextView ch = PanelUi.chip(c, t, s, i == 0, x -> pick(s));
            cands.addView(ch, PanelUi.margins(PanelUi.lp(-2, -2), c, 3, 4, 3, 4));
        }
    }

    void pick(String s) {
        h.commit(s);
        clear();
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Net.cancel(recognize); }

    /** Drawing surface; keeps each stroke's points with time. */
    class InkView extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), guide = new Paint(Paint.ANTI_ALIAS_FLAG), hint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        List<float[]> cur;

        InkView(Context c) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(PanelUi.dp(c, 3.5f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(t.text);
            guide.setColor(PanelUi.a(t.hint, 0.35f));
            guide.setStrokeWidth(PanelUi.dp(c, 1));
            hint.setColor(PanelUi.a(t.hint, 0.8f));
            hint.setTextSize(PanelUi.dp(c, 15));
            hint.setTextAlign(Paint.Align.CENTER);
            hint.setTypeface(t.arFont);
        }

        void rebuild() {
            path.reset();
            for (List<float[]> s : strokes) add(s);
            invalidate();
        }

        void add(List<float[]> s) {
            if (s.isEmpty()) return;
            path.moveTo(s.get(0)[0], s.get(0)[1]);
            for (int i = 1; i < s.size(); i++) path.lineTo(s.get(i)[0], s.get(i)[1]);
            if (s.size() == 1) path.lineTo(s.get(0)[0] + 0.5f, s.get(0)[1] + 0.5f);
        }

        @Override protected void onDraw(Canvas cv) {
            float y = getHeight() * 0.68f;
            cv.drawLine(PanelUi.dp(getContext(), 24), y, getWidth() - PanelUi.dp(getContext(), 24), y, guide);
            if (strokes.isEmpty() && cur == null) cv.drawText("اكتب هنا بالقلم أو بإصبعك", getWidth() / 2f, getHeight() * 0.45f, hint);
            cv.drawPath(path, p);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            long tm = System.currentTimeMillis() - t0;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    Net.cancel(recognize);
                    cur = new ArrayList<>();
                    strokes.add(cur);
                    cur.add(new float[]{x, y, tm});
                    path.moveTo(x, y);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (cur == null) return true;
                    for (int i = 0; i < e.getHistorySize(); i++) {
                        float hx = e.getHistoricalX(i), hy = e.getHistoricalY(i);
                        cur.add(new float[]{hx, hy, e.getHistoricalEventTime(i) - e.getEventTime() + tm});
                        path.lineTo(hx, hy);
                    }
                    cur.add(new float[]{x, y, tm});
                    path.lineTo(x, y);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (cur != null && cur.size() == 1) path.lineTo(x + 0.5f, y + 0.5f);
                    cur = null;
                    invalidate();
                    schedule();
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }
}
