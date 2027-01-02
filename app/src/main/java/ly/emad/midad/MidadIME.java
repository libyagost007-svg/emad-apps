package ly.emad.midad;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.ImeEditor;
import ly.emad.midad.kb.Keyboard;

/** The input method service «مِداد»: one {@link Keyboard} on the focused field's InputConnection. */
public class MidadIME extends InputMethodService {
    private Keyboard kb;
    private ly.emad.midad.otp.OtpSource otpSource;
    private ImeEditor editor;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable reload = () -> { if (kb != null) kb.reload(); };
    private final SharedPreferences.OnSharedPreferenceChangeListener prefs = (p, k) -> {
        // 3.1.13: marks the keyboard keeps for itself while in use (the clipboard's last tab, pictures sent, pinned or first
        // seen, the copied picture) change nothing about how it is set up: no reload, which closed and reopened the
        // clipboard on every tab change and cut a key held at that moment
        if (k != null && (k.startsWith("pic_") && !k.equals(ly.emad.midad.core.Prefs.PIC_KEEP)
                || k.equals(ly.emad.midad.core.Prefs.CLIP_LAST_TAB) || k.equals("clip_used_shot") || k.equals("chip_closed_at")
                || k.startsWith("cc_") || k.equals(ly.emad.midad.core.Prefs.CLIP_SEP))) return;
        h.removeCallbacks(reload);
        h.postDelayed(reload, 150);
    };
    private ClipboardManager clipboard;
    private final ClipboardManager.OnPrimaryClipChangedListener clipListener = () -> onClip(true);
    /** 3.1.6: the time of the newest clip already taken into the history (ClipDescription's own timestamp). */
    private long clipSeen = -1;

    @Override public void onCreate() {
        super.onCreate();
        editor = new ImeEditor(this);
        ly.emad.midad.text.Suggester sug = null;
        try { sug = new ly.emad.midad.text.Suggest(this); } catch (Throwable t) { android.util.Log.w("Midad", "suggest", t); }
        kb = new Keyboard(this, editor, Prefs.real(this), sug, false);
        otpSource = new ly.emad.midad.otp.OtpSource(this);
        ly.emad.midad.keys.KeyVault.warm(this);   // 3.1.18: read once, off the main thread, only if he saved something
        kb.onOtpUsed = id -> otpSource.used(id);
        if (ly.emad.midad.core.TestMode.on(this)) { ly.emad.midad.kb.Timing.on = true; watchMainThread(); }
        ly.emad.midad.clip.Pics.onChange(() -> { if (kb != null) kb.clipRefresh(); });
        Prefs.get(this).registerOnSharedPreferenceChangeListener(prefs);
        try {
            clipboard = getSystemService(ClipboardManager.class);
            if (clipboard != null) clipboard.addPrimaryClipChangedListener(clipListener);
        } catch (Throwable ignored) { }
    }

    /** Test mode only: every main-thread task that takes over 60 ms, slowest first, in the test lines (what it was and how
     *  long), so a keyboard that misses taps under fast typing shows what held it. */
    private void watchMainThread() {
        final long[] t0 = {0};
        final String[] what = {""};
        final java.util.TreeMap<Long, String> slow = new java.util.TreeMap<>(java.util.Collections.reverseOrder());
        android.os.Looper.getMainLooper().setMessageLogging(line -> {
            if (line.startsWith(">>>>>")) { t0[0] = android.os.SystemClock.uptimeMillis(); what[0] = line; return; }
            if (!line.startsWith("<<<<<") || t0[0] == 0) return;
            long ms = android.os.SystemClock.uptimeMillis() - t0[0];
            t0[0] = 0;
            if (ms < 60) return;
            String w = what[0];
            // «>>>>> Dispatching to Handler (class) {hash} callback: what»: keep the handler's class and the callback
            int p1 = w.indexOf('('), p2 = w.indexOf(')'), b = w.indexOf('}');
            String hc = p1 >= 0 && p2 > p1 ? w.substring(p1 + 1, p2) : "";
            String cb = b >= 0 ? w.substring(b + 1).trim() : w;
            String name = (hc.substring(hc.lastIndexOf('.') + 1) + "/" + cb).replaceAll("@[0-9a-f]+", "").replaceAll("\\s+", "_");
            if (name.length() > 90) name = name.substring(0, 90);
            slow.put(ms * 1000 + (slow.size() % 1000), name + ":" + ms);
            while (slow.size() > 4) slow.remove(slow.lastKey());
            if (kb != null) kb.slowLine = String.join(" ", slow.values());
        });
    }

