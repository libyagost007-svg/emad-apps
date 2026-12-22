package ly.emad.midad.smart;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.speech.RecognitionService;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.app.Page;
import ly.emad.midad.app.Pages;
import ly.emad.midad.core.Prefs;

/** Settings pages of the smart area. */
public final class SmartPages {
    private SmartPages() { }

    static void register() {
        Pages.register("translate", "الترجمة", SmartPages::translate);
        Pages.register("ai", "AI Keyboard", SmartPages::ai);
        Pages.register("ai_tools", "أدوات المساعد", SmartPages::aiTools);
        Pages.register("ai_voice", "الكتابة بالصوت بالذكاء الاصطناعي", SmartPages::aiVoice);
        Pages.register("voice", "الكتابة بالصوت", SmartPages::voice);
        Pages.register("passwords", "كلمات المرور", SmartPages::passwords);
        Pages.register("my_stickers", "ملصقاتي", SmartPages::myStickers);
    }

    // ================================================================ translate
    static void translate(Page p) {
        Activity a = p.act;
        p.section("الترجمة")
                .toggle("select_translate", "ترجمة في قائمة تحديد النص", "تظهر «ترجمة» عند تحديد نص في أي تطبيق", false)
                .toggle("enter_translate", "ترجمة فورية بالضغط المطوّل على زر الإدخال", "يترجم السطر قبل المؤشر في مكانه، واضغط حذف بعدها مباشرة لترجع", false)
                .toggle("tr_online", "ترجمة أدق عبر الإنترنت", "لقائمة تحديد النص وشاشة الترجمة", true)
                .toggle("tr_keyboard_online", "ترجمة الكيبورد عبر الإنترنت", "لوحة الترجمة داخل الكيبورد، وإلا تُترجم على جهازك", false)
                .toggle("translate_ai", "الترجمة بالذكاء الاصطناعي", "بمفتاح المساعد إن وُجد، وإلا بالطرق الأخرى", true)
                .toggle("translate_suggest", "اقتراحات أثناء الترجمة", null, true)
                .onChange(() -> syncSelectAlias(a))
                .owns("select_translate", "enter_translate", "tr_online", "tr_keyboard_online", "translate_ai", "translate_suggest", "tr_from", "tr_to");
        p.section("مفتاح Google Cloud")
                .nav("مفتاح Google Cloud Translation", Translator.cloudKey(a) != null ? "محفوظ ✓" : "اختياري", "key", () -> cloudKey(a))
                .note("اختياري: يُستخدم مفتاحك عند تعذّر الترجمة المجانية عبر الإنترنت. يُحفظ مشفّراً على هذا الهاتف فقط، ولا يدخل في النسخ الاحتياطي ولا المزامنة.");
        p.section("لغات الترجمة بدون إنترنت")
                .view(new PacksView(a))
                .note("كل لغة نحو 30 ميغابايت وتُنزّل مرة واحدة. الإنجليزية موجودة دائماً، وتحتاج الترجمة لغتي المصدر والهدف معاً.");
    }

