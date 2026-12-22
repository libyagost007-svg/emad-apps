package ly.emad.midad.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ly.emad.midad.core.AppIcons;
import ly.emad.midad.core.Prefs;

/** Pages: الإيماءات، الاهتزاز والصوت، اختصارات الكيبورد الخارجي. Owner: app. */
final class InputPages {
    private InputPages() { }

    static final String[] ACTION_IDS = {"none", "delete_word", "select_all", "select_word", "copy_word", "cut_word", "copy", "copy_all", "cut_all",
            "delete_all", "cut", "paste", "undo", "redo", "start", "end", "hide"};
    static final String[] ACTION_LABELS = {"لا شيء", "حذف كلمة", "تحديد الكل", "تحديد الكلمة", "نسخ الكلمة", "قص الكلمة", "نسخ", "نسخ الكل", "قص الكل",
            "حذف الكل", "قص", "لصق", "تراجع", "إعادة", "المؤشر إلى بداية النص", "المؤشر إلى نهاية النص", "إخفاء الكيبورد"};

    // =====================================================================================
    // الإيماءات
    // =====================================================================================
    static void gestures(Page p) {
        Activity a = p.act;
        p.owns("delete_swipe", "fast_delete", "gesture", "long_press", "space_swipe", "swipe2_down", "swipe2_left", "swipe2_right", "swipe2_up",
                "swipe1_on", "swipe1_up", "swipe1_down", "swipe1_left", "swipe1_right", "flick_words", "long_press_letters", "glide_delete_letter", "cursor_lens");

        p.section("الكتابة بالسحب");
        p.toggle("gesture", "الكتابة بالسحب", "اسحب إصبعك على الحروف لتكتب الكلمة", true)
                .enabledWhen(() -> !Prefs.b(a, "swipe1_on", false));
        p.toggle("glide_delete_letter", "الحذف حرفاً حرفاً بعد السحب", "زر الحذف بعد كلمة مسحوبة يحذف حرفاً بدل الكلمة", false)
                .enabledWhen(() -> Prefs.b(a, "gesture", true) && !Prefs.b(a, "swipe1_on", false));

        p.section("إيماءات أخرى");
        p.chipsInt("space_swipe", "السحب على زر المسافة", null, new int[]{0, 1, 2}, new String[]{"إيقاف", "تبديل اللغة", "تحريك المؤشر"}, 1);
        p.toggle("cursor_lens", "عدسة المؤشر", "تكبير مكان المؤشر أثناء تحريكه", false);
        p.toggle("delete_swipe", "الحذف بالسحب", "اسحب من زر الحذف لليسار لتحديد كلمات وحذفها", true);
        p.toggle("fast_delete", "الحذف السريع", "الاستمرار على زر الحذف يحذف كلمات كاملة أسرع", false);
        p.slider("long_press", "مدة الضغط المطوّل", null, 150, 700, 300, "ms");
        p.toggle("long_press_letters", "الحرف أولاً في الضغط المطوّل", "الحرف نفسه أول خيار بدل الرقم", false);
        p.note("الضغط المطوّل على المسافة ثم السحب يحرك المؤشر دائماً.");

        p.section("السحب بإصبعين");
        p.choice("swipe2_up", "لفوق ↑", null, ACTION_IDS, ACTION_LABELS, "select_all");
        p.choice("swipe2_down", "لتحت ↓", null, ACTION_IDS, ACTION_LABELS, "copy");
        p.choice("swipe2_right", "لليمين →", null, ACTION_IDS, ACTION_LABELS, "none");
        p.choice("swipe2_left", "لليسار ←", null, ACTION_IDS, ACTION_LABELS, "none");
        p.note("ضع إصبعين على الأزرار واسحبهما معاً بنفس الاتجاه.");

        p.section("إيماءات إضافية");
        p.toggle("swipe1_on", "السحب بإصبع واحد", "يوقف الكتابة بالسحب ما دام مفعّلاً", false);
        p.choice("swipe1_up", "لفوق ↑", null, ACTION_IDS, ACTION_LABELS, "none").when(() -> Prefs.b(a, "swipe1_on", false));
        p.choice("swipe1_down", "لتحت ↓", null, ACTION_IDS, ACTION_LABELS, "none").when(() -> Prefs.b(a, "swipe1_on", false));
        p.choice("swipe1_right", "لليمين →", null, ACTION_IDS, ACTION_LABELS, "none").when(() -> Prefs.b(a, "swipe1_on", false));
        p.choice("swipe1_left", "لليسار ←", null, ACTION_IDS, ACTION_LABELS, "delete_word").when(() -> Prefs.b(a, "swipe1_on", false));
        p.toggle("flick_words", "الكلمات المقترحة فوق الأزرار", "اسحب لأعلى من الزر لتكتب الكلمة المقترحة", false);
    }

