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
    private ImeEditor editor;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable reload = () -> { if (kb != null) kb.reload(); };
    private final SharedPreferences.OnSharedPreferenceChangeListener prefs = (p, k) -> {
        h.removeCallbacks(reload);
        h.postDelayed(reload, 150);
    };
    private ClipboardManager clipboard;
    private final ClipboardManager.OnPrimaryClipChangedListener clipListener = this::onClip;

    @Override public void onCreate() {
        super.onCreate();
        editor = new ImeEditor(this);
        ly.emad.midad.text.Suggester sug = null;
        try { sug = new ly.emad.midad.text.Suggest(this); } catch (Throwable t) { android.util.Log.w("Midad", "suggest", t); }
        kb = new Keyboard(this, editor, Prefs.real(this), sug, false);
        Prefs.get(this).registerOnSharedPreferenceChangeListener(prefs);
        try {
            clipboard = getSystemService(ClipboardManager.class);
            if (clipboard != null) clipboard.addPrimaryClipChangedListener(clipListener);
        } catch (Throwable ignored) { }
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

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        editor.reset(info);
        kb.start(info);
    }

    @Override public void onFinishInputView(boolean finishing) {
        kb.finish();
        super.onFinishInputView(finishing);
    }

    @Override public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        editor.onSelection(ns, ne);
        kb.selectionChanged(os, oe, ns, ne);
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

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
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (kb != null) h.post(reload);
    }

    private void onClip() {
        String text;
        try {
            ClipData d = clipboard.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return;
            ClipDescription desc = d.getDescription();
            if (desc != null && Build.VERSION.SDK_INT >= 33) {
                PersistableBundle ex = desc.getExtras();
                // a copied password (marked sensitive by the app) is never kept or shown
                if (ex != null && ex.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)) return;
            }
            CharSequence t = d.getItemAt(0).getText();
            if (t == null || t.length() == 0) return;
            text = t.toString();
        } catch (Throwable t) {
            return;
        }
        try { ly.emad.midad.clip.ClipStore.onCopied(this, text); } catch (Throwable ignored) { }
        try { ly.emad.midad.clip.CopyBubble.onCopied(this, text, Prefs.real(this)); } catch (Throwable ignored) { }
    }
}
