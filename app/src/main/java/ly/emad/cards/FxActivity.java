package ly.emad.cards;

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * حجز العملة الأجنبية: المنصة تشتغل في الخلفية، وجسر يعرض كل شاشة بواجهته.
 * البيانات تمشي بين الجهاز والمنصة فقط، وما تنحفظ إلا في الجهاز لو المستخدم اختار.
 */
public class FxActivity extends Activity {
    private static final String BASE = "https://fcms.cbl.gov.ly";
    private static final int BG = 0xFFF2F3F5, CARD = 0xFFFFFFFF, INK = 0xFF1B222B, MUTED = 0xFF6B7380,
            LINE = 0xFFE2E5EA, RED = 0xFFC0392B, GREEN = 0xFF2E7D4F, AMBER = 0xFFB7791F;

    private Theme th;
    private FrameLayout rootView, capHolder;
    private LinearLayout capCard;
    private TextView capNote;
    private String lastCode;
    private long lastCodeAt;
    private static final String CBL_SENDER = "19564";
    private WebView web;
    private FrameLayout overlay;
    private LinearLayout content, tabs, webBar;
    private ScrollView scroll;
    private TextView title, sub, webBarText, logoutBtn;
    private Loader loader;
    private Typeface font, bold;
    private String js = "";
    private final Handler h = new Handler(Looper.getMainLooper());
    private JSONObject st;
    private String screen = "", shownSig = "";
    private boolean webMode, verifying, busy, pendingSubmit, skinMode;
    private Runnable timeout, tick;
    private BroadcastReceiver otpReceiver;
    private ValueCallback<Uri[]> fileCb;
    private SharedPreferences prefs;

    // حقول الشاشات الأصلية
    private Field fNid, fPhone, fPass;
    private EditText otpIn;
    private OtpView otpView;
    private TextView otpErr, otpTimer, generalErr;

