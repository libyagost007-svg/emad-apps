package ly.emad.midad;

import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import ly.emad.midad.kb.Keyboard;
import ly.emad.midad.theme.KTheme;

/** The input method service «مِداد». Thin shell: the keyboard surface lives in kb.Keyboard. Owner: kb. */
public class MidadIME extends InputMethodService {
    private Keyboard kb;

    @Override public void onCreate() {
        super.onCreate();
        kb = new Keyboard(this);
    }

    @Override public void onDestroy() { if (kb != null) kb.destroy(); super.onDestroy(); }

    @Override public View onCreateInputView() { return kb.createView(); }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        kb.startInput(info, restarting);
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        kb.startInputView(info, restarting);
    }

    @Override public void onWindowShown() { super.onWindowShown(); kb.windowShown(); }

    @Override public void onFinishInputView(boolean finishing) { kb.finishInputView(); super.onFinishInputView(finishing); }

    @Override public void onFinishInput() { kb.finishInput(); super.onFinishInput(); }

    @Override public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        kb.updateSelection(ns, ne, cs, ce);
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public boolean onEvaluateInputViewShown() {
        boolean sup = super.onEvaluateInputViewShown();
        return kb != null ? kb.evaluateShown(sup) : sup;
    }

    @Override public void onComputeInsets(Insets out) {
        super.onComputeInsets(out);
        if (kb != null) kb.computeInsets(out);
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (kb != null && kb.hardKey(keyCode, e)) return true;
        return super.onKeyDown(keyCode, e);
    }

    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); if (kb != null) kb.configChanged(); }

    /** Exposed for kb.Keyboard (protected/final framework methods). */
    public void hideSelf() { requestHideSelf(0); }
    public void switchTo(String id) { switchInputMethod(id); }
}
