package ly.emad.midad.tools;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.smart.Smart;

/** Toolbar tool catalogue. Owner: tools. */
public final class Tools {
    private Tools() { }

    /** All 39 tool ids in catalogue order (spec keyboard.md §3.2). */
    public static final String[] IDS = {
            "emoji", "clipboard", "text_edit", "trackpad", "date_time", "calculator", "quran", "translate", "one_hand", "voice",
            "incognito", "settings", "hide", "resize", "media", "my_stickers", "athkar", "secret", "decorate", "hide_bar",
            "ios_bar", "bottom_gap", "top_row", "passwords", "split", "floating", "paste", "mute", "quick_row", "languages",
            "themes", "ai", "read_aloud", "scan_text", "reply_templates", "app_profile", "clipboard_folders", "replace_text", "handwriting"};

    private static final String[] LABELS = {
            "الإيموجي", "الحافظة", "تحرير النص", "لوحة اللمس", "التاريخ والوقت", "الحاسبة", "آية قرآنية", "الترجمة", "اليد الواحدة", "الكتابة بالصوت",
            "وضع التخفي", "الإعدادات", "إخفاء الكيبورد", "تغيير الحجم", "الملصقات وGIF", "ملصقاتي", "الأذكار", "رسالة سرية", "الزخرفة", "إخفاء الشريط",
            "شريط آيفون", "المسافة السفلية", "صف الإيموجي", "كلمات المرور", "كيبورد مقسوم", "كيبورد عائم", "لصق", "كتم الصوت والاهتزاز", "سطر الإجراءات السريعة", "لغات الكتابة",
            "الثيمات", "AI Keyboard", "اقرأ النص", "استخراج النص", "قوالب الرد", "كيبورد لكل تطبيق", "مجلدات الحافظة", "بحث واستبدال", "الكتابة بخط اليد"};

    /** Toolbar default when the pref toolbar_tools is absent. */
    public static final String[] DEFAULT_BAR = {"ai", "clipboard", "emoji", "translate", "resize", "settings"};

    private static final Set<String> SMART = new HashSet<>(Arrays.asList(
            "translate", "scan_text", "handwriting", "ai", "media", "my_stickers", "passwords", "read_aloud", "voice"));

    public static String label(String id) {
        if (id == null) return "";
        if (id.startsWith("t:")) id = id.substring(2);
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return LABELS[i];
        String q = Edit.label(id);
        return q != null ? q : id;
    }

    /** Draws the tool's own icon (our design) centred at cx,cy, size px, tinted color. */
    public static void drawIcon(Canvas c, String id, float cx, float cy, float size, int color) {
        if (id == null) return;
        if (id.startsWith("t:")) id = id.substring(2);
        ToolIcons.draw(c, id, cx, cy, size, color);
    }

    public static boolean isSmart(String id) { return SMART.contains(id); }

    /** True when a toggle tool is on (the bar and the ⋯ grid draw it highlighted). */
    public static boolean isOn(String id, Host h) {
        switch (id) {
            case "one_hand": return h.mode("one_handed") != 0;
            case "incognito": return h.mode("incognito") != 0;
            case "ios_bar": return h.mode("ios_bar") != 0;
            case "top_row": return h.mode("top_row") != 0;
            case "split": return h.mode("split") != 0;
            case "floating": return h.mode("floating") != 0;
            case "mute": return h.mode("mute") != 0;
            case "quick_row": return h.mode("quick_row") != 0;
            case "hide_bar": return h.mode("hide_bar") != 0;
            case "decorate": return Prefs.b(h.ctx(), "deco_enabled", false) && Prefs.b(h.ctx(), "deco_active", true);
            default: return false;
        }
    }

