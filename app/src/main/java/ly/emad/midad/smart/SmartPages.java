package ly.emad.midad.smart;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.Settings;
import android.speech.RecognitionService;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.autofill.AutofillManager;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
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
import ly.emad.midad.app.Sheets;
import ly.emad.midad.app.Ui;
import ly.emad.midad.app.Widgets;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.tools.PageBits;

/** Settings pages of the smart area. Rows, order, wording and defaults follow the original screens item by item. */
public final class SmartPages {
    private SmartPages() { }

    static void register() {
        Pages.register("translate", "الترجمة", SmartPages::translate);
        Pages.register("ai", "AI Keyboard", SmartPages::ai);
        Pages.register("ai_tools", "أدوات المساعد", SmartPages::aiTools);
        Pages.register("ai_voice", "الكتابة بالصوت بالذكاء الاصطناعي", SmartPages::aiVoice);
        Pages.register("voice", "الكتابة بالصوت", SmartPages::voice);
        Pages.register("passwords", "Keyboard Pass", SmartPages::passwords);
        Pages.register("my_stickers", "ملصقاتي", SmartPages::myStickers);
    }

    // ================================================================ translate
    static boolean canOverlay(Context c) { return Settings.canDrawOverlays(c); }

    /** The bubble needs the overlay permission in the manifest; builds without it hide the row. */
    static boolean overlayDeclared(Context c) {
        try {
            String[] req = c.getPackageManager().getPackageInfo(c.getPackageName(), android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions;
            if (req != null) for (String r : req) if (android.Manifest.permission.SYSTEM_ALERT_WINDOW.equals(r)) return true;
        } catch (Exception ignored) { }
        return false;
    }

    /** Number of offline packs on the phone besides English (−1 = not read yet). */
    static volatile int packCount = -1;

    static void translate(Page p) {
        Activity a = p.act;
        p.section("");
        p.toggleCustom("زر عائم للترجمة عند النسخ", " ", () -> Prefs.b(a, "copy_bubble", false) && canOverlay(a), v -> {
            Prefs.put(a, "copy_bubble", v);
            if (v && !canOverlay(a)) {
                try { a.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + a.getPackageName()))); }
                catch (Exception e) { Sheets.toast(a, "اسمح لمِداد بالظهور فوق التطبيقات من إعدادات الهاتف"); }
            }
        }).sub(() -> !Prefs.b(a, "copy_bubble", false) || canOverlay(a)
                ? "بعد نسخ نص بلغة غير لغتك يظهر زر صغير على طرف الشاشة لبضع ثوانٍ، تضغطه فتظهر ترجمته فوق التطبيق. يعمل ومِداد هو كيبورد الهاتف، ويحتاج إذن الظهور فوق التطبيقات"
                : "اسمح لمِداد بالظهور فوق التطبيقات ثم ارجع هنا")
                .when(() -> overlayDeclared(a));
        p.toggle("select_translate", "ترجمة في قائمة تحديد النص", "عند تحديد نص في أي تطبيق تظهر «ترجمة» مع نسخ ولصق (وأحياناً تحت ⋮). في خانة الكتابة تقدر تضع الترجمة مكان النص", false)
                .toggle("enter_translate", "ترجمة فورية بالضغط المطوّل على زر الإدخال", "يترجم السطر الذي قبل المؤشر (أو النص المحدد) في مكانه بلغتَي الترجمة، ثم ترسله بزر الإدخال كالعادة. الحذف بعدها مباشرة يعيد النص كما كان. يحلّ مكان إيموجي زر الإدخال", false)
                .toggle("tr_online", "ترجمة أدق عبر الإنترنت", "يتيح ترجمة النص المحدد أو المنسوخ عبر الإنترنت.", true)
                .nav("مفتاح Google Cloud Translation", " ", "key", () -> cloudKey(a, p))
                .sub(() -> { String k = Translator.cloudKey(a); return k != null && !k.isEmpty() ? "••••" + Vault.last4(k) : "اختياري لاستخدام واجهة Google الرسمية للترجمة"; })
                .when(() -> Prefs.b(a, "tr_online", true))
                .toggle("tr_keyboard_online", "ترجمة الكيبورد عبر الإنترنت", "يرسل النص من أداة الترجمة إلى Google Cloud بمفتاحك. إذا تعذّرت الخدمة، تُستخدم حزم الجهاز.", false)
                .enabledWhen(() -> Prefs.b(a, "tr_online", true))
                .nav("لغات الترجمة بدون إنترنت", " ", "download", () -> packsSheet(a, p))
                .sub(() -> packCount <= 0 ? "الإنجليزية مدمجة. ينزّل الكيبورد اللغات الأخرى عند أول استخدام." : "على جهازك: " + packCount)
                .toggle("translate_ai", "الترجمة بالذكاء الاصطناعي", "عند إضافة مفتاح «AI Keyboard» يترجم به بدل Google، فتكون الترجمة أدق وبأسلوبك. إذا تعذّر يعود للطريقة العادية.", true)
                .enabledWhen(() -> Prefs.b(a, "tr_online", true))
                .toggle("translate_suggest", "اقتراحات أثناء الترجمة", "تحت مربع الترجمة تظهر اقتراحات للكلمة التي تكتبها فيه، وإلا تبقى أزرار الشريط", true)
                .onChange(() -> syncSelectAlias(a))
                .owns("copy_bubble", "select_translate", "enter_translate", "tr_online", "tr_keyboard_online", "translate_ai", "translate_suggest", "tr_from", "tr_to");
        readPackCount(a, p);
    }

    static void readPackCount(Activity a, Page p) {
        MlBridge ml = Ml.get();
        if (ml == null) return;
        ml.translateModels(a, new MlBridge.Cb<List<String>>() {
            @Override public void ok(List<String> have) {
                int n = 0;
                for (String s : have) if (!"en".equals(s)) for (String code : Langs.CODES) if (code.equals(s)) { n++; break; }
                packCount = n;
                Net.ui(p::changed);
            }
            @Override public void err(String msg) { }
        });
    }

    /** The selection-menu entry is an activity-alias that is off until the user turns it on. */
    public static void syncSelectAlias(Context c) {
        boolean on = Prefs.b(c, "select_translate", false);
        try {
            c.getPackageManager().setComponentEnabledSetting(new ComponentName(c.getPackageName(), "ly.emad.midad.smart.TranslateSelection"),
                    on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } catch (Exception ignored) { }
    }

    /** «مفتاح Google Cloud Translation» sheet: note, field, حذف / إلغاء / حفظ (the key is tried before it is kept). */
    static void cloudKey(Activity a, Page p) {
        Sheets.Sheet sh = new Sheets.Sheet(a, "مفتاح Google Cloud Translation");
        LinearLayout box = PageBits.box(a);
        TextView t = Ui.text(a, "استخدم مفتاح مشروع فعّلت فيه خدمة Cloud Translation. قد تُحتسب تكلفة الترجمة على مشروعك.", 14, 400, Ui.MUTED);
        t.setLineSpacing(Ui.dpf(a, 3), 1f);
        box.addView(t);
        EditText e = PageBits.field(a, "الصق المفتاح هنا", "", false);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        box.addView(e, PageBits.top(a, 12));
        TextView err = Ui.text(a, "", 14, 400, Ui.DANGER);
        err.setVisibility(View.GONE);
        box.addView(err, PageBits.top(a, 8));
        sh.body.addView(box);
        LinearLayout btns = Ui.hbox(a);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        btns.setPadding(Ui.dp(a, 16), Ui.dp(a, 4), Ui.dp(a, 16), Ui.dp(a, 14));
        if (Translator.cloudKey(a) != null) {
            btns.addView(Ui.textButton(a, "حذف", Ui.DANGER, v -> { Translator.setCloudKey(a, null); sh.dismiss(); p.changed(); }), new LinearLayout.LayoutParams(0, -2, 1));
        }
        btns.addView(Ui.textButton(a, "إلغاء", Ui.ACCENT, v -> sh.dismiss()), new LinearLayout.LayoutParams(0, -2, 1));
        TextView save = Ui.primary(a, "حفظ", v -> {
            String k = e.getText().toString().trim();
            if (k.isEmpty()) return;
            err.setVisibility(View.GONE);
            Net.io(() -> {
                String bad = Translator.testCloud(k);
                Net.ui(() -> {
                    if (bad == null && Translator.setCloudKey(a, k)) { sh.dismiss(); Sheets.toast(a, "حُفظ المفتاح، يعمل ✓"); p.changed(); }
                    else { err.setText(bad == null ? "تعذّر حفظ المفتاح" : bad); err.setVisibility(View.VISIBLE); }
                });
            });
        });
        btns.addView(save, new LinearLayout.LayoutParams(0, -2, 1));
        sh.body.addView(btns);
        sh.show();
    }

    /** «لغات الترجمة بدون إنترنت» sheet: note, a row per language with download / delete, «تم». */
    static void packsSheet(Activity a, Page p) {
        Sheets.Sheet sh = new Sheets.Sheet(a, "لغات الترجمة بدون إنترنت");
        TextView t = Ui.text(a, "الإنجليزية جاهزة على جهازك. ينزّل الكيبورد الحزم عند الحاجة، ويمكنك تنزيلها مسبقًا هنا (حوالي 30 ميغابايت لكل لغة).", 14, 400, Ui.MUTED);
        t.setLineSpacing(Ui.dpf(a, 3), 1f);
        t.setPadding(Ui.dp(a, 22), Ui.dp(a, 2), Ui.dp(a, 22), Ui.dp(a, 8));
        sh.body.addView(t);
        sh.body.addView(new PacksView(a));
        sh.primaryButton("تم", v -> sh.dismiss());
        sh.onDismiss(() -> readPackCount(a, p));
        sh.show();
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
            TextView wait = Ui.text(a, "جارٍ التحميل…", 13, 400, Ui.MUTED);
            wait.setPadding(Ui.dp(a, 22), Ui.dp(a, 14), Ui.dp(a, 22), Ui.dp(a, 14));
            addView(wait);
            ml.translateModels(a, new MlBridge.Cb<List<String>>() {
                @Override public void ok(List<String> have) { build(have); }
                @Override public void err(String msg) { build(new ArrayList<>()); }
            });
        }

        void build(List<String> have) {
            removeAllViews();
            for (int i = 0; i < Langs.CODES.length; i++) {
                String code = Langs.CODES[i];
                boolean ready = code.equals("en") || have.contains(code);
                if (i > 0) addView(Ui.divider(a));
                TextView b = null;
                if (!code.equals("en")) {
                    b = Ui.text(a, ready ? "حذف" : "تنزيل", 14, 600, ready ? Ui.DANGER : Ui.ACCENT);
                    b.setPadding(Ui.dp(a, 14), Ui.dp(a, 7), Ui.dp(a, 14), Ui.dp(a, 7));
                    b.setBackground(Ui.round(Ui.ink(0.06f), Ui.dp(a, 99)));
                    final TextView btn = b;
                    btn.setOnClickListener(v -> {
                        btn.setText(ready ? "…" : "جارٍ التنزيل…");
                        btn.setEnabled(false);
                        MlBridge.Cb<Boolean> done = new MlBridge.Cb<Boolean>() {
                            @Override public void ok(Boolean x) { load(); }
                            @Override public void err(String msg) { Sheets.toast(a, msg == null ? "تعذّر التنزيل" : msg); load(); }
                        };
                        if (ready) Ml.get().deleteTranslateModel(a, code, done);
                        else Ml.get().downloadTranslateModel(a, code, done);
                    });
                }
                addView(PageBits.row(a, Langs.NAMES[i], 15, ready ? "✓ جاهزة" : "يحتاج تنزيل", 1, b));
            }
        }
    }

    // ================================================================ AI
    /** The AI Keyboard page: intro, المزوّد, المفتاح, النموذج, أدوات المساعد, التدقيق التلقائي, يتعلّم منك, الاستهلاك, تجربة. */
    static void ai(Page p) {
        Activity a = p.act;
        p.section("");
        PageBits.cardNote(p, "يصحح ما تكتبه ويعيد صياغته ويترجمه ويقترح الردود، من زر المساعد في شريط الكيبورد. يعمل بمفتاحك أنت من مزوّد الذكاء الاصطناعي الذي تختاره، فيُرسَل النص من جوالك إليه مباشرة دون أن يمر على أي خادم لنا، وفقط عندما تضغط على أحد أزرار المساعد.");

        // ---- المزوّد
        p.section("المزوّد")
                .choice("ai_provider", "المزوّد", null, providerIds(), providerNames(), "gemini")
                .nav("احصل على مفتاح", " ", "web", () -> {
                    Ai.Provider pr = Ai.provider(a);
                    if (pr.keyPage == null) return;
                    try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(pr.keyPage))); } catch (Exception ignored) { }
                })
                .sub(() -> "يفتح صفحة المفاتيح في " + shortName(Ai.provider(a)) + "، انسخ المفتاح والصقه هنا")
                .when(() -> Ai.provider(a).keyPage != null);
        TextView gemNote = PageBits.cardNote(p, "مفتاح Gemini مجاني ولا يحتاج بطاقة. في الاستخدام المجاني قد تستخدم Google النصوص المرسلة لتحسين خدماتها، فلا ترسل للمساعد ما هو سري.");
        p.when(() -> Ai.provider(a).gemini());

        // ---- المفتاح
        p.section("المفتاح");
        LinearLayout keyBox = PageBits.box(a);
        TextView keyState = Ui.text(a, "", 13, 500, Ui.MUTED);
        keyBox.addView(keyState);
        EditText keyField = PageBits.field(a, "الصق المفتاح هنا", "", false);
        keyField.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        keyField.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        keyBox.addView(keyField, PageBits.top(a, 8));
        TextView saveKey = PageBits.primary(a, "حفظ المفتاح", null);
        keyBox.addView(saveKey, PageBits.top(a, 10));
        TextView delKey = PageBits.secondary(a, "حذف المفتاح", true, null);
        keyBox.addView(delKey, PageBits.top(a, 8));
        Runnable keyRefresh = () -> {
            String k = Ai.key(a);
            boolean has = k != null && !k.isEmpty();
            keyState.setText(has ? "المفتاح المحفوظ: ••••" + Vault.last4(k) : "لا يوجد مفتاح محفوظ");
            keyState.setTextColor(has ? Ui.SUCCESS : Ui.MUTED);
            delKey.setVisibility(has ? View.VISIBLE : View.GONE);
            boolean typed = keyField.getText().toString().trim().length() > 0;
            saveKey.setEnabled(typed);
            saveKey.setAlpha(typed ? 1f : 0.4f);
        };
        keyField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { keyRefresh.run(); }
            @Override public void afterTextChanged(Editable e) { }
        });
        saveKey.setOnClickListener(v -> {
            String k = keyField.getText().toString().trim();
            if (k.isEmpty()) return;
            if (!Ai.setKey(a, Ai.provider(a).id, k)) { Sheets.toast(a, "تعذّر حفظ المفتاح"); return; }
            keyField.setText("");
            Sheets.toast(a, "حُفظ المفتاح");
            p.changed();
        });
        delKey.setOnClickListener(v -> Pages.confirmDanger(a, "حذف المفتاح؟", "يتوقف المساعد حتى تضيف مفتاحاً.", "حذف", () -> { Ai.setKey(a, Ai.provider(a).id, null); p.changed(); }));
        keyRefresh.run();
        p.view(keyBox).onChange(keyRefresh);
        PageBits.cardNote(p, "يُحفظ مشفّراً على هذا الجوال فقط، ولا يدخل في النسخ الاحتياطي ولا المزامنة.");

        // ---- النموذج
        p.section("النموذج");
        View modelRow = PageBits.dynChoice(a, "النموذج", () -> modelLabels(a), () -> modelIndex(a), i -> {
            Ai.Provider pr = Ai.provider(a);
            if (i < pr.models.length) { Prefs.put(a, "ai_model_" + pr.id, pr.models[i]); Prefs.put(a, "ai_model_other_" + pr.id, false); }
            else Prefs.put(a, "ai_model_other_" + pr.id, true);
        }, () -> Ai.model(a), p::changed);
        p.view(modelRow).when(() -> Ai.provider(a).models.length > 0).onChange((Runnable) modelRow.getTag());
        LinearLayout modelBox = PageBits.box(a);
        TextView urlLabel = PageBits.label(a, "عنوان الخادم");
        EditText url = PageBits.field(a, "https://example.com/v1", Prefs.s(a, "ai_url", ""), false);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        modelBox.addView(urlLabel);
        modelBox.addView(url);
        TextView nameLabel = PageBits.label(a, "اسم النموذج");
        modelBox.addView(nameLabel, PageBits.top(a, 10));
        EditText modelName = PageBits.field(a, "model-name", "", false);
        modelBox.addView(modelName);
        url.addTextChangedListener(watcher(s -> Prefs.put(a, "ai_url", s.trim())));
        modelName.addTextChangedListener(watcher(s -> { if (modelName.hasFocus()) Prefs.put(a, "ai_model_" + Ai.provider(a).id, s.trim()); }));
        Runnable modelRefresh = () -> {
            Ai.Provider pr = Ai.provider(a);
            boolean custom = pr.id.equals("custom");
            urlLabel.setVisibility(custom ? View.VISIBLE : View.GONE);
            url.setVisibility(custom ? View.VISIBLE : View.GONE);
            modelName.setHint(pr.models.length > 0 ? pr.models[0] : "model-name");
            if (!modelName.hasFocus()) { String m = Prefs.s(a, "ai_model_" + pr.id, ""); modelName.setText(m == null ? "" : m); }
        };
        modelRefresh.run();
        p.view(modelBox).when(() -> { Ai.Provider pr = Ai.provider(a); return pr.id.equals("custom") || pr.models.length == 0 || Prefs.b(a, "ai_model_other_" + pr.id, false); })
                .onChange(modelRefresh);
        PageBits.cardNote(p, "إذا ظهر أن المزوّد مشغول، جرّب نموذجاً آخر من القائمة.");

        // ---- أدوات المساعد
        p.section("أدوات المساعد");
        PageBits.cardNote(p, "اختر الأدوات التي تظهر في نافذة المساعد، وعدّل طلب أي أداة بالقلم، أو أضف أداة بطلبك أنت.");
        p.view(new ToolsList(a));

        // ---- التدقيق التلقائي
        p.section("التدقيق التلقائي")
                .toggle("ai_auto_check", "تدقيق تلقائي أثناء الكتابة", "إذا توقفت عن الكتابة ثانيتين، يدقق المساعد الفقرة ويقترح التصحيح في الشريط لتطبقه بضغطة. يرسل النص دون أن تضغط، ويستهلك من حد مفتاحك، ولا يعمل في كلمات المرور ولا وضع التخفي.", false);

        // ---- يتعلّم منك
        p.section("يتعلّم منك");
        LinearLayout aboutBox = PageBits.box(a);
        aboutBox.addView(PageBits.label(a, "عنّي"));
        EditText about = PageBits.field(a, "مثلاً: أكتب باللهجة الليبية، اسمي عماد، أحب الردود القصيرة", Prefs.s(a, "ai_about", ""), true);
        about.addTextChangedListener(watcher(s -> Prefs.put(a, "ai_about", s.trim())));
        aboutBox.addView(about);
        p.view(aboutBox);
        PageBits.cardNote(p, "يقرأ المساعد هذا كل مرة ليفهم أسلوبك. ويعرف لهجتك من إعدادات اللهجات العربية إن اخترت بعضها.");
        p.toggle("ai_learn", "يتعلّم من اختياراتك", "يتذكر آخر النتائج التي وضعتها في الحقل ليكتب مثلها في المرات القادمة. تبقى على جوالك فقط.", true);
        LinearLayout forgetBox = PageBits.box(a);
        TextView forget = PageBits.secondary(a, "", true, v -> { AiActions.forget(a); Sheets.toast(a, "مُسح ما تعلّمه المساعد"); p.changed(); });
        forgetBox.addView(forget);
        p.view(forgetBox).when(() -> Prefs.b(a, "ai_learn", true) && AiActions.learnedCount(a) > 0)
                .onChange(() -> forget.setText("مسح ما تعلّمه (" + AiActions.learnedCount(a) + ")"));
        forget.setText("مسح ما تعلّمه (" + AiActions.learnedCount(a) + ")");

        // ---- الاستهلاك
        p.section("الاستهلاك")
                .info("هذا الشهر على هذا الجوال", " ").sub(() -> Ai.usageText(a))
                .info("ما يقوله المزوّد", " ").sub(() -> { String s = Ai.providerLimits(a); return s == null ? "لم يرسل المزوّد حدوده بعد. بعضهم لا يرسلها، مثل Gemini" : s; })
                .info("وصل المفتاح للحد المسموح", " ").sub(() -> "آخر مرة " + Ai.ago(Ai.limitHitAt(a)) + ". الحدود المجانية تتجدد بعد دقيقة أو يوم حسب المزوّد")
                .when(() -> Ai.limitHitAt(a) > 0)
                .nav("ابدأ العدّ من جديد", "يمسح عدّ هذا الجوال فقط، ولا يتغيّر شيء في حسابك عند المزوّد", "refresh", () -> { Ai.resetUsage(a); p.changed(); });

        // ---- تجربة
        p.section("تجربة");
        LinearLayout testBox = PageBits.box(a);
        TextView result = Ui.text(a, "", 14, 400, Ui.SUCCESS);
        result.setVisibility(View.GONE);
        TextView test = PageBits.primary(a, "جرّب المساعد", null);
        test.setOnClickListener(v -> {
            if (!Ai.hasKey(a)) { Sheets.toast(a, "أضف المفتاح أولاً"); return; }
            test.setText("جارٍ التجربة…");
            test.setEnabled(false);
            result.setVisibility(View.GONE);
            Net.io(() -> {
                String r; boolean ok;
                try { r = Ai.complete(a.getApplicationContext(), AiActions.system(a, AiActions.BUILTIN[0], "en"), "Helo, how are yuo today?"); ok = true; }
                catch (Ai.AiError e) { r = e.arabic(); ok = false; }
                final String fr = r; final boolean fok = ok;
                Net.ui(() -> {
                    test.setText("جرّب المساعد");
                    test.setEnabled(true);
                    result.setText(fok ? "يعمل ✓  " + fr : fr);
                    result.setTextColor(fok ? Ui.SUCCESS : Ui.DANGER);
                    result.setVisibility(View.VISIBLE);
                    p.changed();
                });
            });
        });
        testBox.addView(test);
        testBox.addView(result, PageBits.top(a, 10));
        p.view(testBox);
        p.owns("ai_provider", "ai_learn", "ai_auto_check", "ai_about", "ai_url");
    }

    static TextWatcher watcher(java.util.function.Consumer<String> on) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { on.accept(e.toString()); }
        };
    }

    static String shortName(Ai.Provider p) {
        int i = p.name.indexOf(" (");
        return i > 0 ? p.name.substring(0, i) : p.name;
    }

    /** Model labels for the current provider: «label · id», then «نموذج آخر…». Rebuilt per call (provider may change). */
    static String[] modelLabels(Activity a) {
        // the choice row keeps the array it was built with, so give it the longest list and map by provider when picking
        Ai.Provider pr = Ai.provider(a);
        String[] l = new String[pr.models.length + 1];
        for (int i = 0; i < pr.models.length; i++) l[i] = (pr.labels[i].isEmpty() ? "" : pr.labels[i] + "  ·  ") + pr.models[i];
        l[pr.models.length] = "نموذج آخر…";
        return l;
    }

    static int modelIndex(Activity a) {
        Ai.Provider pr = Ai.provider(a);
        if (Prefs.b(a, "ai_model_other_" + pr.id, false)) return pr.models.length;
        String m = Ai.model(a);
        for (int i = 0; i < pr.models.length; i++) if (pr.models[i].equals(m)) return i;
        return pr.models.length;
    }

    static String[] providerIds() { String[] s = new String[Ai.PROVIDERS.length]; for (int i = 0; i < s.length; i++) s[i] = Ai.PROVIDERS[i].id; return s; }
    static String[] providerNames() { String[] s = new String[Ai.PROVIDERS.length]; for (int i = 0; i < s.length; i++) s[i] = Ai.PROVIDERS[i].name; return s; }

    /** «أدوات المساعد» list: each tool with its state (الطلب الأصلي / بطلبك / أداتك), ✎ edit and a check to show it; then «أداة جديدة». */
    static class ToolsList extends LinearLayout {
        final Activity a;
        ToolsList(Activity a) { super(a); this.a = a; setOrientation(VERTICAL); build(); }

        void build() {
            removeAllViews();
            int n = 0;
            for (AiActions.Action ac : AiActions.all(a)) {
                if (ac.id.equals("write")) continue; // «اكتب لي» always stays in the assistant
                if (n++ > 0) addView(Ui.divider(a));
                boolean edited = !ac.custom && !AiActions.prompt(a, ac).equals(ac.original);
                String state = ac.custom ? "أداتك" : edited ? "بطلبك" : "الطلب الأصلي";
                LinearLayout r = Ui.hbox(a);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPaddingRelative(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
                LinearLayout tx = Ui.vbox(a);
                tx.addView(Ui.text(a, ac.label, 15, 600, Ui.TEXT));
                tx.addView(Ui.text(a, state, 12, 400, ac.custom || edited ? Ui.ACCENT : Ui.MUTED));
                r.addView(tx, new LayoutParams(0, -2, 1));
                r.addView(PageBits.iconButton(a, "edit", "تعديل", Ui.MUTED, v -> edit(ac)));
                Widgets.MSwitch sw = new Widgets.MSwitch(a, Prefs.b(a, "ai_show_" + ac.id, true));
                sw.setContentDescription(ac.label);
                sw.setListener(on -> Prefs.put(a, "ai_show_" + ac.id, on));
                LayoutParams sl = new LayoutParams(-2, -2);
                sl.setMarginStart(Ui.dp(a, 8));
                r.addView(sw, sl);
                r.setOnClickListener(v -> sw.toggle());
                Ui.pressable(r, 0.99f);
                addView(r);
            }
            addView(Ui.divider(a));
            LinearLayout b = PageBits.box(a);
            b.addView(PageBits.secondary(a, "أداة جديدة", false, v -> edit(null)));
            addView(b);
        }

        /** Edit sheet: «الاسم» (own tools), «الطلب» + note, حفظ, «إرجاع الطلب الأصلي» / «حذف الأداة». */
        void edit(AiActions.Action ac) {
            boolean isNew = ac == null, custom = ac == null || ac.custom;
            Sheets.Sheet sh = new Sheets.Sheet(a, isNew ? "أداة جديدة" : ac.label);
            LinearLayout box = PageBits.box(a);
            EditText name = null;
            if (custom) {
                box.addView(PageBits.label(a, "الاسم"));
                name = PageBits.field(a, "مثلاً: صحّح القواعد", ac == null ? "" : ac.label, false);
                box.addView(name);
            }
            box.addView(PageBits.label(a, "الطلب"), PageBits.top(a, custom ? 10 : 0));
            TextView note = Ui.text(a, "اكتب ما تريد أن يفعله بالنص فقط، والتطبيق يضيف باقي القواعد. اكتب {target} حيث تريد اسم اللغة التي يترجم إليها.", 12, 400, Ui.MUTED);
            note.setPadding(0, 0, 0, Ui.dp(a, 6));
            box.addView(note);
            EditText prompt = PageBits.field(a, "", ac == null ? "" : AiActions.prompt(a, ac).replace("%1$s", "{target}"), true);
            prompt.setMinLines(4);
            prompt.setMaxLines(10);
            box.addView(prompt);
            final EditText fname = name;
            box.addView(PageBits.primary(a, "حفظ", v -> {
                String pr = prompt.getText().toString().trim();
                if (custom) {
                    String n = fname.getText().toString().trim();
                    if (n.isEmpty() || pr.isEmpty()) { Sheets.toast(a, "اكتب الاسم والطلب"); return; }
                    AiActions.saveCustom(a, ac == null ? "c" + System.currentTimeMillis() : ac.id, n, pr, AiActions.FIELD);
                } else {
                    Prefs.put(a, "ai_prompt_" + ac.id, pr.isEmpty() || pr.equals(ac.original.replace("%1$s", "{target}")) ? null : pr);
                }
                sh.dismiss();
                build();
            }), PageBits.top(a, 14));
            if (!custom && !AiActions.prompt(a, ac).equals(ac.original)) {
                box.addView(PageBits.secondary(a, "إرجاع الطلب الأصلي", false, v -> { Prefs.put(a, "ai_prompt_" + ac.id, null); sh.dismiss(); build(); }), PageBits.top(a, 8));
            }
            if (!isNew && custom) {
                box.addView(PageBits.secondary(a, "حذف الأداة", true, v -> { AiActions.saveCustom(a, ac.id, null, null, 0); Prefs.put(a, "ai_show_" + ac.id, null); sh.dismiss(); build(); }), PageBits.top(a, 8));
            }
            sh.body.addView(box);
            sh.show();
        }
    }

    // ================================================================ AI tools (same list as on the AI page)
    static void aiTools(Page p) {
        Activity a = p.act;
        p.section("أدوات المساعد");
        PageBits.cardNote(p, "اختر الأدوات التي تظهر في نافذة المساعد، وعدّل طلب أي أداة بالقلم، أو أضف أداة بطلبك أنت.");
        p.view(new ToolsList(a));
        List<String> keys = new ArrayList<>();
        for (AiActions.Action ac : AiActions.BUILTIN) { keys.add("ai_show_" + ac.id); keys.add("ai_prompt_" + ac.id); }
        keys.add("ai_custom");
        p.owns(keys.toArray(new String[0]));
    }

    // ================================================================ AI voice (section «الكتابة بالصوت بالذكاء الاصطناعي» of Smart typing)
    static void aiVoice(Page p) {
        p.section("الكتابة بالصوت بالذكاء الاصطناعي");
        aiVoiceRows(p);
    }

    static void aiVoiceRows(Page p) {
        Activity a = p.act;
        p.toggle("ai_voice", "الكتابة بالصوت بالذكاء الاصطناعي", "يسجّل كلامك ويحوّله إلى نص بنموذج Whisper أو Gemini بمفتاح المساعد نفسه. يفهم اللهجات وخلط اللغات ويضع علامات الترقيم. يذهب الصوت من هاتفك مباشرة إلى المزوّد الذي اخترته", false);
        PageBits.cardNote(p, "أضف مفتاح المساعد أولاً من صفحة «AI Keyboard» في الإعدادات. حتى ذلك يكتب محرك الهاتف");
        p.when(() -> Prefs.b(a, "ai_voice", false) && !Ai.hasKey(a));
        PageBits.cardNote(p, shortName(Ai.provider(a)) + " لا يحوّل الكلام إلى نص. اختر Groq أو OpenAI أو Gemini في إعدادات المساعد");
        p.when(() -> Prefs.b(a, "ai_voice", false) && Ai.hasKey(a) && AiVoice.models(Ai.provider(a).id) == null);
        p.choiceCustom("نموذج تحويل الكلام", " ", voiceModelLabels(a), () -> voiceModelIndex(a), i -> {
                    String[] m = AiVoice.models(Ai.provider(a).id);
                    if (m != null && i < m.length) Prefs.put(a, "ai_voice_model_" + Ai.provider(a).id, m[i]);
                })
                .sub(() -> "groq".equals(Ai.provider(a).id) ? "Groq مجاني بحد يومي، وهو الأسرع" : Ai.provider(a).name)
                .when(() -> Prefs.b(a, "ai_voice", false) && Ai.hasKey(a) && AiVoice.models(Ai.provider(a).id) != null)
                .toggle("ai_voice_auto_lang", "اكتشاف اللغة تلقائياً", "للكلام المخلوط بين لغتين. بدونه يكتب بلغة لوحة الصوت، وهو أدق في الجمل القصيرة", false)
                .when(() -> Prefs.b(a, "ai_voice", false) && Ai.hasKey(a) && AiVoice.models(Ai.provider(a).id) != null)
                .nav("السماح بالميكروفون", "يُطلب مرة واحدة، ويسمع الكيبورد فقط بعد ضغطك المايك", "mic", () -> askMic(a))
                .when(() -> Prefs.b(a, "ai_voice", false) && !micGranted(a))
                .owns("ai_voice", "ai_voice_auto_lang", "ai_voice_model_" + Ai.provider(a).id);
    }

    static String[] voiceModelLabels(Activity a) {
        String id = Ai.provider(a).id;
        String[] m = AiVoice.models(id);
        if (m == null) return new String[]{""};
        String[] l = AiVoice.modelLabels(id), out = new String[m.length];
        for (int i = 0; i < m.length; i++) out[i] = (i < l.length ? l[i] + " " : "") + "(" + m[i] + ")";
        return out;
    }

    static int voiceModelIndex(Activity a) {
        String[] m = AiVoice.models(Ai.provider(a).id);
        if (m == null) return 0;
        String cur = AiVoice.model(a);
        for (int i = 0; i < m.length; i++) if (m[i].equals(cur)) return i;
        return 0;
    }

    static boolean micGranted(Context c) { return c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }

    static void askMic(Activity a) {
        if (micGranted(a)) { Sheets.toast(a, "الميكروفون مسموح"); return; }
        a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 31);
    }

    // ================================================================ voice (section «الكتابة بالصوت» of Smart typing, + the AI section)
    /** Voice IMEs on the phone (other keyboards that offer a voice subtype), for «الإدخال الصوتي». */
    public static List<String[]> voiceImes(Context c) {
        List<String[]> out = new ArrayList<>();
        try {
            InputMethodManager imm = c.getSystemService(InputMethodManager.class);
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                if (info.getPackageName().equals(c.getPackageName())) continue;
                boolean voice = false;
                for (int i = 0; i < info.getSubtypeCount(); i++) {
                    InputMethodSubtype st = info.getSubtypeAt(i);
                    if ("voice".equals(st.getMode())) { voice = true; break; }
                }
                if (voice) out.add(new String[]{info.getId(), String.valueOf(info.loadLabel(c.getPackageManager()))});
            }
        } catch (Exception ignored) { }
        return out;
    }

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
        List<String[]> imes = voiceImes(a);
        String[] imeVals = new String[imes.size() + 1], imeLabels = new String[imes.size() + 1];
        imeVals[0] = ""; imeLabels[0] = "تلقائي";
        for (int i = 0; i < imes.size(); i++) { imeVals[i + 1] = imes.get(i)[0]; imeLabels[i + 1] = imes.get(i)[1]; }
        p.section("الكتابة بالصوت")
                .toggle("voice_in_keyboard", "الكتابة بالصوت داخل الكيبورد", "المايك يفتح لوحة صوت في الكيبورد نفسه ويكتب كلامك وأنت تتكلم، بدل التبديل إلى كيبورد آخر", true)
                .toggle("voice_tones", "نغمة بداية الاستماع ونهايته", "نغمتان قصيرتان مثل Google: صاعدة حين يبدأ الاستماع ونازلة حين ينتهي. لا تُسمع والهاتف على الصامت", false)
                .when(() -> Prefs.b(a, "voice_in_keyboard", true))
                .toggle("voice_keep_keys", "إبقاء الأزرار أثناء الكتابة بالصوت", "بدل لوحة الصوت يظهر المايك في شريط فوق الأزرار، فتعدّل النص وأنت تتكلم. ضغطة أي زر توقف الاستماع وتبقي ما قلته، واضغط المايك لتكمل", false)
                .when(() -> Prefs.b(a, "voice_in_keyboard", true))
                .choice("voice_service", "محرك التعرّف على الكلام", "Google أو سامسونج أو تطبيق مثبّت مثل Marmalade STT، الذي يعمل بلا إنترنت", vals.toArray(new String[0]), labels.toArray(new String[0]), "")
                .when(() -> Prefs.b(a, "voice_in_keyboard", true))
                .nav("السماح بالميكروفون", "يُطلب مرة واحدة، ويسمع الكيبورد فقط بعد ضغطك المايك", "mic", () -> askMic(a))
                .when(() -> Prefs.b(a, "voice_in_keyboard", true) && !micGranted(a))
                .choice("voice_ime", "الإدخال الصوتي", "ما يفتحه زر المايك: Google أو سامسونج أو غيرهما", imeVals, imeLabels, "")
                .when(() -> !Prefs.b(a, "voice_in_keyboard", true))
                .nav("إضافة إدخال صوتي", "فعّل «الكتابة بالصوت من Google» أو «إدخال سامسونج الصوتي» من قائمة لوحات المفاتيح", "mic", () -> {
                    try { a.startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)); } catch (Exception ignored) { }
                })
                .when(() -> !Prefs.b(a, "voice_in_keyboard", true))
                .owns("voice_in_keyboard", "voice_tones", "voice_keep_keys", "voice_service", "voice_ime");
        p.section("الكتابة بالصوت بالذكاء الاصطناعي");
        aiVoiceRows(p);
    }

    // ================================================================ Keyboard Pass (passwords)
    /** The page of the vault in settings. The vault itself (lists, edit) opens after the fingerprint in VaultActivity;
     *  here: the lock card «Keyboard Pass مقفل» with «فتح Keyboard Pass», then الإعدادات, استيراد, الملء التلقائي as in the original. */
    static void passwords(Page p) {
        Activity a = p.act;
        p.section("");
        LinearLayout lock = Ui.vbox(a);
        lock.setGravity(Gravity.CENTER_HORIZONTAL);
        lock.setPadding(Ui.dp(a, 24), Ui.dp(a, 28), Ui.dp(a, 24), Ui.dp(a, 20));
        Ui.Bubble b = new Ui.Bubble(a, "password");
        b.iconSize(36);
        lock.addView(b, Ui.lp(Ui.dp(a, 84), Ui.dp(a, 84)));
        TextView t1 = Ui.text(a, "Keyboard Pass مقفل", 19, 700, Ui.TEXT);
        t1.setGravity(Gravity.CENTER);
        t1.setPadding(0, Ui.dp(a, 16), 0, 0);
        lock.addView(t1);
        TextView t2 = Ui.text(a, "افتحها بالبصمة أو رمز قفل الهاتف.", 14, 400, Ui.MUTED);
        t2.setGravity(Gravity.CENTER);
        t2.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 20));
        lock.addView(t2);
        lock.addView(PageBits.primary(a, "فتح Keyboard Pass", v -> a.startActivity(new Intent(a, VaultActivity.class))), Ui.lp(Ui.MATCH, Ui.WRAP));
        p.view(lock);

        p.section("الإعدادات");
        PageBits.cardNote(p, "تُحفظ مشفّرة على هذا الهاتف فقط ولا تخرج منه: لا تُنسخ احتياطياً ولا تُزامَن. تكتبها من الكيبورد بالبصمة أو رمز القفل، دون أن تمر على الحافظة.");
        p.toggle("vault_suggest", "اقتراح الحسابات وبطاقات الدفع", "يقترح Keyboard Pass حساباتك في حقول تسجيل الدخول وبطاقاتك في حقول الدفع التي يتعرّف عليها.", true);

        p.section("استيراد")
                .nav("من ملف CSV", "من Google وChrome وBitwarden و1Password وLastPass وFirefox", "upload",
                        () -> a.startActivity(new Intent(a, VaultActivity.class).putExtra(VaultActivity.EXTRA_IMPORT, VaultActivity.IMPORT_CSV)))
                .nav("من Samsung Pass", "ملف \u200e.spass\u200e تصدّره من Samsung Pass بكلمة مرور تختارها", "password",
                        () -> a.startActivity(new Intent(a, VaultActivity.class).putExtra(VaultActivity.EXTRA_IMPORT, VaultActivity.IMPORT_SPASS)));
        PageBits.cardNote(p, "بعد الاستيراد احذف ملف التصدير من جوالك: ملف CSV يحفظ كلمات المرور بلا تشفير.");

        p.section("الملء التلقائي");
        PageBits.cardNote(p, "اجعل مِداد خدمة الملء التلقائي في هاتفك: يعبّي اسم المستخدم وكلمة المرور معاً في التطبيقات والمواقع بالبصمة، ويعرض حفظ كل حساب جديد تسجّل به. الهاتف يسمح بخدمة واحدة، فتحل محل Google أو Samsung Pass.");
        p.nav("اختيار مِداد للملء التلقائي", " ", "password", () -> pickAutofill(a))
                .sub(() -> autofillOurs(a) ? "مفعّل. اضغط لتغييره من إعدادات الهاتف" : "من إعدادات الهاتف");
        TextView chrome = PageBits.cardNote(p, "في Chrome: الإعدادات ← خدمة الملء التلقائي ← «الملء التلقائي باستخدام خدمة أخرى»، ليعمل في المواقع أيضاً.");
        p.when(() -> autofillOurs(a));
        chrome.setTag("chrome_note");
        p.note("في الكيبورد: زر «كلمات المرور» في الشريط يعرض Keyboard Pass، ويتعلم في أي تطبيق تستخدم كل حساب فيقترحه فيه أولاً.");
        p.owns("vault_suggest");
    }

    public static boolean autofillOurs(Context c) {
        try {
            AutofillManager am = c.getSystemService(AutofillManager.class);
            return am != null && am.hasEnabledAutofillServices();
        } catch (Exception e) { return false; }
    }

    public static void pickAutofill(Activity a) {
        Intent i = new Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:" + a.getPackageName()));
        try { a.startActivity(i); }
        catch (Exception e) {
            try { a.startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) { }
            Sheets.toast(a, "افتح إعدادات الملء التلقائي في جوالك واختر مِداد");
        }
    }

    // ================================================================ my stickers
    /** «اصنع جديد»: four coloured tiles + «ملصق من إيموجي»; «صنعتها»: my stickers and GIFs (3 per row); footer note. */
    static void myStickers(Page p) {
        Activity a = p.act;
        p.section("اصنع جديد");
        LinearLayout tiles = Ui.vbox(a);
        tiles.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), 0);
        LinearLayout r1 = Ui.hbox(a), r2 = Ui.hbox(a);
        r1.addView(tile(a, "image", "من صورة", "تنشال الخلفية لحالها", 0xFF7B5CFF, 0xFF3B82F6, StickerMakerActivity.MODE_PHOTO), tileLp(a, false));
        r1.addView(tile(a, "text", "من كلام", "كلمة بخط ولون وإطار", 0xFFFF8A3D, 0xFFFF4D8D, StickerMakerActivity.MODE_TEXT), tileLp(a, true));
        r2.addView(tile(a, "brush", "رسم", "ارسم بإصبعك", 0xFF22C55E, 0xFF0EA5A4, StickerMakerActivity.MODE_DRAW), tileLp(a, false));
        r2.addView(tile(a, "camera", "GIF من فيديو", "من 2 إلى 6 ثواني مع كلام", 0xFFEF4444, 0xFF8B5CF6, null), tileLp(a, true));
        tiles.addView(r1);
        tiles.addView(r2, PageBits.top(a, 12));
        tiles.addView(tile(a, "emoji", "ملصق من إيموجي", "اختر إيموجي أو اثنين", 0xFFFFA734, 0xFFFF6658, StickerMakerActivity.MODE_EMOJI), PageBits.top(a, 12));
        p.fullView(tiles);
        p.section("صنعتها");
        p.fullView(new StickerGrid(a));
        p.note("تلقاها في الكيبورد: زر الملصقات ← «ملصقاتي»، وتُرسل بلمسة.");
    }

    static LinearLayout.LayoutParams tileLp(Context c, boolean second) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
        if (second) l.setMarginStart(Ui.dp(c, 12));
        return l;
    }

    static View tile(Activity a, String icon, String title, String sub, int c1, int c2, String mode) {
        LinearLayout v = Ui.vbox(a);
        v.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        g.setCornerRadius(Ui.dpf(a, 22));
        v.setBackground(g);
        Ui.Icon ic = new Ui.Icon(a, icon, 26, 0xFFFFFFFF, false);
        v.addView(ic, Ui.lp(Ui.dp(a, 30), Ui.dp(a, 30)));
        TextView t = Ui.text(a, title, 16, 700, 0xFFFFFFFF);
        t.setPadding(0, Ui.dp(a, 12), 0, 0);
        v.addView(t);
        TextView s = Ui.text(a, sub, 12.5f, 400, 0xE6FFFFFF);
        s.setPadding(0, Ui.dp(a, 3), 0, 0);
        v.addView(s);
        v.setContentDescription(title);
        v.setOnClickListener(x -> {
            if (mode == null) a.startActivity(new Intent(a, GifMakerActivity.class));
            else a.startActivity(new Intent(a, StickerMakerActivity.class).putExtra(StickerMakerActivity.EXTRA_MODE, mode));
        });
        Ui.pressable(v, 0.97f);
        return v;
    }

    /** Grid of my stickers & GIFs (3 columns); reloads when the page comes back to front. Tap: preview with send / delete. */
    static class StickerGrid extends GridLayout {
        final Activity a;
        int count = -1;
        StickerGrid(Activity a) {
            super(a);
            this.a = a;
            setColumnCount(3);
            setPadding(Ui.dp(a, 12), Ui.dp(a, 4), Ui.dp(a, 12), Ui.dp(a, 4));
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
            if (l.isEmpty()) {
                TextView e = Ui.text(a, "لسا ما صنعت شي. اختر طريقة من فوق وابدأ!", 14, 400, Ui.MUTED);
                e.setGravity(Gravity.CENTER);
                e.setPadding(Ui.dp(a, 12), Ui.dp(a, 24), Ui.dp(a, 12), Ui.dp(a, 24));
                Ui.card(e, null);
                LayoutParams lp = new LayoutParams(spec(UNDEFINED, 1), spec(0, 3, 1f));
                lp.width = 0;
                lp.setMargins(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
                addView(e, lp);
                return;
            }
            int gap = Ui.dp(a, 5);
            int cell = (a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 24)) / 3 - 2 * gap;
            for (File f : l) {
                ImageView iv = new ImageView(a);
                iv.setScaleType(Stickers.isGif(f) ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
                Ui.card(iv, null);
                iv.setClipToOutline(true);
                int pd = Stickers.isGif(f) ? 0 : Ui.dp(a, 10);
                iv.setPadding(pd, pd, pd, pd);
                Stickers.into(iv, f, cell);
                iv.setOnClickListener(v -> preview(f));
                iv.setOnLongClickListener(v -> { askDelete(f); return true; });
                LayoutParams lp = new LayoutParams();
                lp.width = cell;
                lp.height = cell;
                lp.setMargins(gap, gap, gap, gap);
                addView(iv, lp);
            }
        }

        void askDelete(File f) {
            Pages.confirmDanger(a, Stickers.isGif(f) ? "حذف الـGIF؟" : "حذف الملصق؟", null, "حذف", () -> { Stickers.delete(a, f); load(); });
        }

        void preview(File f) {
            Sheets.Sheet sh = new Sheets.Sheet(a, null);
            ImageView iv = new ImageView(a);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int size = Math.min(a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 80), Ui.dp(a, 280));
            Stickers.into(iv, f, size);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(size, size);
            il.gravity = Gravity.CENTER_HORIZONTAL;
            il.topMargin = Ui.dp(a, 8);
            sh.body.addView(iv, il);
            sh.body.addView(PageBits.inset(a, PageBits.secondary(a, "حذف", true, v -> { sh.dismiss(); askDelete(f); })));
            sh.show();
        }
    }
}
