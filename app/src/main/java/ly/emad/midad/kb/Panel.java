package ly.emad.midad.kb;

import android.view.View;

/** A panel shown in place of the keys (clipboard, emoji, text menu). Built by its owner package with a {@link PanelHost}. */
public interface Panel {
    View view();
    /** Name written to state.tsv as panel=… (e.g. "clipboard", "emoji"). */
    String id();
    default void onShow() { }
    default void onHide() { }
}
