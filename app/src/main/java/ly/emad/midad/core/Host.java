package ly.emad.midad.core;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import ly.emad.midad.theme.KTheme;

/** What the keyboard service offers to tools and panels. Implemented by the IME (owner: kb). */
public interface Host {
    Context ctx();
    InputConnection ic();
    EditorInfo editor();
    KTheme theme();
    /** Types text through the keyboard's normal commit path (finishes the composing word first). */
    void commit(CharSequence s);
    void deleteBefore(int chars);
    void sendKey(int keyCode);
    /** Shows a panel in place of the keys; the top bar shows title and the round keyboard button that returns to keys. */
    void showPanel(View panel, String title);
    void closePanel();
    boolean panelOpen();
    void toast(String s);
    /** Keyboard modes: one_handed(0/1/2), split(0/1), floating(0/1), resize(1 = show handles), hide_bar(0/1), ios_bar(0/1),
     *  bottom_gap(dp), top_row(0/1), quick_row(0/1), incognito(0/1), mute(0/1), hide(1 = hide keyboard). Saved to prefs where it is a pref. */
    void setMode(String mode, int value);
    int mode(String mode);
    /** Opens the companion app on a settings page id (see docs/CONTRACT.md), or the home screen when null. */
    void openApp(String pageId);
    /** Starts an activity from the keyboard (adds NEW_TASK) and hides the keyboard if hide is true. */
    void startActivity(Intent i, boolean hide);
    String textBefore(int n);
    String textAfter(int n);
    String selected();
    boolean incognito();
    /** Current keyboard language code, e.g. "ar" or "en". */
    String lang();
    /** Re-reads prefs and theme and redraws. */
    void refresh();
    /** Root view of the keyboard window (for popups/anchoring). */
    View root();
}
