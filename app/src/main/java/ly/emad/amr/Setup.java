package ly.emad.amr;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.telephony.SubscriptionInfo;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** شاشة الإعدادات: التجهيز، شكل الأيقونة، مفاتيح الإضافات، التأكيد، الخطوط، الألقاب، التجربة والسجل. */
public class Setup extends Activity {
    static final String SHORTCUT_ID = "amr";
    static final String[] RUNTIME = {Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.SEND_SMS,
            Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG,
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS};

    private LinearLayout body;
    private ImageView preview;
    private Art.Style style;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.statusBars(this);
        Notes.channels(this);
        Speaker.warm(this);
        Prefs.of(this).edit().putBoolean("setupSeen", true).apply();
        style = Art.load(this);
        build();
    }

    @Override protected void onResume() {
        super.onResume();
        if (body != null) build();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { build(); }

    private void build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body = Ui.col(this);
        body.setPadding(dp(16), dp(20), dp(16), dp(40));
        sv.addView(body);
        hero();
        setupCard();
        iconCard();
        extrasCard();
        confirmCard();
        speechCard();
        linesCard();
        nicksCard();
        tryCard();
        logCard();
        TextView foot = Ui.text(this, "تطوير: م. عماد بكار", 12, Ui.reg, Ui.DIM);
        foot.setGravity(Gravity.CENTER);
        foot.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        body.addView(foot, Ui.margins(this, -1, -2, 0, 18, 0, 0));
        setContentView(sv);
    }

    private int dp(float v) { return Ui.dp(this, v); }

    private LinearLayout card(String title, String sub) {
        LinearLayout c = Ui.col(this);
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        c.setBackground(Ui.round(this, Ui.CARD, Ui.LINE2, 20));
        TextView t = Ui.text(this, title, 18, Ui.bold, Ui.GOLD_HI);
        c.addView(t);
        if (sub != null) {
            TextView s = Ui.text(this, sub, 13, Ui.reg, Ui.MUTED);
            c.addView(s, Ui.margins(this, -1, -2, 0, 4, 0, 4));
        }
        body.addView(c, Ui.margins(this, -1, -2, 0, 0, 0, 14));
        return c;
    }

    // ------------------------------------------------ الواجهة الأولى

    private void hero() {
        LinearLayout c = Ui.col(this);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(16), dp(18), dp(16), dp(18));
        c.setBackground(Ui.round(this, Ui.CARD2, Ui.GOLD, 26));
        preview = new ImageView(this);
        preview.setImageBitmap(Art.bitmap(style, dp(96), Ui.bold));
        preview.setContentDescription("شكل الأيقونة");
        c.addView(preview, new LinearLayout.LayoutParams(dp(96), dp(96)));
        TextView name = Ui.text(this, Prefs.label(this), 26, Ui.bold, Ui.GOLD_HI);
        name.setGravity(Gravity.CENTER);
        c.addView(name, Ui.margins(this, -2, -2, 0, 10, 0, 2));
        TextView how = Ui.text(this, "اضغط الأيقونة مرة وتكلّم… واضغطها مرة ثانية باش ينفّذ وانت تتفرج.", 14, Ui.med, Ui.SOFT);
        how.setGravity(Gravity.CENTER);
        how.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        c.addView(how, Ui.margins(this, -1, -2, 0, 2, 0, 12));
        TextView add = Ui.button(this, "أضف الأيقونة للشاشة الرئيسية", Ui.GOLD, Ui.INK, 0);
        add.setOnClickListener(v -> pin(this));
        c.addView(add, new LinearLayout.LayoutParams(-1, -2));
        body.addView(c, Ui.margins(this, -1, -2, 0, 0, 0, 14));
    }

    static ShortcutInfo shortcut(Context c) {
        Art.Style s = Art.load(c);
        Ui.init(c);
        Bitmap bmp = Art.adaptive(s, 432, Ui.bold);
        Intent i = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(c, Tap.class))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return new ShortcutInfo.Builder(c, SHORTCUT_ID)
                .setShortLabel(Prefs.label(c))
                .setLongLabel(Prefs.label(c) + " — اضغط وتكلّم")
                .setIcon(Icon.createWithAdaptiveBitmap(bmp))
                .setIntent(i)
                .build();
    }

    static void pin(Activity a) {
        ShortcutManager sm = a.getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) { Ui.toast(a, "الشاشة الرئيسية ما تدعمش الإضافة. استعمل أيقونة التطبيق نفسها"); return; }
        try {
            sm.requestPinShortcut(shortcut(a), null);
        } catch (RuntimeException e) {
            Ui.toast(a, "ما قدرتش نضيف الأيقونة: " + e.getMessage());
        }
    }

    static void refreshShortcut(Context c) {
        ShortcutManager sm = c.getSystemService(ShortcutManager.class);
        if (sm == null) return;
        try {
            List<ShortcutInfo> l = Collections.singletonList(shortcut(c));
            boolean pinned = false;
            for (ShortcutInfo s : sm.getPinnedShortcuts()) if (s.getId().equals(SHORTCUT_ID)) pinned = true;
            if (pinned) sm.updateShortcuts(l);
        } catch (RuntimeException ignored) { }
    }

    // ------------------------------------------------ التجهيز

    private void setupCard() {
        LinearLayout c = card("التجهيز", "مرة وحدة بس. كل سطر أخضر يعني جاهز.");
        boolean allRuntime = true;
        for (String p : RUNTIME) if (!People.can(this, p)) allRuntime = false;
        row(c, "الميكروفون وجهات الاتصال والرسائل والمكالمات والموقع", allRuntime, "اسمح", v -> requestPermissions(RUNTIME, 1));
        row(c, "قراءة الإشعارات (للرد وقراءة الرسايل)", Prefs.listenerOn(this), "فعّل", v -> {
            try {
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new ComponentName(this, Notif.class).flattenToString()));
            } catch (RuntimeException e) { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
        });
        row(c, "إمكانية الوصول (يضغط إرسال ويقلب المفاتيح)", Prefs.accessibilityOn(this), "فعّل", v -> {
            Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            if (Build.VERSION.SDK_INT >= 33) {
                i = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                        .putExtra(Intent.EXTRA_COMPONENT_NAME, new ComponentName(this, Acc.class).flattenToString());
            }
            try { startActivity(i); } catch (RuntimeException e) { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
        });
        if (!Prefs.accessibilityOn(this)) {
            TextView tip = Ui.text(this, "لو سامسونج قالتلك «إعداد مقيّد»: افتح معلومات التطبيق ← ⋮ فوق ← «السماح بالإعدادات المقيدة»، وبعدها فعّل إمكانية الوصول.", 12, Ui.reg, Ui.AMBER);
            tip.setPadding(dp(10), dp(8), dp(10), dp(8));
            tip.setBackground(Ui.round(this, Ui.AMBER_BG, 0, 12));
            c.addView(tip, Ui.margins(this, -1, -2, 0, 4, 0, 6));
            TextView info = Ui.button(this, "افتح معلومات التطبيق", 0, Ui.GOLD, Ui.LINE);
            info.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
            c.addView(info, Ui.margins(this, -1, -2, 0, 0, 0, 6));
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        row(c, "عدم الإزعاج والصامت", nm.isNotificationPolicyAccessGranted(), "فعّل",
                v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)));
        AlarmManager am = getSystemService(AlarmManager.class);
        row(c, "التذكير في وقته بالدقيقة", am.canScheduleExactAlarms(), "اسمح",
                v -> startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName()))));
    }

    private void row(LinearLayout c, String label, boolean ok, String action, View.OnClickListener go) {
        LinearLayout r = Ui.row(this);
        r.setPadding(0, dp(8), 0, dp(8));
        TextView dot = Ui.text(this, ok ? "●" : "○", 14, Ui.bold, ok ? Ui.GREEN : Ui.DIM);
        r.addView(dot);
        TextView t = Ui.text(this, label, 14, Ui.med, ok ? Ui.SOFT : Ui.TEXT);
        t.setPadding(dp(10), 0, dp(10), 0);
        r.addView(t, Ui.weight());
        if (ok) r.addView(Ui.tag(this, "جاهز", 0xFF12301F, Ui.MINT));
        else {
            TextView b = Ui.chip(this, action, Ui.GOLD, Ui.INK);
            b.setOnClickListener(go);
            r.addView(b);
        }
        c.addView(r);
    }

    // ------------------------------------------------ شكل الأيقونة

    private void iconCard() {
        LinearLayout c = card("شكل الأيقونة", "الشكل والرمز والألوان والشفافية. الأيقونة اللي في الشاشة الرئيسية تتحدث بروحها.");
        LinearLayout prevRow = Ui.row(this);
        prevRow.setGravity(Gravity.CENTER);
        ImageView big = new ImageView(this);
        big.setBackground(Ui.round(this, 0xFF1B2540, 0, 18));
        big.setPadding(dp(10), dp(10), dp(10), dp(10));
        prevRow.addView(big, new LinearLayout.LayoutParams(dp(96), dp(96)));
        ImageView onLight = new ImageView(this);
        onLight.setBackground(Ui.round(this, 0xFFE9E4DA, 0, 18));
        onLight.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(dp(96), dp(96));
        ll.setMarginStart(dp(12));
        prevRow.addView(onLight, ll);
        c.addView(prevRow, Ui.margins(this, -1, -2, 0, 8, 0, 10));
        Runnable redraw = () -> {
            Bitmap bm = Art.bitmap(style, dp(76), Ui.bold);
            big.setImageBitmap(bm);
            onLight.setImageBitmap(bm);
            if (preview != null) preview.setImageBitmap(Art.bitmap(style, dp(96), Ui.bold));
        };
        redraw.run();
        Runnable save = () -> { Art.save(this, style); redraw.run(); refreshShortcut(this); };

        TextView logoOnly = Ui.button(this, "شعار فقط — بدون دائرة ولا لون خلفية", 0, Ui.GOLD, Ui.GOLD);
        logoOnly.setOnClickListener(v -> { style.shape = 5; style.border = false; style.bgAlpha = 0; save.run(); build(); });
        c.addView(logoOnly, Ui.margins(this, -1, -2, 0, 4, 0, 4));
        c.addView(sub("الشكل"));
        c.addView(chips(Art.SHAPES, style.shape, i -> { style.shape = i; save.run(); }));
        c.addView(sub("الرمز"));
        c.addView(chips(Art.SYMBOLS, style.symbol, i -> { style.symbol = i; save.run(); }));
        c.addView(sub("الألوان"));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout sw = Ui.row(this);
        for (Object[] p : Art.PRESETS) {
            LinearLayout cell = Ui.col(this);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(dp(6), dp(6), dp(6), dp(6));
            Art.Style t = new Art.Style();
            t.shape = style.shape; t.symbol = style.symbol; t.bg = (int) p[1]; t.fg = (int) p[2]; t.ring = (int) p[3];
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(Art.bitmap(t, dp(48), Ui.bold));
            cell.addView(iv, new LinearLayout.LayoutParams(dp(48), dp(48)));
            TextView nm = Ui.text(this, (String) p[0], 11, Ui.reg, Ui.MUTED);
            nm.setGravity(Gravity.CENTER);
            cell.addView(nm);
            cell.setClickable(true);
            cell.setContentDescription((String) p[0]);
            cell.setOnClickListener(v -> {
                style.bg = (int) p[1]; style.fg = (int) p[2]; style.ring = (int) p[3];
                if (((int) p[1] >>> 24) == 0) style.bgAlpha = 255;
                save.run();
            });
            sw.addView(cell);
        }
        hs.addView(sw);
        c.addView(hs);
        c.addView(slider("شفافية الخلفية", style.bgAlpha * 100 / 255, 0, 100, v -> { style.bgAlpha = v * 255 / 100; save.run(); }, "%"));
        c.addView(slider("شفافية الرمز", style.fgAlpha * 100 / 255, 10, 100, v -> { style.fgAlpha = v * 255 / 100; save.run(); }, "%"));
        c.addView(slider("حجم الرمز", Math.round(style.symSize * 100), 30, 80, v -> { style.symSize = v / 100f; save.run(); }, "%"));
        c.addView(toggleRow("إطار ذهبي حول الشكل", style.border, on -> { style.border = on; save.run(); }));
        c.addView(sub("اسم الأيقونة"));
        EditText label = field(Prefs.label(this), false);
        label.addTextChangedListener(new After(s -> { Prefs.of(this).edit().putString(Prefs.LABEL, s).apply(); refreshShortcut(this); }));
        c.addView(label);
        c.addView(sub("مكان الحركة فوق الأيقونة"));
        String last = Prefs.of(this).getString("lastPlace", null);
        c.addView(Ui.text(this, last == null ? "اضغط الأيقونة مرة باش نعرف مكانها." : "آخر مرة: " + last, 12, Ui.reg, Ui.DIM));
        c.addView(slider("زحزحة يمين/يسار", Prefs.of(this).getInt(Prefs.NUDGE_X, 0), -40, 40, v -> Prefs.of(this).edit().putInt(Prefs.NUDGE_X, v).apply(), " dp"));
        c.addView(slider("زحزحة فوق/تحت", Prefs.of(this).getInt(Prefs.NUDGE_Y, 0), -40, 40, v -> Prefs.of(this).edit().putInt(Prefs.NUDGE_Y, v).apply(), " dp"));
        c.addView(slider("حجم الحركة", Prefs.of(this).getInt(Prefs.NUDGE_SIZE, 100), 60, 160, v -> Prefs.of(this).edit().putInt(Prefs.NUDGE_SIZE, v).apply(), "%"));
        TextView note = Ui.text(this, "بعض واجهات سامسونج تحط إطار للأيقونات. لو ظهر إطار: الإعدادات ← الشاشة الرئيسية ← «إطارات الأيقونات» ← بدون.", 12, Ui.reg, Ui.DIM);
        c.addView(note, Ui.margins(this, -1, -2, 0, 10, 0, 0));
    }

    interface IntCb { void on(int v); }
    interface BoolCb { void on(boolean v); }
    interface StrCb { void on(String v); }

    private TextView sub(String s) {
        TextView t = Ui.text(this, s, 13, Ui.bold, Ui.MUTED);
        t.setPadding(0, dp(12), 0, dp(6));
        return t;
    }

    private View chips(String[] items, int selected, IntCb cb) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = Ui.row(this);
        List<TextView> all = new ArrayList<>();
        for (int i = 0; i < items.length; i++) {
            final int k = i;
            TextView ch = Ui.chip(this, items[i], i == selected ? Ui.GOLD : 0, i == selected ? Ui.INK : Ui.SOFT);
            ch.setOnClickListener(v -> {
                for (int j = 0; j < all.size(); j++) {
                    Ui.bg(all.get(j), j == k ? Ui.GOLD : 0, j == k ? 0 : Ui.LINE, 17);
                    all.get(j).setTextColor(j == k ? Ui.INK : Ui.SOFT);
                }
                cb.on(k);
            });
            all.add(ch);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(dp(8));
            r.addView(ch, lp);
        }
        hs.addView(r);
        return hs;
    }

    private View slider(String label, int value, int min, int max, IntCb cb, String unit) {
        LinearLayout c = Ui.col(this);
        LinearLayout top = Ui.row(this);
        TextView t = Ui.text(this, label, 13, Ui.bold, Ui.MUTED);
        top.addView(t, Ui.weight());
        TextView val = Ui.text(this, value + unit, 13, Ui.bold, Ui.GOLD);
        top.addView(val);
        c.addView(top, Ui.margins(this, -1, -2, 0, 12, 0, 0));
        SeekBar sb = new SeekBar(this);
        sb.setMin(min);
        sb.setMax(max);
        sb.setProgress(value);
        sb.setContentDescription(label);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { val.setText(p + unit); if (u) cb.on(p); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        c.addView(sb);
        return c;
    }

    private View toggleRow(String label, boolean value, BoolCb cb) {
        LinearLayout r = Ui.row(this);
        r.setPadding(0, dp(6), 0, dp(6));
        TextView t = Ui.text(this, label, 14, Ui.med, Ui.TEXT);
        r.addView(t, Ui.weight());
        Switch s = new Switch(this);
        s.setChecked(value);
        s.setContentDescription(label);
        s.setOnCheckedChangeListener((v, on) -> cb.on(on));
        r.addView(s);
        return r;
    }

    private View pref(String label, String key) {
        return toggleRow(label, Prefs.on(this, key), on -> Prefs.set(this, key, on));
    }

    private EditText field(String value, boolean multi) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.DIM);
        e.setTypeface(Ui.med);
        e.setTextSize(15);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setBackground(Ui.round(this, Ui.FIELD, Ui.LINE, 12));
        e.setInputType(multi ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE : InputType.TYPE_CLASS_TEXT);
        if (multi) { e.setMinLines(3); e.setGravity(Gravity.TOP | Gravity.START); }
        return e;
    }

    static final class After implements TextWatcher {
        final StrCb cb;
        After(StrCb cb) { this.cb = cb; }
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void afterTextChanged(Editable s) { cb.on(s.toString()); }
    }

    // ------------------------------------------------ الإضافات

    private void extrasCard() {
        LinearLayout c = card("الإضافات", "كل وحدة تقدر تشغلها أو تطفيها.");
        c.addView(pref("ينفذ بمجرد ما تكمل كلامك (بدون ضغطة ثانية)", Prefs.AUTO_RUN));
        c.addView(pref("الإلغاء بزر الرجوع", Prefs.CANCEL_BACK));
        c.addView(pref("الإلغاء بالضغط برا الأيقونة", Prefs.CANCEL_OUTSIDE));
        c.addView(slider("السكوت اللي يعتبره نهاية الأمر (بأعشار الثانية: 13 = ثانية وثلث)", Prefs.autoRunMs(this) / 100, 7, 30,
                v -> Prefs.of(this).edit().putInt(Prefs.AUTO_RUN_MS, v * 100).apply(), ""));
        c.addView(pref("الإلغاء لو سكتت", Prefs.AUTO_CANCEL));
        c.addView(slider("مدة السكوت قبل الإلغاء", Prefs.silenceSec(this), 5, 30, v -> Prefs.of(this).edit().putInt(Prefs.SILENCE_SEC, v).apply(), " ث"));
        c.addView(pref("صوت بداية الاستماع وبداية التنفيذ", Prefs.SOUNDS));
        c.addView(pref("إظهار كلامك مكتوب تحت الأيقونة", Prefs.TRANSCRIPT));
        c.addView(pref("إشعار «تم التنفيذ»", Prefs.DONE_NOTIF));
        c.addView(pref("قراءة الجواب بصوت (الوقت، الشحن، الرسايل)", Prefs.SPEAK_RESULTS));
        c.addView(pref("شريط «جاري التنفيذ» فوق التطبيقات", Prefs.STATUS_PILL));
        c.addView(pref("الرجوع للشاشة الرئيسية بعد الإرسال", Prefs.GO_HOME));
        c.addView(pref("التعرّف على الكلام بدون نت (لو الجهاز يدعم)", Prefs.OFFLINE));
    }

    private void confirmCard() {
        LinearLayout c = card("التأكيد قبل الإرسال", "قبل أي رسالة يسألك «نرسل ولا لا؟» وتجاوبه بصوتك: «ارسل».");
        c.addView(pref("اسألني قبل الإرسال", Prefs.CONFIRM));
        c.addView(pref("اقرالي الرسالة كاملة قبل السؤال", Prefs.CONFIRM_READ));
        c.addView(pref("الضغط على الأيقونة = «ارسل»", Prefs.CONFIRM_TAP));
        c.addView(sub("مدة انتظار جوابك"));
        int[] secs = {5, 8, 10, 15};
        String[] labels = {"5 ثواني", "8 ثواني", "10 ثواني", "15 ثانية"};
        int sel = 1;
        for (int i = 0; i < secs.length; i++) if (secs[i] == Prefs.confirmWait(this)) sel = i;
        c.addView(chips(labels, sel, i -> Prefs.of(this).edit().putInt(Prefs.CONFIRM_WAIT, secs[i]).apply()));
        c.addView(sub("جهات تنبعتلهم بدون تأكيد (افصل بفاصلة)"));
        EditText skip = field(Prefs.of(this).getString(Prefs.CONFIRM_SKIP, ""), false);
        skip.setHint("مثلاً: ماما، خالد");
        skip.addTextChangedListener(new After(s -> Prefs.of(this).edit().putString(Prefs.CONFIRM_SKIP, s).apply()));
        c.addView(skip);
    }

    private void linesCard() {
        LinearLayout c = card("الإرسال والخطوط", null);
        c.addView(sub("لو ما قلتش واتساب ولا مسج، نبعت بـ"));
        c.addView(chips(new String[]{"واتساب", "رسالة نصية"}, Prefs.channel(this).equals("sms") ? 1 : 0,
                i -> Prefs.of(this).edit().putString(Prefs.DEFAULT_CHANNEL, i == 1 ? "sms" : "wa").apply()));
        c.addView(sub("الخط الافتراضي للرسائل النصية والمكالمات"));
        List<SubscriptionInfo> lines = People.lines(this);
        List<String> names = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();
        names.add("تلقائي: خط التجوال"); ids.add(-1);
        for (SubscriptionInfo s : lines) { names.add(People.lineName(s) + (People.isRoaming(s) ? " (تجوال)" : "")); ids.add(s.getSubscriptionId()); }
        int sel = Math.max(0, ids.indexOf(Prefs.subId(this)));
        c.addView(chips(names.toArray(new String[0]), sel, i -> Prefs.of(this).edit().putInt(Prefs.SUB_ID, ids.get(i)).apply()));
        if (lines.isEmpty()) c.addView(Ui.text(this, "اسمح بإذن «الهاتف» باش تظهر الخطوط.", 12, Ui.reg, Ui.DIM));
        int auto = People.subFor(this, null);
        for (SubscriptionInfo s : lines) if (s.getSubscriptionId() == auto)
            c.addView(Ui.text(this, "توا: " + People.lineName(s), 12, Ui.med, Ui.GOLD), Ui.margins(this, -2, -2, 0, 6, 0, 0));
    }

    private void speechCard() {
        LinearLayout c = card("التعرّف على كلامك", "لو «أمر» ما يسمعكش، جرّب الميكروفون هنا، وبدّل المحرك أو الطريقة.");
        TextView test = Ui.button(this, "جرّب الميكروفون (تكلم 5 ثواني)", Ui.GOLD, Ui.INK, 0);
        test.setOnClickListener(v -> startActivity(new Intent(this, Tap.class).putExtra(Tap.EXTRA_MICTEST, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        c.addView(test, Ui.margins(this, -1, -2, 0, 6, 0, 4));
        c.addView(sub("طريقة الاستماع"));
        String mode = Prefs.listen(this);
        String[] modes = {"inside", "silent", "google"};
        c.addView(chips(new String[]{"المحرك الداخلي — بدون نت (الأفضل)", "محرك التلفون فوق الأيقونة", "نافذة قوقل"},
                mode.equals("google") ? 2 : mode.equals("silent") ? 1 : 0,
                i -> Prefs.of(this).edit().putString("listen2", modes[i]).apply()));
        c.addView(Ui.text(this, "المحرك الداخلي جوّا «أمر» نفسه: ما يحتاجش قوقل ولا نت، ويسجّل كلامك كامل من الضغطة الأولى للثانية. الخيارات اللي تحته تخص محرك التلفون بس.", 12, Ui.reg, Ui.DIM),
                Ui.margins(this, -2, -2, 0, 6, 0, 0));
        c.addView(sub("محرك التعرّف"));
        List<android.content.ComponentName> eng = Ears.engines(this);
        List<String> names = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        names.add("تلقائي (قوقل لو موجود)"); keys.add("");
        names.add("افتراضي الجهاز"); keys.add("system");
        for (android.content.ComponentName cn : eng) { names.add(Ears.name(this, cn)); keys.add(cn.flattenToString()); }
        int sel = Math.max(0, keys.indexOf(Prefs.of(this).getString("engine", "")));
        c.addView(chips(names.toArray(new String[0]), sel, i -> Prefs.of(this).edit().putString("engine", keys.get(i)).apply()));
        StringBuilder ch = new StringBuilder();
        for (String k : Ears.chain(this)) ch.append(ch.length() > 0 ? " ← " : "").append(Ears.keyName(this, k));
        c.addView(Ui.text(this, "الترتيب (لو واحد ما فهمش ينتقل للي بعده بروحه): " + ch, 12, Ui.reg, Ui.DIM),
                Ui.margins(this, -2, -2, 0, 6, 0, 0));
        c.addView(sub("لغة التعرّف"));
        String[] langs = {"ar-LY", "ar-EG", "ar-SA", "ar"};
        String[] langNames = {"ليبي", "مصري", "سعودي", "عربي عام"};
        int li = 0;
        for (int i = 0; i < langs.length; i++) if (langs[i].equals(Prefs.lang(this))) li = i;
        c.addView(chips(langNames, li, i -> Prefs.of(this).edit().putString(Prefs.LANG, langs[i]).apply()));
    }

    private void nicksCard() {
        LinearLayout c = card("الألقاب", "لو تقول «ماما» والاسم في جهات الاتصال غير: سطر لكل لقب.");
        EditText e = field(Prefs.of(this).getString(Prefs.NICKS, ""), true);
        e.setHint("ماما = Mom\nالحاج = سالم بكار");
        e.addTextChangedListener(new After(s -> Prefs.of(this).edit().putString(Prefs.NICKS, s).apply()));
        c.addView(e);
    }

    private void tryCard() {
        LinearLayout c = card("جرّب أمر بالكتابة", "اكتب الأمر زي ما تقوله، وشوف كيف يفهمه.");
        EditText e = field("", false);
        e.setHint("ابعت لخالد على الواتس إني نتأخر ربع ساعة");
        c.addView(e);
        TextView out = Ui.text(this, "", 14, Ui.med, Ui.SOFT);
        out.setPadding(0, dp(8), 0, dp(4));
        LinearLayout btns = Ui.row(this);
        TextView understand = Ui.button(this, "شن فهمت؟", 0, Ui.GOLD, Ui.LINE);
        TextView run = Ui.button(this, "نفّذ", Ui.GOLD, Ui.INK, 0);
        btns.addView(understand, Ui.weight());
        LinearLayout.LayoutParams rp = Ui.weight();
        rp.setMarginStart(dp(10));
        btns.addView(run, rp);
        c.addView(btns, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        c.addView(out);
        understand.setOnClickListener(v -> {
            List<Cmd> l = Cmd.parse(e.getText().toString(), People.matcher(this), System.currentTimeMillis());
            StringBuilder b = new StringBuilder();
            for (Cmd k : l) {
                b.append("• ").append(k.describe());
                if (k.at > 0) b.append(" — ").append(Alarms.whenText(k.at));
                String m = k.missing();
                if (m != null) b.append(" (ناقص: ").append(m.equals("who") ? "منو" : m.equals("text") ? "الكلام" : m.equals("at") ? "الوقت" : "التطبيق").append(")");
                b.append("\n");
            }
            out.setText(b.toString().trim());
        });
        run.setOnClickListener(v -> {
            String s = e.getText().toString().trim();
            if (s.isEmpty()) return;
            startActivity(new Intent(this, Tap.class).putExtra(Tap.EXTRA_TEXT, s).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        });
    }

    private void logCard() {
        List<Memory.Entry> l = Memory.log(this);
        LinearLayout c = card("السجل", l.isEmpty() ? "ما فيش أوامر لين توا." : null);
        int n = 0;
        for (Memory.Entry e : l) {
            if (n++ >= 20) break;
            LinearLayout r = Ui.col(this);
            r.setPadding(0, dp(8), 0, dp(8));
            LinearLayout top = Ui.row(this);
            TextView said = Ui.text(this, "«" + e.said + "»", 14, Ui.med, Ui.TEXT);
            top.addView(said, Ui.weight());
            top.addView(Ui.text(this, Ui.when(e.at) + " " + Ui.clock(e.at).split(" ")[0], 12, Ui.reg, Ui.DIM));
            r.addView(top);
            r.addView(Ui.text(this, (e.ok ? "✓ " : "✗ ") + e.did, 13, Ui.reg, e.ok ? Ui.MINT : Ui.RED));
            if (e.trail != null && !e.trail.isEmpty()) {
                TextView tv = Ui.text(this, "▸ تفاصيل المراحل", 12, Ui.bold, Ui.GOLD);
                TextView det = Ui.text(this, e.trail.trim(), 11, Ui.reg, Ui.DIM);
                det.setVisibility(View.GONE);
                det.setTextIsSelectable(true);
                tv.setPadding(0, dp(4), 0, 0);
                tv.setOnClickListener(v -> { boolean open = det.getVisibility() != View.VISIBLE; det.setVisibility(open ? View.VISIBLE : View.GONE); tv.setText(open ? "▾ تفاصيل المراحل" : "▸ تفاصيل المراحل"); });
                r.addView(tv);
                r.addView(det);
            }
            c.addView(r);
        }
        TextView rep = Ui.button(this, "انسخ التقرير (ابعته لـ Claude)", 0, Ui.GOLD, Ui.GOLD);
        rep.setOnClickListener(v -> Ui.copy(this, "تقرير أمر", report(this)));
        c.addView(rep, Ui.margins(this, -1, -2, 0, 10, 0, 0));
    }

    /** كل اللي نحتاجوه باش نعرفوا وين وقف الأمر. */
    static String report(Context c) {
        StringBuilder b = new StringBuilder();
        String ver = "?";
        try { ver = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception ignored) { }
        b.append("تقرير «أمر» ").append(ver).append(" · ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" · أندرويد ").append(Build.VERSION.RELEASE).append('\n');
        b.append("إمكانية الوصول: ").append(Prefs.accessibilityOn(c) ? "مفعّلة" : "مطفية").append(Acc.me != null ? " (متصلة)" : " (مش متصلة)")
                .append(" · قارئ الإشعارات: ").append(Prefs.listenerOn(c) ? "مفعّل" : "مطفي").append('\n');
        StringBuilder chain = new StringBuilder();
        for (String k : Ears.chain(c)) chain.append(chain.length() > 0 ? " ← " : "").append(Ears.keyName(c, k));
        b.append("المحركات بالترتيب: ").append(chain).append('\n');
        b.append("المحرك: ").append(Ears.name(c, Ears.pick(c))).append(" · افتراضي الجهاز: ").append(Ears.systemDefault(c))
                .append(" · المحركات: ").append(Ears.engines(c).size()).append(" · الطريقة: ").append(Prefs.listen(c)).append('\n');
        b.append("المحرك الداخلي: ").append(Asr.bundled(c) ? "موجود" : "مش موجود").append(" · آخر تحميل ").append(Asr.loadMs).append("ms · آخر فهم ").append(Asr.lastMs).append("ms")
                .append(Asr.lastTiming.isEmpty() ? "" : " (" + Asr.lastTiming + ")")
                .append(Asr.lastError != null ? " · خطأ: " + Asr.lastError : "").append(" · ").append(Asr.info()).append('\n');
        b.append("التعرّف على الكلام: ").append(android.speech.SpeechRecognizer.isRecognitionAvailable(c) ? "موجود" : "مش موجود")
                .append(" · اللغة ").append(Prefs.lang(c)).append(" · بدون نت: ").append(Prefs.on(c, Prefs.OFFLINE) ? "نعم" : "لا").append('\n');
        StringBuilder miss = new StringBuilder();
        for (String p : RUNTIME) if (!People.can(c, p)) miss.append(p.substring(p.lastIndexOf('.') + 1)).append(' ');
        b.append("أذونات ناقصة: ").append(miss.length() == 0 ? "ما فيش" : miss.toString()).append('\n');
        b.append("آخر مكان للأيقونة: ").append(Prefs.of(c).getString("lastPlace", "-")).append('\n');
        b.append("جهات الاتصال: ").append(People.all(c).size()).append(" · الخطوط: ").append(People.lines(c).size()).append('\n');
        b.append("نسخ الواتساب: ").append(WaCopy.available(c)).append(" · آخر «أي واتساب؟»: ").append(Prefs.of(c).getString("last_chooser", "ما طلعتش")).append('\n');
        int n = 0;
        for (Memory.Entry e : Memory.log(c)) {
            if (n++ >= 5) break;
            b.append("\n— «").append(e.said).append("» → ").append(e.ok ? "✓ " : "✗ ").append(e.did).append('\n');
            if (e.trail != null) b.append(e.trail);
        }
        return b.toString();
    }
}