    /** Runs a tool: opens its panel through h.showPanel, or performs its action. */
    public static void open(String id, Host h) {
        if (id == null || h == null) return;
        if (id.startsWith("t:")) id = id.substring(2);
        if (SMART.contains(id)) {
            boolean ok;
            try { ok = Smart.open(id, h); } catch (Throwable e) { ok = false; }
            if (!ok) h.toast("«" + label(id) + "» غير متاحة الآن");
            return;
        }
        Context c = h.ctx();
        switch (id) {
            case "emoji": EmojiPanel.open(h); break;
            case "clipboard": ClipPanel.open(h, false); break;
            case "clipboard_folders": ClipPanel.open(h, true); break;
            case "text_edit": TextEditPanel.open(h); break;
            case "trackpad": TrackpadPanel.open(h); break;
            case "date_time": DateTimePanel.open(h); break;
            case "calculator": CalcPanel.open(h); break;
            case "quran": QuranPanel.open(h); break;
            case "athkar": AthkarPanel.open(h); break;
            case "secret": SecretPanel.open(h, null); break;
            case "decorate": DecoPanel.open(h); break;
            case "reply_templates": TemplatesPanel.open(h); break;
            case "replace_text": ReplacePanel.open(h); break;
            case "app_profile": ProfilePanel.open(h); break;
            case "languages": LangPanel.open(h); break;
            case "themes": ThemesPanel.open(h); break;
            case "bottom_gap": GapPanel.open(h); break;
            case "settings": h.openApp(null); break;
            case "hide": h.setMode("hide", 1); break;
            case "resize": h.setMode("resize", 1); break;
            case "paste": Edit.paste(h); break;
            case "one_hand": {
                int v = h.mode("one_handed");
                h.setMode("one_handed", v == 0 ? 2 : v == 2 ? 1 : 0);
                break;
            }
            case "incognito": {
                boolean on = h.mode("incognito") == 0;
                h.setMode("incognito", on ? 1 : 0);
                h.toast(on ? "وضع التخفي: لن يتم تعلم أي كلمة" : "تم إيقاف وضع التخفي");
                break;
            }
            case "mute": {
                boolean on = h.mode("mute") == 0;
                h.setMode("mute", on ? 1 : 0);
                h.toast(on ? "تم كتم صوت الكيبورد واهتزازه" : "عاد صوت الكيبورد واهتزازه");
                break;
            }
            case "hide_bar": {
                boolean on = h.mode("hide_bar") == 0;
                h.setMode("hide_bar", on ? 1 : 0);
                if (on) h.toast("أُخفي الشريط. اسحب المقبض فوق الأزرار للأسفل أو اضغطه لإظهاره.");
                break;
            }
            case "ios_bar": case "top_row": case "split": case "floating": case "quick_row":
                h.setMode(id, h.mode(id) == 0 ? 1 : 0);
                break;
            default:
                h.toast("«" + label(id) + "» غير متاحة الآن");
        }
    }

    /** Called by the keyboard on clipboard change / text commit so tools can keep history (clipboard, emoji recents...). */
    public static void onClip(Host h, CharSequence text) {
        if (h == null || text == null) return;
        Context c = h.ctx();
        String s = text.toString();
        if (s.trim().isEmpty()) return;
        if (EmojiData.isEmojiOnly(s)) { // an emoji typed or copied: remembered in recents
            if (!h.incognito() && h.mode("incognito") == 0) for (String e : EmojiData.splitEmoji(s)) EmojiData.record(c, e);
            return;
        }
        if (!h.incognito() && h.mode("incognito") == 0 && Prefs.b(c, "clip_history", true)) ClipImages.fromClipboard(c); // a copied image
        String clip = Edit.clipText(c);
        if (clip == null || !clip.trim().equals(s.trim())) return; // a committed word, not a copy
        if (Edit.clipSensitive(c)) return;
        if (h.incognito() || h.mode("incognito") != 0) return;
        try { ly.emad.midad.smart.CopyBubble.onCopied(c, s); } catch (Throwable ignored) { }
        if (!Prefs.b(c, "clip_history", true)) return;
        try { TDb.get(c).addClip(s); } catch (Exception ignored) { }
    }

    /** Called by the keyboard after it pasted text from its copied-text chip: the clipboard's «آخر نسخ» card then drops
     *  into its normal place in the list. Cheap; safe on any thread. */
    public static void onClipPasted(Context c, CharSequence text) {
        if (c == null || text == null) return;
        try { TDb.get(c).pastedText(text.toString()); } catch (Exception ignored) { }
    }

    /** Called by the keyboard when it starts: background jobs of the tools (screenshots into the clipboard history). */
    public static void start(Context c) {
        try { ClipImages.watchScreenshots(c); } catch (Throwable ignored) { }
    }

    /** Registers the tools' settings pages (clipboard, shortcuts, decorate, reply_templates, app_profiles, quick_row). */
    public static void registerPages() { ToolPages.register(); }

    // =================================================================== helpers for the keyboard (kb)

    /** Phrase for a text shortcut typed as a whole word (e.g. «سع»), or null. Honours the "shortcuts_on" switch. */
    public static String expandShortcut(Context c, String word) {
        if (c == null || word == null || word.isEmpty() || !Prefs.b(c, "shortcuts_on", true)) return null;
        try {
            java.util.Map<String, TDb.Sc> m = TDb.get(c).shortcutMap();
            String w = word.trim();
            TDb.Sc s = m.get(w);
            if (s == null) s = m.get(w.toLowerCase(java.util.Locale.ROOT));
            return s == null || s.template ? null : s.phrase;
        } catch (Exception e) { return null; }
    }