    @Override public void onDestroy() {
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(prefs);
        h.removeCallbacksAndMessages(null);
        try { if (clipboard != null) clipboard.removePrimaryClipChangedListener(clipListener); } catch (Throwable ignored) { }
        if (kb != null) kb.destroy();
        super.onDestroy();
    }

    @Override public View onCreateInputView() {
        View v = kb.view();
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        kb.reload(); // colours (dark mode) and sizes (orientation) may have changed
        return v;
    }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        if (kb != null) kb.trace("I" + (info == null ? -1 : info.fieldId) + (restarting ? "r" : ""));
        // a restart of the same field is not a move; «no_move_count» (test mode only) turns the fix off, to show the race
        if (kb != null && !restarting && !ly.emad.midad.core.TestMode.flag(this, "no_move_count")) kb.inputMoved();
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        long t0 = ly.emad.midad.kb.Timing.start();
        try { startInputView(info, restarting); } finally { ly.emad.midad.kb.Timing.end("startInputView", t0); }
    }

    private void startInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        kb.trace("V" + (info == null ? -1 : info.fieldId) + (restarting ? "r" : ""));
        editor.reset(info);
        if (ly.emad.midad.core.TestMode.flag(this, "late_start")) {
            // test mode only: the keys start on the new field 400 ms late, as Android 17 did once (the six-box race)
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> kb.start(info), 400);
        } else kb.start(info);
        // 3.1.6 his words «نلقاه في الحافظة بس يطول مايظهر»: a copy made while the keyboard was hidden is taken in as soon as the
        // keyboard opens, from the clip itself, so it never waits for the phone's late notice (one read, no polling)
        onClip(false);
        // 3.1.9: the newest screenshot for the bar's chip, looked up now and on each new picture while the keyboard shows
        ly.emad.midad.clip.Pics.watch(this, Prefs.real(this));
        // 3.1.6: the newest code from رسائلي, while the keyboard is shown (nothing runs when it is hidden)
        if (Prefs.real(this).b(Prefs.OTP_STRIP, true)) otpSource.start(kb::setOtp);
        else kb.setOtp(null);
    }

    // ================================================================== 3.1.6 autofill in the bar
    /** Android asks the keyboard where it can show the phone's autofill suggestions (passwords, addresses, cards). The
     *  service draws them in its own views; مِداد only places those views in the bar and never sees what they hold. */
    @Override public android.view.inputmethod.InlineSuggestionsRequest onCreateInlineSuggestionsRequest(android.os.Bundle uiExtras) {
        if (kb == null || !Prefs.real(this).b(Prefs.INLINE_AUTOFILL, true) || noInlineForTest()
                || ly.emad.midad.core.TestMode.flag(this, "noafstrip")) return null;
        float d = getResources().getDisplayMetrics().density;
        int h = Math.round(38 * d), w = getResources().getDisplayMetrics().widthPixels;
        android.os.Bundle style = null;
        try {
            style = (android.os.Bundle) Class.forName("ly.emad.midad.AfStyle").getMethod("style", int.class)
                    .invoke(null, kb.colorsNow()[2]);
        } catch (Throwable t) { android.util.Log.w("Midad", "autofill style", t); }
        android.widget.inline.InlinePresentationSpec.Builder sb = new android.widget.inline.InlinePresentationSpec.Builder(
                new android.util.Size(Math.round(56 * d), h), new android.util.Size(w, h));
        if (style != null) sb.setStyle(style);
        android.widget.inline.InlinePresentationSpec spec = sb.build();
        return new android.view.inputmethod.InlineSuggestionsRequest.Builder(java.util.Collections.singletonList(spec))
                .setMaxSuggestionCount(6).build();
    }

    private int afRound;

    /** Test mode only: «midad_noinline 1» asks the phone for no autofill suggestions, for the comparison run. */
    private boolean noInlineForTest() {
        try {
            return ly.emad.midad.core.TestMode.on(this)
                    && "1".equals(android.provider.Settings.Global.getString(getContentResolver(), "midad_noinline"));
        } catch (Throwable t) { return false; }
    }

    @Override public boolean onInlineSuggestionsResponse(android.view.inputmethod.InlineSuggestionsResponse r) {
        final int round = ++afRound;
        java.util.List<android.view.inputmethod.InlineSuggestion> l = r == null ? null : r.getInlineSuggestions();
        if (kb == null) return false;
        if (l == null || l.isEmpty()) { kb.setAutofill(null); return true; }
        final int n = l.size();
        final View[] views = new View[n];
        final boolean[] pinned = new boolean[n];
        final int[] left = {n};
        float d = getResources().getDisplayMetrics().density;
        android.util.Size size = new android.util.Size(ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(38 * d));
        for (int i = 0; i < n; i++) {
            final int at = i;
            android.view.inputmethod.InlineSuggestion s = l.get(i);
            pinned[i] = s.getInfo() != null && s.getInfo().isPinned();
            try {
                s.inflate(this, size, getMainExecutor(), v -> {
                    views[at] = v;
                    if (--left[0] == 0 && round == afRound) showAutofill(views, pinned);
                });
            } catch (Throwable t) {
                if (--left[0] == 0 && round == afRound) showAutofill(views, pinned);
            }
        }
        return true;
    }

    private void showAutofill(View[] views, boolean[] pinned) {
        java.util.List<View> out = new java.util.ArrayList<>();
        for (int i = 0; i < views.length; i++) if (views[i] != null && !pinned[i]) out.add(views[i]);
        for (int i = 0; i < views.length; i++) if (views[i] != null && pinned[i]) out.add(views[i]);   // the service's own button last
        kb.setAutofill(out.isEmpty() ? null : out);
    }

    @Override public void onFinishInputView(boolean finishing) {
        if (kb != null) kb.trace("F" + (finishing ? "f" : ""));
        otpSource.stop();
        ly.emad.midad.clip.Pics.unwatch();
        kb.finish();
        super.onFinishInputView(finishing);
    }

    /** 3.1.22: the keyboard went down: what is left of a code is never typed into whatever opens next. */
    @Override public void onWindowHidden() {
        super.onWindowHidden();
        if (kb != null) kb.hidden();
    }

    @Override public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        editor.onSelection(ns, ne);
        kb.selectionChanged(os, oe, ns, ne);
    }

    /** 3.1.19: comes only while a saved value flies to the field (Editor.watchCaret). */
    @Override public void onUpdateCursorAnchorInfo(android.view.inputmethod.CursorAnchorInfo a) {
        super.onUpdateCursorAnchorInfo(a);
        if (kb != null) kb.caretMoved(a);
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    /** Android asks this before it shows the keys; the answer and the configuration behind it go in the test lines. */
    @Override public boolean onEvaluateInputViewShown() {
        boolean r = super.onEvaluateInputViewShown();
        if (kb != null) {
            android.content.res.Configuration c = getResources().getConfiguration();
            kb.showLine = (r ? 1 : 0) + " kb " + c.keyboard + " hkh " + c.hardKeyboardHidden;
            kb.writeTestLines();
        }
        return r;
    }

    /** The window is as tall as the screen (room above the keys for previews, long-press lists and the lens); only the bar +
     *  keys are content and touchable, so the app above stays usable and resizes to the keyboard's top. */
    @Override public void onComputeInsets(Insets out) {
        super.onComputeInsets(out);
        if (kb == null) return;
        View col = kb.contentView();
        View root = kb.view();
        if (col == null || col.getHeight() <= 0 || root.getHeight() <= 0 || !root.isAttachedToWindow()) return;
        int[] loc = new int[2];
        col.getLocationInWindow(loc);
        int top = Math.max(0, loc[1]);
        out.contentTopInsets = top;
        out.visibleTopInsets = top;
        out.touchableInsets = Insets.TOUCHABLE_INSETS_REGION;
        out.touchableRegion.set(0, top, loc[0] + col.getWidth(), loc[1] + col.getHeight());
        kb.insetsLine = top + " " + (loc[0] + col.getWidth()) + " " + (loc[1] + col.getHeight()) + " root " + root.getHeight();
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (kb != null) h.post(reload);
    }

    private void onClip(boolean notice) {
        String text;
        try {
            if (clipboard == null) return;
            ClipDescription head = clipboard.getPrimaryClipDescription();
            long stamp = head == null ? 0 : head.getTimestamp();
            if (head == null || (stamp > 0 && stamp <= clipSeen)) return;   // nothing new since the last one taken in
            ClipData d = clipboard.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return;
            // the first look after the keyboard started takes a copy only from the last two minutes, so an old clip he may have
            // cleared from the history doesn't come back each time the keyboard restarts
            boolean first = clipSeen < 0;
            clipSeen = Math.max(clipSeen, stamp);
            if (first && !notice && System.currentTimeMillis() - stamp > 120_000L) return;
            // 3.1.14 round: after a restart the first look took the copy he had closed with × as a new copy, and the pill showed
            // it again. A clip from before the pill was closed was taken in already: it stays in the clipboard, not in the pill
            if (stamp > 0 && stamp <= ly.emad.midad.kb.ChipClosed.get(this)) return;
            ClipDescription desc = d.getDescription();
            if (desc != null && Build.VERSION.SDK_INT >= 33) {
                PersistableBundle ex = desc.getExtras();
                // a copied password (marked sensitive by the app) is never kept or shown. 3.1.10 (his video: «نسخ الرمز» in
                // رسائلي, then nothing to paste): a sensitive copy that is a code goes to the bar's pill, in memory only
                if (ex != null && ex.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)) {
                    CharSequence st = d.getItemAt(0).getText();
                    if (kb != null && st != null) kb.secretCopied(st.toString(), stamp);
                    return;
                }
            }
            CharSequence t = d.getItemAt(0).getText();
            if (t == null || t.length() == 0) {
                // 3.1.9: a copied picture goes to the bar's chip and the clipboard (taken now, while the grant lasts)
                android.net.Uri u = d.getItemAt(0).getUri();
                String mime = null;
                if (desc != null) for (int i = 0; i < desc.getMimeTypeCount(); i++)
                    if (desc.getMimeType(i).startsWith("image/")) { mime = desc.getMimeType(i); break; }
                if (u != null && mime != null) ly.emad.midad.clip.Pics.copied(this, u, mime, stamp);
                return;
            }
            text = t.toString();
        } catch (Throwable t) {
            return;
        }
        // 3.1.6: a verification code (رسائلي copies it too) stays out of the clipboard history; 3.1.10: but it reaches the pill
        if (kb != null && kb.isOtp(text)) { kb.secretCopied(text, System.currentTimeMillis()); return; }
        if (kb != null) kb.secretCopied(null, 0);   // a newer copy: a code copied before it is dropped
        try { ly.emad.midad.clip.ClipStore.onCopied(this, text); } catch (Throwable ignored) { }
        if (kb != null) kb.clipRefresh();   // 3.1.9: a new copy replaces the chip at once
        if (notice) try { ly.emad.midad.clip.CopyBubble.onCopied(this, text, Prefs.real(this)); } catch (Throwable ignored) { }
    }
}
