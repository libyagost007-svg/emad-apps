package ly.emad.midad.app;

import android.app.Activity;
import android.view.View;

/** A settings page being built. Owner: app. Other areas build their pages only through these calls. Rows go inside cards
 *  that follow the app style; section() starts a new titled card group. All pref rows read/write core.Prefs. */
public class Page {
    public final Activity act;
    public final String id;
    public Page(Activity act, String id) { this.act = act; this.id = id; }
    public Page section(String title) { return this; }
    public Page toggle(String key, String title, String sub, boolean def) { return this; }
    public Page slider(String key, String title, String sub, int min, int max, int def, String unit) { return this; }
    /** String pref chosen from a list (opens a sheet with radio rows). */
    public Page choice(String key, String title, String sub, String[] values, String[] labels, String def) { return this; }
    /** Int pref chosen from a list. */
    public Page choiceInt(String key, String title, String sub, int[] values, String[] labels, int def) { return this; }
    /** Navigation row with an icon bubble (icon = core.AppIcons name) and chevron. */
    public Page nav(String title, String sub, String icon, Runnable onClick) { return this; }
    /** Navigation row that opens another registered page. */
    public Page link(String title, String sub, String icon, String pageId) { return this; }
    public Page button(String title, Runnable onClick) { return this; }
    public Page danger(String title, Runnable onClick) { return this; }
    public Page note(String text) { return this; }
    /** Custom view placed inside the current card. */
    public Page view(View v) { return this; }
    /** Custom view placed full width outside cards. */
    public Page fullView(View v) { return this; }
    /** Called when a pref on this page changes (live previews). */
    public Page onChange(Runnable r) { return this; }
    /** Settings keys owned by this page, for the page menu (copy/paste/reset page). */
    public Page owns(String... keys) { return this; }
}
