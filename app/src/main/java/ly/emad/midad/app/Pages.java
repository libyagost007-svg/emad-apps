package ly.emad.midad.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Registry of settings pages by id. Owner: app. Other areas register their pages from their own register() method. */
public final class Pages {
    private Pages() { }
    public interface Builder { void build(Page p); }

    static final Map<String, Object[]> REG = new LinkedHashMap<>();
    /** Icons for pages (used by search results and headers). */
    static final Map<String, String> ICONS = new LinkedHashMap<>();
    private static boolean ready, registering;

    public static void register(String id, String title, Builder b) {
        synchronized (REG) { REG.put(id, new Object[]{title, b}); }
    }

    /** Registers every area's pages once (theme, kb, tools, smart, then ours, so ours win on duplicates). */
    public static void ensure() {
        synchronized (REG) {
            if (ready || registering) return;
            registering = true;
        }
        try {
            safe(ly.emad.midad.theme.ThemeUi::registerPages);
            safe(ly.emad.midad.kb.KbPages::registerPages);
            safe(ly.emad.midad.tools.Tools::registerPages);
            safe(ly.emad.midad.smart.Smart::registerPages);
            safe(AppPages::register);
        } finally {
            synchronized (REG) { ready = true; registering = false; }
        }
    }

    private static void safe(Runnable r) {
        try { r.run(); } catch (Throwable ignored) { }
    }

    public static boolean has(String id) { ensure(); synchronized (REG) { return REG.containsKey(id); } }

    public static String title(String id) {
        ensure();
        Object[] o;
        synchronized (REG) { o = REG.get(id); }
        if (o != null) return (String) o[0];
        String t = AppPages.FALLBACK_TITLES.get(id);
        return t != null ? t : id;
    }

    static String icon(String id) {
        String i = ICONS.get(id);
        return i != null ? i : "settings";
    }

    static Builder builder(String id) {
        ensure();
        Object[] o;
        synchronized (REG) { o = REG.get(id); }
        return o == null ? null : (Builder) o[1];
    }

    static List<String> ids() {
        ensure();
        synchronized (REG) { return new ArrayList<>(REG.keySet()); }
    }

    /** Builds page id into p (a placeholder note when the page is not registered yet). */
    static void build(Page p) {
        Builder b = builder(p.id);
        if (b == null) {
            p.note("هذه الصفحة غير متوفرة في هذا الإصدار.");
            return;
        }
        b.build(p);
    }

    /** Opens a page: inside the current app window when possible, otherwise in PageActivity. */
    public static void open(Context c, String id) {
        if (id == null) return;
        ensure();
        Activity a = Sheets.activity(c);
        if ("requests".equals(id)) {
            if (a instanceof MainActivity) { ((MainActivity) a).selectTab(2); return; }
            Intent i = new Intent(c, MainActivity.class).putExtra("open", "requests");
            if (a == null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return;
        }
        if (a instanceof Nav.Host) { ((Nav.Host) a).nav().push(id); return; }
        Intent i = new Intent(c, PageActivity.class).putExtra("page", id);
        if (a == null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    /** Shows a simple confirm dialog in app style. */
    public static void confirm(Context c, String title, String msg, String yes, Runnable onYes) {
        Activity a = Sheets.activity(c);
        if (a == null) { Sheets.toast(c, title); return; }
        Sheets.confirm(a, null, title, msg, yes, false, onYes);
    }

    /** Confirm dialog with a red confirm button (destructive actions). */
    public static void confirmDanger(Context c, String title, String msg, String yes, Runnable onYes) {
        Activity a = Sheets.activity(c);
        if (a == null) { Sheets.toast(c, title); return; }
        Sheets.confirm(a, "trash", title, msg, yes, true, onYes);
    }
}