    /** The selection-menu entry is an activity-alias that is off until the user turns it on. */
    public static void syncSelectAlias(Context c) {
        boolean on = Prefs.b(c, "select_translate", false);
        try {
            c.getPackageManager().setComponentEnabledSetting(new ComponentName(c.getPackageName(), "ly.emad.midad.smart.TranslateSelection"),
                    on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } catch (Exception ignored) { }
    }

    static void cloudKey(Activity a) {
        LinearLayout box = PanelUi.col(a);
        EditText e = AppUi.field(a, "الصق المفتاح هنا", "", false);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        box.addView(e);
        TextView paste = AppUi.secondary(a, "لصق", v -> e.setText(SmartBus.clip(a).trim()));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = AppUi.dp(a, 8);
        box.addView(paste, lp);
        if (Translator.cloudKey(a) != null) box.addView(AppUi.secondary(a, "حذف المفتاح", v -> { Translator.setCloudKey(a, null); AppUi.toast(a, "حُذف المفتاح"); }), lp);
        AppUi.dialog(a, "مفتاح Google Cloud", "أنشئ مفتاحاً لـ Cloud Translation API من Google Cloud Console والصقه هنا.", box, "حفظ", () -> {
            String k = e.getText().toString().trim();
            if (k.isEmpty()) return;
            AppUi.toast(a, "جارٍ التجربة…");
            Net.io(() -> {
                String err = Translator.testCloud(k);
                Net.ui(() -> {
                    if (err == null) { Translator.setCloudKey(a, k); AppUi.toast(a, "حُفظ المفتاح، يعمل ✓"); }
                    else AppUi.dialog(a, "لم يُحفظ المفتاح", err, null, "حسناً", null, null);
                });
            });
        }, "إلغاء");
    }

    /** Offline packs: state per language, download / delete. */
    static class PacksView extends LinearLayout {
        final Activity a;
        PacksView(Activity a) {
            super(a);
            this.a = a;
            setOrientation(VERTICAL);
            load();
        }

        void load() {
            removeAllViews();
            MlBridge ml = Ml.get();
            if (ml == null) { addView(AppUi.note(a, Ml.MISSING)); return; }
            TextView wait = AppUi.text(a, "جارٍ التحميل…", 13, AppUi.pal(a).muted, false);
            wait.setPadding(AppUi.dp(a, 18), AppUi.dp(a, 14), AppUi.dp(a, 18), AppUi.dp(a, 14));
            addView(wait);
            ml.translateModels(a, new MlBridge.Cb<List<String>>() {
                @Override public void ok(List<String> have) { build(have); }
                @Override public void err(String msg) { build(new ArrayList<>()); }
            });
        }

        void build(List<String> have) {
            removeAllViews();
            AppUi.Pal p = AppUi.pal(a);
            for (int i = 0; i < Langs.CODES.length; i++) {
                String code = Langs.CODES[i];
                boolean ready = code.equals("en") || have.contains(code);
                if (i > 0) addView(AppUi.divider(a));
                LinearLayout r = PanelUi.row(a);
                r.setPadding(AppUi.dp(a, 18), AppUi.dp(a, 10), AppUi.dp(a, 18), AppUi.dp(a, 10));
                LinearLayout tx = PanelUi.col(a);
                tx.addView(AppUi.text(a, Langs.NAMES[i], 15, p.text, false));
                tx.addView(AppUi.text(a, ready ? "✓ جاهزة" : "يحتاج تنزيل", 12, ready ? p.ok : p.muted, false));
                r.addView(tx, new LayoutParams(0, -2, 1));
                if (!code.equals("en")) {
                    TextView b = AppUi.text(a, ready ? "حذف" : "تنزيل", 14, ready ? p.danger : p.accent, true);
                    b.setPadding(AppUi.dp(a, 12), AppUi.dp(a, 6), AppUi.dp(a, 12), AppUi.dp(a, 6));
                    b.setBackground(PanelUi.round(a, p.field, 99));
                    b.setOnClickListener(v -> {
                        b.setText(ready ? "…" : "جارٍ التنزيل…");
                        b.setEnabled(false);
                        MlBridge.Cb<Boolean> done = new MlBridge.Cb<Boolean>() {
                            @Override public void ok(Boolean x) { load(); }
                            @Override public void err(String msg) { AppUi.toast(a, msg == null ? "تعذّر التنزيل" : msg); load(); }
                        };
                        if (ready) Ml.get().deleteTranslateModel(a, code, done);
                        else Ml.get().downloadTranslateModel(a, code, done);
                    });
                    r.addView(b);
                }
                addView(r);
            }
        }
    }

    // ================================================================ AI
    static void ai(Page p) {
        Activity a = p.act;
        AiKeyView kv = new AiKeyView(a);
        p.section("المزوّد")
                .choice("ai_provider", "مزوّد الذكاء الاصطناعي", null, providerIds(), providerNames(), "gemini")
                .onChange(kv::refresh)
                .view(kv)
                .note("المفتاح يُحفظ مشفّراً على هذا الهاتف فقط، ولا يدخل في النسخ الاحتياطي ولا المزامنة. ويُرسل نصك مباشرة من جوالك إلى المزوّد الذي اخترته فقط عند ضغطك على أداة.");
        p.note("مفاتيح Gemini المجانية قد تستخدم Google طلباتها لتحسين خدماتها، فلا ترسل بها معلومات حساسة.");
        TextView usage = AppUi.text(a, Ai.usageText(a), 13, AppUi.pal(a).sub, false);
        usage.setPadding(AppUi.dp(a, 18), AppUi.dp(a, 14), AppUi.dp(a, 18), AppUi.dp(a, 6));
        p.section("الاستخدام")
                .view(usage)
                .button("تصفير العداد", () -> { Ai.resetUsage(a); usage.setText(Ai.usageText(a)); });
        String about = Prefs.s(a, "ai_about", "");
        p.section("عنّي")
                .nav("عنّي", about == null || about.isEmpty() ? "مثلاً: أكتب باللهجة الليبية، وأحب الردود القصيرة" : about, "user", () -> aboutDialog(a))
                .toggle("ai_learn", "يتعلّم من اختياراتك", "يتذكر آخر ما أدرجته لكل أداة ليقترب من أسلوبك", true)
                .button("مسح ما تعلّمه (" + AiActions.learnedCount(a) + ")", () -> { AiActions.forget(a); AppUi.toast(a, "مُسح ما تعلّمه المساعد"); });
        p.section("المزيد")
                .toggle("ai_auto_check", "التدقيق التلقائي", "بعد توقفك عن الكتابة ثانيتين يقترح تصحيح الفقرة في الشريط (يستهلك من حدّ مفتاحك، ولا يعمل في كلمات المرور ووضع التخفي)", false)
                .link("أدوات المساعد", "أظهر الأدوات أو أخفها، عدّل أوامرها، أو أضف أداتك", "sparkle", "ai_tools")
                .link("الكتابة بالصوت بالذكاء الاصطناعي", "Whisper أو Gemini بمفتاحك", "mic", "ai_voice")
                .toggle("translate_ai", "الترجمة بالذكاء الاصطناعي", "تترجم أداة الترجمة بالمساعد عند وجود مفتاح", true)
                .owns("ai_provider", "ai_learn", "ai_auto_check", "translate_ai", "ai_about");
    }

    static String[] providerIds() { String[] s = new String[Ai.PROVIDERS.length]; for (int i = 0; i < s.length; i++) s[i] = Ai.PROVIDERS[i].id; return s; }
    static String[] providerNames() { String[] s = new String[Ai.PROVIDERS.length]; for (int i = 0; i < s.length; i++) s[i] = Ai.PROVIDERS[i].name; return s; }

    static void aboutDialog(Activity a) {
        EditText e = AppUi.field(a, "مثلاً: أكتب باللهجة الليبية، وأحب الردود القصيرة", Prefs.s(a, "ai_about", ""), true);
        AppUi.dialog(a, "عنّي", "يقرأه المساعد مع كل طلب ليكتب بأسلوبك.", e, "حفظ", () -> { Prefs.put(a, "ai_about", e.getText().toString().trim()); AppUi.toast(a, "حُفظ"); }, "إلغاء");
    }

    /** Key status, get / paste / delete key, model, server URL, and "test the assistant". */
    static class AiKeyView extends LinearLayout {
        final Activity a;
        AiKeyView(Activity a) { super(a); this.a = a; setOrientation(VERTICAL); refresh(); }

        void refresh() {
            removeAllViews();
            AppUi.Pal p = AppUi.pal(a);
            Ai.Provider pr = Ai.provider(a);
            String k = Ai.key(a);
            boolean has = k != null && !k.isEmpty();
            addView(AppUi.divider(a));
            addView(AppUi.navRow(a, "key", has ? "المفتاح محفوظ ✓" : "أضف مفتاحك", has ? "•••• " + k.substring(Math.max(0, k.length() - 4)) + "  ·  اضغط لتغييره" : "الصق مفتاح " + pr.name, v -> keyDialog()));
            if (pr.keyPage != null) {
                addView(AppUi.divider(a));
                addView(AppUi.navRow(a, "web", "احصل على مفتاح", pr.keyPage.replace("https://", ""), v -> {
                    try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(pr.keyPage))); } catch (Exception ignored) { }
                }));
            }
            if (pr.id.equals("custom")) {
                addView(AppUi.divider(a));
                String url = Prefs.s(a, "ai_url", "");
                addView(AppUi.navRow(a, "web", "رابط الخادم", url == null || url.isEmpty() ? "https://example.com/v1" : url, v -> {
                    EditText e = AppUi.field(a, "https://example.com/v1", Prefs.s(a, "ai_url", ""), false);
                    AppUi.dialog(a, "رابط الخادم", "خادم متوافق مع واجهة OpenAI (‎/chat/completions).", e, "حفظ", () -> { Prefs.put(a, "ai_url", e.getText().toString().trim()); refresh(); }, "إلغاء");
                }));
            }
            addView(AppUi.divider(a));
            addView(AppUi.navRow(a, "ai", "النموذج", Ai.model(a), v -> modelSheet()));
            addView(AppUi.divider(a));
            TextView test = AppUi.text(a, "جرّب المساعد", 15, p.accent, true);
            test.setPadding(AppUi.dp(a, 18), AppUi.dp(a, 14), AppUi.dp(a, 18), AppUi.dp(a, 14));
            test.setOnClickListener(v -> test(test));
            addView(test);
            if (has) {
                addView(AppUi.divider(a));
                TextView del = AppUi.text(a, "حذف المفتاح", 15, p.danger, false);
                del.setPadding(AppUi.dp(a, 18), AppUi.dp(a, 14), AppUi.dp(a, 18), AppUi.dp(a, 14));
                del.setOnClickListener(v -> AppUi.dialog(a, "حذف المفتاح؟", "يتوقف المساعد حتى تضيف مفتاحاً.", null, "حذف", () -> { Ai.setKey(a, pr.id, null); refresh(); }, "إلغاء"));
                addView(del);
            }
        }

        void keyDialog() {
            Ai.Provider pr = Ai.provider(a);
            LinearLayout box = PanelUi.col(a);
            EditText e = AppUi.field(a, "الصق المفتاح هنا", "", false);
            e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            box.addView(e);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = AppUi.dp(a, 8);
            box.addView(AppUi.secondary(a, "لصق", v -> e.setText(SmartBus.clip(a).trim())), lp);
            AppUi.dialog(a, "مفتاح " + pr.name, "يُحفظ مشفّراً على هذا الهاتف فقط.", box, "حفظ", () -> {
                String k = e.getText().toString().trim();
                if (k.isEmpty()) return;
                if (!Ai.setKey(a, pr.id, k)) { AppUi.toast(a, "تعذّر حفظ المفتاح"); return; }
                AppUi.toast(a, "حُفظ المفتاح");
                refresh();
            }, "إلغاء");
        }

        void modelSheet() {
            Ai.Provider pr = Ai.provider(a);
            String cur = Ai.model(a);
            int n = pr.models.length;
            String[] labels = new String[n + 1], subs = new String[n + 1];
            int sel = n;
            for (int i = 0; i < n; i++) { labels[i] = pr.models[i]; subs[i] = pr.labels[i]; if (pr.models[i].equals(cur)) sel = i; }
            labels[n] = "نموذج آخر…";
            subs[n] = sel == n ? cur : "اكتب اسم أي نموذج";
            AppUi.sheet(a, "النموذج", labels, subs, sel, idx -> {
                if (idx < n) { Prefs.put(a, "ai_model_" + pr.id, pr.models[idx]); refresh(); return; }
                EditText e = AppUi.field(a, "model-name", cur, false);
                AppUi.dialog(a, "نموذج آخر", null, e, "حفظ", () -> { Prefs.put(a, "ai_model_" + pr.id, e.getText().toString().trim()); refresh(); }, "إلغاء");
            });
        }

        void test(TextView t) {
            if (!Ai.hasKey(a)) { AppUi.toast(a, "أضف المفتاح أولاً"); return; }
            t.setText("جارٍ التجربة…");
            Net.io(() -> {
                try {
                    String r = Ai.complete(a.getApplicationContext(), AiActions.system(a, AiActions.BUILTIN[0], "en"), "Helo, how are yuo today?");
                    Net.ui(() -> { t.setText("جرّب المساعد"); AppUi.dialog(a, "يعمل ✓", r, null, "حسناً", null, null); });
                } catch (Ai.AiError e) {
                    Net.ui(() -> { t.setText("جرّب المساعد"); AppUi.dialog(a, "لم ينجح", e.arabic(), null, "حسناً", null, null); });
                }
            });
        }
    }

    // ================================================================ AI tools
    static void aiTools(Page p) {
        Activity a = p.act;
        p.section("أدوات المساعد");
        for (AiActions.Action ac : AiActions.BUILTIN) {
            p.toggle("ai_show_" + ac.id, ac.label, null, true);
            p.nav("تعديل أمر «" + ac.label + "»", null, "edit", () -> editPrompt(a, ac));
        }
        p.note("أخفِ ما لا تستخدمه، أو عدّل أمر أي أداة بكلماتك.");
        p.section("أدواتك").view(new CustomTools(a)).note("في الأمر اكتب %1$s ليُستبدل بلغة الترجمة.");
        List<String> keys = new ArrayList<>();
        for (AiActions.Action ac : AiActions.BUILTIN) { keys.add("ai_show_" + ac.id); keys.add("ai_prompt_" + ac.id); }
        keys.add("ai_custom");
        p.owns(keys.toArray(new String[0]));
    }

    static void editPrompt(Activity a, AiActions.Action ac) {
        LinearLayout box = PanelUi.col(a);
        EditText e = AppUi.field(a, "الأمر", AiActions.prompt(a, ac), true);
        e.setMaxLines(8);
        box.addView(e);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = AppUi.dp(a, 8);
        box.addView(AppUi.secondary(a, "الرجوع للأمر الأصلي", v -> e.setText(ac.original)), lp);
        AppUi.dialog(a, ac.label, "ما تطلبه من المساعد في هذه الأداة.", box, "حفظ", () -> {
            String s = e.getText().toString().trim();
            Prefs.put(a, "ai_prompt_" + ac.id, s.equals(ac.original) ? null : s);
            AppUi.toast(a, "حُفظ");
        }, "إلغاء");
    }

    static class CustomTools extends LinearLayout {
        final Activity a;
        CustomTools(Activity a) { super(a); this.a = a; setOrientation(VERTICAL); build(); }

        void build() {
            removeAllViews();
            boolean any = false;
            for (AiActions.Action ac : AiActions.all(a)) {
                if (!ac.custom) continue;
                if (any) addView(AppUi.divider(a));
                addView(AppUi.navRow(a, "sparkle", ac.label, ac.original.length() > 60 ? ac.original.substring(0, 60) + "…" : ac.original, v -> edit(ac)));
                any = true;
            }
            if (any) addView(AppUi.divider(a));
            addView(AppUi.navRow(a, "plus", "أداة جديدة", "اسم وأمر من عندك", v -> edit(null)));
        }

        void edit(AiActions.Action ac) {
            LinearLayout box = PanelUi.col(a);
            EditText name = AppUi.field(a, "اسم الأداة", ac == null ? "" : ac.label, false);
            EditText prompt = AppUi.field(a, "الأمر، مثلاً: حوّل النص إلى نقاط مرتبة", ac == null ? "" : ac.original, true);
            box.addView(name);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = AppUi.dp(a, 8);
            box.addView(prompt, lp);
            final int[] src = {ac == null ? AiActions.FIELD : ac.src};
            TextView srcBtn = AppUi.secondary(a, srcLabel(src[0]), null);
            srcBtn.setOnClickListener(v -> { src[0] = (src[0] + 1) % 3; srcBtn.setText(srcLabel(src[0])); });
            box.addView(srcBtn, lp);
            if (ac != null) box.addView(AppUi.secondary(a, "حذف الأداة", v -> { AiActions.saveCustom(a, ac.id, null, null, 0); build(); }), lp);
            AppUi.dialog(a, ac == null ? "أداة جديدة" : ac.label, null, box, "حفظ", () -> {
                String n = name.getText().toString().trim(), pr = prompt.getText().toString().trim();
                if (n.isEmpty() || pr.isEmpty()) { AppUi.toast(a, "اكتب الاسم والأمر"); return; }
                AiActions.saveCustom(a, ac == null ? "c" + System.currentTimeMillis() : ac.id, n, pr, src[0]);
                build();
            }, "إلغاء");
        }

        static String srcLabel(int s) { return s == AiActions.CLIP ? "تعمل على: النص المنسوخ" : s == AiActions.REQUEST ? "تعمل على: طلب تكتبه" : "تعمل على: نص الحقل"; }
    }

    // ================================================================ AI voice
    static void aiVoice(Page p) {
        Activity a = p.act;
        Ai.Provider pr = Ai.provider(a);
        p.section("الكتابة بالصوت بالذكاء الاصطناعي")
                .toggle("ai_voice", "الكتابة بالصوت بالذكاء الاصطناعي", "يسجّل صوتك ويحوّله إلى نص بمفتاح المساعد (أدق مع اللهجات)", false);
        String[] models = AiVoice.models(pr.id);
        if (models != null) p.choice("ai_voice_model_" + pr.id, "نموذج تحويل الكلام", pr.name, models, AiVoice.modelLabels(pr.id), models[0]);
        p.toggle("ai_voice_auto_lang", "اكتشاف اللغة تلقائياً", "بدل لغة الكيبورد الحالية", false)
                .owns("ai_voice", "ai_voice_auto_lang", "ai_voice_model_" + pr.id);
        if (!Ai.hasKey(a)) p.note("أضف مفتاح المساعد أولاً من صفحة AI Keyboard.").link("AI Keyboard", "إضافة المفتاح", "ai", "ai");
        else if (models == null) p.note(pr.name + " لا يحوّل الكلام إلى نص. اختر Gemini أو Groq أو OpenAI في صفحة AI Keyboard.");
        else p.note("Groq مجاني بحد يومي، وهو الأسرع. Gemini ثابت ودقيق.");
    }

    // ================================================================ voice
    static void voice(Page p) {
        Activity a = p.act;
        List<String> vals = new ArrayList<>(), labels = new ArrayList<>();
        vals.add("");
        labels.add("محرك الهاتف");
        PackageManager pm = a.getPackageManager();
        for (ResolveInfo r : pm.queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE), 0)) {
            vals.add(new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name).flattenToString());
            labels.add(String.valueOf(r.loadLabel(pm)));
        }
        boolean mic = a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        p.section("الكتابة بالصوت")
                .toggle("voice_in_keyboard", "الكتابة بالصوت داخل الكيبورد", "يظهر المايك داخل الكيبورد بدل الانتقال لكيبورد آخر", true)
                .toggle("voice_tones", "نغمة بداية الاستماع ونهايته", null, false)
                .toggle("voice_keep_keys", "إبقاء الأزرار أثناء الكتابة بالصوت", "المايك في الشريط، وأي ضغطة توقف الاستماع", false)
                .choice("voice_service", "محرك التعرّف على الكلام", "إن فشل المحرك يُجرّب محرك آخر", vals.toArray(new String[0]), labels.toArray(new String[0]), "")
                .nav("السماح بالميكروفون", mic ? "مسموح ✓" : "مطلوب للكتابة بالصوت", "mic", () -> a.startActivity(new Intent(a, VoicePermissionActivity.class)))
                .owns("voice_in_keyboard", "voice_tones", "voice_keep_keys", "voice_service");
        p.section("بالذكاء الاصطناعي").link("الكتابة بالصوت بالذكاء الاصطناعي", "Whisper أو Gemini بمفتاحك", "ai", "ai_voice");
    }

    // ================================================================ passwords
    static void passwords(Page p) {
        Activity a = p.act;
        p.section("كلمات المرور")
                .nav("افتح كلمات المرور", "حساباتك وبطاقاتك والآيبان، تكتبها بالبصمة", "password", () -> a.startActivity(new Intent(a, VaultActivity.class)))
                .nav("الملء التلقائي", "املأ الحسابات في التطبيقات والمواقع", "lock", () -> a.startActivity(new Intent(a, VaultActivity.class).putExtra(VaultActivity.EXTRA_TAB, 4)))
                .nav("استيراد من ملف CSV", "من Google وBitwarden و1Password وغيرها", "upload", () -> a.startActivity(new Intent(a, VaultActivity.class).putExtra(VaultActivity.EXTRA_TAB, 6)))
                .toggle("vault_suggest", "اقتراح الحسابات والبطاقات في الشريط", "في حقول الدخول والدفع", true)
                .owns("vault_suggest");
        p.note("تُحفظ مشفّرة على هذا الهاتف فقط بمفتاح لا يعمل إلا بعد البصمة أو رمز الجوال، ولا تدخل في النسخ الاحتياطي ولا المزامنة، وتُكتب في الحقل مباشرة دون الحافظة. رمز الأمان (CVV) لا يُحفظ أبداً.");
    }

    // ================================================================ my stickers
    static void myStickers(Page p) {
        Activity a = p.act;
        p.section("اصنع جديد")
                .nav("ملصق", "من صورة أو كلام أو رسم أو إيموجي", "sticker", () -> a.startActivity(new Intent(a, StickerMakerActivity.class)))
                .nav("GIF من فيديو", "مقطع من 2 إلى 6 ثوانٍ", "camera", () -> a.startActivity(new Intent(a, GifMakerActivity.class)));
        p.section("ملصقاتي").fullView(new StickerGrid(a)).note("اضغط مطولاً على ملصق لحذفه.");
    }

    /** Grid of my stickers & GIFs; reloads when the page comes back to front. */
    static class StickerGrid extends GridLayout {
        final Activity a;
        int count = -1;
        StickerGrid(Activity a) {
            super(a);
            this.a = a;
            setColumnCount(4);
            setPadding(AppUi.dp(a, 12), AppUi.dp(a, 4), AppUi.dp(a, 12), AppUi.dp(a, 4));
            load();
        }

        @Override public void onWindowFocusChanged(boolean f) {
            super.onWindowFocusChanged(f);
            if (f && Stickers.mine(a).size() != count) load();
        }

        void load() {
            removeAllViews();
            List<File> l = Stickers.mine(a);
            count = l.size();
            AppUi.Pal p = AppUi.pal(a);
            if (l.isEmpty()) {
                TextView e = AppUi.text(a, "لا توجد ملصقات بعد", 14, p.muted, false);
                e.setGravity(Gravity.CENTER);
                e.setPadding(0, AppUi.dp(a, 24), 0, AppUi.dp(a, 24));
                LayoutParams lp = new LayoutParams(spec(UNDEFINED, 1), spec(0, 4, 1f));
                lp.width = 0;
                addView(e, lp);
                return;
            }
            int gap = AppUi.dp(a, 4);
            int cell = (a.getResources().getDisplayMetrics().widthPixels - AppUi.dp(a, 24)) / 4 - 2 * gap;
            for (File f : l) {
                ImageView iv = new ImageView(a);
                iv.setScaleType(Stickers.isGif(f) ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
                iv.setBackground(AppUi.cardBg(a, p));
                iv.setClipToOutline(true);
                int pd = Stickers.isGif(f) ? 0 : AppUi.dp(a, 8);
                iv.setPadding(pd, pd, pd, pd);
                Stickers.into(iv, f, cell);
                iv.setOnLongClickListener(v -> {
                    AppUi.dialog(a, "حذف الملصق؟", null, null, "حذف", () -> { Stickers.delete(a, f); load(); }, "إلغاء");
                    return true;
                });
                LayoutParams lp = new LayoutParams();
                lp.width = cell;
                lp.height = cell;
                lp.setMargins(gap, gap, gap, gap);
                addView(iv, lp);
            }
        }
    }

}
