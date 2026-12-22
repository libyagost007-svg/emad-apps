package ly.emad.midad.app;

import android.content.Context;

/** Registry of settings pages by id. Owner: app. Other areas register their pages from their own register() method. */
public final class Pages {
    private Pages() { }
    public interface Builder { void build(Page p); }
    public static void register(String id, String title, Builder b) { }
    public static void open(Context c, String id) { }
    /** Shows a simple confirm dialog in app style. */
    public static void confirm(Context c, String title, String msg, String yes, Runnable onYes) { }
}