    // =====================================================================================
    // الاهتزاز والصوت
    // =====================================================================================
    static final String[][] EVENTS = {
            {"keys", "الحروف والرموز"}, {"function", "مفاتيح الوظائف"}, {"toolbar", "أزرار شريط الأدوات"}, {"space", "المسافة"}, {"enter", "الإدخال"},
            {"delete", "الحذف"}, {"delete_repeat", "تكرار الحذف مع الاستمرار"}, {"word_delete", "حذف كلمات بالسحب"}, {"autocorrect", "التصحيح التلقائي"},
            {"long_press", "ظهور قائمة الضغط المطوّل"}};
    static final String DEF_SOUND = "keys,function,toolbar,space,enter,delete";
    static final String DEF_VIB = "keys,function,toolbar,space,enter,delete,word_delete";

    static boolean vibrateSystem(Context c) {
        return Prefs.b(c, "vibrate_system", !(Prefs.get(c).contains("vibrate_ms") || Prefs.get(c).contains("vibrate_strength")));
    }

    static Set<String> events(Context c, String key, String def) {
        return new LinkedHashSet<>(Arrays.asList(Prefs.s(c, key, def).split(",")));
    }

    static void feedback(Page p) {
        Activity a = p.act;
        p.owns("muted", "sound", "sound_events", "sound_pack", "sound_style", "sound_vol", "vibrate", "vibrate_events", "vibrate_ms",
                "vibrate_strength", "vibrate_system", "vibrate_only_silent");

        p.section("الاهتزاز");
        p.toggle("vibrate", "الاهتزاز", "اهتزاز خفيف عند الضغط على الأزرار", true);
        p.chipsBool("vibrate_only_silent", "متى يهتز", null, "دائماً", "عند الصامت فقط", false).when(() -> Prefs.b(a, "vibrate", true));
        p.chipsCustom("نوع الاهتزاز", null, new String[]{"نقرة الهاتف", "مخصص"}, () -> vibrateSystem(a) ? 0 : 1,
                i -> Prefs.put(a, "vibrate_system", i == 0)).when(() -> Prefs.b(a, "vibrate", true));
        p.slider("vibrate_ms", "مدة الاهتزاز", null, 1, 60, 8, "ms").when(() -> Prefs.b(a, "vibrate", true) && !vibrateSystem(a));
        p.slider("vibrate_strength", "شدة الاهتزاز", null, 10, 100, 60, "%").when(() -> Prefs.b(a, "vibrate", true));

        p.section("الصوت");
        p.toggle("sound", "صوت عند الضغط", null, true);
        p.choiceInt("sound_style", "نوع الصوت", null, new int[]{0, 1, 2, 3, 4, 5}, new String[]{"نقرة", "كاتبة", "فقاعة", "خشبي", "النظام", "آيفون"}, 0)
                .when(() -> Prefs.b(a, "sound", true));
        p.slider("sound_vol", "مستوى الصوت", null, 5, 100, 13, "%").when(() -> Prefs.b(a, "sound", true));
        p.note("لا يصدر صوت عندما يكون الهاتف على الصامت أو الاهتزاز.");

        p.section("متى").when(() -> Prefs.b(a, "sound", true) || Prefs.b(a, "vibrate", true));
        p.view(matrix(p));
        p.note("").sub(() -> !Prefs.b(a, "sound", true) && !Prefs.b(a, "vibrate", true) ? "الصوت والاهتزاز متوقفان. فعّل أحدهما لتختار متى يعمل." : "");

        p.section("جرّب");
        p.testField("اكتب هنا للتجربة…");

        p.onChange(() -> preview(a));
    }

