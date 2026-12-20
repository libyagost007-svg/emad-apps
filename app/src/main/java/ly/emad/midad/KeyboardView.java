package ly.emad.midad;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** لوحة المفاتيح نفسها: الرسم، اللمس، الضغط المطوّل، السحب على المسافة والحذف، وإمكانية الوصول. */
final class KeyboardView extends View {
    interface Listener {
        void onKey(Layouts.Key k);
        void onText(String s);
        void onCursor(int steps);
        void onDeleteWord();
        void onPress();
    }

    static final class Placed { Layouts.Key key; RectF r = new RectF(); }

    private final List<Placed> keys = new ArrayList<>();
    private List<List<Layouts.Key>> rows = new ArrayList<>();
    Listener listener;
    Theme theme;
    boolean arabic, shift, caps, hints = true, popupOn = true, spaceCursor = true;
    int enterIcon = Ico.ENTER;
    String spaceLabel = "";
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler h = new Handler(Looper.getMainLooper());
    private float rowH, pad, gap, radius;
    private int longPressMs = 350;
    private Placed down;
    private float downX, downY, lastX;
    private boolean longFired, dragging;
    private PopupWindow preview, more;
    private TextView previewText;
    private List<String> moreItems;
    private LinearLayout moreRow;
    private int moreSel = -1;
    private int cursorAcc;

    KeyboardView(Context c) {
        super(c);
        text.setTextAlign(Paint.Align.CENTER);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    float dp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    void configure(Theme t, int heightPct, int longMs) {
        theme = t;
        rowH = dp(52) * heightPct / 100f;
        pad = dp(3);
        gap = dp(5.5f);
        radius = dp(6);
        longPressMs = longMs;
    }

    void setRows(List<List<Layouts.Key>> r) {
        rows = r;
        requestLayout();
        place();
        invalidate();
    }

    @Override protected void onMeasure(int w, int hh) {
        int width = MeasureSpec.getSize(w);
        int height = (int) (rows.size() * rowH + pad * 2 + dp(4));
        setMeasuredDimension(width, height);
    }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) { place(); }

    /** توزيع المفاتيح: كل صف يتوسّط العرض؛ الصفوف العربية من اليمين لليسار. */
    private void place() {
        keys.clear();
        float W = getWidth();
        if (W <= 0) return;
        float unit = 0;
        for (List<Layouts.Key> r : rows) {
            float total = 0;
            for (Layouts.Key k : r) total += k.width;
            unit = Math.max(unit, total);
        }
        unit = Math.max(unit, 10);
        float kw = (W - pad * 2) / unit;
        float y = pad + dp(2);
        for (List<Layouts.Key> r : rows) {
            float total = 0;
            for (Layouts.Key k : r) total += k.width;
            // صف أقصر من العرض (مثل صف «asdf»): يتوسّط، والصف السفلي يمتد كاملاً
            float rowUnit = total;
            float x0 = pad + (unit - rowUnit) * kw / 2;
            boolean rtl = arabic && isLetterRow(r);
            float x = rtl ? W - x0 : x0;
            for (Layouts.Key k : r) {
                Placed p = new Placed();
                p.key = k;
                float w = k.width * kw;
                if (rtl) { p.r.set(x - w, y, x, y + rowH); x -= w; }
                else { p.r.set(x, y, x + w, y + rowH); x += w; }
                keys.add(p);
            }
            y += rowH;
        }
        writeKeyMap();
    }

    private static boolean isLetterRow(List<Layouts.Key> r) {
        for (Layouts.Key k : r) if (k.type == Layouts.SPACE) return false;
        return true;
    }

    // ---------------- الرسم ----------------
    @Override protected void onDraw(Canvas c) {
        if (theme == null) return;
        c.drawColor(theme.bg);
        for (Placed p : keys) drawKey(c, p, p == down);
    }

    private boolean isSpecial(Layouts.Key k) {
        return k.type != Layouts.CHAR && k.type != Layouts.SPACE && k.type != Layouts.COMMA && k.type != Layouts.PERIOD;
    }

