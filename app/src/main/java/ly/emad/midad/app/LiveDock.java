package ly.emad.midad.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.midad.kb.Keyboard;
import ly.emad.midad.text.Suggester;

/** The live test keyboard docked at the bottom of every settings page: a real {@link Keyboard} (live = true, it writes
 *  dock_keys.tsv / dock_state.tsv) reading the {@link Draft}, so every unsaved change shows at once. His words: «نبي كيبورد تظهر ف
 *  تجربة الاعدادات واي تغيير يتم … تتطبق فوري ف تحربة ولا تحفظ ألا بزر الحفظ».
 *  Its height is exactly test field + bar + keys; previews and popups of the top row draw above it (no clipping up the chain).
 *  Typing here also teaches the shared suggestion engine (learning), like the real keyboard. */
final class LiveDock extends LinearLayout {
    private static Suggester shared;

    static synchronized Suggester suggester(Context c) {
        if (shared == null) {
            try { shared = new ly.emad.midad.text.Suggest(c.getApplicationContext()); } catch (Throwable t) { shared = null; }
        }
        return shared;
    }

    private final Draft draft;
    private final Handler h = new Handler(Looper.getMainLooper());
    final FieldEditor.Field field;
    final Keyboard kb;
    private final FrameLayout holder;
    private final TextView fold;
    private boolean folded, imeUp, off;
    private final Runnable reload = this::reloadNow;
    private final Runnable onDraft = () -> { h.removeCallbacks(reload); h.postDelayed(reload, 40); };

    LiveDock(Context c, Draft draft) {
        super(c);
        this.draft = draft;
        setOrientation(VERTICAL);
        setClipChildren(false);
        setClipToPadding(false);
        setBackground(topRounded(c));
        setElevation(Ui.dp(c, 8));

        LinearLayout head = Ui.hbox(c);
        head.setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8));
        field = new FieldEditor.Field(c);
        field.setHint("جرّب الكتابة هنا…");
        field.setHintTextColor(0x88A7AEC6);
        field.setTextColor(Ui.TEXT);
        field.setTextSize(15);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setMaxLines(3);
        field.setBackground(Ui.outline(0x14FFFFFF, Ui.ga(0x44), Math.max(1, Ui.dp(c, 1)), Ui.dp(c, 14)));
        field.setPadding(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 14), Ui.dp(c, 8));
        field.setContentDescription("حقل التجربة");
        field.setOnFocusChangeListener((v, has) -> { if (has) { hidePhoneKeyboard(); if (folded) setFolded(false); } });
        head.addView(field, Ui.lp(0, Ui.WRAP, 1));
        fold = Ui.small(c, "⌄", "إخفاء لوحة التجربة", v -> setFolded(!folded));
        LinearLayout.LayoutParams fl = Ui.lp(Ui.WRAP, Ui.WRAP);
        fl.setMarginStart(Ui.dp(c, 8));
        head.addView(fold, fl);
        addView(head, Ui.lp(Ui.MATCH, Ui.WRAP));

        holder = new FrameLayout(c);
        holder.setClipChildren(false);
        holder.setClipToPadding(false);
        kb = new Keyboard(c, new FieldEditor(field), draft, suggester(c), true);
        View kv = kb.view();
        kv.setContentDescription("لوحة التجربة");
        holder.addView(kv, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        addView(holder, Ui.lp(Ui.MATCH, Ui.WRAP));

        field.sel = (os, oe, s, e) -> kb.selectionChanged(os, oe, s, e);
        draft.listen(onDraft);
        kb.start(null);
    }

    private static android.graphics.drawable.Drawable topRounded(Context c) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Ui.BG2);
        float r = Ui.dp(c, 18);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        g.setStroke(Math.max(1, Ui.dp(c, 1)), Ui.ga(0x33));
        return g;
    }

    private void reloadNow() { kb.setSrc(draft); }

    /** 3.1.19 «تأثيرات الكتابة»: the test keyboard's bar holds a made-up number and password. */
    void tryKeep(boolean on) { kb.tryKeep(on); if (!on) field.setText(""); }

    /** Plays the effect in the draft, once the keyboard has read it. */
    void playKeep(boolean secret) {
        if (folded) setFolded(false);
        h.removeCallbacks(playNum);
        h.removeCallbacks(playPass);
        h.postDelayed(secret ? playPass : playNum, 140);
    }
    private final Runnable playNum = () -> play(false), playPass = () -> play(true);

    private void play(boolean secret) { kb.playKeep(secret); }

    void reloadSoon() { onDraft.run(); }

    Runnable onFold;

    void setFolded(boolean f) {
        boolean changed = folded != f;
        folded = f;
        if (changed && onFold != null) onFold.run();
        holder.setVisibility(f ? GONE : VISIBLE);
        fold.setText(f ? "جرّب الكتابة ⌃" : "⌄");
        fold.setContentDescription(f ? "إظهار لوحة التجربة" : "إخفاء لوحة التجربة");
        if (f) kb.finish(); else kb.start(null);
    }

    boolean folded() { return folded; }

    /** Never more than the column can give while leaving the page some height. When the phone keyboard opens, the window
     *  shrinks one layout pass before the dock steps aside; measured at full height in that pass, the dock left the page
     *  0 px, and Android drops the focus of a field that is inside a view of no height (View.sizeChange → clearFocus):
     *  the field he had just tapped lost its focus and his first letters went nowhere. */
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int mode = MeasureSpec.getMode(heightSpec);
        if (mode != MeasureSpec.UNSPECIFIED) {
            int size = MeasureSpec.getSize(heightSpec);
            int cap = Math.max(0, size - Ui.dp(getContext(), 160));
            if (cap < size) heightSpec = MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    /** The phone keyboard is up for a field of the page: the dock steps aside. */
    void setImeUp(boolean up) {
        if (imeUp == up) return;
        imeUp = up;
        apply();
    }

    /** Pages without the dock (the home list). */
    void setOff(boolean o) {
        off = o;
        apply();
    }

    private void apply() {
        boolean show = !off && !imeUp;
        if (show == (getVisibility() == VISIBLE)) return;
        setVisibility(show ? VISIBLE : GONE);
        if (!show) kb.finish(); else if (!folded) kb.start(null);
    }

    void hidePhoneKeyboard() {
        InputMethodManager im = getContext().getSystemService(InputMethodManager.class);
        if (im != null) im.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    void destroy() {
        draft.unlisten(onDraft);
        h.removeCallbacksAndMessages(null);
        kb.destroy();
    }
}
