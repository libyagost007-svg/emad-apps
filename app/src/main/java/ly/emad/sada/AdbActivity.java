package ly.emad.sada;

import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.io.InputStream;

import io.github.muntashirakon.adb.AdbStream;

/** الخطوة ١: اقتران واتصال ADB داخل التطبيق وإثبات صلاحية shell بتشغيل الأمر id. */
public class AdbActivity extends AppCompatActivity {

    private EditText pairPort, pairCode, connPort;
    private TextView out;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ContextCompat.getColor(this, R.color.bg));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = dp(20);
        root.setPadding(p, p, p, p);

        root.addView(title("اتصال ADB داخل صدى (تجريبي)"));
        root.addView(hint("افتح: الإعدادات ← خيارات المطور ← تصحيح لاسلكي ← «إقران الجهاز برمز الإقران». اكتب رمز الإقران (6 أرقام) في الحقل الثاني فقط، وأبقِ النافذة مفتوحة على الشاشة، ثم اضغط «إقران + اتصال تلقائي». صدى يكتشف المنفذ بنفسه. (الحقل الأول والثالث اختياريان للطوارئ)."));

        pairPort = field("منفذ الإقران — اختياري (يُكتشف تلقائيًا)", InputType.TYPE_CLASS_NUMBER);
        pairCode = field("★ رمز الإقران (6 أرقام) — المطلوب", InputType.TYPE_CLASS_NUMBER);
        connPort = field("منفذ الاتصال — اختياري (يُكتشف تلقائيًا)", InputType.TYPE_CLASS_NUMBER);
        root.addView(pairPort); root.addView(pairCode); root.addView(connPort);

        // ١ — أول مرة فقط (أو بعد مسح بيانات صدى): إقران
        Button pairBtn = btn("① إقران صدى (أول مرة) — اكتب الرمز فوق");
        pairBtn.setOnClickListener(v -> run(() -> doPairAuto()));
        root.addView(pairBtn);

        // ٢ — كل يوم بعد تشغيل الهاتف: اتصال
        Button reconnBtn = btn("② اتصال (بعد كل تشغيل) + فحص");
        reconnBtn.setOnClickListener(v -> run(() -> doReconnect()));
        root.addView(reconnBtn);

        // ٣ — اختياري: تسجيل بدون واي فاي (مرة بعد كل ريستارت)
        Button tcpBtn = btn("③ الوضع الدائم — تسجيل بدون واي فاي");
        tcpBtn.setOnClickListener(v -> run(() -> {
            log("جارِ تفعيل الوضع الدائم… (يحتاج واي فاي هذه المرة فقط)");
            if (AdbRec.enableTcpMode(this)) log("✓ تم! التسجيل الآن يعمل بدون واي فاي حتى إعادة تشغيل الهاتف.");
            else log("ℹ️ الوضع الدائم غير متاح على جهازك — التسجيل يشتغل على واي فاي عادي، والاتصال رجع طبيعي.");
        }));
        root.addView(tcpBtn);

        // ٥ — تجربة حاسمة: اكتشاف adbd على loopback بدون أي واي فاي (مسح بورتات)
        Button expBtn = btn("⑤ تجربة: اتصال بدون واي فاي (مسح loopback)");
        expBtn.setOnClickListener(v -> run(() -> doLoopbackSweep()));
        root.addView(expBtn);

        // ٦ — تشغيل الخادم الدائم: يسجّل بدون أي اتصال/واي فاي بعد تشغيله مرة
        Button dmnBtn = btn("⑥ تشغيل الخادم الدائم (يعمل بلا واي فاي)");
        dmnBtn.setOnClickListener(v -> run(() -> doStartDaemon()));
        root.addView(dmnBtn);

        // ٤ — تشغيل تلقائي بعد الريستارت بدون أي لمسة
        Button autoBtn = btn("④ تفعيل التشغيل التلقائي بعد الريستارت");
        autoBtn.setOnClickListener(v -> run(() -> {
            log("جارِ تفعيل التشغيل التلقائي… (مرة واحدة، وأنت متصل)");
            if (AdbRec.grantAutoStart(this))
                log("✓ تم! بعد أي ريستارت، صدى بيشغّل التصحيح اللاسلكي ويتصل بنفسه.\nجرّب: أعد تشغيل الهاتف، وبدون ما تلمس شي، اتصل بمكالمة بعد دقيقة.");
            else
                log("ℹ️ جهازك لا يسمح بالمنح التلقائي (سامسونج قد تتجاهله). يبقى التشغيل اليدوي: فعّل التصحيح اللاسلكي بعد كل ريستارت.");
        }));
        root.addView(autoBtn);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        out = new TextView(this);
        out.setTextColor(ContextCompat.getColor(this, R.color.ink));
        out.setTextSize(13);
        out.setTextDirection(View.TEXT_DIRECTION_LTR);
        out.setPadding(dp(12), dp(12), dp(12), dp(12));
        out.setBackgroundResource(R.drawable.bg_card);
        out.setText("جاهز.");
        sv.addView(out);
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(-1, 0, 2f);
        svlp.topMargin = dp(12);
        sv.setLayoutParams(svlp);
        root.addView(sv);

        setContentView(root);
    }

    private String host() {
        try {
            java.util.Enumeration<java.net.NetworkInterface> ifs = java.net.NetworkInterface.getNetworkInterfaces();
            while (ifs.hasMoreElements()) {
                java.net.NetworkInterface ni = ifs.nextElement();
                java.util.Enumeration<java.net.InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    java.net.InetAddress a = addrs.nextElement();
                    if (!a.isLoopbackAddress() && a instanceof java.net.Inet4Address) {
                        String ip = a.getHostAddress();
                        if (ip != null && (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172."))) return ip;
                    }
                }
            }
        } catch (Throwable ignore) {}
        return "127.0.0.1";
    }

    private void doPairAuto() throws Exception {
        String code = pairCode.getText().toString().trim();
        if (code.length() < 6) { log("اكتب رمز الإقران (6 أرقام) في الحقل الثاني، وأبقِ نافذة الإقران مفتوحة."); return; }

        log("جارِ البحث عن خدمة الإقران عبر الشبكة … (أبقِ نافذة الإقران ظاهرة بجانب صدى في وضع تقسيم الشاشة)");
        Mdns.Result pr = Mdns.discover(this, Mdns.PAIRING, 20);
        if (pr == null) {
            // محاولة احتياطية بالمنفذ المكتوب يدويًا إن وُجد
            String ptxt = pairPort.getText().toString().trim();
            if (!ptxt.isEmpty()) {
                pr = new Mdns.Result(); pr.host = host(); pr.port = Integer.parseInt(ptxt);
                log("لم أعثر تلقائيًا — سأجرّب المنفذ المكتوب: " + pr.port);
            } else {
                log("✗ لم أعثر على خدمة الإقران. تأكد أن نافذة «إقران الجهاز برمز الإقران» ما زالت مفتوحة الآن على الشاشة، ثم اضغط الزر فورًا.");
                return;
            }
        }
        String ph = host(); if (ph.equals("127.0.0.1") && pr.host != null) ph = pr.host;
        log("وجدت الإقران على " + ph + ":" + pr.port + " — جارِ الإقران …");
        boolean ok = AdbMgr.get(this).pair(ph, pr.port, code);
        if (!ok) { log("✗ فشل الإقران — الرمز غالبًا خطأ أو انتهت صلاحيته. افتح نافذة جديدة وأعد المحاولة."); return; }
        log("✓ تم الإقران — جارِ البحث عن منفذ الاتصال …");

        Mdns.Result cr = Mdns.discover(this, Mdns.CONNECT, 20);
        if (cr == null) {
            log("تم الإقران بنجاح ✓ لكن تعذّر العثور على منفذ الاتصال تلقائيًا.\nاكتب «منفذ الاتصال» من الصفحة الرئيسية للتصحيح اللاسلكي في الحقل الثالث واضغط «اتصال يدوي».");
            return;
        }
        String ch = host(); if (ch.equals("127.0.0.1") && cr.host != null) ch = cr.host;
        log("جارِ الاتصال على " + ch + ":" + cr.port + " …");
        boolean conn = AdbMgr.get(this).connect(ch, cr.port);
        if (!conn) { log("✗ فشل الاتصال رغم نجاح الإقران."); return; }
        log("✓ اتصال ناجح");
        runId();
    }

    /** يتحقق من وجود صلاحية shell، ويعيد الاتصال تلقائيًا عبر mDNS إن لزم (دون إقران جديد). */
    private boolean ensureConnected() {
        log("جارِ الاتصال (مُقترن مسبقًا)…");
        if (AdbRec.ensureConnected(this)) return true;
        log("✗ تعذّر الاتصال — تأكد أن «التصحيح اللاسلكي» مُفعّل، أو أعد «إقران + اتصال تلقائي».");
        return false;
    }

    private void doReconnect() throws Exception {
        log("جارِ الاتصال وفحص id…");
        String o = AdbRec.shellOut(this, "shell:id");
        if (o != null && o.contains("uid=")) log("✓ متصل — " + o.trim());
        else log("✗ غير متصل. تأكد أن «التصحيح اللاسلكي» مُفعّل الآن، أو أعد «إقران + اتصال تلقائي».");
    }

    private void doStartDaemon() throws Exception {
        // صلاحية الوصول لكل الملفات ضرورية ليقرأ التطبيق ملفات الخادم على /sdcard
        if (android.os.Build.VERSION.SDK_INT >= 30 && !android.os.Environment.isExternalStorageManager()) {
            log("امنح «الوصول لكل الملفات» لصدى ثم أعد الضغط على ⑥.");
            try {
                android.content.Intent it = new android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName()));
                startActivity(it);
            } catch (Throwable t) {
                startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
            return;
        }
        runOnUiThread(() -> out.setText("== تشغيل الخادم (برنامج native) =="));
        log("جارِ نشر البرنامج الـnative وتشغيله واختبار البقاء… (~12ث)");
        // الحل النهائي: برنامج C يهرب من cgroup ذرّيًّا فينجو من قتل جلسة ADB
        String rep = AdbRec.startDaemonNative(this);
        if (rep == null || rep.trim().isEmpty()) {
            log("✗ رجع فارغ — التيار الأول فشل. تأكد من الواي فاي والتصحيح اللاسلكي وأعد ⑥.");
            return;
        }
        log(rep.trim());
        // تحقّق من النبضة من جهة التطبيق
        boolean alive = false;
        for (int i = 0; i < 10; i++) { try { Thread.sleep(500); } catch (InterruptedException ignore) {} if (AdbRec.daemonAlive(this)) { alive = true; break; } }
        log(alive ? "✅ نبضة الخادم تصل — اقطع الواي فاي وجرّب مكالمة!"
                  : "⚠️ النبضة لا تصل بعد — اقرأ «حيّ=» و«daemon.log» أعلاه.");
    }

    private void doLoopbackSweep() throws Exception {
        log("⚠️ طفّي الواي فاي الآن — هذا اختبار حقيقي بدون أي شبكة.");
        log("تأكد أن «التصحيح اللاسلكي» مُفعّل (نحاول تفعيله):");
        AdbRec.enableWirelessDebugging(this);
        Thread.sleep(2500);
        log("جارِ مسح منافذ 127.0.0.1 لاكتشاف adbd (قد يأخذ 10-20ث)…");
        boolean ok = AdbRec.connectViaLoopbackSweep(this);
        if (ok) {
            log("✓✓ نجحت! وجدت adbd على loopback بدون واي فاي.");
            log("جارِ تثبيت الوضع الدائم (127.0.0.1:5555)…");
            AdbRec.enableTcpMode(this);
            log("🎉 من الآن: التسجيل يشتغل بعد الريستارت بدون أي واي فاي — جرّب مكالمة.");
        } else {
            log("✗ adbd لا يستمع على loopback على هذا الجهاز بعد الإقلاع.");
            log("الخلاصة: S25 يحتاج واي فاي لحظةً واحدة بعد الريستارت — والخطة البديلة (انتهاز الواي فاي تلقائيًا) مفعّلة.");
        }
    }

    private void doLocalNetTest() throws Exception {
        java.util.List<String> need = new java.util.ArrayList<>();
        int G = android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (android.os.Build.VERSION.SDK_INT >= 33
                && androidx.core.content.ContextCompat.checkSelfPermission(this, "android.permission.NEARBY_WIFI_DEVICES") != G)
            need.add("android.permission.NEARBY_WIFI_DEVICES");
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) != G)
            need.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
        if (!need.isEmpty()) {
            runOnUiThread(() -> androidx.core.app.ActivityCompat.requestPermissions(this, need.toArray(new String[0]), 7));
            log("امنح الأذونات المطلوبة (أجهزة قريبة + الموقع) وفعّل خدمة الموقع (GPS)، ثم أعد الضغط.");
            return;
        }
        log("⚠️ طفّي الواي فاي الآن للاختبار الحقيقي.");
        log("جارِ رفع واجهة محلية (بدون واي فاي خارجي)…");
        final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
        final boolean[] ok = {false};
        LocalNet.startHotspot(this, (s, info) -> { ok[0] = s; log("الواجهة: " + info); l.countDown(); });
        l.await(12, java.util.concurrent.TimeUnit.SECONDS);
        if (!ok[0]) { log("✗ تعذّر رفع الواجهة المحلية (فعّل خدمة الموقع وأعد المحاولة)."); return; }
        Thread.sleep(3500);
        log("تشغيل التصحيح اللاسلكي على الواجهة المحلية…");
        AdbRec.enableWirelessDebugging(this);
        Thread.sleep(2500);
        log("محاولة اتصال shell بدون واي فاي…");
        String o = AdbRec.shellOut(this, "shell:id");
        if (o != null && o.contains("uid=")) {
            log("✓✓ نجحت التجربة! اتصال shell بدون واي فاي خارجي:\n" + o.trim());
            log("سأفعّل الوضع الدائم لهذه الجلسة…");
            AdbRec.enableTcpMode(this);
        } else {
            log("✗ لم تكفِ الواجهة المحلية للاتصال على هذا الجهاز.\nالخلاصة: S25 يحتاج واي فاي محطة للبوتستراب — ننتقل للخطة البديلة (واي فاي محفوظ تلقائي).");
            LocalNet.stop();
        }
    }

    private void doShellTest() throws Exception {
        if (!ensureConnected()) return;

        String apk = getPackageCodePath();
        String tmp = "/data/local/tmp/sada_test.wav";
        String cmd = "exec:CLASSPATH=" + apk + " app_process /system/bin ly.emad.sada.ShellRecorder 15 4 " + tmp;
        log("▶ بدأ التسجيل التجريبي 15 ثانية (مصدر VOICE_CALL). تكلّم الآن وراقب قيمة peak…");

        AdbStream s = AdbMgr.get(this).openStream(cmd);
        try (InputStream in = s.openInputStream()) {
            byte[] b = new byte[4096]; int n;
            while ((n = in.read(b)) > 0) {
                String piece = new String(b, 0, n).trim();
                if (!piece.isEmpty()) log(piece);
            }
        } catch (java.io.IOException eof) {
            // libadb يرمي "Stream closed" عند نهاية عملية exec بدل -1 — نهاية طبيعية
        }
        log("انتهى التسجيل — جارِ سحب الملف إلى صدى…");
        try { Thread.sleep(500); } catch (InterruptedException ignore) {}

        java.io.File outDir = new Store(this).recDir();
        java.io.File outF = new java.io.File(outDir, "rec_adb_" + System.currentTimeMillis() + ".wav");
        long tot = 0;
        AdbStream c = AdbMgr.get(this).openStream("exec:cat " + tmp);
        try (InputStream in = c.openInputStream();
             java.io.FileOutputStream fo = new java.io.FileOutputStream(outF)) {
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) { fo.write(b, 0, n); tot += n; }
        } catch (java.io.IOException eof) {
            // نهاية طبيعية لقناة exec:cat
        }
        log("حُفظ الملف: " + outF.getName() + " (" + tot + " بايت)");

        if (tot > 2048) {
            Rec r = new Rec();
            r.file = outF.getAbsolutePath();
            r.name = "اختبار shell";
            r.source = "خط";
            r.line = "خط التجوال";
            r.time = System.currentTimeMillis();
            r.durationMs = 15000;
            r.sizeBytes = tot;
            new Store(this).add(r);
            log("✓ أُضيف إلى المكتبة — افتح المكتبة وشغّله. إذا سمعت الطرفين = نجحنا!");
        } else {
            log("✗ الملف صغير/فارغ — غالبًا INIT_FAILED (المصدر مرفوض) أو صامت. راجع قيم peak أعلاه.");
        }
    }

    private void runId() throws Exception {
        AdbStream s = AdbMgr.get(this).openStream("shell:id");
        StringBuilder sb = new StringBuilder();
        try (InputStream in = s.openInputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n));
        }
        log("نتيجة id:\n" + sb);
        if (sb.toString().contains("uid=2000") || sb.toString().contains("shell"))
            log("✓✓ صلاحية shell مؤكّدة — الخطوة ١ نجحت!");
    }

    private void doConnectAndId() throws Exception {
        String ptxt = connPort.getText().toString().trim();
        if (ptxt.isEmpty()) { log("اكتب منفذ الاتصال من الصفحة الرئيسية أولًا، أو استخدم «إقران + اتصال تلقائي»."); return; }
        int port = Integer.parseInt(ptxt);
        String h = host();
        log("جارِ الاتصال على " + h + ":" + port + " …");
        boolean ok = AdbMgr.get(this).connect(h, port);
        log(ok ? "✓ اتصال ناجح" : "✗ فشل الاتصال");
        if (!ok) return;
        runId();
    }

    // ----- أدوات -----
    private void run(ThrowingRunnable r) {
        new Thread(() -> {
            try { r.run(); }
            catch (Throwable t) { log("خطأ: " + t); }
        }).start();
    }

    interface ThrowingRunnable { void run() throws Exception; }

    private void log(String s) {
        runOnUiThread(() -> out.setText(out.getText() + "\n" + s));
    }

    private TextView title(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(ContextCompat.getColor(this, R.color.gold));
        v.setTextSize(22);
        v.setTypeface(v.getTypeface(), android.graphics.Typeface.BOLD);
        return v;
    }
    private TextView hint(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(ContextCompat.getColor(this, R.color.sub));
        v.setTextSize(12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4); lp.bottomMargin = dp(10);
        v.setLayoutParams(lp);
        return v;
    }
    private EditText field(String hintText, int type) {
        EditText e = new EditText(this);
        e.setHint(hintText);
        e.setInputType(type);
        e.setTextColor(ContextCompat.getColor(this, R.color.ink));
        e.setHintTextColor(ContextCompat.getColor(this, R.color.sub));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(6);
        e.setLayoutParams(lp);
        return e;
    }
    private Button btn(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setTextColor(ContextCompat.getColor(this, R.color.bg));
        b.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.gold));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }
    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