    private void drawKey(Canvas c, Placed p, boolean pressed) {
        Layouts.Key k = p.key;
        RectF r = new RectF(p.r.left + gap / 2, p.r.top + gap / 2 + dp(1), p.r.right - gap / 2, p.r.bottom - gap / 2 + dp(1));
        boolean special = isSpecial(k) && !(k.type == Layouts.ENTER && enterIcon != Ico.ENTER);
        int fill = special ? theme.special : theme.key;
        if (k.type == Layouts.ENTER && enterIcon != Ico.ENTER) fill = theme.accent;
        if (k.type == Layouts.SHIFT && (shift || caps)) fill = theme.key;
        if (pressed) fill = special ? theme.key : theme.special;
        if (theme.shadow != 0) {
            paint.setColor(theme.shadow);
            c.drawRoundRect(r.left, r.top + dp(1), r.right, r.bottom + dp(1), radius, radius, paint);
        }
        paint.setColor(fill);
        c.drawRoundRect(r, radius, radius, paint);
        int fg = special ? theme.specialText : theme.keyText;
        if (k.type == Layouts.ENTER && enterIcon != Ico.ENTER) fg = 0xFFFFFFFF;
        float cx = r.centerX(), cy = r.centerY();
        float icon = Math.min(r.height() * 0.48f, dp(24));
        switch (k.type) {
            case Layouts.SHIFT: Ico.draw(c, caps ? Ico.CAPS : shift ? Ico.SHIFT_ON : Ico.SHIFT, cx, cy, icon, fg); return;
            case Layouts.DEL: Ico.draw(c, Ico.DEL, cx, cy, icon, fg); return;
            case Layouts.ENTER: Ico.draw(c, enterIcon, cx, cy, icon, fg); return;
            case Layouts.LANG: Ico.draw(c, Ico.GLOBE, cx, cy, icon * 0.9f, fg); return;
            case Layouts.EMOJI: Ico.draw(c, Ico.EMOJI, cx, cy, icon, fg); return;
        }
        String label = k.type == Layouts.SPACE ? spaceLabel : display(k);
        boolean letter = k.type == Layouts.CHAR && label.length() <= 2;
        float size = k.type == Layouts.SPACE ? dp(13) : letter ? (arabic ? dp(21) : dp(22)) : dp(15);
        text.setTextSize(size);
        text.setColor(k.type == Layouts.SPACE ? theme.hint : fg);
        text.setTypeface(letter ? Typeface.create("sans-serif", Typeface.NORMAL) : Typeface.create("sans-serif-medium", Typeface.NORMAL));
        c.drawText(label, cx, cy - (text.descent() + text.ascent()) / 2, text);
        // تلميح الرقم/الحرف الإضافي أعلى المفتاح
        if (hints && k.type == Layouts.CHAR) {
            List<String> m = Layouts.more(k.text);
            String hint = null;
            for (String s : m) if (s.length() == 1 && (Character.isDigit(s.charAt(0)))) { hint = s; break; }
            if (hint != null) {
                text.setTextSize(dp(9.5f));
                text.setColor(theme.hint);
                c.drawText(hint, r.right - dp(7), r.top + dp(11), text);
            }
        }
    }

    String display(Layouts.Key k) {
        if (k.type == Layouts.CHAR && !arabic && (shift || caps)) return k.label.toUpperCase();
        return k.label;
    }

