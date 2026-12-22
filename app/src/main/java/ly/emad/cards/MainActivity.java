package ly.emad.cards;

import android.app.Activity;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.IntentFilter;
import android.net.Uri;
import android.provider.Settings;
import android.telephony.SubscriptionInfo;
import android.telephony.TelephonyManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import ly.emad.cards.Banks.Bank;

public class MainActivity extends Activity {

    private static final int PICK_LOGO = 2;
    private static final int ASK_SMS = 3;
    private static final int ASK_START = 5; // أذونات أول فتح، وإعادة الطلب بعد «السماح بالإعدادات المقيّدة»
    private boolean regrant; // المستخدم راح للإعدادات من الدليل: نعيد طلب الإذن لما يرجع
    private boolean safetyQueued, safetyShowing; // شاشة الأمان: تطلع مرة وحدة بعد آخر إذن
    private static final long REPEAT_MS = 3 * 60 * 1000;

    private Store store;
    private final List<Bank> banks = Banks.all();
    private Bank bank;
    private static boolean innerTrip;
    private int operator = -1;
    private Sounds sounds;
    private Speaker speaker;
    private final android.os.Handler waitHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    /** ثابت عبر إعادة إنشاء الشاشة: العبارة وصوتها مرة وحدة لكل طلب. */
    private static long typedFor = -1;
    private Runnable typing;
    private boolean shopOpen;
    private int value;
    private PinBoxes pin;
    private String logoFor;
    private boolean listShown;
    private boolean sending;
    static volatile boolean foreground;
    private static final int ASK_CALL = 4;
    private static final long USSD_TIMEOUT_MS = 35_000L;
    private String pendingUssd;
    private int pendingOp = -1;
    private boolean recharging;
    private String rechargeResult;
    private boolean rechargeFailed;
    private long rechargeAt;
    private int ussdToken;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable ussdTimeout;
    private BroadcastReceiver replyWatch;
    private android.animation.ObjectAnimator hourglass;
    private Welcome welcome;
    /** عند الرجوع للتطبيق من الخلفية تنعاد شاشة الدخول، والمصرف يبقى كما هو. */
    private static boolean replayWelcome;
    private Runnable afterSms;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Lang.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.root);
        fitScreen();
        store = new Store(this);
        store.setHold(false); // ما فيش شحن شغّال عند فتح جديد
        // عند فتح جديد لا نُظهر آخر كرت سابق؛ يبقى محفوظًا في «سجل الكروت»
        if (state == null && store.hasReply() && store.replySeen()) store.clearReply();
        if (state != null) logoFor = state.getString("logoFor");
        pin = findViewById(R.id.pin);
        pin.setOnEdit(() -> findViewById(R.id.pin_err).setVisibility(View.GONE));
        if (sounds == null) sounds = new Sounds(this); // تتحمّل الأصوات من البداية عشان ما تتأخرش أول مرة

        try {
            store.askBankAfterUpdate(getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode());
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
        }
        String last = store.lastBank();
        for (Bank b : banks) {
            if (b.id.equals(last) && store.usable(b)) bank = b;
        }
        findViewById(R.id.change_bank).setOnClickListener(v -> {
            bank = null;
            operator = -1;
            value = 0;
            show();
        });
        findViewById(R.id.edit_bank).setOnClickListener(v -> editBank(bank));
        findViewById(R.id.buy).setOnClickListener(v -> check());
        findViewById(R.id.history).setOnClickListener(v -> showLog());
        findViewById(R.id.cards_log).setOnClickListener(v -> showCards());
        findViewById(R.id.pin_help).setOnClickListener(v -> openPinHelp());
        findViewById(R.id.account_services).setOnClickListener(v -> openAccountServices());
        findViewById(R.id.fx_booking).setOnClickListener(v -> {
            innerTrip = true;
            startActivity(new Intent(this, FxActivity.class).putExtra("bank", bank == null ? null : bank.id));
        });
        findViewById(R.id.bank_app).setOnClickListener(v -> openBankApp());
        findViewById(R.id.safety_link).setOnClickListener(v -> showSafety());
        findViewById(R.id.app_exit).setOnClickListener(v -> new TB(this).setTitle(R.string.app_exit_q)
                .setPositiveButton(R.string.app_exit_yes2, (d, w) -> signOut())
                .setNegativeButton(R.string.app_exit_no, null).show());
        findViewById(R.id.lang_switch).setOnClickListener(v -> {
            Lang.set(this, !Lang.en);
            // إعادة فتح الواجهة باللغة الجديدة دون شاشة الترحيب
            getIntent().putExtra("skipWelcome", true);
            recreate();
        });
        findViewById(R.id.shop_banner).setOnClickListener(v -> {
            // الرجوع للخطوة الأولى يقفل كل الخطوات اللي بعدها
            shopOpen = !(shopOpen || operator >= 0);
            if (!shopOpen) {
                operator = -1;
                value = 0;
            }
            show();
            if (shopOpen) scrollToStep(R.id.order);
        });
        findViewById(R.id.bank_pin_help).setOnClickListener(v -> openPinHelp());
        findViewById(R.id.pin_help_footer).setOnClickListener(v -> openPinHelp());
        show();

        welcome = new Welcome(findViewById(R.id.welcome), findViewById(R.id.page),
                this::opened, this::showLog);
        boolean replay = replayWelcome;
        replayWelcome = false;
        if (replay || (state == null && !getIntent().getBooleanExtra("skipWelcome", false))
                || (state != null && state.getBoolean("welcome"))) welcome.play(replay);
        else welcome.skip();
    }

    /** بعد شاشة الافتتاح: الرقم السري لا يظهر في لقطات الشاشة ولا في التطبيقات الأخيرة. */
    private void opened() {
        // لا حجب لقطات الشاشة: يسمح للمستخدم بتصوير رقم الكرت والشاشة وتسجيل فيديو
        getWindow().setStatusBarColor(0xCC071620);
        // حركة الشعار: المشي على طريق الجسر نحو المصرف بعد الدخول
        ((BridgeLogo) findViewById(R.id.header_logo)).play();
        // أول فتح بعد التثبيت: نطلب كل الأذونات مرة وحدة قبل أي خدمة
        findViewById(R.id.page).postDelayed(this::askAtStart, 500);
        // «جسر آمن وبسيط» تطلع بعد آخر إذن (من maybeShowSafety) بتأخير ثانية، فما تتزاحمش مع نوافذ الأذونات
        smoothLayout(findViewById(R.id.order));
        smoothLayout(findViewById(R.id.order_card));
        smoothLayout((ViewGroup) ((ViewGroup) findViewById(R.id.page)).getChildAt(0));
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    /** الشاشة ممتدة خلف شريطي النظام، والمحتوى يبتعد عنهما وعن لوحة المفاتيح. */
    private void fitScreen() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        View page = findViewById(R.id.page);
        View header = findViewById(R.id.header);
        View buttons = findViewById(R.id.buttons);
        int headerTop = header.getPaddingTop();
        int buttonsBottom = buttons.getPaddingBottom();
        findViewById(R.id.root).setOnApplyWindowInsetsListener((v, in) -> {
            int top = in.getSystemWindowInsetTop();
            int bottom = in.getSystemWindowInsetBottom();
            header.setPadding(header.getPaddingLeft(), headerTop + top,
                    header.getPaddingRight(), header.getPaddingBottom());
            buttons.setPadding(0, 0, 0, buttonsBottom + bottom);
            ViewGroup.MarginLayoutParams p =
                    (ViewGroup.MarginLayoutParams) page.getLayoutParams();
            if (p.bottomMargin != bottom) {
                p.bottomMargin = bottom;
                page.setLayoutParams(p);
            }
            return in.consumeSystemWindowInsets();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        welcome.resume();
        ((HeaderWaves) findViewById(R.id.header_waves)).setRunning(true);
        ((BridgeLogo) findViewById(R.id.header_logo)).setRunning(true);
        startTips();
        replyWatch = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (Consent.ACTION.equals(i.getAction())) { Consent.show(MainActivity.this); return; }
                showReply();
                // الرد يظهر بنفس الطريقة حتى لو المستخدم في نافذة أو قائمة ثانية
                toast(R.string.reply_arrived);
                ((android.widget.ScrollView) findViewById(R.id.page)).smoothScrollTo(0, 0);
            }
        };
        IntentFilter filter = new IntentFilter(ReplyReceiver.ACTION_REPLY);
        filter.addAction(Consent.ACTION);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(replyWatch, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(replyWatch, filter);
        }
        showReply();
        Consent.show(this);
        edges(true);
        if (regrant) {
            // الرجوع من إعدادات التطبيق: افحص الحالة فقط؛ لا تعاود فتح نافذة الأذونات تلقائياً.
            // طلب SMS يتم عند تنفيذ عملية الشراء، لتجنب حلقة نوافذ الإذن عند كل تشغيل.
            regrant = false;
            if (smsReady()) toast(operator >= 0 && value > 0 ? R.string.enabled : R.string.perm_ready);
        }
        maybeShowSafety();   // «جسر آمن وبسيط» تطلع مرة وحدة بعد آخر إذن
    }

    /** يعرض «جسر آمن وبسيط» مرة وحدة بعد ما يخلّص المستخدم أذونات النظام، بتأخير ثانية فما تتزاحمش معاها. */
    private void maybeShowSafety() {
        if (store.safetySeen() || safetyQueued || safetyShowing) return;
        if (welcome == null || welcome.showing() || !foreground) return;
        if (!store.flag("asked_start")) return;   // بعد ما تُطلب الأذونات فقط
        safetyQueued = true;
        findViewById(R.id.page).postDelayed(() -> {
            safetyQueued = false;
            if (!isFinishing() && foreground && !welcome.showing()
                    && !store.safetySeen() && !safetyShowing) showSafety();
        }, 1000);
    }

    private void edges(boolean run) {
        LogoShine sh = findViewById(R.id.header_shine);
        if (sh != null) sh.run(run && bank != null);
        for (int bid : new int[]{R.id.account_services, R.id.shop_banner, R.id.fx_booking, R.id.mobi_card}) {
            View bn = findViewById(bid);
            if (bn != null && bn.getForeground() instanceof EdgeRun) {
                if (run) ((EdgeRun) bn.getForeground()).start(); else ((EdgeRun) bn.getForeground()).stop();
            }
        }
    }

    @Override
    protected void onPause() {
        hush(); // الخروج من التطبيق أو فتح صفحة ثانية (حجز العملة، الاتصال...) يوقف القراءة
        foreground = false;
        edges(false);
        if (replyWatch != null) {
            try { unregisterReceiver(replyWatch); } catch (RuntimeException ignored) {}
            replyWatch = null;
        }
        stopHourglass();
        ((HeaderWaves) findViewById(R.id.header_waves)).setRunning(false);
        ((BridgeLogo) findViewById(R.id.header_logo)).setRunning(false);
        waitHandler.removeCallbacksAndMessages(null);
        ((TipsCard) findViewById(R.id.tips)).stop();
        welcome.pause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stoppedAt = android.os.SystemClock.elapsedRealtime();
    }

    private static long stoppedAt;

    @Override
    protected void onRestart() {
        super.onRestart();
        // الرجوع من شاشة داخلية (حجز العملة) ما يعيدش تأثير الدخول
        if (innerTrip) { innerTrip = false; return; }
        // الدخول يتعاد بس لو غبت عن التطبيق أكثر من دقيقتين (أو قفلته نهائي فيبدأ من جديد)
        if (android.os.SystemClock.elapsedRealtime() - stoppedAt < 120_000L) return;
        if (!welcome.showing()) {
            replayWelcome = true;
            recreate();
        }
    }

    @Override
    protected void onDestroy() {
        if (sounds != null) sounds.release();
        if (speaker != null) speaker.release();
        cancelUssdTimeout();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- العرض

    /** يُظهر القسم بانزلاق ناعم أول مرة فقط، لا عند كل ضغطة. */
    private void reveal(int id, boolean visible) {
        View v = findViewById(id);
        boolean first = visible && v.getVisibility() != View.VISIBLE;
        v.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (first) Welcome.enter(v, 0, 1f);
    }

    private void show() {
        hush(); // التنقل داخل الصفحة (تغيير المصرف، اختيار الشركة أو الفئة، طلب جديد) يوقف القراءة
        LinearLayout list = findViewById(R.id.banks);
        list.removeAllViews();
        boolean chosen = bank != null;
        findViewById(R.id.change_bank).setVisibility(chosen ? View.VISIBLE : View.GONE);
        findViewById(R.id.edit_bank).setVisibility(View.GONE); // ألغي «تعديل الأوامر»
        findViewById(R.id.bank_card).setVisibility(chosen ? View.GONE : View.VISIBLE);
        reveal(R.id.bank_strip, chosen);
        if (!chosen) {
            findViewById(R.id.bank_app).setVisibility(View.GONE);
            findViewById(R.id.call_center).setVisibility(View.GONE);
        }
        // رابط واحد فقط للرقم السري: خيار أسفل الشاشة
        findViewById(R.id.bank_pin_help).setVisibility(View.GONE);
        findViewById(R.id.pin_help_footer).setVisibility(View.GONE); // الرابط صار تحت خانات الرقم السري
        findViewById(R.id.pin_help).setVisibility(store.pinUsed() ? View.GONE : View.VISIBLE); // يختفي بعد أول رقم سري
        findViewById(R.id.account_services).setVisibility(
                chosen && Banks.inquiries(bank.id).length > 0 ? View.VISIBLE : View.GONE);
        reveal(R.id.order, chosen);
        ((TextView) findViewById(R.id.bank_title)).setText(
                chosen ? R.string.your_bank : R.string.choose_bank);

        if (!chosen) {
            boolean titled = false;
            for (Bank b : banks) {
                if (store.usable(b)) addBank(list, b, true);
            }
            for (Bank b : banks) {
                if (store.usable(b)) continue;
                if (!titled) {
                    titled = true;
                    TextView t = (TextView) LayoutInflater.from(this)
                            .inflate(R.layout.note, list, false);
                    t.setText(R.string.missing_title);
                    list.addView(t);
                }
                addBank(list, b, false);
            }
            if (!listShown) {
                for (int i = 0; i < list.getChildCount(); i++) {
                    View row = list.getChildAt(i);
                    Welcome.enter(row, i * 35L, row.getAlpha());
                }
            }
            listShown = true;
            return;
        }

        listShown = false;
        addBank(list, bank, true);
        TextView warning = findViewById(R.id.warning);
        boolean edited = store.edited(bank);
        warning.setVisibility(edited || bank.state == Banks.CHECK ? View.VISIBLE : View.GONE);
        warning.setText(edited ? R.string.warn_edited : R.string.warn_check);

        fillBankApp();
        TextView cc = findViewById(R.id.call_center);
        String ccNum = bank == null ? null : Banks.callCenter(bank.id);
        cc.setVisibility(View.GONE);
        fillMobi();
        // الشريط: شعار المصرف | تغيير المصرف | مركز الخدمة والسماعة
        View strip = findViewById(R.id.bank_strip);
        Logo.show(strip, bank.id, bank.name);
        ((TextView) findViewById(R.id.strip_name)).setText(bank.name);
        strip.findViewById(R.id.strip_logo_box).setOnLongClickListener(v -> { changeLogo(bank.id); return true; });
        strip.findViewById(R.id.strip_logo_box).setOnClickListener(v -> findViewById(R.id.change_bank).performClick());
        findViewById(R.id.strip_change).setOnClickListener(v -> findViewById(R.id.change_bank).performClick());
        findViewById(R.id.strip_call).setVisibility(ccNum == null ? View.GONE : View.VISIBLE);
        findViewById(R.id.strip_div2).setVisibility(ccNum == null ? View.GONE : View.VISIBLE);
        if (ccNum != null) {
            ((TextView) findViewById(R.id.strip_call_num)).setText("\u2066" + ccNum + "\u2069");
            findViewById(R.id.strip_call).setOnClickListener(v -> {
                boolean direct = Sms.allowed(this, Manifest.permission.CALL_PHONE);
                try {
                    startActivity(new Intent(direct ? Intent.ACTION_CALL : Intent.ACTION_DIAL, Uri.parse("tel:" + ccNum)));
                } catch (ActivityNotFoundException | SecurityException ignored) {
                }
            });
        }
        if (ccNum != null) {
            cc.setText(getString(R.string.call_center, bank.name, "\u2066" + ccNum + "\u2069"));
            cc.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + ccNum)));
                } catch (ActivityNotFoundException ignored) {
                }
            });
        }
        boolean open = shopOpen || operator >= 0;
        reveal(R.id.order_card, open);
        ((TextView) findViewById(R.id.shop_arrow)).setText(open ? "\u02C5" : "\u2039");
        LinearLayout ops = findViewById(R.id.operators);
        ops.removeAllViews();
        for (int i = 0; i < Banks.OPERATORS.length; i++) {
            if (!Order.validCommand(store.command(bank, i))) continue;
            int op = i;
            View tile = LayoutInflater.from(this).inflate(R.layout.tile_operator, ops, false);
            Logo.show(tile, Banks.OPERATOR_LOGOS[i], Banks.OPERATORS[i]);
            ((TextView) tile.findViewById(R.id.name)).setText(Banks.OPERATORS[i]);
            tile.setOnLongClickListener(v -> {
                changeLogo(Banks.OPERATOR_LOGOS[op]);
                return true;
            });
            tile.setSelected(operator == i);
            tile.setOnClickListener(v -> {
                // ضغطة على الشركة المختارة ترجع خطوة وتقفل الفئات والدفع
                boolean back = operator == op;
                operator = back ? -1 : op;
                value = 0;
                show();
                if (!back) scrollToStep(R.id.values_box);
            });
            ops.addView(tile);
        }

        LinearLayout values = findViewById(R.id.values);
        values.removeAllViews();
        reveal(R.id.values_box, operator >= 0);
        if (operator >= 0) {
            boolean listed = false;
            LinearLayout row = null;
            int[] all = Banks.VALUES[operator];
            for (int i = 0; i < all.length; i++) {
                if (i % 3 == 0) {
                    row = new LinearLayout(this);
                    values.addView(row);
                }
                int v0 = all[i];
                listed |= value == v0;
                addChip(row, getString(R.string.dinar, v0), value == v0, v -> {
                    // ضغطة على الفئة المختارة ترجع خطوة وتقفل خانة الدفع
                    boolean back = value == v0;
                    value = back ? 0 : v0;
                    show();
                    if (!back) scrollToStep(R.id.pay_box);
                });
            }
        }

        boolean ready = operator >= 0 && value > 0;
        reveal(R.id.pay_box, ready);
        if (ready) {
            ((TextView) findViewById(R.id.command)).setText(getString(R.string.command,
                    "\u2066" + Order.preview(store.command(bank, operator), value) + "\u2069",
                    "\u2066" + store.number(bank) + "\u2069"));
        }
        showReply();
        TextView buy = findViewById(R.id.buy);
        buy.setEnabled(!sending);
        buy.setAlpha(sending ? 0.5f : 1f);
        buy.setText(sending ? getString(R.string.sending) : getString(R.string.buy, value));
        applyTheme();
    }

    /** الألوان والبنر حسب المصرف المختار. */
    private void applyTheme() {
        Theme th = Theme.of(bank == null ? null : bank.id);
        th.apply(findViewById(R.id.page));
        pin.setColors(th.acc, th.light); // خانات الرقم السري بلون المصرف
        warnShown = null;
        ((HeaderWaves) findViewById(R.id.header_waves)).setColors(th.deep, th.acc, th.light);
        findViewById(R.id.header_line).setBackgroundColor(th.light);
        // البنرات الثلاثة: نص فقط، ألوان المصرف، وحافة تجري بلونه
        int edge = 0xFFF3D88E; // حافة ذهب كما في المثال
        // شعار المصرف باهت في البنر العلوي ولمعة تعبر عليه
        LogoShine shine = findViewById(R.id.header_shine);
        shine.set(bank == null ? null : Logo.load(this, bank.id), Theme.mix(th.light, 0xFFFFFFFF, .35f));
        shine.run(bank != null);
        for (int bid : new int[]{R.id.account_services, R.id.shop_banner, R.id.fx_booking}) {
            ViewGroup bn = findViewById(bid);
            ViewGroup texts = (ViewGroup) bn.getChildAt(0);
            ((TextView) texts.getChildAt(0)).setTextColor(0xFFFFFFFF);
            ((TextView) texts.getChildAt(1)).setTextColor(Theme.mix(th.light, 0xFFFFFFFF, .25f));
            ((TextView) bn.getChildAt(bn.getChildCount() - 1)).setTextColor(th.light);
            EdgeRun er = bn.getForeground() instanceof EdgeRun ? (EdgeRun) bn.getForeground() : new EdgeRun(getResources().getDisplayMetrics().density);
            er.setColor(edge);
            bn.setForeground(er);
            er.start();
        }
        // الشعار والنصوص بلون المصرف
        int pale = Theme.mix(th.light, 0xFFFFFFFF, 0.6f);
        ((BridgeLogo) findViewById(R.id.header_logo)).setMetal(pale, th.light, Theme.mix(th.light, th.deep, 0.55f));
        TextView ht = findViewById(R.id.header_title);
        ht.setTextColor(pale);
        ht.setShadowLayer(18, 0, 0, Theme.alpha(th.light, .35f));
        ((TipsCard) findViewById(R.id.tips)).setColors(th.light, Theme.mix(th.light, 0xFFFFFFFF, 0.3f), th.light);
        ((TextView) findViewById(R.id.date_greg)).setTextColor(th.light);
        ((TextView) findViewById(R.id.date_hijri)).setTextColor(0xC0FFFFFF);
        String id = bank == null ? "" : bank.id;
        if (id.equals(themedFor)) return;
        themedFor = id;
        android.widget.ImageView tile = findViewById(R.id.header_bank);
        android.graphics.Bitmap lg = bank == null ? null : Logo.load(this, bank.id);
        tile.setVisibility(View.GONE); // الشعار صار باهت باللمعة في البنر نفسه
        if (lg != null) tile.setImageBitmap(lg);
    }

    private String themedFor;

    /** كل النوافذ والقوائم تاخذ ألوان المصرف المختار. */
    private final class TB extends AlertDialog.Builder {
        TB(Context c) { super(c); }

        @Override
        public AlertDialog create() {
            AlertDialog d = super.create();
            d.setOnShowListener(x -> themeDialog(d));
            return d;
        }
    }

    private void themeDialog(AlertDialog d) {
        if (d.getWindow() == null) return;
        Theme th = Theme.of(bank == null ? null : bank.id);
        View root = d.getWindow().getDecorView();
        th.apply(root);
        // تُعاد بعد رسم القائمة لأن بعض العناصر تنضاف بعد الظهور
        root.post(() -> th.apply(root));
        for (int b : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            android.widget.Button bt = d.getButton(b);
            if (bt != null) bt.setTextColor(th.acc);
        }
        TextView title = root.findViewById(android.R.id.title);
        if (title == null) title = root.findViewById(getResources().getIdentifier("alertTitle", "id", "android"));
        if (title != null) title.setTextColor(th.deep);
    }

    private void addBank(LinearLayout list, Bank b, boolean usable) {
        View row = LayoutInflater.from(this).inflate(R.layout.row_bank, list, false);
        Logo.show(row, b.id, b.name);
        ((TextView) row.findViewById(R.id.name)).setText(b.name);
        ((TextView) row.findViewById(R.id.note)).setText(usable
                ? getString(R.string.service_number, store.number(b))
                : getString(R.string.tap_to_add));
        row.setOnLongClickListener(v -> {
            changeLogo(b.id);
            return true;
        });
        row.setAlpha(usable ? 1f : 0.65f);
        row.setSelected(b == bank);
        row.setOnClickListener(v -> {
            if (!usable) {
                editBank(b);
                return;
            }
            bank = b;
            operator = -1;
            value = 0;
            store.setLastBank(b.id);
            show();
        });
        list.addView(row);
    }

    private void addChip(LinearLayout row, String text, boolean selected, View.OnClickListener l) {
        TextView chip = (TextView) LayoutInflater.from(this).inflate(R.layout.chip, row, false);
        chip.setText(text);
        chip.setSelected(selected);
        chip.setOnClickListener(l);
        row.addView(chip);
    }

    // -------------------------------------------------------------- الشعارات

    private void changeLogo(String id) {
        if (!Logo.hasOwn(this, id)) {
            pickLogo(id);
            return;
        }
        showCards(new TB(this).setTitle(R.string.logo),
                new String[]{getString(R.string.logo_change), getString(R.string.logo_remove)}, i -> {
                    if (i == 0) {
                        pickLogo(id);
                    } else {
                        Logo.remove(this, id);
                        show();
                    }
                });
    }

    private void pickLogo(String id) {
        logoFor = id;
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK_LOGO);
        } catch (ActivityNotFoundException e) {
            toast(R.string.logo_failed);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("logoFor", logoFor);
        out.putBoolean("welcome", welcome.showing());
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == Consent.REQ) {
            String msg = Consent.message(result, data);
            if (msg != null) {
                ReplyReceiver.handle(this, msg);
                if (store.waiting() && store.pending() > 0) store.listenForReply();
                showReply();
            } else if (store.waiting()) store.listenForReply(); // رفض أو رسالة ثانية: نكمّل نستنى الرد
            return;
        }
        if (code != PICK_LOGO || result != RESULT_OK || logoFor == null
                || data == null || data.getData() == null) return;
        if (!Logo.save(this, logoFor, data.getData())) toast(R.string.logo_failed);
        show();
    }

    private void askValue() {
        EditText e = (EditText) LayoutInflater.from(this).inflate(R.layout.input, null);
        e.setHint(R.string.value_hint);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        new TB(this).setTitle(R.string.other_value).setView(e)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    String s = Order.digits(e.getText());
                    if (!s.isEmpty() && Integer.parseInt(s) > 0) value = Integer.parseInt(s);
                    show();
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    // --------------------------------------------------------------- الشراء

    private void check() {
        if (sending) return;
        if (!Order.validPin(Order.digits(pin.getText()))) {
            // الرقم ناقص: الخانات تهتز بالأحمر والعبارة تحتها
            ((TextView) findViewById(R.id.pin_err)).setText(R.string.pin_four);
            pin.focusAndShowKeyboard();
            pin.error();
            findViewById(R.id.pin_err).setVisibility(View.VISIBLE);
            return;
        }
        store.markPinUsed();
        confirm();
    }

    private void confirm() {
        if (bank == null || operator < 0 || value <= 0) return;
        String text = getString(R.string.confirm_text, Banks.OPERATORS[operator], value,
                bank.name, store.number(bank));
        if (store.sinceSame(key()) < REPEAT_MS) text = getString(R.string.repeat) + "\n\n" + text;
        new TB(this).setTitle(R.string.confirm_title).setMessage(text)
                .setPositiveButton(R.string.confirm_yes, (d, w) -> startPurchase())
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** هل ما زال بإمكاننا إظهار نافذة إذن النظام (لم يُرفض نهائيًا بعد)؟ */
    private boolean canAskSms() {
        boolean sendMissing = !Sms.allowed(this, Manifest.permission.SEND_SMS);
        boolean recvMissing = !Sms.allowed(this, Manifest.permission.RECEIVE_SMS);
        if (sendMissing && !store.flag("asked_sms")) { store.setFlag("asked_sms"); return true; }
        if (recvMissing && !store.flag("asked_receive")) { store.setFlag("asked_receive"); return true; }
        return (sendMissing && shouldShowRequestPermissionRationale(Manifest.permission.SEND_SMS))
                || (recvMissing && shouldShowRequestPermissionRationale(Manifest.permission.RECEIVE_SMS));
    }

    /** إذن الإرسال والاستقبال معًا: الإرسال للطلب، والاستقبال لقراءة رد المصرف تلقائيًا. */
    private boolean smsReady() {
        return Sms.allowed(this, Manifest.permission.SEND_SMS)
                && Sms.allowed(this, Manifest.permission.RECEIVE_SMS);
    }

    /** إرسال في الخلفية إن توفّر الإذن، وإلا طلبه أو إرشاد المستخدم لتفعيله. */
    private void startPurchase() {
        if (bank == null || operator < 0 || value <= 0 || sending) return;
        if (smsReady()) {
            chooseSim();
        } else if (canAskSms()) {
            requestSms();
        } else {
            enableGuide(); // الإذن مرفوض نهائيًا: إرشاد لمرة واحدة
        }
    }

    private void requestSms() {
        List<String> ask = new ArrayList<>();
        ask.add(Manifest.permission.SEND_SMS);
        ask.add(Manifest.permission.READ_PHONE_STATE);
        ask.add(Manifest.permission.RECEIVE_SMS);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            ask.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        requestPermissions(ask.toArray(new String[0]), ASK_SMS);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        super.onRequestPermissionsResult(code, names, results);
        if (code == ASK_START) {
            // ASK_START مخصص للأذونات غير المرتبطة بإرسال/استقبال SMS.
            // لا نفتح دليل الإعدادات المقيّدة عند أول تشغيل؛ SMS يُطلب عند الشراء فقط.
            maybeShowSafety();
            return;
        }
        if (code == ASK_CALL) {
            if (Sms.allowed(this, Manifest.permission.CALL_PHONE)) runUssd(pendingUssd, pendingOp, false);
            else openDialer(pendingUssd); // رُفض الإذن: الطريقة اليدوية بلا حلقة
            return;
        }
        if (code != ASK_SMS) return;
        if (Sms.allowed(this, Manifest.permission.SEND_SMS)) {
            if (!Sms.allowed(this, Manifest.permission.RECEIVE_SMS))
                toast(R.string.receive_needed); // الإرسال يكفي للطلب، لكن بلا الاستقبال لن يظهر الرد تلقائيًا
            if (afterSms != null) {
                Runnable next = afterSms;
                afterSms = null;
                toast(R.string.pin_enabled);
                next.run();
            } else {
                toast(R.string.enabled);
                chooseSim();
            }
        } else {
            afterSms = null;
            enableGuide();
        }
    }

    /** أذونات البداية غير الحساسة لسير شراء SMS؛ أذونات الرسائل تُطلب عند تنفيذ الشراء فقط. */
    private List<String> missingPerms() {
        List<String> all = new ArrayList<>(Arrays.asList(Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.CALL_PHONE));
        if (android.os.Build.VERSION.SDK_INT >= 33) all.add(Manifest.permission.POST_NOTIFICATIONS);
        List<String> miss = new ArrayList<>();
        for (String p : all) if (!Sms.allowed(this, p)) miss.add(p);
        return miss;
    }

    /** أول فتح بعد التثبيت: يطلب أذونات الهاتف/الإشعارات فقط، ويؤجل SMS حتى يطلب المستخدم الشراء. */
    private void askAtStart() {
        if (isFinishing() || store.flag("asked_start")) return;
        store.setFlag("asked_start");
        List<String> miss = missingPerms();
        if (miss.isEmpty()) return;
        requestPermissions(miss.toArray(new String[0]), ASK_START);
    }

    /** أندرويد 15+ يقيّد إذن الرسائل للتطبيقات المثبّتة من خارج المتجر. */
    private boolean restrictedLikely() {
        return android.os.Build.VERSION.SDK_INT >= 35 && sideloaded();
    }

    private boolean sideloaded() {
        String inst = null;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                inst = getPackageManager().getInstallSourceInfo(getPackageName()).getInstallingPackageName();
            } else {
                inst = getPackageManager().getInstallerPackageName(getPackageName());
            }
        } catch (Exception ignored) { }
        if (inst == null) return true;
        for (String s : new String[]{"com.android.vending", "com.sec.android.app.samsungapps",
                "com.huawei.appmarket", "com.xiaomi.market", "com.xiaomi.mipicks",
                "com.heytap.market", "com.oppo.market", "com.bbk.appstore"}) {
            if (s.equals(inst)) return false; // من متجر: ما فيش تقييد
        }
        return true;
    }

    /** دليل «الإعدادات المقيّدة» متأقلم مع جهاز المستخدم ونظامه (شاشة مستقلة). */
    private void restrictedGuide() {
        startActivity(new Intent(this, GuideActivity.class)
                .putExtra("bank", bank == null ? null : bank.id));
    }

    private void openAppSettings() {
        regrant = true;
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName())));
    }

    /** شاشة إرشاد لتفعيل الإذن لو انرفض، أو دليل «المقيّد» لو هذا سببه. */
    private void enableGuide() {
        if (restrictedLikely()) { restrictedGuide(); return; }
        new TB(this).setTitle(R.string.enable_title)
                .setMessage(R.string.enable_steps)
                .setPositiveButton(R.string.open_settings, (d, w) -> openAppSettings())
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** المصرف يقبل الطلب من رقمه المسجّل فقط، فنسأل إن وُجدت شريحتان. */
    private void chooseSim() {
        List<SubscriptionInfo> sims = Sms.sims(this);
        if (sims.size() < 2) {
            send(Sms.DEFAULT_SIM);
            return;
        }
        List<String> names = new ArrayList<>();
        for (SubscriptionInfo s : sims) {
            names.add(getString(R.string.sim, s.getSimSlotIndex() + 1, s.getDisplayName()));
        }
        showCards(new TB(this).setTitle(R.string.which_sim),
                names.toArray(new String[0]), i -> send(sims.get(i).getSubscriptionId()));
    }

    private void send(int sim) {
        if (sending) return;
        if (bank == null || operator < 0 || value <= 0
                || !Order.validCommand(store.command(bank, operator))
                || !Order.validPin(Order.digits(pin.getText()))) {
            show(); // الطلب ما عادش مكتمل (مثلًا انعادت الشاشة): نرجعه يكمّل بدل ما يطفى التطبيق
            return;
        }
        String text = Order.build(store.command(bank, operator),
                Order.digits(pin.getText()), value);
        String number = store.number(bank);
        String key = key();
        String line = line();
        // تُضبط حالة الانتظار قبل الإرسال حتى لا يضيع الرد إن تأخّر تأكيد الإرسال
        clearRechargeState();
        store.clearReply();
        store.startWaiting(number, operator);
        store.waitBank(bank.name);
        sending = true;
        Sms.send(this, sim, number, text, (ok, code) -> {
            sending = false;
            if (isFinishing() || isDestroyed()) return;
            if (ok) {
                store.sent(key, line);
                pin.setText("");
                scrollTopThenProcessing(); // يرجع فوق أولًا ثم تظهر «جاري المعالجة» والصوت
            } else if (code == Sms.TIMEOUT) {
                // ما نعرفوش إن كانت انبعتت: نخلي الالتقاط شغال لو وصل رد، ونرجّع الزر
                pin.setText("");
                show();
                new TB(this).setTitle(R.string.send_unsure_title)
                        .setMessage(R.string.send_unsure)
                        .setPositiveButton(R.string.close, null).show();
            } else {
                store.clearWaiting();
                show();
                new TB(this).setTitle(R.string.failed_title)
                        .setMessage(failReason(code))
                        .setPositiveButton(R.string.close, null).show();
            }
        });
    }

    /** البديل اليدوي: يفتح الرسائل بالأمر جاهزًا، ويظل يلتقط الرد ويعرض الرقم. */
    private void openMessages() {
        String text = Order.build(store.command(bank, operator),
                Order.digits(pin.getText()), value);
        String number = store.number(bank);
        try {
            startActivity(Sms.compose(number, text));
        } catch (ActivityNotFoundException e) {
            toast(R.string.no_messages_app);
            return;
        }
        store.sent(key(), line());
        store.startWaiting(number, operator);
        store.waitBank(bank.name);
        pin.setText("");
        clearRechargeState();
        store.clearReply();
        show();
    }

    /** «تم» على رد: يظهر الرد التالي من الطابور إن وُجد، وإلا يُنهي الانتظار. */
    /** يوقف قراءة الرصيد بالصوت فورًا. */
    private void hush() { if (speaker != null) speaker.stop(); }

    /** أي نافذة أو قسم يفتح فوق الشاشة (قائمة، حوار، صفحة ثانية) يوقف القراءة. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) hush();
    }

    private void onReplyDone(View box) {
        hush(); // «تم» توقف قراءة الرصيد مباشرة
        store.clearReply();
        if (store.hasReply()) {
            box.setVisibility(View.GONE);
            showReply(); // الرد التالي مباشرة
            ((android.widget.ScrollView) findViewById(R.id.page)).smoothScrollTo(0, 0);
        } else if (store.waiting() && store.pending() > 0) {
            // لسه فيه طلبات لم يصلها رد: نخفي الشاشة ونكمل الالتقاط حتى تصل الردود المتأخرة وتُعرض
            store.hideWaiting();
            box.setVisibility(View.GONE);
            showReply();
        } else {
            store.stopWaiting();
            box.setVisibility(View.GONE);
            showReply();
        }
    }

    // -------------------------------------------------- عرض رد المصرف ورقم الكرت

    /** يرجع بالواجهة للأعلى، وبعد انتهاء التمرير تظهر «جاري معالجة طلبك» مع صوت الكتابة. */
    private void scrollTopThenProcessing() {
        android.widget.ScrollView sv = findViewById(R.id.page);
        sv.smoothScrollTo(0, 0);
        sv.postDelayed(() -> { if (!isFinishing() && !isDestroyed()) show(); }, 380);
    }

    /** يعرض شاشة الانتظار (ساعة رملية) بعد الشراء، ثم الرد عند وصوله. */
    private void showReply() {
        View wait = findViewById(R.id.waiting_box);
        View box = findViewById(R.id.result_box);
        if (recharging) {
            box.setVisibility(View.GONE);
            setWaitingText(getString(R.string.recharging), getString(R.string.recharging_hint));
            showWaiting(wait);
            return;
        }
        if (rechargeResult != null) {
            stopHourglass();
            wait.setVisibility(View.GONE);
            fillRechargeResult(box);
            return;
        }
        if (store.hasReply()) {
            stopHourglass();
            wait.setVisibility(View.GONE);
            if (store.replyAt() != shownReplyAt) {
                // رد جديد حل محل المعروض: نوقف قراءة الرصيد، ونعرضه من جديد بحركة دخوله
                if (shownReplyAt != -1) hush();
                shownReplyAt = store.replyAt();
                box.setVisibility(View.GONE);
            }
            resetResultBox(box);
            findViewById(R.id.result_check).setVisibility(View.GONE); // الصح لرد الشحن فقط
            if (store.replyKind() == Store.WAIT_PIN) fillPinReply(box);
            else if (store.replyKind() == Store.WAIT_INFO) fillInfoReply(box);
            // رد بلا رقم كرت (مثل: الفئة غير متوفرة) يُعرض نصه كاملًا مثل ردود الرصيد
            else if (store.replyCode() == null) fillInfoReply(box);
            else fillReply(box);
            onWrongPin();
            return;
        }
        box.setVisibility(View.GONE);
        if (store.waiting() && !store.waitHidden()) {
            if (store.waitingKind() != Store.WAIT_CARD) {
                setWaitingText(getString(R.string.waiting_pin), getString(R.string.waiting_pin_hint));
            } else {
                setWaitingText(getString(R.string.waiting_reply), getString(R.string.waiting_hint));
            }
            showWaiting(wait);
        } else {
            stopHourglass();
            wait.setVisibility(View.GONE);
        }
    }

    private long shownReplyAt = -1;

    /** صندوق النتيجة نظيف قبل أي رد، عشان ما تبقاش بقايا رد سابق (مثل صفوف الحركات تحت رقم الكرت). */
    private void resetResultBox(View box) {
        LinearLayout tx = findViewById(R.id.result_tx);
        tx.removeAllViews();
        tx.setVisibility(View.GONE);
        findViewById(R.id.result_speak).setVisibility(View.GONE);
        box.setForeground(null); // عملات الرصيد المتساقطة
    }

    private void showWaiting(View wait) {
        if (wait.getVisibility() != View.VISIBLE) {
            wait.setVisibility(View.VISIBLE);
            fadeIn(wait);
        }
        startHourglass();
        findViewById(R.id.waiting_dismiss).setOnClickListener(v -> {
            store.hideWaiting(); // يخفي الشاشة فقط؛ لو جا الرد يُعرض إجباريًا
            stopHourglass();
            wait.setVisibility(View.GONE);
        });
    }

    private String baseWaitTitle = "", baseWaitHint = "";

    private void setWaitingText(String title, String hint) {
        baseWaitTitle = title;
        baseWaitHint = hint;
        ((TextView) findViewById(R.id.waiting_title)).setText(title);
        ((TextView) findViewById(R.id.waiting_hint)).setText(hint);
    }

    /** عرض رد الشبكة بعد الشحن، مكان ظهور رقم البطاقة. */
    private Runnable twRun;

    /** يكتب النص حرفًا حرفًا كآلة كاتبة بعد تأخير البداية. */
    private void typeWriter(TextView v, String full, long startDelay) {
        if (twRun != null) waitHandler.removeCallbacks(twRun);
        if (sounds == null) sounds = new Sounds(this);
        v.setText("");
        final int[] i = {0};
        twRun = new Runnable() {
            @Override public void run() {
                if (i[0] <= full.length()) {
                    v.setText(full.substring(0, i[0]));
                    if (i[0] > 0 && full.charAt(i[0] - 1) != ' ') sounds.coin(); // صوت العملات لكل حرف
                    i[0]++;
                    waitHandler.postDelayed(this, 28);
                }
            }
        };
        waitHandler.postDelayed(twRun, startDelay);
    }

    private void fillRechargeResult(View box) {
        boolean first = box.getVisibility() != View.VISIBLE;
        box.setVisibility(View.VISIBLE);
        // رد الشبكة فقط، بدون وسم اسم المصرف
        findViewById(R.id.result_bank_tag).setVisibility(View.GONE);
        findViewById(R.id.result_other_bank).setVisibility(View.GONE);
        ((TextView) findViewById(R.id.result_title)).setText(R.string.network_reply);
        TextView codeView = findViewById(R.id.result_code);
        codeView.setVisibility(View.VISIBLE);
        codeView.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        codeView.setGravity(android.view.Gravity.START);
        codeView.setTypeface(getResources().getFont(R.font.tajawal_bold));
        codeView.setLetterSpacing(0f);
        codeView.setTextSize(19f);
        DrawCheck check = findViewById(R.id.result_check);
        if (first) {
            // تسلسلي: الصح يُرسم بالخط مع صوت مارِمبا، وبعد انتهاء الصوت يبدأ النص آلة كاتبة مع صوت العملات
            check.setVisibility(View.VISIBLE);
            check.setAlpha(1f);
            check.play();
            if (sounds == null) sounds = new Sounds(this);
            waitHandler.postDelayed(() -> sounds.marimba(), 470); // تلحق لحظة اكتمال رسم الصح
            typeWriter(codeView, rechargeResult, 1150); // بعد انتهاء صوت المارِمبا
        } else {
            check.setVisibility(View.VISIBLE);
            check.showDone();
            codeView.setText(rechargeResult);
        }

        TextView rechargeBtn = findViewById(R.id.result_recharge);
        TextView copyBtn = findViewById(R.id.result_copy);
        if (rechargeFailed && pendingUssd != null) {
            rechargeBtn.setVisibility(View.VISIBLE);
            rechargeBtn.setText(R.string.recharge_retry);
            rechargeBtn.setOnClickListener(v -> runUssd(pendingUssd, pendingOp, true));
            rechargeBtn.setOnLongClickListener(null);
            copyBtn.setVisibility(View.VISIBLE);
            copyBtn.setText(R.string.recharge_dial);
            copyBtn.setOnClickListener(v -> openDialer(pendingUssd));
        } else {
            rechargeBtn.setVisibility(View.GONE);
            copyBtn.setVisibility(View.GONE);
        }

        String cardCode = store.replyCode();
        TextView replyLabel = findViewById(R.id.result_reply_label);
        TextView replyText = findViewById(R.id.result_text);
        if (cardCode != null) {
            replyLabel.setVisibility(View.VISIBLE);
            replyLabel.setText(R.string.recharge_card_ref);
            replyText.setVisibility(View.VISIBLE);
            replyText.setText("\u2066" + Order.grouped(cardCode) + "\u2069");
        } else {
            replyLabel.setVisibility(View.GONE);
            replyText.setVisibility(View.GONE);
        }

        TextView timeView = findViewById(R.id.result_time);
        timeView.setVisibility(View.VISIBLE);
        timeView.setText(new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.ENGLISH)
                .format(new Date(rechargeAt > 0 ? rechargeAt : System.currentTimeMillis())));

        findViewById(R.id.result_done).setOnClickListener(v -> {
            boolean wasFailed = rechargeFailed;
            clearRechargeState();
            if (!wasFailed) { onReplyDone(box); return; }
            box.setVisibility(View.GONE);
            showReply();
        });
        if (first) fadeIn(box);
    }

    private void fillReply(View box) {
        boolean first = box.getVisibility() != View.VISIBLE;
        box.setVisibility(View.VISIBLE);
        bankTag();
        findViewById(R.id.result_speak).setVisibility(View.GONE);
        ((TextView) findViewById(R.id.result_title)).setText(R.string.code_title);
        TextView replyLabel = findViewById(R.id.result_reply_label);
        replyLabel.setVisibility(View.VISIBLE);
        replyLabel.setText(R.string.reply_full);
        TextView replyText = findViewById(R.id.result_text);
        replyText.setVisibility(View.VISIBLE);
        findViewById(R.id.result_code).setVisibility(View.VISIBLE);
        findViewById(R.id.result_time).setVisibility(View.VISIBLE);
        String code = store.replyCode();
        TextView codeView = findViewById(R.id.result_code);
        TextView copy = findViewById(R.id.result_copy);
        if (code != null) {
            codeView.setTextDirection(View.TEXT_DIRECTION_LTR);
            codeView.setGravity(android.view.Gravity.RIGHT);
            codeView.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            codeView.setLetterSpacing(0.06f);
            codeView.setTextSize(30f);
        } else {
            codeView.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
            codeView.setGravity(android.view.Gravity.START);
            codeView.setTypeface(getResources().getFont(R.font.tajawal_bold));
            codeView.setLetterSpacing(0f);
            codeView.setTextSize(16f);
        }
        copy.setText(R.string.copy);
        copy.setVisibility(code != null ? View.VISIBLE : View.GONE);
        copy.setOnClickListener(v -> {
            copy(code);
            toast(R.string.copied);
        });
        replyText.setText(store.replyText());
        ((TextView) findViewById(R.id.result_time)).setText(
                new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.ENGLISH)
                        .format(new Date(store.replyAt())));
        TextView recharge = findViewById(R.id.result_recharge);
        recharge.setText(R.string.recharge);
        recharge.setVisibility(code != null && store.replyOperator() >= 0
                ? View.VISIBLE : View.GONE);
        recharge.setOnClickListener(v -> recharge());
        recharge.setOnLongClickListener(v -> {
            int op = store.replyOperator();
            if (op >= 0) askRecharge(op);
            return true;
        });
        // «تم» يُخفي الصندوق فورًا دون أي حركة خروج
        findViewById(R.id.result_done).setOnClickListener(v -> onReplyDone(box));
        if (first) {
            fadeIn(box); // تلاشٍ عند الدخول فقط
            if (code != null) animateDigits(codeView, code);
            else codeView.setText(getString(R.string.no_code));
        } else {
            codeView.setText(code != null ? Order.grouped(code) : getString(R.string.no_code));
        }
        store.markReplySeen();
    }

    /** سجل أرقام الكروت المستلمة؛ الضغط على رقم ينسخه. */
    private void showCards() {
        List<String> raw = store.cards();
        if (raw.isEmpty()) {
            new TB(this).setTitle(R.string.cards_log)
                    .setMessage(R.string.cards_empty)
                    .setPositiveButton(R.string.close, null).show();
            return;
        }
        String[] codes = new String[raw.size()];
        String[] items = new String[raw.size()];
        for (int i = 0; i < raw.size(); i++) {
            String[] p = raw.get(i).split("\u0001", 2);
            codes[i] = p[0];
            items[i] = (p.length > 1 ? p[1] + "\n" : "") + "\u2066" + Order.grouped(p[0]) + "\u2069";
        }
        showCards(new TB(this).setTitle(R.string.cards_log)
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.clear, (d, w) -> askClear(R.string.cards_log, store::clearCards)), items, i -> {
                    copy(codes[i]);
                    toast(R.string.copied);
                });
    }

    /** ظهور ناعم بالتلاشي (دخول فقط). */
    private void fadeIn(View v) {
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(380).start();
    }

    /** تأثير تدحرُج الأرقام: كل خانة تتبدّل عشوائيًا ثم تثبت، كآلة الحظ. */
    private void animateDigits(TextView v, String digits) {
        final int n = digits.length();
        final java.util.Random rnd = new java.util.Random();
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Math.min(1400L, Math.max(600L, n * 90L)));
        a.addUpdateListener(an -> {
            float p = (float) an.getAnimatedValue();
            int locked = (int) (p * n);
            StringBuilder b = new StringBuilder(n);
            for (int i = 0; i < n; i++) {
                b.append(i < locked ? digits.charAt(i) : (char) ('0' + rnd.nextInt(10)));
            }
            v.setText(Order.grouped(b.toString()));
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) {
                v.setText(Order.grouped(digits));
            }
        });
        v.setText(Order.grouped(digits.replaceAll("[0-9]", "0")));
        a.start();
    }

    private void startHourglass() {
        ((SignalTower) findViewById(R.id.tower)).setRunning(true);
        long since = store.waitingSince();
        if (typedFor != since) {
            typedFor = since;
            typeNote();
        } else if (typing == null) {
            ((TextView) findViewById(R.id.waiting_note)).setText(R.string.waiting_note);
        }
        waitHandler.removeCallbacks(waitTick);
        waitTick.run(); // فورًا، عشان ما يبانش إطار ملوّن قبل حالة التأخير
    }

    /** يتابع زمن الانتظار: رسالة التأخير تظهر بعد 12 ثانية بلا رد، وكل طلب منفصل عن سابقه. */
    private final Runnable waitTick = new Runnable() {
        @Override public void run() {
            if (!store.waiting() || store.hasReply() || recharging) {
                setWarn(false);
                return;
            }
            long el = System.currentTimeMillis() - store.waitingSince();
            if (el > DELAY_MS) {
                ((TextView) findViewById(R.id.waiting_title)).setText(R.string.delay_title);
                // بعد 15 ثانية بلا رد: غالبًا الخدمة مش متاحة أو الرقم السري غلط (المصرف أحيانًا ما يردّش)
                ((TextView) findViewById(R.id.waiting_hint)).setText(
                        el > NO_REPLY_MS ? R.string.no_reply_hint : R.string.delay_hint);
                setWarn(true);
            } else {
                // قبل 12 ثانية: نص انتظار الطلب الحالي نفسه، منفصل عن أي طلب سابق
                ((TextView) findViewById(R.id.waiting_title)).setText(baseWaitTitle);
                ((TextView) findViewById(R.id.waiting_hint)).setText(baseWaitHint);
                setWarn(false);
            }
            waitHandler.postDelayed(this, 1000);
        }
    };

    /** عبارة سرعة الرد تنكتب تدريجيًا بمؤشر، مع صوت «تأكيد مصرفي». */
    private void typeNote() {
        TextView v = findViewById(R.id.waiting_note);
        String full = getString(R.string.waiting_note);
        if (sounds == null) sounds = new Sounds(this);
        final int[] i = {0};
        if (typing != null) waitHandler.removeCallbacks(typing);
        // ما فيش صوت إذا شاشة الدخول ظاهرة، عشان ما يتداخلش مع صوت السحب
        final boolean silent = welcome != null && welcome.showing();
        waitHandler.postDelayed(typing = new Runnable() {
            @Override public void run() {
                if (i[0] > full.length()) return;
                boolean done = i[0] == full.length();
                v.setText(full.substring(0, i[0]) + (done ? "" : "▏"));
                if (!silent && i[0] > 0 && !done && full.charAt(i[0] - 1) != ' ') sounds.tick();
                if (done) { if (!silent) sounds.confirm(); typing = null; return; }
                i[0]++;
                waitHandler.postDelayed(this, 40);
            }
        }, 350);
    }

    /** التاريخ ثابت فوق على اليمين، والعبارات تتبدل في البنر طول الوقت. */
    private void startTips() {
        java.util.Date now = new java.util.Date();
        String lang = Lang.en ? "en" : "ar";
        ((TextView) findViewById(R.id.date_greg)).setText(android.icu.text.DateFormat.getDateInstance(android.icu.text.DateFormat.FULL,
                new android.icu.util.ULocale(lang + "@numbers=latn")).format(now));
        String hijri;
        try {
            hijri = android.icu.text.DateFormat.getDateInstance(android.icu.text.DateFormat.LONG,
                    new android.icu.util.ULocale(lang + "@calendar=islamic-umalqura;numbers=latn")).format(now);
        } catch (RuntimeException e) {
            hijri = "";
        }
        ((TextView) findViewById(R.id.date_hijri)).setText(hijri);
        java.util.List<String[]> l = new java.util.ArrayList<>();
        l.add(new String[]{"", getString(R.string.tagline), getString(R.string.tagline_sub)});
        String[] t = getResources().getStringArray(R.array.tips_title), u = getResources().getStringArray(R.array.tips_sub);
        for (int i = 0; i < t.length; i++) l.add(new String[]{"", t[i], u[i]});
        float[] d = new float[l.size()];
        java.util.Arrays.fill(d, 7f);
        TipsCard tips = findViewById(R.id.tips);
        tips.setCards(l, d);
        tips.start();
    }

    private Boolean warnShown;
    private static final long DELAY_MS = 12_000, NO_REPLY_MS = 15_000;

    /** صندوق الانتظار بلون ثيم المصرف؛ وعند التأخير «نَفَس ضعيف»: تنقطع حيويته ويبهت. */
    private void setWarn(boolean warn) {
        if (warnShown != null && warnShown == warn) return;
        View box = findViewById(R.id.waiting_box);
        if (warn && !box.isShown()) return; // الصندوق مخفي: نقرّر لما يظهر
        warnShown = warn;
        Theme.of(bank == null ? null : bank.id).apply(box);
        if (warn) startBreath(store.waitingSince() + DELAY_MS);
        else stopBreath();
    }

    private long breathStart = -1; // بداية التأخير؛ -1 = التأثير متوقف
    private final android.graphics.Paint breathPaint = new android.graphics.Paint();
    private final android.graphics.ColorMatrix breathCm = new android.graphics.ColorMatrix(),
            breathBr = new android.graphics.ColorMatrix();

    /** كل إطار: يبهت للرمادي خلال 1.4 ثانية من بداية التأخير، وإضاءته تتنفّس ببطء، وموجات البرج تخفت وتبطأ. */
    private final Runnable breathFrame = new Runnable() {
        @Override public void run() {
            if (breathStart < 0) return;
            View box = findViewById(R.id.waiting_box);
            if (!box.isShown()) { stopBreath(); warnShown = null; return; } // الصندوق مخفي: لا نستهلك البطارية
            long since = Math.max(0, System.currentTimeMillis() - breathStart);
            float x = Math.min(1f, since / 1400f), p = 1 - (1 - x) * (1 - x);
            float br = .85f + .05f * (float) Math.sin(since / 3600.0 * 2 * Math.PI);
            float b = 1 - (1 - br) * p;
            breathCm.setSaturation(1 - .9f * p);
            breathBr.setScale(b, b, b, 1f);
            breathCm.postConcat(breathBr);
            breathPaint.setColorFilter(new android.graphics.ColorMatrixColorFilter(breathCm));
            box.setLayerPaint(breathPaint);
            ((SignalTower) findViewById(R.id.tower)).setLife(1 - .75f * p, 1 - .65f * p);
            box.postOnAnimation(this);
        }
    };

    private void startBreath(long delayStart) {
        if (breathStart >= 0) return; // شغّال أصلًا: لا نعيد الحركة من أولها
        View box = findViewById(R.id.waiting_box);
        if (!box.isShown()) { warnShown = null; return; } // نعيد المحاولة لما يظهر الصندوق
        breathStart = delayStart;
        box.setLayerType(View.LAYER_TYPE_HARDWARE, breathPaint);
        breathFrame.run();
    }

    private void stopBreath() {
        breathStart = -1;
        View box = findViewById(R.id.waiting_box);
        if (box == null) return;
        box.removeCallbacks(breathFrame);
        if (box.getLayerType() != View.LAYER_TYPE_NONE) box.setLayerType(View.LAYER_TYPE_NONE, null);
        SignalTower tw = findViewById(R.id.tower);
        if (tw != null) tw.setLife(1f, 1f);
    }

    private String failReason(int code) {
        if (code == android.telephony.SmsManager.RESULT_ERROR_NO_SERVICE) return getString(R.string.fail_no_service);
        if (code == android.telephony.SmsManager.RESULT_ERROR_RADIO_OFF) return getString(R.string.fail_radio_off);
        return getString(R.string.fail_generic);
    }

    /** شارة المصرف صاحب الرد، وتنبيه إذا كان غير المصرف المختار حاليًا. */
    private void bankTag() {
        String rb = store.replyBank();
        TextView tag = findViewById(R.id.result_bank_tag), other = findViewById(R.id.result_other_bank);
        boolean has = rb != null && !rb.isEmpty();
        tag.setVisibility(has ? View.VISIBLE : View.GONE);
        if (has) tag.setText(getString(R.string.reply_from_bank, rb));
        boolean diff = has && (bank == null || !rb.equals(bank.name));
        other.setVisibility(diff ? View.VISIBLE : View.GONE);
        if (diff) other.setText(getString(R.string.reply_other_bank, rb));
    }


    private void stopHourglass() {
        View tw = findViewById(R.id.tower);
        if (tw != null) ((SignalTower) tw).setRunning(false);
        stopBreath();
        warnShown = null; // لما يرجع الانتظار يتقرر من جديد: عادي أو تأخير
        if (hourglass != null) {
            hourglass.cancel();
            hourglass = null;
        }
    }

    private String key() {
        return bank.id + "." + operator + "." + value;
    }

    private String line() {
        String when = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.ENGLISH).format(new Date());
        return getString(R.string.order_line, when, Banks.OPERATORS[operator], value, bank.name);
    }

    private void showLog() {
        List<String> log = store.log();
        new TB(this).setTitle(R.string.history)
                .setMessage(log.isEmpty() ? getString(R.string.history_empty)
                        : getString(R.string.history_note) + "\n\n" + String.join("\n\n", log))
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.clear, (d, w) -> askClear(R.string.history, store::clearLog)).show();
    }

    /** المسح نهائي (أرقام الكروت ما ترجعش)، فنسأل مرة قبل. */
    private void askClear(int what, Runnable clear) {
        new TB(this).setTitle(getString(R.string.clear_q, getString(what)))
                .setMessage(R.string.clear_note)
                .setPositiveButton(R.string.clear_yes, (d, w) -> clear.run())
                .setNegativeButton(R.string.cancel, null).show();
    }

    // ----------------------------------------------------- إضافة أمر أو تعديله

    private void editBank(Bank b) {
        View form = LayoutInflater.from(this).inflate(R.layout.editor, null);
        EditText number = form.findViewById(R.id.e_number);
        EditText[] commands = {form.findViewById(R.id.e_madar),
                form.findViewById(R.id.e_libyana), form.findViewById(R.id.e_ltt)};
        number.setText(store.number(b));
        for (int i = 0; i < commands.length; i++) commands[i].setText(store.command(b, i));

        AlertDialog dialog = new TB(this).setTitle(b.name).setView(form)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.reset, (d, w) -> {
                    store.reset(b);
                    if (bank == b && !store.usable(b)) bank = null;
                    operator = -1;
                    value = 0;
                    show();
                }).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = Order.digits(number.getText());
            String[] c = new String[commands.length];
            boolean any = false;
            for (int i = 0; i < c.length; i++) {
                c[i] = commands[i].getText().toString().trim().toUpperCase(Locale.ENGLISH);
                if (!c[i].isEmpty() && !Order.validCommand(c[i])) {
                    toast(R.string.bad_command);
                    return;
                }
                any |= !c[i].isEmpty();
            }
            if (!Order.validNumber(n) || !any) {
                toast(R.string.bad_command);
                return;
            }
            store.edit(b, n, c);
            store.setLastBank(b.id);
            bank = b;
            operator = -1;
            value = 0;
            dialog.dismiss();
            show();
        });
    }

    // ------------------------------------------------- مساعدة الرقم السري

    /** رد المصرف على طلب الرقم السري: يعرض الرقم مع «استخدام» و«نسخ». */
    private void fillPinReply(View box) {
        boolean first = box.getVisibility() != View.VISIBLE;
        box.setVisibility(View.VISIBLE);
        String label = store.replyLabel();
        ((TextView) findViewById(R.id.result_title)).setText(
                label.isEmpty() ? getString(R.string.pin_reply_title) : label);
        String code = store.replyCode();
        TextView codeView = findViewById(R.id.result_code);
        codeView.setVisibility(code != null ? View.VISIBLE : View.GONE);
        codeView.setTextDirection(View.TEXT_DIRECTION_LTR);
        codeView.setGravity(android.view.Gravity.RIGHT);
        codeView.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        codeView.setLetterSpacing(0.15f);
        codeView.setTextSize(30f);

        TextView use = findViewById(R.id.result_recharge);
        TextView copy = findViewById(R.id.result_copy);
        use.setText(R.string.use_pin);
        use.setOnLongClickListener(null);
        copy.setText(R.string.copy);
        use.setVisibility(code != null ? View.VISIBLE : View.GONE);
        copy.setVisibility(code != null ? View.VISIBLE : View.GONE);
        use.setOnClickListener(v -> {
            pin.setText(code);
            toast(R.string.pin_filled);
            store.clearReply();
            box.setVisibility(View.GONE);
        });
        copy.setOnClickListener(v -> {
            copy(code);
            toast(R.string.pin_copied);
        });

        TextView replyLabel = findViewById(R.id.result_reply_label);
        TextView replyText = findViewById(R.id.result_text);
        replyLabel.setVisibility(View.VISIBLE);
        replyLabel.setText(R.string.reply_full);
        replyText.setVisibility(View.VISIBLE);
        replyText.setText(store.replyText());
        TextView time = findViewById(R.id.result_time);
        time.setVisibility(View.VISIBLE);
        time.setText(new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.ENGLISH)
                .format(new Date(store.replyAt())));
        findViewById(R.id.result_done).setOnClickListener(v -> onReplyDone(box));
        if (first) {
            fadeIn(box);
            if (code != null) animateDigits(codeView, code);
        } else if (code != null) {
            codeView.setText(code);
        }
        store.markReplySeen();
    }

    /** رد استعلام الحساب: النص كاملًا مكان رقم الكرت. */
    /** عرض الرصيد: الرقم يعدّ تصاعديًا وعملات ذهبية تتساقط فوق الكرت. */
    private void animateBalance(TextView view, String full, View box) {
        // نفس المبلغ اللي يقراه الصوت، مش أول رقم (اللي ممكن يكون رقم الحساب)
        int[] at = Speaker.amountAt(full);
        if (at == null || full.length() < at[1]) { view.setText(full); return; }
        String numStr = full.substring(at[0], at[1]);
        int dec = numStr.contains(".") ? numStr.length() - numStr.indexOf('.') - 1 : 0;
        double target;
        try { target = Double.parseDouble(numStr.replace(",", "")); } catch (Exception e) { view.setText(full); return; }
        String pre = full.substring(0, at[0]), post = full.substring(at[1]);
        final String fmt = "%,." + dec + "f";
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0f, (float) target);
        va.setDuration(1100);
        va.setInterpolator(new android.view.animation.DecelerateInterpolator());
        va.addUpdateListener(a -> view.setText(pre + String.format(Locale.ENGLISH, fmt, (float) a.getAnimatedValue()) + post));
        va.start();
        CoinFall coins = new CoinFall(getResources().getDisplayMetrics().density);
        box.setForeground(coins);
        coins.play();
    }

    private void fillInfoReply(View box) {
        boolean first = box.getVisibility() != View.VISIBLE;
        box.setVisibility(View.VISIBLE);
        bankTag();
        TextView speak = findViewById(R.id.result_speak);
        // كشف الحركات أولًا: حركتان أو أكثر = كشف حساب وليس استعلام رصيد
        java.util.List<TxList.Tx> txs = TxList.parse(store.replyText());
        boolean isStatement = txs != null && txs.size() >= 2;
        long dir = (!isStatement && store.replyKind() == Store.WAIT_INFO) ? Speaker.dirhams(store.replyText()) : -1;
        String rtxt = store.replyText() + " " + store.replyLabel();
        boolean isBalance = !isStatement && dir >= 0 && (rtxt.contains("رصيد") || rtxt.toLowerCase(Locale.ROOT).contains("balance"));
        speak.setVisibility(isBalance ? View.VISIBLE : View.GONE);
        speak.setOnClickListener(v -> {
            if (speaker == null) speaker = new Speaker(this);
            String rb = store.replyBank();
            speaker.say(Speaker.sentence(dir, rb.isEmpty() && bank != null ? bank.name : rb));
        });
        String label = store.replyLabel();
        ((TextView) findViewById(R.id.result_title)).setText(
                label.isEmpty() ? getString(R.string.reply_full) : label);
        TextView codeView = findViewById(R.id.result_code);
        codeView.setVisibility(View.VISIBLE);
        codeView.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        codeView.setGravity(android.view.Gravity.START);
        codeView.setTypeface(getResources().getFont(R.font.tajawal_bold));
        codeView.setLetterSpacing(0f);
        codeView.setTextSize(18f);
        LinearLayout txBox = findViewById(R.id.result_tx);
        if (isStatement) {
            codeView.setVisibility(View.GONE);
            txBox.setVisibility(View.VISIBLE);
            if (sounds == null) sounds = new Sounds(this);
            TxList.build(txBox, txs, Theme.of(bank == null ? null : bank.id),
                    getResources().getFont(R.font.tajawal), getResources().getFont(R.font.tajawal_bold), sounds);
        } else {
            txBox.setVisibility(View.GONE);
            if (isBalance) animateBalance(codeView, store.replyText(), box);
            else codeView.setText(store.replyText());
        }
        findViewById(R.id.result_recharge).setVisibility(View.GONE);
        TextView copy = findViewById(R.id.result_copy);
        copy.setVisibility(View.GONE);
        findViewById(R.id.result_reply_label).setVisibility(View.GONE);
        findViewById(R.id.result_text).setVisibility(View.GONE);
        TextView time = findViewById(R.id.result_time);
        time.setVisibility(View.VISIBLE);
        time.setText(new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.ENGLISH)
                .format(new Date(store.replyAt())));
        findViewById(R.id.result_done).setOnClickListener(v -> onReplyDone(box));
        if (first) fadeIn(box);
        store.markReplySeen();
    }

    /** استعلامات الحساب المنشورة رسميًا لمصرف المستخدم (الرصيد والحركات). */
    private void openAccountServices() {
        if (bank == null) return;
        Bank b = bank;
        String[][] q = Banks.inquiries(b.id);
        if (q.length == 0 || !hasService(b)) return;
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (String[] it : q) {
            names.add(it[0]);
            acts.add(() -> inquiry(b, "*" + it[1], it[0], false));
        }
        // الرقم السري: تغيير (الصيغة الرسمية القديم*12*الجديد) ونسيان
        if (PinGuide.canChangePin(b.id)) { names.add(getString(R.string.svc_change)); acts.add(() -> askChangePin(b)); }
        names.add(getString(R.string.svc_forgot));
        acts.add(() -> showGuide(b, PinGuide.of(b.id), true));
        if ("wahda".equals(b.id)) {
            // من إعلان مصرف الوحدة الرسمي: الرقم السري*70 و الرقم السري*80 إلى 10110
            names.add(getString(R.string.svc_unlink));
            acts.add(() -> new TB(this).setTitle(R.string.svc_unlink).setMessage(getString(R.string.unlink_confirm, store.number(b)))
                    .setPositiveButton(R.string.go_on, (d, w) -> withPin(p -> sendPinRequest(b, store.number(b), p + "*70",
                            getString(R.string.svc_unlink), Store.WAIT_INFO)))
                    .setNegativeButton(R.string.cancel, null).show());
            names.add(getString(R.string.svc_mobi));
            acts.add(() -> new TB(this).setTitle(R.string.svc_mobi).setMessage(getString(R.string.mobi_confirm, store.number(b)))
                    .setPositiveButton(R.string.go_on, (d, w) -> withPin(p -> sendPinRequest(b, store.number(b), p + "*80",
                            Store.MOBI_LABEL, Store.WAIT_INFO)))
                    .setNegativeButton(R.string.cancel, null).show());
        }
        showCards(new TB(this).setTitle(getString(R.string.account_services_title, b.name))
                .setNegativeButton(R.string.cancel, null), names.toArray(new String[0]), i -> acts.get(i).run(), true);
    }

    private interface PinUse { void use(String pin); }

    /** استعلام برسالة «الرقم السري + اللاحقة»، ونحفظه عشان نعاوده لو المصرف قال الرقم السري غلط. */
    private void inquiry(Bank b, String suffix, String label, boolean wrong) {
        getSharedPreferences("cards", MODE_PRIVATE).edit().putString("inq.bank", b.id)
                .putString("inq.suffix", suffix).putString("inq.label", label).apply();
        withPin(p -> sendPinRequest(b, store.number(b), p + suffix, label, Store.WAIT_INFO), wrong);
    }

    private long wrongShownFor = -1;

    /**
     * المصرف رد إن الرقم السري غلط: نفس حركة الرقم الناقص.
     * الشراء: خانات الشاشة تتمسح وتهتز وتحمرّ. الاستعلام: نافذة الرقم السري ترجع بنفس الحالة.
     */
    private void onWrongPin() {
        if (!Order.wrongPin(store.replyText()) || wrongShownFor == store.replyAt()) return;
        wrongShownFor = store.replyAt();
        pin.setText("");
        if (store.replyKind() == Store.WAIT_INFO) {
            android.content.SharedPreferences sp = getSharedPreferences("cards", MODE_PRIVATE);
            String bid = sp.getString("inq.bank", ""), suffix = sp.getString("inq.suffix", null);
            Bank b = null;
            for (Bank x : banks) if (x.id.equals(bid)) b = x;
            if (b != null && suffix != null) {
                Bank fb = b;
                String label = sp.getString("inq.label", "");
                findViewById(R.id.page).postDelayed(() -> { if (!isFinishing()) inquiry(fb, suffix, label, true); }, 900);
            }
            return;
        }
        if (bank == null || operator < 0) return; // ما فيش طلب شراء ظاهر نرجعله
        TextView err = findViewById(R.id.pin_err);
        err.setText(R.string.pin_wrong);
        err.setVisibility(View.VISIBLE);
        scrollToStep(R.id.pay_box);
        findViewById(R.id.page).postDelayed(() -> { if (!isFinishing()) pin.error(); }, 450);
    }

    /** يستعمل الرقم السري المكتوب في الخانة، وإلا يطلبه دون حفظه. */
    private void withPin(PinUse next) { withPin(next, false); }

    private void withPin(PinUse next, boolean wrong) {
        String typed = Order.digits(pin.getText());
        if (!wrong && Order.validPin(typed)) {
            store.markPinUsed();
            next.use(typed);
            return;
        }
        float den = getResources().getDisplayMetrics().density;
        PinBoxes pb = new PinBoxes(this);
        Theme th = Theme.of(bank == null ? null : bank.id);
        pb.setColors(th.acc, th.light);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * den);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(pb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (72 * den)));
        TextView err = new TextView(this);
        err.setText(wrong ? R.string.pin_wrong : R.string.pin_four);
        err.setTextColor(0xFFD9534F);
        err.setTextSize(13);
        err.setTypeface(Typeface.DEFAULT_BOLD);
        err.setGravity(android.view.Gravity.CENTER);
        err.setPadding(0, (int) (6 * den), 0, 0);
        err.setVisibility(View.GONE);
        wrap.addView(err);
        pb.setOnEdit(() -> err.setVisibility(View.GONE));
        if (wrong) {
            err.setVisibility(View.VISIBLE);
            pb.postDelayed(pb::error, 350); // نفس اهتزاز الرقم الناقص
        }
        View body = wrap;
        TextView link = null;
        if (!store.pinUsed()) {
            // «ما عندكش رقم سري؟» يظهر لين المستخدم يدخل رقمه مرة وحدة
            link = pinLink();
            wrap.addView(link);
        }
        AlertDialog dialog = new TB(this).setTitle(R.string.info_pin_title)
                .setView(body).setPositiveButton(R.string.info_send, null)
                .setNegativeButton(R.string.cancel, null).create();
        dialog.show();
        if (link != null) link.setOnClickListener(v -> { dialog.dismiss(); openPinHelp(); });
        pb.field().requestFocus();
        pb.postDelayed(() -> {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(pb.field(), android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        }, 300);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String p = Order.digits(pb.getPin());
            if (!Order.validPin(p)) {
                err.setText(R.string.pin_four);
                pb.error();
                err.setVisibility(View.VISIBLE);
                return;
            }
            dialog.dismiss();
            store.markPinUsed();
            next.use(p);
        });
    }

    /** بطاقة موبي كاش: تظهر بعد رد المصرف بالإصدار، والرقم مخفي إلا آخر 4. */
    private void fillMobi() {
        View card = findViewById(R.id.mobi_card);
        String t = store.mobiText();
        boolean on = bank != null && "wahda".equals(bank.id) && t != null;
        reveal(R.id.mobi_card, on);
        if (!on) return;
        ((TextView) findViewById(R.id.mobi_title)).setText(getString(R.string.mobi_title, bank.name));
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d[\\d ]{7,}\\d").matcher(t);
        String best = null;
        while (m.find()) { String d = m.group().replace(" ", ""); if (best == null || d.length() > best.length()) best = d; }
        TextView num = findViewById(R.id.mobi_number);
        num.setText(best != null && best.length() >= 8 ? "•••• •••• " + best.substring(best.length() - 4) : "•••• •••• ••••");
        String date = new java.text.SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH).format(new java.util.Date(store.mobiAt()));
        ((TextView) findViewById(R.id.mobi_date)).setText(getString(R.string.mobi_issued, date));
        if (!(card.getForeground() instanceof EdgeRun)) {
            EdgeRun er = new EdgeRun(getResources().getDisplayMetrics().density);
            card.setForeground(er);
            er.start();
        }
        card.setOnClickListener(v -> new TB(this).setTitle(R.string.svc_mobi).setMessage(t)
                .setPositiveButton(R.string.close, null)
                .setNegativeButton(R.string.mobi_hide, (d, w) -> { store.clearMobi(); fillMobi(); }).show());
    }

    /** خروج نهائي: يقفل الجلسة في منصة الحجز ويقفل التطبيق، فالفتحة الجاية تبدأ بالانترو. */
    private void signOut() {
        try {
            android.webkit.CookieManager.getInstance().removeAllCookies(null);
            android.webkit.CookieManager.getInstance().flush();
            android.webkit.WebStorage.getInstance().deleteAllData();
        } catch (Exception ignored) { }
        stoppedAt = 0;
        finishAndRemoveTask();
    }

    private TextView pinLink() {
        TextView l = new TextView(this);
        l.setText(R.string.pin_help_inline);
        l.setTextColor(Theme.of(bank == null ? null : bank.id).acc);
        l.setTextSize(14);
        l.setTypeface(l.getTypeface(), Typeface.BOLD);
        l.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_key, 0, 0, 0);
        l.setCompoundDrawablePadding((int) (8 * getResources().getDisplayMetrics().density));
        l.setPadding(0, (int) (12 * getResources().getDisplayMetrics().density), 0, (int) (4 * getResources().getDisplayMetrics().density));
        return l;
    }

    /** يفتح المساعدة لمصرف المستخدم، أو يسأله عن مصرفه أولًا. */
    private void openPinHelp() {
        if (bank != null) {
            showPinHelp(bank);
            return;
        }
        String[] names = new String[banks.size()];
        for (int i = 0; i < names.length; i++) names[i] = banks.get(i).name;
        showCards(new TB(this).setTitle(R.string.pin_help_pick_bank)
                .setNegativeButton(R.string.cancel, null), names, i -> showPinHelp(banks.get(i)));
    }

    /** رمز العين داخل خانة الرقم السري لإظهاره أو إخفائه. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void addEye(EditText e) {
        final boolean[] shown = {false};
        e.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, getDrawable(R.drawable.ic_eye), null);
        e.setCompoundDrawablePadding((int) (8 * getResources().getDisplayMetrics().density));
        e.setOnTouchListener((v, ev) -> {
            if (ev.getAction() != android.view.MotionEvent.ACTION_UP) return false;
            android.graphics.drawable.Drawable d = e.getCompoundDrawablesRelative()[2];
            if (d == null) return false;
            int w = d.getBounds().width() + e.getCompoundPaddingEnd() - e.getCompoundDrawablePadding();
            boolean rtl = e.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            boolean hit = rtl ? ev.getX() <= e.getCompoundPaddingLeft() : ev.getX() >= e.getWidth() - e.getCompoundPaddingRight();
            if (!hit) return false;
            shown[0] = !shown[0];
            int sel = e.getSelectionEnd();
            e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | (shown[0]
                    ? android.text.InputType.TYPE_NUMBER_VARIATION_NORMAL
                    : android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD));
            e.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null,
                    getDrawable(shown[0] ? R.drawable.ic_eye_off : R.drawable.ic_eye), null);
            if (sel >= 0) e.setSelection(Math.min(sel, e.length()));
            return true;
        });
    }

    /** بطاقة الدخول إلى تطبيق المصرف الرسمي بأيقونته. */
    private void fillBankApp() {
        View card = findViewById(R.id.bank_app);
        BankApps.App a = bank == null ? null : BankApps.of(bank.id);
        if (a == null) {
            card.setVisibility(View.GONE);
            return;
        }
        reveal(R.id.bank_app, true);
        String pkg = BankApps.installed(this, a);
        android.widget.ImageView icon = findViewById(R.id.bank_app_icon);
        android.graphics.drawable.Drawable d = pkg == null ? null : BankApps.icon(this, pkg);
        if (d != null) {
            icon.setImageDrawable(d);
        } else {
            android.graphics.Bitmap logo = Logo.load(this, bank.id);
            if (logo != null) icon.setImageBitmap(logo);
            else icon.setImageResource(R.drawable.mark_lux);
        }
        String name = Lang.en ? bank.name : a.store;
        ((TextView) findViewById(R.id.bank_app_title)).setText(
                getString(R.string.bank_app_title, name));
        ((TextView) findViewById(R.id.bank_app_sub)).setText(
                pkg != null ? R.string.bank_app_open : R.string.bank_app_missing_sub);
    }

    private void openBankApp() {
        if (bank == null) return;
        BankApps.App a = BankApps.of(bank.id);
        if (a == null) return;
        String pkg = BankApps.installed(this, a);
        Intent launch = pkg == null ? null : getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) {
            startActivity(launch);
            return;
        }
        new TB(this).setTitle(a.store)
                .setMessage(R.string.bank_app_missing)
                .setPositiveButton(R.string.bank_app_install, (x, w) -> {
                    try {
                        startActivity(BankApps.storeIntent(a, false));
                    } catch (ActivityNotFoundException e) {
                        startActivity(BankApps.storeIntent(a, true));
                    }
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** انتقال ناعم عند ظهور الأقسام واختفائها وتغيّر أحجامها. */
    private void smoothLayout(View v) {
        if (!(v instanceof ViewGroup)) return;
        android.animation.LayoutTransition t = new android.animation.LayoutTransition();
        t.enableTransitionType(android.animation.LayoutTransition.CHANGING);
        t.disableTransitionType(android.animation.LayoutTransition.APPEARING);
        t.setDuration(280);
        ((ViewGroup) v).setLayoutTransition(t);
    }

    /** شرح أمان التطبيق: يظهر أول مرة، ومتاح دائمًا من أسفل الشاشة. */
    private void showSafety() {
        if (isFinishing() || safetyShowing) return;
        safetyShowing = true;
        View v = LayoutInflater.from(this).inflate(R.layout.safety, null);
        LinearLayout list = v.findViewById(R.id.safety_points);
        float den = getResources().getDisplayMetrics().density;
        String[] pts = getResources().getStringArray(R.array.safety_points);
        for (int i = 0; i < pts.length; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBackgroundResource(R.drawable.row);
            row.setTag("th_row");
            row.setPadding((int) (14 * den), (int) (12 * den), (int) (14 * den), (int) (12 * den));
            TextView tick = new TextView(this);
            tick.setText("\u2713");
            tick.setTextColor(getColor(R.color.gold));
            tick.setTextSize(18);
            tick.setTypeface(getResources().getFont(R.font.tajawal_bold));
            row.addView(tick);
            TextView t = new TextView(this);
            t.setText(pts[i]);
            t.setTextColor(getColor(R.color.ink));
            t.setTextSize(15);
            t.setLineSpacing(4 * den, 1f);
            t.setIncludeFontPadding(true);
            t.setFallbackLineSpacing(true);
            t.setPadding(0, (int) (2 * den), 0, (int) (6 * den));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tp.setMarginStart((int) (10 * den));
            row.addView(t, tp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = (int) (8 * den);
            list.addView(row, lp);
            Welcome.enter(row, 250L + i * 90L, 1f);
        }
        View icon = v.findViewById(R.id.safety_icon);
        icon.setScaleX(0.4f);
        icon.setScaleY(0.4f);
        icon.setAlpha(0f);
        icon.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(120).setDuration(600)
                .setInterpolator(new android.view.animation.OvershootInterpolator(2f));
        AlertDialog d = new TB(this).setView(v).setCancelable(false).create();
        d.setOnDismissListener(x -> safetyShowing = false);
        v.findViewById(R.id.safety_ok).setOnClickListener(x -> {
            store.markSafetySeen();
            d.dismiss();
        });
        d.show();
    }

    /** ينزل بالشاشة بهدوء لين تبان الخطوة اللي انفتحت. */
    private void scrollToStep(int id) {
        android.widget.ScrollView page = findViewById(R.id.page);
        View step = findViewById(id);
        page.postDelayed(() -> {
            int[] a = new int[2], b = new int[2];
            step.getLocationInWindow(a);
            page.getLocationInWindow(b);
            int bottom = a[1] - b[1] + step.getHeight();
            int over = bottom - page.getHeight() + (int) (24 * getResources().getDisplayMetrics().density);
            if (over > 0) page.smoothScrollBy(0, over);
        }, 320);
    }

    private interface IntPick { void pick(int i); }

    /** قائمة اختيارات كبطاقات منفصلة بإطار وسهم، ليتضح للمستخدم أنها قابلة للضغط. */
    private AlertDialog showCards(AlertDialog.Builder builder, String[] items, IntPick pick) {
        return showCards(builder, items, pick, false);
    }

    /** قائمة اختيارات: الصفوف تدخل من الجنب وحدة ورا وحدة؛ وصوت الخزنة لقائمة الاستعلام. */
    private AlertDialog showCards(AlertDialog.Builder builder, String[] items, IntPick pick, boolean vault) {
        float den = getResources().getDisplayMetrics().density;
        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        android.view.animation.Interpolator slide = new android.view.animation.PathInterpolator(.25f, 1.25f, .4f, 1f);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (20 * den), (int) (8 * den), (int) (20 * den), (int) (4 * den));
        TextView hint = new TextView(this);
        hint.setText(R.string.pin_help_choose);
        hint.setTextColor(getColor(R.color.muted));
        hint.setTextSize(14);
        box.addView(hint);
        AlertDialog[] dlg = new AlertDialog[1];
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.row);
            row.setTag("th_row");
            row.setClickable(true);
            row.setFocusable(true);
            row.setPadding((int) (16 * den), (int) (14 * den), (int) (12 * den), (int) (14 * den));
            TextView t = new TextView(this);
            t.setText(items[i]);
            t.setTextColor(getColor(R.color.ink));
            t.setTextSize(16);
            t.setTypeface(getResources().getFont(R.font.tajawal_bold));
            t.setIncludeFontPadding(true);
            t.setFallbackLineSpacing(true);
            t.setPadding(0, (int) (2 * den), 0, (int) (4 * den));
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView arrow = new TextView(this);
            arrow.setText("\u2039");
            arrow.setTextColor(getColor(R.color.gold));
            arrow.setTextSize(26);
            arrow.setPadding((int) (8 * den), 0, 0, 0);
            row.addView(arrow);
            row.setOnClickListener(v -> {
                if (dlg[0] != null) dlg[0].dismiss();
                pick.pick(idx);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = (int) (10 * den);
            row.setStateListAnimator(android.animation.AnimatorInflater
                    .loadStateListAnimator(this, R.animator.press));
            box.addView(row, lp);
            // تتالي من الجنب: من جهة بداية السطر، بنطّة خفيفة
            row.setAlpha(0f);
            row.setTranslationX((rtl ? 60 : -60) * den);
            row.animate().translationX(0).setStartDelay(i * 55L).setDuration(380).setInterpolator(slide).start();
            android.animation.ObjectAnimator fade = android.animation.ObjectAnimator.ofFloat(row, View.ALPHA, 0f, 1f);
            fade.setStartDelay(i * 55L);
            fade.setDuration(200);
            fade.start();
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        final long t0 = android.os.SystemClock.uptimeMillis();
        dlg[0] = builder.setView(sv).show();
        if (vault) {
            if (sounds == null) sounds = new Sounds(this);
            // نقرة خزنة لكل صف ظاهر لما يستقر، و«طَق» القفل بعد آخر صف
            sv.post(() -> {
                int shown = 0;
                for (int i = 0; i < box.getChildCount(); i++) {
                    View ch = box.getChildAt(i);
                    if ("th_row".equals(ch.getTag()) && ch.getTop() < sv.getHeight()) shown++;
                }
                shown = Math.max(1, Math.min(shown, 8));
                for (int i = 0; i < shown; i++) {
                    waitHandler.postAtTime(() -> { if (dlg[0] != null && dlg[0].isShowing()) sounds.tick(); },
                            t0 + i * 55L + 160L);
                }
                waitHandler.postAtTime(() -> { if (dlg[0] != null && dlg[0].isShowing()) sounds.tick(); },
                        t0 + (shown - 1) * 55L + 230L);
            });
        }
        return dlg[0];
    }

    /** قائمة ما يتيحه هذا المصرف رسميًا للحصول على الرقم السري أو استعادته. */
    private void showPinHelp(Bank b) {
        PinGuide.Profile p = PinGuide.of(b.id);
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        // مصرف الوحدة يفعّل رسميًا بالرقم الوطني ورقم الحساب فقط، لا برقم العقد
        if (p.masarat && !"wahda".equals(b.id)) {
            items.add(getString(R.string.pin_act_contract));
            acts.add(() -> askContract(b));
        }
        if (p.wahdaDirect) {
            items.add(getString(R.string.pin_act_wahda_direct));
            acts.add(() -> askWahdaDirect(b));
        }
        items.add(getString(R.string.pin_act_forgot));
        acts.add(() -> showGuide(b, p, true));
        if (p.masarat) {
            // الصيغة «القديم*12*الجديد» مؤكدة رسميًا لهذه المصارف فقط
            if (PinGuide.canChangePin(b.id)) {
                items.add(getString(R.string.pin_act_change));
                acts.add(() -> askChangePin(b));
            }
        }
        if (p.nuranCheck) {
            items.add(getString(R.string.pin_act_nuran_check));
            acts.add(() -> askNuran(b));
        }
        showCards(new TB(this).setTitle(getString(R.string.pin_help_title, b.name))
                .setNegativeButton(R.string.close, null), items.toArray(new String[0]), i -> acts.get(i).run());
    }

    /** الشرح الرسمي، مع الاتصال بخدمة العملاء أو رابط الدعم إن وُجدا. */
    private void showGuide(Bank b, PinGuide.Profile p, boolean forgot) {
        AlertDialog.Builder d = new TB(this)
                .setTitle(getString(R.string.pin_help_title, b.name))
                .setMessage(forgot ? p.forgotGuide : p.getGuide)
                .setNegativeButton(R.string.close, null);
        if (p.hotline != null) {
            d.setPositiveButton(p.hotlineLabel, (x, w) -> {
                try {
                    startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + p.hotline)));
                } catch (ActivityNotFoundException ignored) {
                }
            });
        }
        if (p.extraUrl != null) {
            d.setNeutralButton(p.extraLabel, (x, w) -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(p.extraUrl)));
                } catch (ActivityNotFoundException ignored) {
                }
            });
        }
        d.show();
    }

    /** نموذج من حقل إلى ثلاثة حقول رقمية؛ onOk يرجع true إذا قُبلت القيم. */
    private interface FormOk { boolean accept(String a, String b2, String c); }

    private void pinForm(String title, String note, String[] hints, boolean textBody, FormOk ok) {
        View form = LayoutInflater.from(this).inflate(R.layout.pin_form, null);
        ((TextView) form.findViewById(R.id.p_note)).setText(note);
        EditText[] f = {form.findViewById(R.id.p_field1), form.findViewById(R.id.p_field2),
                form.findViewById(R.id.p_field3)};
        for (int i = 0; i < f.length; i++) {
            if (i < hints.length) {
                f[i].setVisibility(View.VISIBLE);
                f[i].setHint(hints[i]);
                if (hints[i].equals(getString(R.string.pin_old_hint)) || hints[i].equals(getString(R.string.pin_new_hint))
                        || hints[i].equals(getString(R.string.pin_new_confirm_hint)) || hints[i].equals(getString(R.string.pin_hint))) {
                    f[i].setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                            | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
                    f[i].setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
                    addEye(f[i]);
                }
            } else {
                f[i].setVisibility(View.GONE);
            }
        }
        // «ما عندكش رقم سري؟» تحت أي خانة تطلب الرقم السري الحالي لخدمة الرسائل
        boolean needsPin = false;
        for (String hh : hints) if (hh.equals(getString(R.string.pin_hint)) || hh.equals(getString(R.string.pin_old_hint))) needsPin = true;
        TextView pinLink = null;
        final boolean fNeedsPin = needsPin;
        if (needsPin && !store.pinUsed()) {
            pinLink = new TextView(this);
            pinLink.setText(R.string.pin_help_inline);
            pinLink.setTextColor(Theme.of(bank == null ? null : bank.id).acc);
            pinLink.setTextSize(14);
            pinLink.setTypeface(pinLink.getTypeface(), android.graphics.Typeface.BOLD);
            pinLink.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_key, 0, 0, 0);
            pinLink.setCompoundDrawablePadding((int) (8 * getResources().getDisplayMetrics().density));
            pinLink.setPadding(0, (int) (12 * getResources().getDisplayMetrics().density), 0, 0);
            ((LinearLayout) form).addView(pinLink, ((LinearLayout) form).indexOfChild(form.findViewById(R.id.p_preview)));
        }
        if (textBody) {
            f[1].setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        }
        AlertDialog dialog = new TB(this).setTitle(title).setView(form)
                .setPositiveButton(R.string.pin_send_bg, null)
                .setNegativeButton(R.string.cancel, null).create();
        dialog.show();
        if (pinLink != null) pinLink.setOnClickListener(v -> { dialog.dismiss(); openPinHelp(); });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (ok.accept(f[0].getText().toString().trim(), f[1].getText().toString().trim(),
                    f[2].getText().toString().trim())) {
                if (fNeedsPin) store.markPinUsed();
                dialog.dismiss();
            }
        });
    }

    private boolean hasService(Bank b) {
        if (Order.validNumber(store.number(b))) return true;
        toast(R.string.pin_no_service);
        return false;
    }

    private void askContract(Bank b) {
        if (!hasService(b)) return;
        pinForm(getString(R.string.pin_contract_title, b.name),
                PinGuide.of(b.id).getGuide, new String[]{getString(R.string.pin_contract_hint)},
                false, (a, x, y) -> {
                    String n = Order.digits(a);
                    if (!Order.validDigits(n, 3, 20)) {
                        toast(R.string.pin_bad_contract);
                        return false;
                    }
                    confirmPinRequest(b, store.number(b), n,
                            getString(R.string.pin_act_contract), n);
                    return true;
                });
    }

    private void askWahdaDirect(Bank b) {
        if (!hasService(b)) return;
        pinForm(getString(R.string.pin_wahda_title), getString(R.string.pin_wahda_note),
                new String[]{getString(R.string.pin_nid_hint), getString(R.string.pin_acc_hint)},
                false, (a, c, y) -> {
                    String nid = Order.digits(a);
                    String acc = Order.digits(c);
                    if (!Order.validDigits(nid, 12, 12)) {
                        toast(R.string.pin_bad_nid);
                        return false;
                    }
                    if (!Order.validDigits(acc, 5, 20)) {
                        toast(R.string.pin_bad_acc);
                        return false;
                    }
                    String body = nid + "*" + acc;
                    confirmPinRequest(b, store.number(b), body,
                            getString(R.string.pin_act_wahda_direct), body);
                    return true;
                });
    }

    private void askChangePin(Bank b) {
        if (!hasService(b)) return;
        pinForm(getString(R.string.pin_change_title, b.name),
                getString(R.string.pin_change_note, store.number(b)),
                new String[]{getString(R.string.pin_old_hint), getString(R.string.pin_new_hint),
                        getString(R.string.pin_new_confirm_hint)},
                false, (a, c, d) -> {
                    String oldPin = Order.digits(a);
                    String newPin = Order.digits(c);
                    if (!Order.validPin(oldPin) || !Order.validPin(newPin)) {
                        toast(R.string.bad_pin);
                        return false;
                    }
                    if (!newPin.equals(Order.digits(d))) {
                        toast(R.string.pin_mismatch);
                        return false;
                    }
                    if (newPin.equals(oldPin)) {
                        toast(R.string.pin_same);
                        return false;
                    }
                    // في نافذة التأكيد يظهر الأمر والأرقام السرية مخفية
                    confirmPinRequest(b, store.number(b), oldPin + "*12*" + newPin,
                            getString(R.string.pin_act_change), "••••*12*••••");
                    return true;
                });
    }

    private void askNuran(Bank b) {
        if (!hasService(b)) return;
        pinForm(getString(R.string.pin_nuran_title), getString(R.string.pin_nuran_note),
                new String[]{getString(R.string.pin_acc_hint)}, false, (a, x, y) -> {
                    String acc = Order.digits(a);
                    if (!Order.validDigits(acc, 5, 20)) {
                        toast(R.string.pin_bad_acc);
                        return false;
                    }
                    String body = "NUB4 " + acc;
                    confirmPinRequest(b, store.number(b), body,
                            getString(R.string.pin_act_nuran_check), body);
                    return true;
                });
    }

    private void askCustom(Bank b) {
        pinForm(getString(R.string.pin_custom_title, b.name), getString(R.string.pin_custom_note),
                new String[]{getString(R.string.number_hint),
                        getString(R.string.pin_custom_body_hint)}, true, (a, c, y) -> {
                    String n = Order.digits(a);
                    if (!Order.validNumber(n) || c.isEmpty() || c.length() > 120) {
                        toast(R.string.pin_bad_custom);
                        return false;
                    }
                    confirmPinRequest(b, n, c, getString(R.string.pin_act_custom), c);
                    return true;
                });
    }

    /** تأكيد قبل الإرسال؛ shown هو ما يُعرض للمستخدم (والرقم السري مخفي فيه). */
    private void confirmPinRequest(Bank b, String number, String body, String label, String shown) {
        new TB(this).setTitle(R.string.pin_confirm_title)
                .setMessage(getString(R.string.pin_confirm_msg, label,
                        "\u2066" + shown + "\u2069", "\u2066" + number + "\u2069"))
                .setPositiveButton(R.string.pin_confirm_yes,
                        (d, w) -> sendPinRequest(b, number, body, label, Store.WAIT_PIN))
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** يرسل طلب المصرف في الخلفية من الشريحة المسجّلة، وينتظر الرد ليعرضه. */
    private void sendPinRequest(Bank b, String number, String body, String label, int kind) {
        if (sending) return;
        if (!smsReady()) {
            afterSms = () -> sendPinRequest(b, number, body, label, kind);
            if (canAskSms()) {
                requestSms();
            } else {
                afterSms = null;
                enableGuide();
            }
            return;
        }
        List<SubscriptionInfo> sims = Sms.sims(this);
        if (sims.size() < 2) {
            sendPinNow(number, body, label, Sms.DEFAULT_SIM, kind);
            return;
        }
        List<String> names = new ArrayList<>();
        for (SubscriptionInfo s : sims) {
            names.add(getString(R.string.sim, s.getSimSlotIndex() + 1, s.getDisplayName()));
        }
        showCards(new TB(this).setTitle(R.string.which_sim),
                names.toArray(new String[0]), i -> sendPinNow(number, body, label, sims.get(i).getSubscriptionId(), kind));
    }

    private void sendPinNow(String number, String body, String label, int sim, int kind) {
        clearRechargeState();
        store.clearReply();
        store.startWaitingKind(number, kind, label);
        store.waitBank(bank != null ? bank.name : "");
        sending = true;
        scrollTopThenProcessing(); // يرجع فوق أولًا ثم تظهر «جاري المعالجة» والصوت
        Sms.send(this, sim, number, body, (ok, code) -> {
            sending = false;
            if (isFinishing() || isDestroyed()) return;
            if (!ok && code != Sms.TIMEOUT) {
                store.clearWaiting();
                new TB(this).setTitle(R.string.failed_title)
                        .setMessage(failReason(code))
                        .setPositiveButton(R.string.close, null).show();
            }
            show();
        });
    }

    // ----------------------------------------------------- شحن البطاقة عبر USSD

    /** يبني كود الشحن من رد الكرت ثم يتصل به عبر الشريحة المختارة. */
    private void recharge() {
        int op = store.replyOperator();
        String cardCode = store.replyCode();
        if (op < 0 || cardCode == null) return;
        String rc = store.rechargeCode(op);
        if (!Order.validRecharge(rc)) {
            askRecharge(op);
            return;
        }
        if (rc.indexOf('V') >= 0) {
            // كود مباشر: يُشحن في الخلفية ويُعرض رد الشبكة
            pendingUssd = rc.replace("V", cardCode);
            pendingOp = op;
            if (Sms.allowed(this, Manifest.permission.CALL_PHONE)) {
                runUssd(pendingUssd, pendingOp, false);
            } else {
                List<String> perms = new ArrayList<>();
                perms.add(Manifest.permission.CALL_PHONE);
                if (!Sms.allowed(this, Manifest.permission.READ_PHONE_STATE)) {
                    perms.add(Manifest.permission.READ_PHONE_STATE);
                }
                requestPermissions(perms.toArray(new String[0]), ASK_CALL);
            }
        } else {
            // كود قائمة: لا يقبل الرقم مدمجًا، فننسخه ونعرضه ليُلصق داخل القائمة
            copy(cardCode);
            new TB(this).setTitle(R.string.recharge)
                    .setMessage(getString(R.string.menu_code_note, Order.grouped(cardCode)))
                    .setPositiveButton(R.string.ok, (d, w) -> openDialer(rc))
                    .setNegativeButton(R.string.cancel, null).show();
        }
    }

    /** إدخال كود الشحن لهذه الشركة أول مرة، ثم المتابعة. */
    private void askRecharge(int op) {
        EditText e = (EditText) LayoutInflater.from(this).inflate(R.layout.input, null);
        e.setHint(R.string.recharge_hint);
        e.setText(store.rechargeCode(op));
        new TB(this)
                .setTitle(getString(R.string.recharge_set_title, Banks.OPERATORS[op]))
                .setMessage(R.string.recharge_note).setView(e)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String c = e.getText().toString().trim().toUpperCase(Locale.ENGLISH)
                            .replace(" ", "");
                    if (!Order.validRecharge(c)) {
                        toast(R.string.bad_recharge);
                        return;
                    }
                    store.setRecharge(op, c);
                    recharge();
                })
                .setNeutralButton(R.string.reset, (d, w) -> {
                    store.resetRecharge(op);
                    recharge();
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** الشحن في الخلفية؛ يختار الشريحة المطابقة للشركة تلقائيًا إن وُجدت، وإلا يسأل المستخدم. */
    private void runUssd(String ussd, int op, boolean alwaysAskSim) {
        if (ussd == null) return;
        List<SubscriptionInfo> sims = Sms.sims(this);
        if (sims.size() < 2) {
            sendUssd(ussd, sims.size() == 1 ? sims.get(0).getSubscriptionId() : Sms.DEFAULT_SIM);
            return;
        }
        if (!alwaysAskSim && op >= 0) {
            SubscriptionInfo matched = matchSimForOperator(sims, op);
            if (matched != null) {
                sendUssd(ussd, matched.getSubscriptionId());
                return;
            }
        }
        List<String> names = new ArrayList<>();
        for (SubscriptionInfo s : sims) {
            names.add(getString(R.string.sim, s.getSimSlotIndex() + 1, s.getDisplayName()));
        }
        showCards(new TB(this).setTitle(R.string.which_sim_call),
                names.toArray(new String[0]), i -> sendUssd(ussd, sims.get(i).getSubscriptionId()));
    }

    /** يطابق الشريحة مع شركة الاتصالات الليبية عبر MCC/MNC (606) ثم اسم الشبكة. */
    private SubscriptionInfo matchSimForOperator(List<SubscriptionInfo> sims, int op) {
        SubscriptionInfo hit = null;
        for (SubscriptionInfo s : sims) {
            if (!simMatches(s, op)) continue;
            if (hit != null) return null; // شريحتان من نفس الشركة: نسأل المستخدم
            hit = s;
        }
        return hit;
    }

    private boolean simMatches(SubscriptionInfo s, int op) {
        String mcc = "";
        String mnc = "";
        if (Build.VERSION.SDK_INT >= 29) {
            if (s.getMccString() != null) mcc = s.getMccString();
            if (s.getMncString() != null) mnc = s.getMncString();
        } else {
            int mc = s.getMcc();
            int mn = s.getMnc();
            if (mc > 0) mcc = String.valueOf(mc);
            if (mn >= 0) mnc = String.format(Locale.ENGLISH, "%02d", mn);
        }
        if ("606".equals(mcc)) {
            if (op == Banks.MADAR && ("01".equals(mnc) || "1".equals(mnc))) return true;
            if (op == Banks.LIBYANA && ("00".equals(mnc) || "0".equals(mnc))) return true;
            if (op == Banks.LTT && ("03".equals(mnc) || "3".equals(mnc)
                    || "06".equals(mnc) || "6".equals(mnc))) return true;
        }
        String label = ((s.getCarrierName() != null ? s.getCarrierName() : "") + " "
                + (s.getDisplayName() != null ? s.getDisplayName() : "")).toLowerCase(Locale.ENGLISH);
        if (op == Banks.MADAR) return label.contains("madar") || label.contains("مدار");
        if (op == Banks.LIBYANA) return label.contains("libyana") || label.contains("ليبيانا");
        if (op == Banks.LTT) return label.contains("ltt") || label.contains("libyaphone")
                || label.contains("ليبيا فون") || label.contains("ليبيا للاتصالات");
        return false;
    }

    private void clearRechargeState() {
        cancelUssdTimeout();
        ussdToken++;
        recharging = false;
        rechargeResult = null;
        rechargeFailed = false;
        rechargeAt = 0;
        store.setHold(false);
    }

    private void cancelUssdTimeout() {
        if (ussdTimeout != null) {
            mainHandler.removeCallbacks(ussdTimeout);
            ussdTimeout = null;
        }
    }

    private void sendUssd(String ussd, int sim) {
        TelephonyManager tm = getSystemService(TelephonyManager.class);
        if (tm == null) {
            openDialer(ussd);
            return;
        }
        if (sim != Sms.DEFAULT_SIM) {
            try {
                tm = tm.createForSubscriptionId(sim);
            } catch (Exception ignored) {
            }
        }
        cancelUssdTimeout();
        final int token = ++ussdToken;
        recharging = true;
        store.setHold(true); // أي رد يوصل وقت الشحن ينتظر لين تخلص من نتيجة الشحن
        rechargeResult = null;
        rechargeFailed = false;
        showReply();
        ((android.widget.ScrollView) findViewById(R.id.page)).smoothScrollTo(0, 0);

        ussdTimeout = () -> {
            if (token != ussdToken || !recharging) return;
            recharging = false;
            rechargeFailed = true;
            rechargeAt = System.currentTimeMillis();
            rechargeResult = getString(R.string.recharge_timeout);
            if (!isFinishing() && !isDestroyed()) showReply();
        };
        mainHandler.postDelayed(ussdTimeout, USSD_TIMEOUT_MS);

        try {
            tm.sendUssdRequest(ussd, new TelephonyManager.UssdResponseCallback() {
                @Override
                public void onReceiveUssdResponse(TelephonyManager t, String req, CharSequence resp) {
                    if (token != ussdToken) return;
                    cancelUssdTimeout();
                    recharging = false;
                    rechargeFailed = false;
                    rechargeAt = System.currentTimeMillis();
                    rechargeResult = resp == null || resp.length() == 0
                            ? getString(R.string.recharge_done) : resp.toString();
                    if (!isFinishing() && !isDestroyed()) showReply();
                }

                @Override
                public void onReceiveUssdResponseFailed(TelephonyManager t, String req, int code) {
                    if (token != ussdToken) return;
                    cancelUssdTimeout();
                    recharging = false;
                    rechargeFailed = true;
                    rechargeAt = System.currentTimeMillis();
                    rechargeResult = code == TelephonyManager.USSD_ERROR_SERVICE_UNAVAIL
                            ? getString(R.string.recharge_unavail)
                            : getString(R.string.recharge_failed);
                    if (!isFinishing() && !isDestroyed()) showReply();
                }
            }, mainHandler);
        } catch (Exception e) {
            cancelUssdTimeout();
            recharging = false;
            rechargeFailed = true;
            rechargeAt = System.currentTimeMillis();
            rechargeResult = getString(R.string.recharge_failed);
            if (!isFinishing() && !isDestroyed()) showReply();
        }
    }

    /** يفتح تطبيق الاتصال والكود مكتوب، فيضغط المستخدم «اتصال». */
    private void openDialer(String ussd) {
        if (ussd == null) return;
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(ussd))));
        } catch (ActivityNotFoundException e) {
            toast(R.string.bad_recharge);
        }
    }

    private void copy(String text) {
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("card", text));
    }

    private void toast(int text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
