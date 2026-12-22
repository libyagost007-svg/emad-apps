package ly.emad.midad.theme;

import android.app.Activity;
import android.view.View;

/** Theme screens. Owner: theme. */
public final class ThemeUi {
    private ThemeUi() { }
    /** The Home tab content: the theme gallery (tabs الثيمات / برو / ثيماتي / المستخدمين, search, chips, grid). */
    public static View homeView(Activity a) { return new Gallery(a); }
    /** Registers pages: appearance, motion, fonts, emoji_style, theme_editor, suggestion_colors, theme_schedule (+ motion_transitions). */
    public static void registerPages() { ThemePages.register(); }
    /** Optional view shown above the search field of the Home tab (e.g. the app's setup/onboarding card). Call before homeView(). */
    public static void setHomeHeader(View header) { Gallery.header = header; }
    /** Optional: called with the gallery's scroll position. Call before homeView(). */
    public static void setHomeScrollListener(java.util.function.IntConsumer l) { Gallery.scrollListener = l; }
    /** Scrolls a view made by homeView() back to the top. */
    public static void scrollHomeTop(View home) { if (home instanceof Gallery) ((Gallery) home).scrollTop(); }
}