    static void preview(Activity a) {
        if (Prefs.b(a, "vibrate", true)) {
            if (vibrateSystem(a)) {
                a.getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
            } else {
                try {
                    Vibrator v = a.getSystemService(Vibrator.class);
                    int ms = Prefs.i(a, "vibrate_ms", 8), st = Prefs.i(a, "vibrate_strength", 60);
                    int amp = v.hasAmplitudeControl() ? Math.max(1, Math.min(255, st * 255 / 100)) : VibrationEffect.DEFAULT_AMPLITUDE;
                    v.vibrate(VibrationEffect.createOneShot(ms, amp));
                } catch (Throwable ignored) { }
            }
        }
        if (Prefs.b(a, "sound", true)) {
            try {
                AudioManager am = a.getSystemService(AudioManager.class);
                int[] fx = {AudioManager.FX_KEY_CLICK, AudioManager.FX_KEYPRESS_STANDARD, AudioManager.FX_KEYPRESS_SPACEBAR,
                        AudioManager.FX_KEYPRESS_RETURN, AudioManager.FX_KEY_CLICK, AudioManager.FX_KEYPRESS_STANDARD};
                int st = Math.max(0, Math.min(5, Prefs.i(a, "sound_style", 0)));
                am.playSoundEffect(fx[st], Prefs.i(a, "sound_vol", 13) / 100f);
            } catch (Throwable ignored) { }
        }
    }

