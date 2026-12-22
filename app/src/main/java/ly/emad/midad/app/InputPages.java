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
        p.toggle("gesture", "الكتابة بالسحب", "مرّر إصبعك على الأحرف دون رفعه", true)
                .enabledWhen(() -> !Prefs.b(a, "swipe1_on", false));
        p.toggle("glide_delete_letter", "الحذف حرفاً حرفاً بعد السحب", "زر الحذف بعد كلمة كتبتها بالسحب يحذف آخر حرف فقط، بدل الكلمة كاملة", false)
                .enabledWhen(() -> Prefs.b(a, "gesture", true) && !Prefs.b(a, "swipe1_on", false));

        p.section("إيماءات أخرى");
        p.chipsInt("space_swipe", "السحب على زر المسافة", "اضغط مطوّلاً على المسافة ثم اسحب لتحريك المؤشر دائماً", new int[]{0, 1, 2}, new String[]{"إيقاف", "تبديل اللغة", "تحريك المؤشر"}, 1);
        p.toggle("cursor_lens", "عدسة المؤشر", "اضغط مطوّلاً على المسافة واسحب: تظهر عدسة فوق الأزرار تكبّر الكلام حول المؤشر، يمشي حرفاً حرفاً، ولو سرّعت يمشي كلمة كلمة", true);
        p.toggle("delete_swipe", "الحذف بالسحب", "اسحب من زر الحذف لتحديد كلمات وحذفها", true);
        p.toggle("fast_delete", "الحذف السريع", "الضغط المطوّل على زر الحذف يمسح كلمات كاملة من البداية بدل الحروف", false);
        p.slider("long_press", "مدة الضغط المطوّل", null, 150, 700, 300, " ms");
        p.toggle("long_press_letters", "الحرف أولاً في الضغط المطوّل", "اضغط مطوّلاً وارفع إصبعك دون سحب ليُكتب الحرف، مثل أ من ا وئ من ى، بدل الرمز أو التاريخ. الأرقام تبقى كما هي", false);

        p.section("السحب بإصبعين");
        p.choice("swipe2_up", "لفوق ↑", null, ACTION_IDS, ACTION_LABELS, "select_all");
        p.choice("swipe2_down", "لتحت ↓", null, ACTION_IDS, ACTION_LABELS, "copy");
        p.choice("swipe2_right", "لليمين →", null, ACTION_IDS, ACTION_LABELS, "none");
        p.choice("swipe2_left", "لليسار ←", null, ACTION_IDS, ACTION_LABELS, "none");
        p.note("ضع إصبعين على الأزرار واسحبهما معاً بنفس الاتجاه. ولو ضغطت مطوّلاً بإصبعين على المسافة تظهر قائمة التحديد والنسخ واللصق.");

        p.section("إيماءات إضافية");
        p.toggle("swipe1_on", "السحب بإصبع واحد", "اسحب من أي حرف لتنفيذ أمر. تتوقف الكتابة بالسحب ما دام هذا الخيار يعمل", false);
        p.choice("swipe1_up", "لفوق ↑", null, ACTION_IDS, ACTION_LABELS, "none").when(() -> Prefs.b(a, "swipe1_on", false));
        p.choice("swipe1_down", "لتحت ↓", null, ACTION_IDS, ACTION_LABELS, "none").when(() -> Prefs.b(a, "swipe1_on", false));
        p.choice("swipe1_right", "لليمين →", null, ACTION_IDS, ACTION_LABELS, "none").when(() -> Prefs.b(a, "swipe1_on", false));
        p.choice("swipe1_left", "لليسار ←", null, ACTION_IDS, ACTION_LABELS, "delete_word").when(() -> Prefs.b(a, "swipe1_on", false));
        p.toggle("flick_words", "الكلمات المقترحة فوق الأزرار", "تظهر كل كلمة فوق زر حرفها التالي، واسحب من ذلك الزر لفوق لكتابتها", false);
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
        java.util.function.BooleanSupplier vib = () -> Prefs.b(a, "vibrate", true);
        boolean amp;
        try { Vibrator v = a.getSystemService(Vibrator.class); amp = v != null && v.hasAmplitudeControl(); } catch (Throwable e) { amp = false; }
        final boolean hasAmp = amp;
        p.toggle("vibrate", "الاهتزاز", null, true);
        p.chipsBool("vibrate_only_silent", "متى يهتز", null, "دائماً", "عند الصامت فقط", false)
                .sub(() -> Prefs.b(a, "vibrate_only_silent", false) ? "يهتز والهاتف على الصامت أو الاهتزاز، ولا يهتز إذا كان الرنين يعمل" : null)
                .when(vib);
        p.chipsCustom("نوع الاهتزاز", null, new String[]{"نقرة الهاتف", "مخصص"}, () -> vibrateSystem(a) ? 0 : 1,
                i -> Prefs.put(a, "vibrate_system", i == 0))
                .sub(() -> vibrateSystem(a) ? "اهتزاز الأزرار الخاص بهاتفك، مثل Gboard: يُحس على كل الهواتف. الشدة تختار بين نقرة خفيفة وعادية وقوية"
                        : "مدتك وشدتك. إذا لم تحس به فارفع المدة، فبعض الهواتف لا تهتز لنبضة قصيرة جداً")
                .when(vib);
        p.slider("vibrate_ms", "مدة الاهتزاز", null, 1, 60, 8, " ms").when(() -> vib.getAsBoolean() && !vibrateSystem(a));
        p.slider("vibrate_strength", "شدة الاهتزاز", null, 10, 100, 60, "%").when(() -> vib.getAsBoolean() && (vibrateSystem(a) || hasAmp));

        p.section("الصوت");
        java.util.function.BooleanSupplier snd = () -> Prefs.b(a, "sound", true);
        p.toggle("sound", "صوت عند الضغط", null, true);
        p.choiceInt("sound_style", "نوع الصوت", "«النظام» يتبع إعداد أصوات اللمس في الهاتف", new int[]{0, 1, 2, 3, 4, 5},
                new String[]{"نقرة", "كاتبة", "فقاعة", "خشبي", "النظام", "آيفون"}, 0).when(snd);
        p.slider("sound_vol", "مستوى الصوت", null, 5, 100, 13, "%").when(snd);
        p.cardNote("لا يصدر صوت عندما يكون الهاتف على الصامت أو الاهتزاز.");

        p.section("متى").when(() -> snd.getAsBoolean() || vib.getAsBoolean());
        p.view(matrix(p));
        p.cardNote("فعّل الصوت أو الاهتزاز من الأعلى أولاً، ثم اختر متى يعمل كل منهما.");

        if (!Staging.active(a)) { // inside «تجربة حية» the docked test keyboard plays the unsaved sound and vibration
            p.section("جرّب");
            p.testField("اكتب هنا للتجربة…");
        }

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
    // اختصارات الكيبورد الخارجي (see HwShortcuts)
    // =====================================================================================
    static void hwShortcuts(Page p) {
        Activity a = p.act;
        p.owns("hard_kb_shortcuts_enabled", "hard_kb_shortcuts");
        p.toggle("hard_kb_shortcuts_enabled", "تفعيل اختصارات الكيبورد الخارجي", null, true);
        p.space(4);
        for (String[] act : HwShortcuts.ACTIONS) {
            p.nav(act[1], null, act[2], () -> editShortcut(p, act)).sub(() -> HwShortcuts.combo(HwShortcuts.load(a).get(act[0])));
        }
    }

    /** Dialog: press the combination on the external keyboard, or pick the key (first item «بدون اختصار») and the modifiers. */
    static void editShortcut(Page p, String[] act) {
        Activity a = p.act;
        int[] cur = HwShortcuts.load(a).get(act[0]);
        final int[] sel = cur == null ? new int[]{0, HwShortcuts.ALT} : cur.clone();
        Sheets.Sheet s = new Sheets.Sheet(a, act[1]);
        s.body.addView(Ui.note(a, "اضغط الاختصار على الكيبورد الخارجي أو اختر مفاتيحه هنا."));
        String[] keyLabels = new String[HwShortcuts.KEYS.length + 1];
        keyLabels[0] = "بدون اختصار";
        for (int i = 0; i < HwShortcuts.KEYS.length; i++) keyLabels[i + 1] = HwShortcuts.keyName(HwShortcuts.KEYS[i]);
        String[] modLabels = new String[HwShortcuts.MODS.length];
        for (int i = 0; i < modLabels.length; i++) modLabels[i] = HwShortcuts.modName(HwShortcuts.MODS[i]);
        TextView keyVal = Ui.text(a, "", 14, 600, Ui.ACCENT), modVal = Ui.text(a, "", 14, 600, Ui.ACCENT);
        TextView conflict = Ui.note(a, "");
        conflict.setTextColor(Ui.DANGER);
        View[] modRow = new View[1];
        TextView[] save = new TextView[1];
        Runnable upd = () -> {
            int ki = HwShortcuts.indexOf(HwShortcuts.KEYS, sel[0]);
            keyVal.setText(keyLabels[ki + 1]);
            int mi = Math.max(0, HwShortcuts.indexOf(HwShortcuts.MODS, sel[1]));
            modVal.setText(modLabels[mi]);
            modRow[0].setVisibility(sel[0] != 0 ? View.VISIBLE : View.GONE);
            String other = null;
            if (sel[0] != 0) for (Map.Entry<String, int[]> e : HwShortcuts.load(a).entrySet())
                if (!e.getKey().equals(act[0]) && e.getValue()[0] == sel[0] && e.getValue()[1] == sel[1]) other = e.getKey();
            conflict.setText(other == null ? "" : "هذا الاختصار معيّن لـ " + HwShortcuts.title(other) + ".");
            conflict.setVisibility(other == null ? View.GONE : View.VISIBLE);
            if (save[0] != null) { save[0].setEnabled(other == null); save[0].setAlpha(other == null ? 1f : 0.4f); }
        };
        s.body.addView(pickRow(a, "المفتاح", keyVal, () -> Sheets.pick(a, "المفتاح", keyLabels, HwShortcuts.indexOf(HwShortcuts.KEYS, sel[0]) + 1,
                i -> { sel[0] = i == 0 ? 0 : HwShortcuts.KEYS[i - 1]; upd.run(); })));
        modRow[0] = pickRow(a, "مفاتيح التعديل", modVal, () -> Sheets.pick(a, "مفاتيح التعديل", modLabels,
                Math.max(0, HwShortcuts.indexOf(HwShortcuts.MODS, sel[1])), i -> { sel[1] = HwShortcuts.MODS[i]; upd.run(); }));
        s.body.addView(modRow[0]);
        s.body.addView(conflict);
        s.dialog.setOnKeyListener((d, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            int mods = HwShortcuts.mods(ev);
            if (HwShortcuts.indexOf(HwShortcuts.KEYS, code) < 0 || HwShortcuts.indexOf(HwShortcuts.MODS, mods) < 0) return false;
            sel[0] = code;
            sel[1] = mods;
            upd.run();
            return true;
        });
        save[0] = s.primaryButton("حفظ", v -> {
            Map<String, int[]> mm = HwShortcuts.load(a);
            if (sel[0] == 0) mm.remove(act[0]); else mm.put(act[0], sel.clone());
            HwShortcuts.save(a, mm);
            s.dismiss();
            p.changed();
        });
        TextView cancel = Ui.textButton(a, "إلغاء", Ui.ACCENT, v -> s.dismiss());
        s.footer.addView(cancel, Ui.lp(Ui.MATCH, Ui.WRAP));
        upd.run();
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