    // ---------------- اللمس ----------------
    private Placed at(float x, float y) {
        Placed best = null; float bd = Float.MAX_VALUE;
        for (Placed p : keys) {
            if (p.r.contains(x, y)) return p;
            float dx = Math.max(0, Math.max(p.r.left - x, x - p.r.right)), dy = Math.max(0, Math.max(p.r.top - y, y - p.r.bottom));
            float d = dx * dx + dy * dy;
            if (d < bd) { bd = d; best = p; }
        }
        return bd < dp(20) * dp(20) ? best : null;
    }

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            if (down == null) return;
            longFired = true;
            Layouts.Key k = down.key;
            if (k.type == Layouts.DEL) { listener.onKey(k); h.postDelayed(repeatDel, 60); return; }
            if (k.type == Layouts.CHAR || k.type == Layouts.PERIOD || k.type == Layouts.COMMA) {
                List<String> m = Layouts.more(k.text);
                if (!m.isEmpty()) showMore(down, m);
                else longFired = false;
            } else if (k.type == Layouts.LANG || k.type == Layouts.SPACE) {
                listener.onKey(new Layouts.Key("", 1, Layouts.EMOJI)); // لوحة الإيموجي بالضغط المطوّل على الكرة
                down = null; invalidate();
            } else longFired = false;
        }
    };

    private final Runnable repeatDel = new Runnable() {
        @Override public void run() {
            if (down == null || down.key.type != Layouts.DEL) return;
            listener.onKey(down.key);
            h.postDelayed(this, 55);
        }
    };

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        int idx = e.getActionIndex();
        switch (a) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (a == MotionEvent.ACTION_POINTER_DOWN && down != null && !longFired && !dragging) commit(down); // كتابة سريعة بإصبعين
                float x = e.getX(idx), y = e.getY(idx);
                down = at(x, y);
                downX = x; downY = y; lastX = x; longFired = false; dragging = false; cursorAcc = 0;
                if (down != null) {
                    listener.onPress();
                    showPreview(down);
                    h.removeCallbacks(longPress);
                    h.postDelayed(longPress, down.key.type == Layouts.DEL ? 400 : longPressMs);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (down == null) return true;
                int pi = e.getPointerCount() - 1;
                float x = e.getX(pi), y = e.getY(pi);
                if (more != null && more.isShowing()) { trackMore(x); return true; }
                float dx = x - downX;
                if (down.key.type == Layouts.SPACE && spaceCursor && (dragging || Math.abs(dx) > dp(14))) {
                    dragging = true; h.removeCallbacks(longPress); hidePreview();
                    float step = dp(11);
                    while (x - lastX > step) { lastX += step; listener.onCursor(arabic ? -1 : 1); }
                    while (lastX - x > step) { lastX -= step; listener.onCursor(arabic ? 1 : -1); }
                    return true;
                }
                if (down.key.type == Layouts.DEL && (dragging || -dx > dp(30))) {
                    dragging = true; h.removeCallbacks(longPress); h.removeCallbacks(repeatDel);
                    float step = dp(40);
                    while (lastX - x > step) { lastX -= step; listener.onDeleteWord(); }
                    return true;
                }
                if (!longFired) {
                    Placed now = at(x, y);
                    if (now != down && Math.abs(dx) + Math.abs(y - downY) > dp(20)) {
                        h.removeCallbacks(longPress);
                        down = now;
                        if (down != null) { showPreview(down); h.postDelayed(longPress, longPressMs); }
                        invalidate();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL: {
                h.removeCallbacks(longPress);
                h.removeCallbacks(repeatDel);
                hidePreview();
                if (more != null && more.isShowing()) {
                    if (moreSel >= 0 && moreSel < moreItems.size() && a != MotionEvent.ACTION_CANCEL) listener.onText(moreItems.get(moreSel));
                    more.dismiss();
                } else if (down != null && !longFired && !dragging && a != MotionEvent.ACTION_CANCEL) {
                    commit(down);
                }
                if (a != MotionEvent.ACTION_POINTER_UP || e.getPointerCount() <= 1) down = null;
                else down = null;
                dragging = false;
                invalidate();
                return true;
            }
        }
        return true;
    }

    private void commit(Placed p) {
        if (p.key.type == Layouts.CHAR) listener.onText(display(p.key));
        else listener.onKey(p.key);
    }

    // ---------------- الفقاعة والضغط المطوّل ----------------
    private void showPreview(Placed p) {
        if (!popupOn || p.key.type != Layouts.CHAR || getWindowToken() == null) return;
        if (preview == null) {
            previewText = new TextView(getContext());
            previewText.setGravity(Gravity.CENTER);
            previewText.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(30));
            preview = new PopupWindow(previewText);
            preview.setTouchable(false);
            preview.setClippingEnabled(false);
            preview.setAnimationStyle(0);
        }
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(theme.popup);
        g.setCornerRadius(dp(10));
        previewText.setBackground(g);
        previewText.setTextColor(theme.keyText);
        previewText.setText(display(p.key));
        int w = (int) Math.max(p.r.width() * 1.25f, dp(44)), hgt = (int) (rowH * 1.25f);
        int[] loc = new int[2];
        getLocationInWindow(loc);
        int x = (int) (loc[0] + p.r.centerX() - w / 2f), y = (int) (loc[1] + p.r.top - hgt - dp(2));
        preview.setWidth(w); preview.setHeight(hgt);
        if (preview.isShowing()) preview.update(x, y, w, hgt);
        else preview.showAtLocation(this, Gravity.NO_GRAVITY, x, y);
    }

    private void hidePreview() { if (preview != null && preview.isShowing()) preview.dismiss(); }

    private void showMore(Placed p, List<String> items) {
        hidePreview();
        moreItems = items;
        moreRow = new LinearLayout(getContext());
        moreRow.setOrientation(LinearLayout.HORIZONTAL);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(theme.popup);
        g.setCornerRadius(dp(10));
        moreRow.setBackground(g);
        moreRow.setElevation(dp(6));
        int cell = (int) Math.max(dp(38), p.r.width() * 0.95f);
        for (String s : items) {
            TextView t = new TextView(getContext());
            t.setText(s);
            t.setGravity(Gravity.CENTER);
            t.setTextColor(theme.keyText);
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(22));
            moreRow.addView(t, new LinearLayout.LayoutParams(cell, (int) rowH));
        }
        if (arabic) moreRow.setLayoutDirection(LAYOUT_DIRECTION_RTL);
        more = new PopupWindow(moreRow, cell * items.size(), (int) rowH);
        more.setTouchable(false);
        more.setClippingEnabled(true);
        int[] loc = new int[2];
        getLocationInWindow(loc);
        int w = cell * items.size();
        int x = (int) (loc[0] + p.r.centerX() - (arabic ? w - cell / 2f : cell / 2f));
        x = Math.max(loc[0] + (int) dp(2), Math.min(x, loc[0] + getWidth() - w - (int) dp(2)));
        int y = (int) (loc[1] + p.r.top - rowH - dp(4));
        more.showAtLocation(this, Gravity.NO_GRAVITY, x, y);
        moreSel = 0;
        highlightMore();
    }

    private void trackMore(float x) {
        if (moreRow == null || moreItems == null) return;
        int[] loc = new int[2], me = new int[2];
        moreRow.getLocationInWindow(loc);
        getLocationInWindow(me);
        float rel = x + me[0] - loc[0];
        int cell = moreRow.getWidth() / Math.max(1, moreItems.size());
        int i = cell == 0 ? 0 : (int) (rel / cell);
        i = Math.max(0, Math.min(moreItems.size() - 1, i));
        if (arabic) i = moreItems.size() - 1 - i;
        if (i != moreSel) { moreSel = i; highlightMore(); }
    }

    private void highlightMore() {
        for (int i = 0; i < moreRow.getChildCount(); i++) {
            View v = moreRow.getChildAt(i);
            if (i == moreSel) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setColor(theme.accent);
                g.setCornerRadius(dp(8));
                v.setBackground(g);
                ((TextView) v).setTextColor(0xFFFFFFFF);
            } else { v.setBackground(null); ((TextView) v).setTextColor(theme.keyText); }
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        hidePreview();
        if (more != null && more.isShowing()) more.dismiss();
    }

    // ---------------- إمكانية الوصول (وتستعملها الاختبارات أيضاً) ----------------
    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new AccessibilityNodeProvider() {
            @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                if (id == View.NO_ID) {
                    AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(KeyboardView.this);
                    onInitializeAccessibilityNodeInfo(info);
                    info.setContentDescription("لوحة المفاتيح");
                    for (int i = 0; i < keys.size(); i++) info.addChild(KeyboardView.this, i);
                    return info;
                }
                if (id < 0 || id >= keys.size()) return null;
                Placed p = keys.get(id);
                AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain(KeyboardView.this, id);
                n.setPackageName(getContext().getPackageName());
                n.setClassName("android.inputmethodservice.Keyboard$Key");
                n.setParent(KeyboardView.this);
                n.setContentDescription(describe(p.key));
                Rect b = new Rect();
                p.r.round(b);
                n.setBoundsInParent(b);
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                b.offset(loc[0], loc[1]);
                n.setBoundsInScreen(b);
                n.setVisibleToUser(true);
                n.setEnabled(true);
                n.setClickable(true);
                n.addAction(AccessibilityNodeInfo.ACTION_CLICK);
                return n;
            }

            @Override public boolean performAction(int id, int action, Bundle args) {
                if (id >= 0 && id < keys.size() && action == AccessibilityNodeInfo.ACTION_CLICK) {
                    commit(keys.get(id));
                    sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED);
                    return true;
                }
                return id == View.NO_ID && performAccessibilityAction(action, args);
            }
        };
    }

    String describe(Layouts.Key k) {
        switch (k.type) {
            case Layouts.SHIFT: return "تكبير الأحرف";
            case Layouts.DEL: return "حذف";
            case Layouts.ENTER: return "إدخال";
            case Layouts.SPACE: return "مسافة";
            case Layouts.LANG: return "تبديل اللغة";
            case Layouts.SYM: return "الرموز والأرقام";
            case Layouts.SYM2: return "رموز إضافية";
            case Layouts.ABC: return "الحروف";
            case Layouts.EMOJI: return "الإيموجي";
            default: return display(k);
        }
    }

    /** خريطة المفاتيح على الشاشة لاختبارات المحاكي (ملف صغير في مجلد التطبيق). */
    private void writeKeyMap() {
        post(() -> {
            try {
                java.io.File dir = getContext().getExternalFilesDir(null);
                if (dir == null) return;
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                StringBuilder b = new StringBuilder();
                for (Placed p : keys) {
                    b.append(describe(p.key).replace('\t', ' ')).append('\t')
                            .append((int) (loc[0] + p.r.centerX())).append('\t').append((int) (loc[1] + p.r.centerY())).append('\n');
                }
                java.nio.file.Files.write(new java.io.File(dir, "keys.tsv").toPath(), b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (Exception ignored) { }
        });
    }
}