    /** Matrix of events × (sound, vibration) check boxes. */
    static View matrix(Page p) {
        Activity a = p.act;
        LinearLayout box = Ui.vbox(a);
        box.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
        LinearLayout head = Ui.hbox(a);
        head.setPaddingRelative(Ui.dp(a, 18), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 4));
        head.addView(new View(a), Ui.lp(0, 1, 1));
        TextView hs = Ui.text(a, "الصوت", 12, 600, Ui.TEXT2);
        hs.setGravity(Gravity.CENTER);
        head.addView(hs, Ui.lp(Ui.dp(a, 64), Ui.WRAP));
        TextView hv = Ui.text(a, "الاهتزاز", 12, 600, Ui.TEXT2);
        hv.setGravity(Gravity.CENTER);
        head.addView(hv, Ui.lp(Ui.dp(a, 64), Ui.WRAP));
        box.addView(head);
        for (String[] ev : EVENTS) {
            LinearLayout r = Ui.hbox(a);
            r.setPaddingRelative(Ui.dp(a, 18), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
            r.setMinimumHeight(Ui.dp(a, 46));
            r.addView(Ui.text(a, ev[1], 14, 400, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
            r.addView(check(p, "sound_events", DEF_SOUND, ev[0], ev[1] + " - الصوت", "sound"), Ui.lp(Ui.dp(a, 64), Ui.dp(a, 38)));
            r.addView(check(p, "vibrate_events", DEF_VIB, ev[0], ev[1] + " - الاهتزاز", "vibrate"), Ui.lp(Ui.dp(a, 64), Ui.dp(a, 38)));
            box.addView(r);
        }
        return box;
    }

    static View check(Page p, String key, String def, String ev, String desc, String masterKey) {
        Activity a = p.act;
        CheckBoxView c = new CheckBoxView(a, events(a, key, def).contains(ev));
        c.setContentDescription(desc);
        c.setOnClickListener(v -> {
            if (!Prefs.b(a, masterKey, true)) return;
            Set<String> s = events(a, key, def);
            s.remove("");
            boolean on = !s.contains(ev);
            if (on) s.add(ev); else s.remove(ev);
            List<String> ordered = new ArrayList<>();
            for (String[] e : EVENTS) if (s.contains(e[0])) ordered.add(e[0]);
            Prefs.put(a, key, String.join(",", ordered));
            c.set(on);
        });
        p.onChange(() -> {
            c.set(events(a, key, def).contains(ev));
            c.setAlpha(Prefs.b(a, masterKey, true) ? 1f : 0.35f);
        });
        c.setAlpha(Prefs.b(a, masterKey, true) ? 1f : 0.35f);
        return c;
    }

    /** 22 dp rounded check box drawn in the app style. */
    static final class CheckBoxView extends View {
        boolean on;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        CheckBoxView(Context c, boolean on) {
            super(c);
            this.on = on;
            setClickable(true);
            setFocusable(true);
        }
        void set(boolean v) {
            if (v == on) return;
            on = v;
            animate().scaleX(0.85f).scaleY(0.85f).setDuration(70).withEndAction(() -> animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(new Ui.Spring(0.55, 600)).start()).start();
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            float s = Ui.dpf(getContext(), 22), cx = getWidth() / 2f, cy = getHeight() / 2f, rad = Ui.dpf(getContext(), 7);
            r.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
            if (on) {
                p.setStyle(Paint.Style.FILL);
                p.setShader(new android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom, Ui.G1, Ui.dark ? 0xFF1A2A7A : Ui.G2, android.graphics.Shader.TileMode.CLAMP));
                c.drawRoundRect(r, rad, rad, p);
                p.setShader(null);
                AppIcons.draw(c, "check", cx, cy, Ui.dpf(getContext(), 15), 0xFFFFFFFF);
            } else {
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dpf(getContext(), 1.6f));
                p.setColor(Ui.ink(0.28f));
                r.inset(p.getStrokeWidth() / 2, p.getStrokeWidth() / 2);
                c.drawRoundRect(r, rad, rad, p);
            }
        }
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.CheckBox");
            info.setCheckable(true);
            info.setChecked(on);
        }
    }

    // =====================================================================================
    // اختصارات الكيبورد الخارجي — hard_kb_shortcuts = "ACTION:keyCode:modifiers,..."
    // =====================================================================================
    static final String[][] HW_ACTIONS = {{"VOICE", "الكتابة بالصوت", "mic"}, {"CLIPBOARD", "الحافظة", "clipboard"}, {"EMOJI", "الإيموجي", "emoji"},
            {"TRANSLATE", "الترجمة", "translate"}, {"MEDIA", "الملصقات وGIF", "sticker"}, {"CALCULATOR", "الحاسبة", "calculator"},
            {"TEXT_EDIT", "تحرير النص", "edit"}, {"DATE_TIME", "التاريخ والوقت", "calendar"}, {"INCOGNITO", "وضع التخفي", "eye_off"},
            {"SWITCH_LANGUAGE", "تبديل اللغة", "globe"}, {"COPY", "نسخ", "copy"}, {"CUT", "قص", "copy"}, {"PASTE", "لصق", "paste"},
            {"SELECT_ALL", "تحديد الكل", "text"}, {"SELECT_WORD", "تحديد الكلمة", "text"}, {"COPY_WORD", "نسخ الكلمة", "copy"},
            {"CUT_WORD", "قص الكلمة", "copy"}, {"UNDO", "تراجع", "undo"}, {"REDO", "إعادة", "redo"}};
    static final int[] MODS = {2, 4096, 65536, 4098, 69632, 65538, 69634, 3, 4097, 65537, 4099, 69633, 65539, 69635};
    static final String[] MOD_LABELS = {"Alt", "Ctrl", "Win", "Ctrl + Alt", "Win + Ctrl", "Win + Alt", "Win + Ctrl + Alt",
            "Shift + Alt", "Shift + Ctrl", "Shift + Win", "Shift + Ctrl + Alt", "Shift + Win + Ctrl", "Shift + Win + Alt", "Shift + Win + Ctrl + Alt"};
    static final int[] KEYS;
    static final String[] KEY_LABELS;
    static {
        List<Integer> k = new ArrayList<>();
        List<String> l = new ArrayList<>();
        for (int c = KeyEvent.KEYCODE_A; c <= KeyEvent.KEYCODE_Z; c++) { k.add(c); l.add(String.valueOf((char) ('A' + c - KeyEvent.KEYCODE_A))); }
        for (int c = KeyEvent.KEYCODE_0; c <= KeyEvent.KEYCODE_9; c++) { k.add(c); l.add(String.valueOf(c - KeyEvent.KEYCODE_0)); }
        for (int c = KeyEvent.KEYCODE_F1; c <= KeyEvent.KEYCODE_F12; c++) { k.add(c); l.add("F" + (c - KeyEvent.KEYCODE_F1 + 1)); }
        k.add(KeyEvent.KEYCODE_SPACE); l.add("Space");
        k.add(KeyEvent.KEYCODE_ENTER); l.add("Enter");
        k.add(KeyEvent.KEYCODE_TAB); l.add("Tab");
        KEYS = new int[k.size()];
        for (int i = 0; i < KEYS.length; i++) KEYS[i] = k.get(i);
        KEY_LABELS = l.toArray(new String[0]);
    }

    static Map<String, int[]> shortcuts(Context c) {
        Map<String, int[]> m = new LinkedHashMap<>();
        String s = Prefs.s(c, "hard_kb_shortcuts", null);
        if (s == null) { m.put("VOICE", new int[]{KeyEvent.KEYCODE_D, 2}); return m; }
        for (String e : s.split(",")) {
            String[] x = e.split(":");
            if (x.length != 3) continue;
            try { m.put(x[0], new int[]{Integer.parseInt(x[1]), Integer.parseInt(x[2])}); } catch (Exception ignored) { }
        }
        return m;
    }

    static void saveShortcuts(Context c, Map<String, int[]> m) {
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, int[]> e : m.entrySet()) l.add(e.getKey() + ":" + e.getValue()[0] + ":" + e.getValue()[1]);
        Prefs.put(c, "hard_kb_shortcuts", String.join(",", l));
    }

    static String combo(int[] v) {
        if (v == null) return "بدون اختصار";
        int mi = -1, ki = -1;
        for (int i = 0; i < MODS.length; i++) if (MODS[i] == v[1]) mi = i;
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i] == v[0]) ki = i;
        String key = ki >= 0 ? KEY_LABELS[ki] : KeyEvent.keyCodeToString(v[0]).replace("KEYCODE_", "");
        return (mi >= 0 ? MOD_LABELS[mi] + " + " : "") + key;
    }

    static void hwShortcuts(Page p) {
        Activity a = p.act;
        p.owns("hard_kb_shortcuts_enabled", "hard_kb_shortcuts");
        p.toggle("hard_kb_shortcuts_enabled", "تفعيل اختصارات الكيبورد الخارجي", "اختصارات لأدوات مِداد من لوحة مفاتيح موصولة بالهاتف", true);
        p.section("الاختصارات");
        for (String[] act : HW_ACTIONS) {
            p.nav(act[1], null, act[2], () -> editShortcut(p, act)).sub(() -> combo(shortcuts(a).get(act[0])))
                    .enabledWhen(() -> Prefs.b(a, "hard_kb_shortcuts_enabled", true));
        }
        p.note("اضغط على أي أداة ثم اضغط الاختصار على الكيبورد الخارجي، أو اختر مفاتيحه من القائمة.");
    }

    static String actionLabel(String name) {
        for (String[] x : HW_ACTIONS) if (x[0].equals(name)) return x[1];
        return name;
    }

    static void editShortcut(Page p, String[] act) {
        Activity a = p.act;
        Map<String, int[]> m = shortcuts(a);
        int[] cur = m.get(act[0]);
        final int[] sel = cur == null ? new int[]{KeyEvent.KEYCODE_D, 2} : cur.clone();
        Sheets.Sheet s = new Sheets.Sheet(a, act[1]);
        s.body.addView(Ui.note(a, "اضغط الاختصار على الكيبورد الخارجي أو اختر مفاتيحه هنا."));
        TextView big = Ui.text(a, combo(sel), 20, 600, Ui.ACCENT);
        big.setGravity(Gravity.CENTER);
        big.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        big.setBackground(Ui.round(Ui.alpha(Ui.ACCENT, 0.12f), Ui.dp(a, 18)));
        big.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
        LinearLayout.LayoutParams bl = Ui.lp(Ui.MATCH, Ui.WRAP);
        bl.setMargins(Ui.dp(a, 16), Ui.dp(a, 4), Ui.dp(a, 16), Ui.dp(a, 8));
        s.body.addView(big, bl);
        TextView conflict = Ui.note(a, "");
        conflict.setTextColor(Ui.WARN);
        TextView keyVal = Ui.text(a, "", 14, 600, Ui.ACCENT), modVal = Ui.text(a, "", 14, 600, Ui.ACCENT);
        Runnable upd = () -> {
            big.setText(combo(sel));
            int ki = 0, mi = 0;
            for (int i = 0; i < KEYS.length; i++) if (KEYS[i] == sel[0]) ki = i;
            for (int i = 0; i < MODS.length; i++) if (MODS[i] == sel[1]) mi = i;
            keyVal.setText(KEY_LABELS[ki]);
            modVal.setText(MOD_LABELS[mi]);
            String other = null;
            for (Map.Entry<String, int[]> e : shortcuts(a).entrySet())
                if (!e.getKey().equals(act[0]) && e.getValue()[0] == sel[0] && e.getValue()[1] == sel[1]) other = e.getKey();
            conflict.setText(other == null ? "" : "هذا الاختصار معيّن لـ " + actionLabel(other) + ".");
            conflict.setVisibility(other == null ? View.GONE : View.VISIBLE);
        };
        s.body.addView(pickRow(a, "المفتاح", keyVal, () -> Sheets.pick(a, "المفتاح", KEY_LABELS, indexOf(KEYS, sel[0]), i -> { sel[0] = KEYS[i]; upd.run(); })));
        s.body.addView(pickRow(a, "مفاتيح التعديل", modVal, () -> Sheets.pick(a, "مفاتيح التعديل", MOD_LABELS, indexOf(MODS, sel[1]), i -> { sel[1] = MODS[i]; upd.run(); })));
        s.body.addView(conflict);
        upd.run();
        s.dialog.setOnKeyListener((d, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            int meta = ev.getMetaState() & (KeyEvent.META_ALT_ON | KeyEvent.META_CTRL_ON | KeyEvent.META_META_ON | KeyEvent.META_SHIFT_ON);
            int mods = 0;
            if ((meta & KeyEvent.META_ALT_ON) != 0) mods |= 2;
            if ((meta & KeyEvent.META_CTRL_ON) != 0) mods |= 4096;
            if ((meta & KeyEvent.META_META_ON) != 0) mods |= 65536;
            if ((meta & KeyEvent.META_SHIFT_ON) != 0) mods |= 1;
            if (indexOf(KEYS, code) < 0 || indexOf(MODS, mods) < 0) return false;
            sel[0] = code;
            sel[1] = mods;
            upd.run();
            return true;
        });
        s.primaryButton("حفظ", v -> {
            Map<String, int[]> mm = shortcuts(a);
            for (String k : new ArrayList<>(mm.keySet())) {
                int[] x = mm.get(k);
                if (!k.equals(act[0]) && x[0] == sel[0] && x[1] == sel[1]) mm.remove(k);
            }
            mm.put(act[0], sel.clone());
            saveShortcuts(a, mm);
            s.dismiss();
            p.changed();
        });
        TextView none = Ui.textButton(a, "بدون اختصار", Ui.ACCENT, v -> {
            Map<String, int[]> mm = shortcuts(a);
            mm.remove(act[0]);
            saveShortcuts(a, mm);
            s.dismiss();
            p.changed();
        });
        s.footer.addView(none, Ui.lp(Ui.MATCH, Ui.WRAP));
        s.show();
    }

    static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return -1;
    }

    static View pickRow(Activity a, String title, TextView val, Runnable onClick) {
        LinearLayout r = Ui.hbox(a);
        r.setPaddingRelative(Ui.dp(a, 22), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 12));
        r.setMinimumHeight(Ui.dp(a, 54));
        r.addView(Ui.text(a, title, 15, 500, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
        r.addView(val);
        Ui.pressable(r, 1f);
        r.setContentDescription(title);
        r.setOnClickListener(v -> onClick.run());
        return r;
    }
}