    /** True when the shortcut should replace the word on space (pref shortcut_auto, default off). */
    public static boolean shortcutAutoReplace(Context c) { return Prefs.b(c, "shortcuts_on", true) && Prefs.b(c, "shortcut_auto", false); }

    /** True when live decoration (zakhrafa) is on; kb then passes each finished word through {@link #decorate(Context, String)}. */
    public static boolean decoActive(Context c) { return Prefs.b(c, "deco_enabled", false) && Prefs.b(c, "deco_active", true); }

    /** Decorates text with the chosen Arabic (deco_ar) and Latin (deco_la) styles. */
    public static String decorate(Context c, String text) {
        return Deco.apply(Prefs.s(c, "deco_ar", Deco.DEF_AR), Prefs.s(c, "deco_la", Deco.DEF_LA), text);
    }

    /** Date/time stamp for the long-press shortcuts: kind 'd' Gregorian date, 'h' Hijri date, 't' time — in the formats chosen in settings. */
    public static String dateStamp(Context c, char kind) { return DateTimePanel.stamp(c, kind); }

    /** Full text for a dhikr or short surah typed by its name («آية الكرسي», «المعوذات», «سورة الإخلاص», «دعاء السفر»…), or null.
     *  kb offers it in the bar when pref athkar_suggest (default true) is on. Cheap for ordinary words (returns at once). */
    public static String namedText(Context c, String phrase) {
        try { return Named.find(c, phrase); } catch (Exception e) { return null; }
    }

    /** Records a typed emoji in recents (recent_emoji, max 128) and use counts (emoji_counts). */
    public static void recordEmoji(Context c, String emoji) { EmojiData.record(c, emoji); }

    /** Most recent emoji first. */
    public static List<String> recentEmoji(Context c, int max) {
        List<String> r = EmojiData.recents(c);
        return r.size() > max ? new ArrayList<>(r.subList(0, max)) : r;
    }

    /** Emoji for the emoji row above the letters (top_emoji_mode: 0 most used, 1 my emoji, 2 half and half). */
    public static List<String> topRowEmoji(Context c, int n) { return EmojiData.topRow(c, n); }

    /** Items of the quick-actions row (quick_row_items, default copy,paste,select_all,cut,delete_all,undo,redo); tools appear as "t:id". */
    public static String[] quickRowItems(Context c) { return QuickRow.items(c); }
    public static String quickLabel(String item) { return label(item); }
    public static void drawQuickIcon(Canvas c, String item, float cx, float cy, float size, int color) { drawIcon(c, item, cx, cy, size, color); }
    public static void runQuick(String item, Host h) {
        if (item.startsWith("t:")) open(item.substring(2), h); else if (!Edit.run(item, h)) open(item, h);
    }

    /** Runs a text action by id (copy, cut, paste, select_all, select_word, copy_word, cut_word, copy_all, cut_all, delete_all, undo, redo, to_start, to_end). */
    public static boolean textAction(String id, Host h) { return Edit.run(id, h); }

    /** Latest clipboard history text (for the bar's copied-text chip), or null. */
    public static String lastClip(Context c) {
        try { TDb.Clip x = TDb.get(c).latest(); return x == null || ClipImages.isImage(x.text) ? null : x.text; } catch (Exception e) { return null; }
    }

    /** Smart actions offered for a copied text: call, whatsapp, open, clean, mail, map, number, unlock. */
    public static String[] clipActions(String text) { return ClipActions.forText(text); }
    public static String clipActionLabel(String action) { return ClipActions.label(action); }
    public static String clipActionIcon(String action) { return ClipActions.icon(action); }
    public static void runClipAction(String action, String text, Host h) { ClipActions.run(action, text, h); }

    /** True when text is a secret message made by this keyboard (offer "فتح الرسالة السرية"). */
    public static boolean isSecretMessage(String text) { return Secret.isSecret(text); }
    /** Opens the secret-message panel in unlock mode for text. */
    public static void openSecret(Host h, String text) { SecretPanel.open(h, text); }

    /** Per-app toolbar (keyboard per app), or null to use the normal toolbar. */
    public static String[] appToolbar(Context c, String pkg) { return Profiles.toolbar(c, pkg); }
    /** Per-app typing language code, or null. */
    public static String appLang(Context c, String pkg) { return Profiles.lang(c, pkg); }
    /** Per-app number row: -1 as settings, 0 hidden, 1 shown, 2 shown with Arabic digits. */
    public static int appDigits(Context c, String pkg) { return Profiles.digits(c, pkg); }

    /** The "⋯" all-tools grid (tap runs a tool; long-press calls onLongPress, e.g. to add it to the bar). */
    public static View toolsGrid(Host h, List<String> ids, Consumer<String> onLongPress) { return ToolsGrid.make(h, ids, onLongPress); }
}