    // ------------------------------------------------------------------ بناء الشاشة

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        th = Theme.of(getIntent().getStringExtra("bank"));
        prefs = getSharedPreferences("fx", MODE_PRIVATE);
        // النسخ القديمة كانت تحفظ تلقائي: نمسحها لين المستخدم يختار «احتفظ ببيانات دخولي»
        if (!prefs.contains("keep2")) prefs.edit().remove("nid").remove("phone").remove("keep").apply();
        try { font = getResources().getFont(R.font.tajawal); } catch (Exception e) { font = Typeface.DEFAULT; }
        bold = Typeface.create(font, Typeface.BOLD);
        getWindow().setStatusBarColor(th.deep);
        try (InputStream in = getAssets().open("fx.js")) { js = new String(in.readAllBytes(), StandardCharsets.UTF_8); } catch (Exception ignored) { }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.addView(header());
        loader = new Loader(this);
        root.addView(loader, new LinearLayout.LayoutParams(-1, dp(3)));
        FrameLayout stack = new FrameLayout(this);
        rootView = stack;
        web = new WebView(this);
        web.setBackgroundColor(BG);
        stack.addView(web, new FrameLayout.LayoutParams(-1, -1));
        overlay = new FrameLayout(this);
        overlay.setBackgroundColor(BG);
        overlay.setClickable(true);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(24));
        scroll.addView(content);
        overlay.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        stack.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        webBar = new LinearLayout(this);
        webBar.setGravity(Gravity.CENTER_VERTICAL);
        webBar.setPadding(dp(14), dp(10), dp(14), dp(10));
        webBar.setBackground(grad(th.deep, th.acc, 0));
        webBarText = text("", 13, Color.WHITE, false);
        webBar.addView(webBarText, new LinearLayout.LayoutParams(0, -2, 1));
        TextView back = pill("رجوع لجسر", th.light, th.deep);
        back.setOnClickListener(v -> leaveWeb());
        webBar.addView(back);
        webBar.setVisibility(View.GONE);
        stack.addView(webBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        root.addView(stack, new LinearLayout.LayoutParams(-1, 0, 1));
        tabs = new LinearLayout(this);
        tabs.setBackgroundColor(CARD);
        tabs.setElevation(dp(8));
        tabs.setVisibility(View.GONE);
        root.addView(tabs, new LinearLayout.LayoutParams(-1, dp(62)));
        setContentView(root);

        setupWeb();
        showSplash();
        load(BASE + "/");
    }

    private View header() {
        LinearLayout hd = new LinearLayout(this);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.setPadding(dp(14), dp(16), dp(14), dp(16));
        hd.setBackground(grad(th.deep, th.acc, 0));
        TextView close = text("→", 22, Color.WHITE, true);
        close.setPadding(dp(4), 0, dp(12), 0);
        close.setOnClickListener(v -> onBackPressed());
        hd.addView(close);
        hd.addView(new Emblem(this, th), new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout tt = new LinearLayout(this);
        tt.setOrientation(LinearLayout.VERTICAL);
        tt.setPadding(dp(12), 0, dp(8), 0);
        title = text("حجز العملة الأجنبية", 18, Color.WHITE, true);
        sub = text("عبر منصة مصرف ليبيا المركزي", 12, Theme.mix(th.light, Color.WHITE, .3f), false);
        tt.addView(title);
        tt.addView(sub);
        hd.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        TextView out = pill("⎋ تسجيل الخروج", Theme.alpha(Color.WHITE, .14f), Color.WHITE);
        out.setTextSize(12.5f);
        out.setOnClickListener(v -> logout());
        logoutBtn = out;
        out.setVisibility(View.GONE);
        hd.addView(out);
        return hd;
    }

    private void setupWeb() {
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setSaveFormData(false);
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        ws.setSupportZoom(false);
        CookieManager.getInstance().setAcceptCookie(true);
        web.addJavascriptInterface(new Bridge(), "Fx");
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try { startActivityForResult(p.createIntent(), 7); } catch (Exception e) { fileCb = null; return false; }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) {
                setBusy(true);
                if (skinMode) v.animate().alpha(0f).setDuration(120).start();
            }
            @Override public void onPageCommitVisible(WebView v, String url) { inject(); }
            @Override public void onPageFinished(WebView v, String url) { inject(); setBusy(false); }
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String p = r.getUrl().getPath();
                if (p != null && p.startsWith("/__jisr/")) {
                    try {
                        int id = p.contains("700") ? R.font.tajawal_bold : R.font.tajawal_regular;
                        return new android.webkit.WebResourceResponse("font/ttf", null, getResources().openRawResource(id));
                    } catch (Exception e) { return null; }
                }
                return null;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!r.isForMainFrame()) return false; // مربع التحقق وما شابه يفتح داخل الصفحة
                String host = u.getHost() == null ? "" : u.getHost();
                if (host.equals("cbl.gov.ly") || host.endsWith(".cbl.gov.ly")) { setBusy(true); return false; }
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) h.post(() -> showOffline());
            }
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == Consent.REQ) {
            String m = Consent.message(res, data);
            if (m != null) onConsentSms(m);
            else if ("otp".equals(screen)) listenOtp();
            return;
        }
        if (req == 7 && fileCb != null) {
            fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCb = null;
        } else super.onActivityResult(req, res, data);
    }

    /** سكربت القراءة + ثوب جسر (ألوان المصرف وخط تجوال وتأثيرات الحقول). */
    private void inject() {
        web.evaluateJavascript(js, null);
        web.evaluateJavascript("fxSkin('" + hex(th.acc) + "','" + hex(th.deep) + "','" + hex(th.light) + "')",
                v -> { if (skinMode) web.animate().alpha(1f).setDuration(260).start(); });
    }

    private static String hex(int c) { return String.format("#%06X", c & 0xFFFFFF); }

    private void load(String url) { setBusy(true); web.loadUrl(url); }
    private void exec(String s) { web.evaluateJavascript(s, null); }

    private final class Bridge {
        @JavascriptInterface public void state(String json) {
            h.post(() -> { try { onState(new JSONObject(json)); } catch (Exception ignored) { } });
        }
    }

    // ------------------------------------------------------------------ قراءة حالة المنصة

    private void onState(JSONObject s) {
        st = s;
        String path = s.optString("path");
        if (s.optBoolean("blocked")) { setBusy(false); showBlocked(); return; }
        Set<String> names = new HashSet<>();
        JSONArray f = s.optJSONArray("fields");
        for (int i = 0; f != null && i < f.length(); i++) names.add(f.optJSONObject(i).optString("n"));

        String kind;
        if (names.contains("otp")) kind = "otp";
        else if (names.contains("nid") && names.contains("passport_number")) kind = "register";
        else if (names.contains("nid") && names.contains("phone")) kind = "login";
        else kind = "page:" + path;

        if (verifying) {
            if (s.optBoolean("capDone") || !kind.equals(screen)) {
                verifying = false;
                if (s.optBoolean("capDone") && kind.equals(screen) && pendingSubmit) {
                    pendingSubmit = false;
                    closeWeb();
                    resumeSubmit();
                    return;
                }
                leaveWeb();
            } else return;
        }
        if (webMode && kind.equals(screen)) return;
        if (kind.equals(screen) && (kind.equals("login") || kind.equals("register") || kind.equals("otp"))) updateCaptcha();
        if (webMode) leaveWeb();

        boolean newScreen = !kind.equals(screen);
        if (newScreen) {
            h.removeCallbacks(otpWatch); // المنصة تحركت: ما فيش تعليق
            screen = kind;
            setBusy(false);
            switch (kind) {
                case "otp": showOtp(); updateCaptcha(); break;
                case "register": showRegister(); updateCaptcha(); break;
                case "login": if (exitAfterLogout) { finish(); return; } showLogin(); updateCaptcha(); break;
                default: showSkin(path); break;
            }
            shownSig = sig(s);
        } else if (!sig(s).equals(shownSig)) {
            shownSig = sig(s);
            if (kind.startsWith("page:")) showSkin(path);
            else applyErrors();
        }
        if (s.optJSONArray("errs") != null && s.optJSONArray("errs").length() > 0) setBusy(false);
    }

    private String sig(JSONObject s) {
        return s.optString("path") + s.optJSONArray("errs") + s.optJSONArray("links") + s.optJSONArray("lines");
    }

    // ------------------------------------------------------------------ دخول وتسجيل

    private void showLogin() {
        clear("حجز العملة الأجنبية", "تسجيل الدخول");
        intro("ادخل للمنصة", "برقمك الوطني ورقم هاتفك المسجل. يوصلك رمز تأكيد برسالة ونقراه عنك.");
        fNid = new Field("الرقم الوطني", "000000000000", 12, true);
        fPhone = new Field("رقم الهاتف", "09xxxxxxxx", 10, true);
        fPass = null;
        fNid.set(prefs.getString("nid", ""));
        fPhone.set(prefs.getString("phone", ""));
        add(fNid.root); add(fPhone.root);
        captchaCard();
        CheckBox keep = keepBox();
        add(keep);
        generalErr = errText();
        add(generalErr);
        TextView go = button("تسجيل الدخول");
        go.setOnClickListener(v -> { save(keep.isChecked()); submitCurrent(false); });
        add(go);
        TextView reg = link("ما عندك حساب؟ سجّل حساب جديد");
        reg.setOnClickListener(v -> load(BASE + "/register"));
        add(reg);
        privacy();
        applyErrors();
        animateIn();
    }

    private void showRegister() {
        clear("حساب جديد", "التسجيل في المنصة");
        intro("سجّل حسابك", "بالرقم الوطني وجواز السفر ورقم الهاتف. بالتسجيل أنت توافق على شروط المنصة وأحكامها.");
        fNid = new Field("الرقم الوطني", "000000000000", 12, true);
        fPass = new Field("جواز السفر", "xxxxxxxx", 8, false);
        fPhone = new Field("رقم الهاتف", "09xxxxxxxx", 10, true);
        fNid.set(prefs.getString("nid", ""));
        fPhone.set(prefs.getString("phone", ""));
        add(fNid.root); add(fPass.root); add(fPhone.root);
        captchaCard();
        CheckBox keep = keepBox();
        add(keep);
        generalErr = errText();
        add(generalErr);
        TextView go = button("تسجيل حساب جديد");
        go.setOnClickListener(v -> { save(keep.isChecked()); submitCurrent(false); });
        add(go);
        TextView log = link("عندك حساب؟ ادخل الآن");
        log.setOnClickListener(v -> load(BASE + "/"));
        add(log);
        privacy();
        applyErrors();
        animateIn();
    }

    private CheckBox keepBox() {
        CheckBox c = new CheckBox(this);
        c.setText("احتفظ ببيانات دخولي");
        c.setTypeface(font);
        c.setTextColor(MUTED);
        c.setTextSize(13);
        c.setChecked(prefs.getBoolean("keep2", false));
        c.setButtonTintList(android.content.res.ColorStateList.valueOf(th.acc));
        return c;
    }

    private void save(boolean keep) {
        SharedPreferences.Editor e = prefs.edit().putBoolean("keep2", keep);
        if (keep) e.putString("nid", fNid.value()).putString("phone", fPhone.value());
        else e.remove("nid").remove("phone");
        e.apply();
    }

    /** يتحقق محليًا بنفس رسائل المنصة، يعبّي الحقول هناك، ويضغط الزر. */
    private void submitCurrent(boolean afterVerify) {
        if (fNid == null) return;
        boolean ok = true;
        fNid.error(null); fPhone.error(null); if (fPass != null) fPass.error(null);
        if (generalErr != null) generalErr.setVisibility(View.GONE);
        if (fNid.value().length() != 12) { fNid.error("يجب أن يحتوي حقل الرقم الوطني على 12 رقمًا."); ok = false; }
        if (fPass != null && fPass.value().length() < 6) { fPass.error("اكتب رقم جواز السفر كما هو في الجواز."); ok = false; }
        String p = fPhone.value();
        if (p.length() != 10 || !p.startsWith("09")) { fPhone.error("يجب أن يحتوي حقل رقم الهاتف على 10 أرقام ويبدأ بـ 09."); ok = false; }
        if (!ok) return;
        hideKeyboard();
        // القيم تتمرر كنص JSON آمن (علامة \ أو ' في الجواز ما تكسرش الأمر)
        String fill = "fxFill({nid:" + org.json.JSONObject.quote(fNid.value()) + ",phone:" + org.json.JSONObject.quote(p)
                + (fPass != null ? ",passport_number:" + org.json.JSONObject.quote(fPass.value()) : "") + "})";
        exec(fill);
        String btn = fPass != null ? "تسجيل حساب جديد" : "تسجيل الدخول";
        if (!afterVerify && st != null && st.optBoolean("cap") && !st.optBoolean("capDone")) {
            pendingSubmit = true;
            if (capCard != null) {
                capNote.setText("اضغط على مربع التحقق، وجسر يكمّل الدخول لحاله.");
                capNote.setTextColor(RED);
                shake(capCard);
                scroll.smoothScrollTo(0, capCard.getTop() - dp(20));
            } else startVerify();
            return;
        }
        setBusy(true);
        shownSig = "";
        listenOtp();
        h.postDelayed(() -> exec("window.__fxLast='';fxClick('" + btn + "',true)"), 250);
    }

    /** بعد «تحقق سريع»: نكمّل الخطوة اللي كانت واقفة (الدخول أو رمز التأكيد). */
    private void resumeSubmit() {
        if ("otp".equals(screen)) submitOtp();
        else submitCurrent(true);
    }

    /** مربع التحقق وحده داخل كرت بتصميم جسر: نفس صفحة المنصة، معروض منها المربع فقط. */
    private void captchaCard() {
        capCard = card();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView ic = text("🛡", 16, th.acc, false);
        ic.setPadding(0, 0, dp(8), 0);
        top.addView(ic);
        top.addView(text("تحقق سريع", 14, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        capCard.addView(top);
        capNote = text("اضغط على المربع مرة وحدة. أحياناً يتأكد لحاله.", 12, MUTED, false);
        capNote.setPadding(0, dp(3), 0, dp(8));
        capCard.addView(capNote);
        capHolder = new FrameLayout(this);
        capHolder.setBackground(round(BG, dp(12)));
        capHolder.setClipToOutline(true);
        capCard.addView(capHolder, new LinearLayout.LayoutParams(-1, dp(84)));
        capCard.setVisibility(View.GONE);
        add(capCard);
    }

    private void updateCaptcha() {
        if (capCard == null || st == null) return;
        boolean need = st.optBoolean("cap") && !st.optBoolean("capDone");
        if (need && capCard.getVisibility() != View.VISIBLE) {
            capNote.setText("اضغط على المربع مرة وحدة. أحياناً يتأكد لحاله.");
            capNote.setTextColor(MUTED);
            capCard.setVisibility(View.VISIBLE);
            capCard.setAlpha(0f);
            capCard.setScaleY(.9f);
            capCard.animate().alpha(1f).scaleY(1f).setDuration(260).start();
            webToCard();
        } else if (need) {
            fitCaptcha();
        } else if (!need && capCard.getVisibility() == View.VISIBLE) {
            capNote.setText("✓ تم التحقق");
            capNote.setTextColor(GREEN);
            capCard.animate().alpha(0f).scaleY(.85f).setStartDelay(500).setDuration(260).withEndAction(() -> {
                if (capCard == null) return;
                capCard.setVisibility(View.GONE);
                capCard.setScaleY(1f);
                capCard.setAlpha(1f);
                webHome();
            }).start();
            if (pendingSubmit && st.optBoolean("capDone")) { pendingSubmit = false; h.postDelayed(this::resumeSubmit, 400); }
        }
    }

    private void webToCard() {
        if (capHolder == null || web.getParent() == capHolder) return;
        ((ViewGroup) web.getParent()).removeView(web);
        capHolder.addView(web, new FrameLayout.LayoutParams(-1, -1));
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        h.postDelayed(this::fitCaptcha, 250);
        h.postDelayed(this::fitCaptcha, 900);
        h.postDelayed(this::fitCaptcha, 2000);
    }

    private void fitCaptcha() {
        if (web.getParent() != capHolder) return;
        web.evaluateJavascript("JSON.stringify(window.fxCapFit&&fxCapFit())", v -> {
            try {
                String j = v.replace("\\\"", "\"");
                if (j.startsWith("\"")) j = j.substring(1, j.length() - 1);
                JSONObject o = new JSONObject(j);
                int hh = dp(Math.max(66, o.optInt("h", 65)) + 14);
                ViewGroup.LayoutParams lp = capHolder.getLayoutParams();
                if (lp.height != hh) { lp.height = hh; capHolder.setLayoutParams(lp); h.postDelayed(this::fitCaptcha, 200); }
            } catch (Exception ignored) { }
        });
    }

    /** يرجّع صفحة المنصة لمكانها المخفي ورا واجهة جسر. */
    private void webHome() {
        if (web.getParent() == rootView) return;
        ((ViewGroup) web.getParent()).removeView(web);
        rootView.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
    }

    private void startVerify() {
        verifying = true;
        enterWeb("خطوة التحقق الأمني: أكملها، وجسر يكمّل عنك تلقائي.");
        exec("fxCap()");
    }

    private void applyErrors() {
        if (st == null) return;
        JSONArray e = st.optJSONArray("errs");
        if (screen.equals("otp")) {
            if (otpErr == null) return;
            String m = e != null && e.length() > 0 ? e.optJSONObject(0).optString("t") : null;
            if (m != null) h.removeCallbacks(otpWatch);
            if (m != null && m.contains("عملية التحقق") && !verifying) {
                setBusy(false);
                pendingSubmit = true;
                if (capCard != null) { updateCaptcha(); shake(capCard); } else startVerify();
                return;
            }
            otpErr.setText(m);
            otpErr.setVisibility(m == null ? View.GONE : View.VISIBLE);
            if (m != null) { shake(otpView); otpIn.setText(""); }
            return;
        }
        if (fNid == null) return;
        boolean any = false;
        for (int i = 0; e != null && i < e.length(); i++) {
            JSONObject o = e.optJSONObject(i);
            String t = o.optString("t"), fl = o.optString("f");
            if (t.contains("عملية التحقق") && !verifying) { pendingSubmit = true; startVerify(); return; }
            Field target = "phone".equals(fl) || (fl.isEmpty() && t.contains("الهاتف")) ? fPhone
                    : "passport_number".equals(fl) || (fl.isEmpty() && t.contains("جواز")) ? fPass
                    : "nid".equals(fl) || (fl.isEmpty() && t.contains("الوطني")) ? fNid : null;
            if (target != null) target.error(friendly(t));
            else { generalErr.setText(friendly(t)); generalErr.setVisibility(View.VISIBLE); shake(generalErr); }
            any = true;
        }
        if (any) setBusy(false);
    }

    private static String friendly(String t) {
        if (t.contains("غير متطابقة")) return "الرقم الوطني ورقم الهاتف ما يطابقوش بيانات حسابك في المنصة. تأكد منهم أو سجّل حساب جديد.";
        return t;
    }

    // ------------------------------------------------------------------ رمز التأكيد

    private void showOtp() {
        clear("تأكيد الهوية", "رمز التأكيد");
        intro("رمز التأكيد", "توصلك رسالة من 19564 فيها رمز من 5 أرقام. لما تطلع نافذة «السماح بقراءة الرسالة» اضغط سماح، وجسر يكتب الرمز عنك.");
        otpView = new OtpView(this, th);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(66));
        lp.topMargin = dp(10);
        add(otpView, lp);
        otpIn = new EditText(this);
        otpIn.setInputType(InputType.TYPE_CLASS_NUMBER);
        otpIn.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        otpIn.setAlpha(0f);
        otpIn.setCursorVisible(false);
        add(otpIn, new LinearLayout.LayoutParams(dp(1), dp(1)));
        otpView.setOnClickListener(v -> showKeyboard(otpIn));
        otpIn.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            public void onTextChanged(CharSequence a, int b, int c, int d) { }
            public void afterTextChanged(Editable e) {
                otpView.setCode(e.toString());
                if (e.length() == 5) h.postDelayed(() -> submitOtp(), 400);
            }
        });
        otpErr = errText();
        otpErr.setGravity(Gravity.CENTER);
        add(otpErr);
        otpTimer = text("", 13, MUTED, false);
        otpTimer.setGravity(Gravity.CENTER);
        otpTimer.setPadding(0, dp(10), 0, 0);
        add(otpTimer);
        captchaCard(); // لو المنصة طلبت «تحقق سريع» في صفحة الرمز يظهر هنا
        TextView go = button("تأكيد الهوية");
        go.setOnClickListener(v -> submitOtp());
        add(go);
        TextView back = link("رجوع وتغيير الرقم");
        back.setOnClickListener(v -> logout());
        add(back);
        privacy();
        animateIn();
        startTimer();
        listenOtp();
        if (lastCode != null && System.currentTimeMillis() - lastCodeAt < 5 * 60_000L) {
            String c = lastCode;
            lastCode = null;
            h.postDelayed(() -> typeCode(c), 500);
        }
        h.postDelayed(() -> showKeyboard(otpIn), 500);
    }

    private String submittedCode;
    private long submittedAt;

    private void submitOtp() {
        if (otpIn == null) return;
        String c = otpIn.getText().toString();
        // نفس الرمز ما يتبعتش مرتين ورا بعض (الكتابة التلقائية ممكن تطلق الإرسال مرتين)
        if (c.equals(submittedCode) && System.currentTimeMillis() - submittedAt < 4000) return;
        if (c.length() != 5) { otpErr.setText("الرمز 5 أرقام."); otpErr.setVisibility(View.VISIBLE); shake(otpView); return; }
        otpErr.setVisibility(View.GONE);
        hideKeyboard();
        // المنصة تطلب «تحقق سريع» في صفحة الرمز: نكمّله أول، وبعدها يتبعت الرمز لحاله
        if (st != null && st.optBoolean("cap") && !st.optBoolean("capDone")) {
            pendingSubmit = true;
            if (capCard != null) {
                updateCaptcha();
                capNote.setText("اضغط على مربع التحقق، وجسر يكمّل الدخول لحاله.");
                capNote.setTextColor(RED);
                shake(capCard);
                scroll.smoothScrollTo(0, capCard.getTop() - dp(20));
            } else startVerify();
            return;
        }
        submittedCode = c;
        submittedAt = System.currentTimeMillis();
        setBusy(true);
        shownSig = "";
        // يعبّي الرمز ويضغط زر التأكيد الموجود فعلًا جنب خانة الرمز (مش حسب اسمه فقط)
        exec("window.__fxLast='';fxOtpSubmit('" + c + "')");
        h.removeCallbacks(otpWatch);
        h.postDelayed(otpWatch, 12_000);
    }

    /** لو المنصة ما تحركتش بعد إرسال الرمز: نوري صفحتها الحقيقية بدل ما يقعد جسر معلّق. */
    private final Runnable otpWatch = new Runnable() {
        @Override public void run() {
            if (!"otp".equals(screen) || webMode || isFinishing()) return;
            setBusy(false);
            enterWeb("المنصة ما كمّلتش الدخول لحالها. كمّل من صفحتها هنا، وجسر يرجع أول ما تدخل.");
        }
    };

    private void startTimer() {
        if (tick != null) h.removeCallbacks(tick);
        tick = new Runnable() {
            @Override public void run() {
                if (!"otp".equals(screen) || otpTimer == null) return;
                String at = null;
                Matcher m = Pattern.compile("(\\d{1,2}):(\\d{2}):(\\d{2})").matcher(allLines());
                if (m.find()) at = m.group();
                String resend = findButton("إعادة");
                if (resend != null) {
                    otpTimer.setText("إعادة إرسال الرمز");
                    otpTimer.setTextColor(th.acc);
                    otpTimer.setOnClickListener(v -> { setBusy(true); listenOtp(); exec("fxClick(" + org.json.JSONObject.quote(resend) + ")"); });
                } else if (at != null) {
                    Calendar now = Calendar.getInstance(), t = Calendar.getInstance();
                    t.set(Calendar.HOUR_OF_DAY, Integer.parseInt(m.group(1)));
                    t.set(Calendar.MINUTE, Integer.parseInt(m.group(2)));
                    t.set(Calendar.SECOND, Integer.parseInt(m.group(3)));
                    long left = (t.getTimeInMillis() - now.getTimeInMillis()) / 1000;
                    otpTimer.setTextColor(MUTED);
                    otpTimer.setOnClickListener(null);
                    otpTimer.setText(left > 0 ? String.format(Locale.US, "تقدر تطلب رمز جديد بعد %d:%02d", left / 60, left % 60)
                            : "لو ما وصلش الرمز، اطلب رمز جديد من المنصة");
                }
                h.postDelayed(this, 1000);
            }
        };
        h.post(tick);
    }

    /** يبدأ يسمع لرسالة الرمز بطريقة Google الرسمية: المستخدم يسمح بقراءة الرسالة هذي وحدها. */
    private void listenOtp() { Consent.start(this, true); }

    private void stopOtp() { }

    static boolean foreground;
    private BroadcastReceiver consentWatch;

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        consentWatch = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { Consent.show(FxActivity.this); }
        };
        IntentFilter f = new IntentFilter(Consent.ACTION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(consentWatch, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(consentWatch, f);
        Consent.show(this);
    }

    @Override
    protected void onPause() {
        foreground = false;
        if (consentWatch != null) { try { unregisterReceiver(consentWatch); } catch (Exception ignored) { } consentWatch = null; }
        super.onPause();
    }

    private void onConsentSms(String body) {
        Store store = new Store(this);
        // رسالة المصرف (كرت/رصيد) وصلت وإحنا في حجز العملة: تروح لمكانها في جسر، مش خانة الرمز
        boolean bankReply = store.waiting() && (Order.cardCode(body) != null || Order.mentionsCard(body)
                || body.contains("رصيد") || body.toLowerCase(Locale.ROOT).contains("balance"));
        String code = bankReply ? null : otpFrom(body);
        if (bankReply) ReplyReceiver.handle(this, body);
        if (code == null) { if ("otp".equals(screen)) listenOtp(); return; }
        if ("otp".equals(screen) && otpIn != null) typeCode(code);
        else { lastCode = code; lastCodeAt = System.currentTimeMillis(); }
    }

    /** رمز من 5 أرقام بالضبط. لو فيه أكثر من رقم بنفس الطول، لازم كلمة تدل على رمز. */
    static String otpFrom(String body) {
        Matcher near = Pattern.compile("(?:رمز|كود|التأكيد|التحقق|OTP|otp|code|Code)\\D{0,20}?(?<!\\d)(\\d{5})(?!\\d)").matcher(body);
        if (near.find() && !"19564".equals(near.group(1))) return near.group(1);
        Matcher m = Pattern.compile("(?<!\\d)(\\d{5})(?!\\d)").matcher(body);
        List<String> found = new ArrayList<>();
        while (m.find()) if (!"19564".equals(m.group(1))) found.add(m.group(1));
        if (found.isEmpty()) {
            Matcher m2 = Pattern.compile("(?<!\\d)(\\d{4,6})(?!\\d)").matcher(body);
            return m2.find() ? m2.group(1) : null;
        }
        if (found.size() == 1) return found.get(0);
        boolean hint = body.matches("(?s).*(رمز|كود|التأكيد|التحقق|OTP|otp|code|Code).*");
        if (found.size() == 1 && (hint || body.length() < 60)) return found.get(0);
        return hint ? found.get(0) : null;
    }

    /** يكتب الرمز رقم رقم كأن أحد يكتبه. */
    private void typeCode(String code) {
        otpIn.setText("");
        for (int i = 0; i < code.length(); i++) {
            final int n = i + 1;
            h.postDelayed(() -> { if (otpIn != null) { otpIn.setText(code.substring(0, n)); otpIn.setSelection(n); } }, 120L * i);
        }
    }

    // ------------------------------------------------------------------ صفحات الحساب

    private static final String[] LABELS = {"الاسم", "رقم الهاتف", "الرقم الوطني", "رقم جواز السفر", "صورة جواز السفر",
            "عدد الطلبات", "القيمة المحجوزة", "القيمة المعلقة", "القيمة المتاحة", "إشاري الطلب", "تاريخ الطلب", "حالة الطلب",
            "القيمة المطلوبة", "نوع الطلب", "مصدر الأموال", "نوع الإيداع", "اسم الشركة", "الفرع", "رقم هاتف الشركة",
            "رقم الحساب المصرفي الدولي (IBAN)", "رقم الحساب الدولي (IBAN)", "رقم الحساب", "العملة", "المصرف", "حالة الحساب",
            "تاريخ اخر تحديث", "حالة أخر طلب", "الاسم المختصر للحساب (Alias)", "اسم الحساب", "نوع الحساب", "جواز السفر",
            "البريد الإلكتروني", "الموقع الإلكتروني", "فيسبوك"};

    private void showPage() {
        if (st == null) return;
        String path = st.optString("path");
        String[] t = pageTitle(path);
        clear(t[0], t[1]);
        Set<String> used = new HashSet<>();
        JSONArray lines = st.optJSONArray("lines");
        List<String> ls = new ArrayList<>();
        for (int i = 0; lines != null && i < lines.length(); i++) ls.add(lines.optString(i));

        // رجوع
        JSONArray links = st.optJSONArray("links");
        for (int i = 0; links != null && i < links.length(); i++) {
            JSONObject l = links.optJSONObject(i);
            if (l.optString("t").startsWith("العودة إلى")) {
                String txt = l.optString("t").replace("\n", " ");
                TextView b = link("‹ " + txt);
                b.setGravity(Gravity.START);
                b.setOnClickListener(v -> load(l.optString("h")));
                add(b);
                used.add(txt);
                for (String p : l.optString("t").split("\n")) used.add(p);
            }
        }
        // تنبيهات
        JSONArray w = st.optJSONArray("warns");
        for (int i = 0; w != null && i < w.length(); i++) { notice(w.optString(i), AMBER); used.add(w.optString(i)); }
        for (String l : ls) if (!used.contains(l) && (l.startsWith("يرجى") || l.contains("يرجى تحديث") || l.contains("يقترب على انتهاء"))) { notice(l, AMBER); used.add(l); }
        JSONArray e = st.optJSONArray("errs");
        for (int i = 0; e != null && i < e.length(); i++) { notice(e.optJSONObject(i).optString("t"), RED); used.add(e.optJSONObject(i).optString("t")); }
        // عناوين
        JSONArray hd = st.optJSONArray("heads");
        for (int i = 0; hd != null && i < hd.length(); i++) {
            String s = hd.optString(i);
            boolean refusal = s.startsWith("عذر");
            TextView x = text(s, refusal ? 16 : 17, refusal ? RED : INK, true);
            x.setPadding(0, dp(12), 0, dp(6));
            add(x);
            used.add(s);
        }
        // أرقام وبيانات
        LinearLayout kv = null;
        for (int i = 0; i < ls.size(); i++) {
            String l = ls.get(i);
            if (!isLabel(l) || i + 1 >= ls.size()) continue;
            String v = ls.get(i + 1);
            if (isLabel(v)) continue;
            if (kv == null) { kv = card(); add(kv); }
            kvRow(kv, l, v);
            used.add(l); used.add(v);
            i++;
        }
        // أسباب وقوائم
        JSONArray lis = st.optJSONArray("lis");
        if (lis != null && lis.length() > 0) {
            LinearLayout c = card();
            for (int i = 0; i < lis.length(); i++) {
                String s = lis.optString(i);
                c.addView(bullet(s, path.endsWith("/create")));
                used.add(s);
            }
            add(c);
        }
        // روابط
        if (links != null) {
            LinearLayout c = null;
            for (int i = 0; i < links.length(); i++) {
                JSONObject l = links.optJSONObject(i);
                String txt = l.optString("t");
                if (txt.startsWith("العودة إلى")) continue;
                for (String p : txt.split("\n")) used.add(p);
                used.add(txt.replace("\n", " "));
                if (c == null) { c = card(); c.setPadding(0, dp(4), 0, dp(4)); add(c); }
                if (c.getChildCount() > 0) c.addView(divider());
                c.addView(linkRow(txt, l.optString("h")));
            }
        }
        // نموذج تحتاجه المنصة
        JSONArray f = st.optJSONArray("fields");
        if (f != null && f.length() > 0) {
            LinearLayout c = card();
            TextView a = text("الصفحة هذه فيها نموذج تعبّيه في المنصة نفسها.", 14, INK, true);
            c.addView(a);
            TextView b = button("افتح النموذج");
            b.setOnClickListener(v -> enterWeb("عبّي النموذج واضغط الزر في الصفحة، وبعدها ارجع لجسر."));
            c.addView(b);
            add(c);
        }
        // باقي النص، ما يضيع شي
        StringBuilder rest = new StringBuilder();
        int n = 0;
        for (String l : ls) {
            if (used.contains(l) || l.startsWith("العودة إلى") || n > 30) continue;
            if (isButton(l)) continue;
            rest.append(l).append('\n');
            n++;
        }
        if (rest.length() > 0) {
            TextView r = text(rest.toString().trim(), 13, MUTED, false);
            r.setLineSpacing(0, 1.25f);
            r.setPadding(dp(4), dp(10), dp(4), 0);
            add(r);
        }
        if (content.getChildCount() == 0) add(text("ما فيش بيانات في الصفحة هذه.", 14, MUTED, false));
        buildTabs(path);
        animateIn();
    }

    private boolean isLabel(String s) { for (String l : LABELS) if (l.equals(s)) return true; return false; }

    private boolean isButton(String s) {
        JSONArray b = st == null ? null : st.optJSONArray("btns");
        for (int i = 0; b != null && i < b.length(); i++) if (b.optJSONObject(i).optString("t").equals(s)) return true;
        return false;
    }

    private String[] pageTitle(String p) {
        if (p.equals("/dashboard")) return new String[]{"الرئيسية", "ملخص حسابك في المنصة"};
        if (p.endsWith("/purchase-requests/create")) return new String[]{"طلب حجز جديد", "إضافة طلب على الحساب"};
        if (p.startsWith("/bank-accounts/") && p.contains("/purchase-requests/")) return new String[]{"تفاصيل الطلب", "حالة الطلب وبياناته"};
        if (p.startsWith("/bank-accounts/") && p.endsWith("/purchase-requests")) return new String[]{"طلبات الحساب", "كل طلبات الحجز على الحساب"};
        if (p.startsWith("/bank-accounts/")) return new String[]{"تفاصيل الحساب", "الحساب والحجز عليه"};
        if (p.startsWith("/bank-accounts")) return new String[]{"حساباتي", "حساباتك المصرفية في المنصة"};
        if (p.startsWith("/purchase-requests")) return new String[]{"طلبات الحجز", "المحجوز والمعلّق والمتاح"};
        if (p.startsWith("/exchange-companies/")) return new String[]{"شركة صرافة", "البيانات والفروع"};
        if (p.startsWith("/exchange-companies")) return new String[]{"شركات الصرافة", "الشركات المعتمدة وفروعها"};
        if (p.startsWith("/profile")) return new String[]{"بياناتي", "الهاتف وجواز السفر"};
        if (p.startsWith("/instant-payment")) return new String[]{"الدفع الفوري", "تفاصيل حساب LyPay"};
        return new String[]{"حجز العملة الأجنبية", "عبر منصة مصرف ليبيا المركزي"};
    }

    private void buildTabs(String path) {
        tabs.removeAllViews();
        tabs.setVisibility(View.VISIBLE);
        findLogout().setVisibility(View.VISIBLE);
        String[][] t = {{"الرئيسية", "/dashboard", "⌂"}, {"حساباتي", "/bank-accounts", "▤"},
                {"طلباتي", "/purchase-requests", "$"}, {"الصرافة", "/exchange-companies", "⇄"}};
        for (String[] x : t) {
            boolean on = x[1].equals("/dashboard") ? path.equals("/dashboard") : path.startsWith(x[1]);
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            TextView ic = text(x[2], 18, on ? th.acc : MUTED, true);
            ic.setGravity(Gravity.CENTER);
            TextView lb = text(x[0], 12, on ? th.acc : MUTED, on);
            lb.setGravity(Gravity.CENTER);
            b.addView(ic); b.addView(lb);
            if (on) {
                View dot = new View(this);
                dot.setBackground(round(th.acc, dp(2)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(18), dp(3));
                lp.topMargin = dp(3);
                b.addView(dot, lp);
            }
            b.setOnClickListener(v -> { if (!on || path.split("/").length > 2) load(BASE + x[1]); });
            tabs.addView(b, new LinearLayout.LayoutParams(0, -1, 1));
        }
    }

    private View findLogout() { return logoutBtn; }

    // ------------------------------------------------------------------ حالات خاصة

    /** المنصة الحقيقية بثوب جسر: شريط جسر فوق، وتنقل تحت، والمنصة في النص. */
    private void showSkin(String path) {
        String[] t = pageTitle(path);
        title.setText(t[0]);
        sub.setText(t[1]);
        buildTabs(path);
        if (!skinMode) {
            skinMode = true;
            hideKeyboard();
            webHome();
            web.setAlpha(1f);
            overlay.animate().alpha(0f).setDuration(260).withEndAction(() -> overlay.setVisibility(View.GONE)).start();
        }
    }

    private void leaveSkin() {
        if (!skinMode) return;
        skinMode = false;
        tabs.setVisibility(View.GONE);
        logoutBtn.setVisibility(View.GONE);
        overlay.setVisibility(View.VISIBLE);
        overlay.animate().alpha(1f).setDuration(200).start();
    }

    /** وهو داخل المنصة ويطلع: يسأله يسجل خروج ولا يخلي الجلسة. */
    private void askLogout() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("تطلع من حجز العملة؟")
                .setMessage("لو سجلت خروج، المرة الجاية تدخل برقمك الوطني ورمز التأكيد من جديد.")
                .setPositiveButton("تسجيل الخروج", (d, w) -> { exitAfterLogout = true; logout(); })
                .setNegativeButton("اطلع وخليني داخل", (d, w) -> finish())
                .setNeutralButton("إلغاء", null)
                .show();
    }

    private boolean exitAfterLogout;

    private void logout() {
        setBusy(true);
        exec("fxLogout()");
        h.postDelayed(() -> {
            if (!skinMode && !"otp".equals(screen)) return;
            CookieManager.getInstance().removeAllCookies(ok -> {
                android.webkit.WebStorage.getInstance().deleteAllData();
                screen = "";
                leaveSkin();
                if (exitAfterLogout) { finish(); return; }
                load(BASE + "/");
            });
        }, 2500);
    }

    private void showSplash() {
        clear("حجز العملة الأجنبية", "عبر منصة مصرف ليبيا المركزي");
        TextView t = text("جاري الاتصال بالمنصة…", 15, MUTED, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(80), 0, 0);
        add(t);
    }

    private void showBlocked() {
        screen = "blocked";
        clear("حجز العملة الأجنبية", "المنصة غير متاحة");
        intro("المنصة تفتح من داخل ليبيا فقط", "المنصة ما تقبلش الاتصال من خارج ليبيا. لو مشغّل VPN، طفيه وحاول مرة ثانية.");
        TextView r = button("حاول مرة ثانية");
        r.setOnClickListener(v -> { screen = ""; load(BASE + "/"); });
        add(r);
        animateIn();
    }

    private void showOffline() {
        screen = "offline";
        setBusy(false);
        clear("حجز العملة الأجنبية", "تعذر الاتصال");
        intro("ما قدرناش نوصلوا للمنصة", "تأكد إن الإنترنت شغال. الميزة هذه بالذات تحتاج إنترنت، وباقي جسر يشتغل بدونه.");
        TextView r = button("حاول مرة ثانية");
        r.setOnClickListener(v -> { screen = ""; load(BASE + "/"); });
        add(r);
        animateIn();
    }

    private void enterWeb(String msg) {
        webHome();
        webMode = true;
        hideKeyboard();
        webBarText.setText(msg);
        webBar.setVisibility(View.VISIBLE);
        web.setPadding(0, 0, 0, 0);
        ((FrameLayout.LayoutParams) web.getLayoutParams()).topMargin = dp(56);
        web.requestLayout();
        overlay.animate().alpha(0f).setDuration(220).withEndAction(() -> overlay.setVisibility(View.GONE)).start();
    }

    private void leaveWeb() {
        if (!webMode) return;
        closeWeb();
        screen = "";
        exec("window.__fxLast='';window.__fxPost&&window.__fxPost()");
    }

    private void closeWeb() {
        webMode = false;
        verifying = false;
        webBar.setVisibility(View.GONE);
        ((FrameLayout.LayoutParams) web.getLayoutParams()).topMargin = 0;
        web.requestLayout();
        overlay.setVisibility(View.VISIBLE);
        overlay.animate().alpha(1f).setDuration(220).start();
    }

    private void setBusy(boolean b) {
        busy = b;
        loader.run(b);
        content.animate().alpha(b ? .55f : 1f).setDuration(180).start();
        if (timeout != null) h.removeCallbacks(timeout);
        if (b) {
            timeout = () -> {
                if (!busy) return;
                setBusy(false);
                if (generalErr != null && generalErr.isAttachedToWindow()) {
                    generalErr.setText("المنصة ما ردتش. حاول مرة ثانية بعد شوية.");
                    generalErr.setVisibility(View.VISIBLE);
                }
            };
            h.postDelayed(timeout, 25000);
        }
    }

    @Override
    public void onBackPressed() {
        if (webMode) { leaveWeb(); return; }
        if (skinMode && !screen.equals("page:/dashboard") && web.canGoBack()) { web.goBack(); return; }
        if (skinMode) { askLogout(); return; }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        stopOtp();
        h.removeCallbacksAndMessages(null);
        if (loader != null) loader.run(false); // الخط المتحرك كان يقعد شغال ويمسك الشاشة في الذاكرة
        Consent.forFx = false;
        if (new Store(this).waiting()) new Store(this).listenForReply(); // لو فيه طلب كرت ينتظر، نرجع نسمع لرده
        if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ أدوات بسيطة

    private String allLines() {
        StringBuilder b = new StringBuilder();
        JSONArray l = st == null ? null : st.optJSONArray("lines");
        for (int i = 0; l != null && i < l.length(); i++) b.append(l.optString(i)).append('\n');
        return b.toString();
    }

    private String findButton(String part) {
        JSONArray b = st == null ? null : st.optJSONArray("btns");
        for (int i = 0; b != null && i < b.length(); i++) {
            JSONObject o = b.optJSONObject(i);
            if (o.optString("t").contains(part) && !o.optBoolean("d")) return o.optString("t").replace("'", "");
        }
        return null;
    }

    private void clear(String t, String s) {
        leaveSkin();
        webHome();
        capCard = null;
        content.removeAllViews();
        title.setText(t);
        sub.setText(s);
        tabs.setVisibility(View.GONE);
        findLogout().setVisibility(View.GONE);
        generalErr = null;
        scroll.scrollTo(0, 0);
    }

    private void add(View v) { add(v, new LinearLayout.LayoutParams(-1, -2)); }
    private void add(View v, LinearLayout.LayoutParams lp) { content.addView(v, lp); }

    private void intro(String t, String s) {
        TextView a = text(t, 22, INK, true);
        TextView b = text(s, 14, MUTED, false);
        b.setLineSpacing(0, 1.25f);
        b.setPadding(0, dp(4), 0, dp(14));
        add(a); add(b);
    }

    private void privacy() {
        TextView p = text("🔒 بياناتك تمشي بين جوالك والمنصة فقط. جسر ما يبعتهاش لأي مكان ثاني.", 12, MUTED, false);
        p.setGravity(Gravity.CENTER);
        p.setPadding(dp(10), dp(20), dp(10), 0);
        add(p);
    }

    private void notice(String s, int color) {
        TextView t = text(s, 14, Theme.mix(color, INK, .35f), true);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = round(Theme.alpha(color, .10f), dp(14));
        g.setStroke(dp(1), Theme.alpha(color, .45f));
        t.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        add(t, lp);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable g = round(CARD, dp(16));
        g.setStroke(dp(1), LINE);
        c.setBackground(g);
        c.setElevation(dp(1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private void kvRow(LinearLayout c, String k, String v) {
        if (c.getChildCount() > 0) c.addView(divider());
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(9), 0, dp(9));
        TextView a = text(k, 13, MUTED, false);
        r.addView(a, new LinearLayout.LayoutParams(0, -2, 1));
        TextView b = text(v, 15, INK, true);
        b.setGravity(Gravity.END);
        if (v.matches("[A-Za-z0-9$.,*#\\- ]+")) b.setTextDirection(View.TEXT_DIRECTION_LTR);
        int sc = statusColor(v);
        if (sc != 0) {
            b.setTextColor(sc);
            b.setTextSize(13);
            b.setPadding(dp(10), dp(3), dp(10), dp(3));
            b.setBackground(round(Theme.alpha(sc, .12f), dp(10)));
            r.addView(b, new LinearLayout.LayoutParams(-2, -2));
        } else r.addView(b, new LinearLayout.LayoutParams(0, -2, 1.3f));
        c.addView(r);
    }

    private int statusColor(String v) {
        if (v.contains("تم التنفيذ") || v.equals("مفعل") || v.contains("نشط")) return GREEN;
        if (v.contains("معلق") || v.contains("قيد")) return AMBER;
        if (v.contains("مرفوض") || v.contains("ملغ") || v.contains("غير مفعل")) return RED;
        return 0;
    }

    private View linkRow(String txt, String href) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(12), dp(14), dp(12));
        r.setBackground(getDrawable(android.R.drawable.list_selector_background));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        String[] p = txt.split("\n");
        TextView a = text(p[0], 15, INK, true);
        if (p[0].matches("[A-Za-z0-9$.,#\\- ]+")) a.setTextDirection(View.TEXT_DIRECTION_LTR);
        tx.addView(a);
        if (p.length > 1) {
            LinearLayout chips = new LinearLayout(this);
            chips.setPadding(0, dp(4), 0, 0);
            StringBuilder rest = new StringBuilder();
            for (int i = 1; i < p.length; i++) {
                int sc = statusColor(p[i]);
                if (sc != 0) {
                    TextView c = text(p[i], 12, sc, true);
                    c.setPadding(dp(8), dp(2), dp(8), dp(2));
                    c.setBackground(round(Theme.alpha(sc, .12f), dp(8)));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                    lp.setMarginEnd(dp(6));
                    chips.addView(c, lp);
                } else rest.append(rest.length() > 0 ? " · " : "").append(p[i]);
            }
            if (chips.getChildCount() > 0) tx.addView(chips);
            if (rest.length() > 0) tx.addView(text(rest.toString(), 12, MUTED, false));
        }
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(text("‹", 22, th.acc, true));
        r.setOnClickListener(v -> load(href));
        return r;
    }

    private View bullet(String s, boolean refusal) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, dp(7), 0, dp(7));
        TextView d = text(refusal ? "✕" : "•", 14, refusal ? RED : th.acc, true);
        d.setPadding(0, 0, dp(10), 0);
        r.addView(d);
        r.addView(text(s, 14, INK, false), new LinearLayout.LayoutParams(0, -2, 1));
        return r;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, 1));
        return v;
    }

    private TextView errText() {
        TextView e = text("", 13, RED, false);
        e.setPadding(dp(4), dp(8), dp(4), 0);
        e.setVisibility(View.GONE);
        return e;
    }

    private TextView button(String t) {
        TextView b = text(t, 16, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(grad(th.acc, Theme.mix(th.acc, th.deep, .45f), dp(14)));
        b.setElevation(dp(3));
        b.setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(this, R.animator.press));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
        lp.topMargin = dp(18);
        b.setLayoutParams(lp);
        return b;
    }

    private TextView link(String t) {
        TextView l = text(t, 14, th.acc, true);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, dp(14), 0, dp(4));
        return l;
    }

    private TextView pill(String t, int bg, int fg) {
        TextView p = text(t, 13, fg, true);
        p.setPadding(dp(12), dp(6), dp(12), dp(6));
        p.setBackground(round(bg, dp(14)));
        return p;
    }

    private TextView text(String s, float size, int color, boolean b) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(b ? bold : font);
        return t;
    }

    private GradientDrawable round(int c, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(r);
        return g;
    }

    private GradientDrawable grad(int a, int b, float r) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setCornerRadius(r);
        return g;
    }

    private void animateIn() {
        for (int i = 0; i < content.getChildCount(); i++) {
            View v = content.getChildAt(i);
            v.setAlpha(0f);
            v.setTranslationY(dp(18));
            v.animate().alpha(1f).translationY(0).setStartDelay(Math.min(i, 10) * 45L)
                    .setDuration(320).setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private static void shake(View v) {
        if (v == null) return;
        ObjectAnimator.ofFloat(v, "translationX", 0, 18, -16, 12, -8, 4, 0).setDuration(420).start();
    }

    private void hideKeyboard() {
        View f = getCurrentFocus();
        if (f != null) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0);
    }

    private void showKeyboard(EditText e) {
        if (e == null) return;
        e.requestFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
    }

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }

    // ------------------------------------------------------------------ حقل بتأثيرات

    private final class Field {
        final LinearLayout root;
        final TextView label, err, count, check;
        final EditText in;
        final View bar;
        final GradientDrawable box;
        final int max;
        int stroke = LINE;

        Field(String name, String hint, int max, boolean digits) {
            this.max = max;
            root = new LinearLayout(FxActivity.this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(0, dp(8), 0, dp(4));
            LinearLayout top = new LinearLayout(FxActivity.this);
            label = text(name, 13, MUTED, true);
            top.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            count = text("0/" + max, 11, MUTED, false);
            top.addView(count);
            root.addView(top);

            FrameLayout frame = new FrameLayout(FxActivity.this);
            box = round(CARD, dp(14));
            box.setStroke(dp(1.5f), LINE);
            frame.setBackground(box);
            in = new EditText(FxActivity.this);
            in.setBackground(null);
            in.setHint(hint);
            in.setHintTextColor(0xFFB8BEC7);
            in.setTextColor(INK);
            in.setTextSize(17);
            in.setTypeface(bold);
            in.setLetterSpacing(.06f);
            in.setTextDirection(View.TEXT_DIRECTION_LTR);
            in.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
            in.setPadding(dp(14), dp(12), dp(40), dp(12));
            in.setSingleLine(true);
            in.setInputType(digits ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            in.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
            in.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS); // ما يحفظش النظام الرقم الوطني
            frame.addView(in, new FrameLayout.LayoutParams(-1, -2));
            check = text("✓", 18, th.acc, true);
            check.setAlpha(0f);
            FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.RIGHT);
            cl.rightMargin = dp(14);
            frame.addView(check, cl);
            bar = new View(FxActivity.this);
            bar.setBackground(round(th.acc, dp(2)));
            bar.setPivotX(0);
            bar.setScaleX(0f);
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-1, dp(3), Gravity.BOTTOM);
            bl.leftMargin = dp(12); bl.rightMargin = dp(12);
            frame.addView(bar, bl);
            LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
            fl.topMargin = dp(6);
            root.addView(frame, fl);
            err = text("", 12, RED, false);
            err.setPadding(dp(4), dp(5), dp(4), 0);
            err.setVisibility(View.GONE);
            root.addView(err);

            in.setOnFocusChangeListener((v, f) -> {
                if (err.getVisibility() == View.VISIBLE) return;
                strokeTo(f ? th.acc : (full() ? Theme.mix(th.acc, LINE, .5f) : LINE));
                label.animate().scaleX(f ? 1.04f : 1f).scaleY(f ? 1.04f : 1f).setDuration(160).start();
                label.setTextColor(f ? th.acc : MUTED);
            });
            in.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
                public void onTextChanged(CharSequence a, int b, int c, int d) { }
                public void afterTextChanged(Editable e) { progress(); if (err.getVisibility() == View.VISIBLE) error(null); }
            });
        }

        boolean full() { return in.length() >= max || (max == 8 && in.length() >= 6); }

        void progress() {
            int n = in.length();
            count.setText(n + "/" + max);
            bar.animate().scaleX(Math.min(1f, n / (float) max)).setDuration(180).start();
            boolean ok = full();
            check.animate().alpha(ok ? 1f : 0f).scaleX(ok ? 1f : .4f).scaleY(ok ? 1f : .4f)
                    .setInterpolator(new OvershootInterpolator()).setDuration(260).start();
            count.setTextColor(ok ? th.acc : MUTED);
        }

        void strokeTo(int c) {
            ValueAnimator a = ValueAnimator.ofObject(new ArgbEvaluator(), stroke, c);
            a.setDuration(200);
            a.addUpdateListener(x -> box.setStroke(dp(1.5f), (int) x.getAnimatedValue()));
            a.start();
            stroke = c;
        }

        void set(String v) { in.setText(v); progress(); }
        String value() { return in.getText().toString().trim().toUpperCase(Locale.US); }

        void error(String m) {
            if (m == null) {
                err.setVisibility(View.GONE);
                strokeTo(in.hasFocus() ? th.acc : LINE);
                return;
            }
            err.setText(m);
            err.setVisibility(View.VISIBLE);
            err.setAlpha(0f);
            err.setTranslationY(-dp(6));
            err.animate().alpha(1f).translationY(0).setDuration(220).start();
            strokeTo(RED);
            shake(root);
        }
    }

    // ------------------------------------------------------------------ رسومات

    /** مربعات رمز التأكيد، كل رقم ينط لما ينكتب. */
    static final class OtpView extends View {
        private final Paint box = new Paint(Paint.ANTI_ALIAS_FLAG), dig = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Theme th;
        private String code = "";
        private final float[] pop = new float[5];

        OtpView(Context c, Theme th) {
            super(c);
            this.th = th;
            dig.setTextAlign(Paint.Align.CENTER);
            dig.setColor(INK);
            dig.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        }

        void setCode(String s) {
            String old = code;
            code = s;
            if (s.length() > old.length()) {
                int i = s.length() - 1;
                ValueAnimator a = ValueAnimator.ofFloat(1.35f, 1f);
                a.setDuration(260);
                a.setInterpolator(new OvershootInterpolator(3f));
                a.addUpdateListener(x -> { pop[i] = (float) x.getAnimatedValue(); invalidate(); });
                a.start();
            }
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float gap = 10 * d, w = Math.min((getWidth() - gap * 4) / 5f, 58 * d), hgt = getHeight() - 4 * d;
            float start = (getWidth() - (w * 5 + gap * 4)) / 2f;
            dig.setTextSize(26 * d);
            for (int k = 0; k < 5; k++) {
                int i = 4 - k; // من اليسار لليمين كالأرقام
                float x = start + k * (w + gap);
                boolean filled = i < code.length(), cur = i == code.length();
                box.setStyle(Paint.Style.FILL);
                box.setColor(filled ? Theme.alpha(th.acc, .10f) : CARD);
                RectF r = new RectF(x, 2 * d, x + w, 2 * d + hgt);
                c.drawRoundRect(r, 14 * d, 14 * d, box);
                box.setStyle(Paint.Style.STROKE);
                box.setStrokeWidth((cur ? 2.2f : 1.5f) * d);
                box.setColor(cur || filled ? th.acc : LINE);
                c.drawRoundRect(r, 14 * d, 14 * d, box);
                if (filled) {
                    float s = pop[i] == 0 ? 1 : pop[i];
                    c.save();
                    c.scale(s, s, r.centerX(), r.centerY());
                    c.drawText(String.valueOf(code.charAt(i)), r.centerX(), r.centerY() + 9 * d, dig);
                    c.restore();
                }
            }
        }
    }

    /** خط تحميل يجري تحت الشريط العلوي. */
    static final class Loader extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ValueAnimator a;
        private float t;

        Loader(Context c) { super(c); }

        void run(boolean on) {
            if (on && a == null) {
                a = ValueAnimator.ofFloat(0, 1);
                a.setDuration(1100);
                a.setRepeatCount(ValueAnimator.INFINITE);
                a.addUpdateListener(x -> { t = (float) x.getAnimatedValue(); invalidate(); });
                a.start();
                setVisibility(VISIBLE);
            } else if (!on && a != null) {
                a.cancel();
                a = null;
                setVisibility(INVISIBLE);
            }
        }

        @Override protected void onDraw(Canvas c) {
            Theme th = ((FxActivity) getContext()).th;
            float w = getWidth(), seg = w * .35f, x = -seg + (w + seg) * t;
            p.setColor(Theme.alpha(th.light, .25f));
            c.drawRect(0, 0, w, getHeight(), p);
            p.setColor(th.acc);
            c.drawRect(x, 0, x + seg, getHeight(), p);
        }
    }

    /** أيقونة الخدمة: عملتين متبادلتين بألوان ثيم المصرف. */
    static final class Emblem extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Theme th;

        Emblem(Context c, Theme th) { super(c); this.th = th; }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), r = w / 2f, d = getResources().getDisplayMetrics().density;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Theme.alpha(th.light, .18f));
            c.drawCircle(r, r, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * d);
            p.setColor(th.light);
            c.drawCircle(r, r, r - d, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            p.setTextSize(15 * d);
            p.setColor(Color.WHITE);
            c.drawText("$", r - 6 * d, r + 1 * d, p);
            p.setColor(th.light);
            c.drawText("€", r + 6 * d, r + 11 * d, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * d);
            RectF o = new RectF(r - 13 * d, r - 13 * d, r + 13 * d, r + 13 * d);
            c.drawArc(o, 200, 60, false, p);
            p.setColor(Color.WHITE);
            c.drawArc(o, 20, 60, false, p);
        }
    }
}
