package ly.emad.sada;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaRecorder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** إعدادات التطبيق وفهرس التسجيلات (SharedPreferences + ملف JSON). */
public class Store {

    private static final String PREFS = "sada";
    // الصيغ
    public static final int FMT_OPUS = 0, FMT_AMR_WB = 1, FMT_AMR_NB = 2, FMT_AAC = 3;
    // الجودة
    public static final int Q_NORMAL = 0, Q_HIGH = 1, Q_MAX = 2;
    /** Opus الافتراضي (HD): 24 كيلوهرتز و16 كيلوبت — نفس وضوح الكلام اللي في 24 كيلوبت (مقاس بالتفريغ) وأصغر. */
    public static final int OPUS_RATE = 24000, OPUS_BITRATE = 16000;
    // ترتيب مصادر الصوت — MIC أولًا (وضع ميكروفون كيوب المُثبت أنه يسجّل على S25).
    // VOICE_COMMUNICATION يُكتَم على S25 أثناء المكالمة، فأُخّر. VOICE_CALL أخيرًا (يحتاج صلاحية).
    // مع خدمة الإتاحة (الإعفاء من الكتم): VOICE_RECOGNITION أولًا (مصدر Cube مع الموصّل).
    public static final int[] SOURCES = {
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_CALL
    };

    public static final String[] SOURCE_NAMES = {
            "تمييز الصوت (VOICE_RECOGNITION)",
            "اتصال صوتي (VOICE_COMMUNICATION)",
            "الميكروفون (MIC)",
            "مكالمة (VOICE_CALL)"
    };

    private final SharedPreferences sp;
    private final Context ctx;

    public Store(Context c) {
        this.ctx = c.getApplicationContext();
        this.sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ----- الإعدادات -----
    public int format() { return sp.getInt("format", FMT_OPUS); }
    public void setFormat(int f) { sp.edit().putInt("format", f).apply(); }

    public int quality() { return sp.getInt("quality", Q_HIGH); }
    public void setQuality(int q) { sp.edit().putInt("quality", q).apply(); }

    /** فهرس مصدر الصوت الحالي داخل SOURCES. */
    public int sourceIndex() { return sp.getInt("srcIdx", 0); }
    public void setSourceIndex(int i) { sp.edit().putInt("srcIdx", Math.max(0, Math.min(SOURCES.length - 1, i))).apply(); }
    public int currentSource() { return SOURCES[sourceIndex()]; }
    public String sourceName() { return SOURCE_NAMES[sourceIndex()]; }
    public void nextSource() { setSourceIndex((sourceIndex() + 1) % SOURCES.length); }

    /** هل جرى تأكيد وضوح الطرفين من المستخدم؟ */
    public boolean sourceVerified() { return sp.getBoolean("srcVerified", false); }
    public void setSourceVerified(boolean v) { sp.edit().putBoolean("srcVerified", v).apply(); }

    public boolean recordApp(String pkgKey, boolean def) { return sp.getBoolean("app_" + pkgKey, def); }
    public void setRecordApp(String pkgKey, boolean on) { sp.edit().putBoolean("app_" + pkgKey, on).apply(); }

    /** v0.80: طريقة كيوب/ACR (الموصّل + مصدر التعرف على الصوت) صارت هي المسار الوحيد لمكالمات الخط. */
    public void migrateV80() {
        if (sp.getInt("mig", 0) >= 80) return;
        sp.edit().putBoolean("autoNativeProbe", false).putBoolean("useAdbLine", false)
                .putBoolean("useShizuku", false).putBoolean("speakerLine", false)
                .putBoolean("forceComm", false).putInt("srcIdx", 0).putInt("mig", 80).apply();
    }

    /** الجهاز يورّي عدّاد المكالمة للموصّل (عشان نعرفوا المكالمة اللي ما تمّش الرد عليها بثقة). */
    public boolean answerSeenEver() { return sp.getBoolean("answerSeen", false); }
    public void setAnswerSeen() { if (!answerSeenEver()) sp.edit().putBoolean("answerSeen", true).apply(); }

    // ----- قواعد التسجيل -----
    public int ruleMode() { return sp.getInt("ruleMode", Rules.ALL); }
    public void setRuleMode(int m) { sp.edit().putInt("ruleMode", m).apply(); }
    public java.util.List<String> ruleList() {
        java.util.List<String> out = new java.util.ArrayList<>();
        try { JSONArray a = new JSONArray(sp.getString("ruleList", "[]")); for (int i = 0; i < a.length(); i++) out.add(a.getString(i)); } catch (Exception ignore) {}
        return out;
    }
    public void setRuleList(java.util.List<String> l) { sp.edit().putString("ruleList", new JSONArray(l).toString()).apply(); }
    public boolean shouldRecord(String number, String name) { return Rules.shouldRecord(ruleMode(), ruleList(), number, name); }

    // ----- التفريغ لنص -----
    /** مفتاح Gemini الخاص بالمستخدم (يلصقه في الإعدادات، نفس اللي في ناسخ). ما يطلعش من الجوال إلا لقوقل. */
    public String geminiKey() { return sp.getString("gemKey", "").trim(); }
    public void setGeminiKey(String k) { sp.edit().putString("gemKey", k == null ? "" : k.trim()).apply(); }
    /** تفريغ بـ Gemini لما فيه نت (اختيار المستخدم)، وإلا المحرك الداخلي. */
    public boolean geminiOn() { return sp.getBoolean("gemOn", true); }
    public void setGeminiOn(boolean on) { sp.edit().putBoolean("gemOn", on).apply(); }

    /** صدى 8: التسجيلات تتضغط بـ8 كيلوبت بعد المكالمة (الافتراضي مفعّل). */
    public boolean sada8() { return sp.getBoolean("sada8", true); }
    public void setSada8(boolean on) { sp.edit().putBoolean("sada8", on).apply(); }
    /** حجم صدى 8 بالكيلوبت: 8 (الافتراضي، 58 كيلو للدقيقة)، 12، 16، أو 24. */
    public int sada8Kbps() { int k = sp.getInt("sada8Kbps", 8); return k == 12 || k == 16 || k == 24 ? k : 8; }
    public void setSada8Kbps(int k) { sp.edit().putInt("sada8Kbps", k == 12 || k == 16 || k == 24 ? k : 8).apply(); }
    public boolean contactsAsked() { return sp.getBoolean("contactsAsked", false); }
    public void setContactsAsked() { sp.edit().putBoolean("contactsAsked", true).apply(); }

    /** عرض الشريحة في القائمة: 0 الاثنين، 1 الرقم، 2 الأيقونة، 3 لا شي. */
    public int simShow() { return sp.getInt("simShow", Sims.SHOW_BOTH); }
    public void setSimShow(int m) { sp.edit().putInt("simShow", Math.max(0, Math.min(3, m))).apply(); }

    /** ترتيب التبويبات (أرقام Tabs) والمخفية منها. */
    public java.util.List<Integer> tabOrder() { return Tabs.parseOrder(sp.getString("tabOrder", "")); }
    public void setTabOrder(java.util.List<Integer> l) { sp.edit().putString("tabOrder", Tabs.joinOrder(l)).apply(); }
    public java.util.Set<Integer> hiddenTabs() {
        java.util.Set<Integer> h = new java.util.HashSet<>();
        for (int i : Tabs.parseOrder(sp.getString("tabHidden", ""))) h.add(i);
        return h;
    }
    public void setHiddenTabs(java.util.Set<Integer> h) { sp.edit().putString("tabHidden", Tabs.joinOrder(new java.util.ArrayList<>(h))).apply(); }
    /** التبويبات اللي تبان بالترتيب (على الأقل وحدة). */
    public java.util.List<Integer> visibleTabs() { return Tabs.visible(tabOrder(), hiddenTabs()); }

    /** كيوب: نعرضوا حتى ملفات الرنين اللي ما فيهاش كلام؟ */
    public boolean showRings() { return sp.getBoolean("showRings", false); }
    public void setShowRings(boolean on) { sp.edit().putBoolean("showRings", on).apply(); }

    /** من 1.03: التفريغ بالزر بس، إلا لو شغّلت التلقائي من الإعدادات (مفتاح جديد، فالقديم المشغول ما يتنقلش). */
    /** التفريغ بعد كل مكالمة: مقفول دايماً إلا لو شغّلته بيدك. مفتاح جديد حتى أي تشغيل قديم (autoTx / autoTx2) ما يرجعش مع التحديث. */
    public boolean autoTranscribe() { return sp.getBoolean("autoTx3", false); }
    public void setAutoTranscribe(boolean on) { sp.edit().putBoolean("autoTx3", on).apply(); }

    /** يمسح تسجيلات صدى الأقدم من المدة المختارة، ويخلي المفضلة. يرجع عدد الممسوح. */
    public synchronized int cleanup() {
        int days = autoDeleteDays();
        if (days <= 0) return 0;
        java.util.List<Rec> list = all();
        java.util.List<Rec> gone = Rules.toClean(list, System.currentTimeMillis(), days, r -> r.time, r -> r.favorite);
        if (gone.isEmpty()) return 0;
        for (Rec r : gone) {
            try { if (r.file != null && !r.file.startsWith("content://")) new File(r.file).delete(); } catch (Exception ignore) {}
            PublicCopy.delete(ctx, r);
            Transcripts.delete(ctx, r.file);
        }
        list.removeAll(gone);
        saveAll(list);
        return gone.size();
    }

    public boolean recordLine() { return sp.getBoolean("rec_line", true); }
    public void setRecordLine(boolean on) { sp.edit().putBoolean("rec_line", on).apply(); }

    public boolean floatingButton() { return sp.getBoolean("floating", false); }
    public void setFloatingButton(boolean on) { sp.edit().putBoolean("floating", on).apply(); }

    /** أوامر سامسونج لفتح التقاط صوت المكالمة (طريقة كيوب). */
    public boolean samsungIncallMode() { return sp.getBoolean("incallMode", true); }
    public void setSamsungIncallMode(boolean on) { sp.edit().putBoolean("incallMode", on).apply(); }

    /** فرض وضع الاتصال أثناء التسجيل (قد يحسّن الالتقاط على بعض الأجهزة). */
    public boolean forceCommMode() { return false; } // 0.90: مقفول نهائياً — التسجيل بالموصّل فقط، بدون تصحيح لاسلكي ولا خيارات مطور
    public void setForceCommMode(boolean on) { sp.edit().putBoolean("forceComm", on).apply(); }

    /** تشغيل السبيكر تلقائيًا لمكالمات الخط (الطريقة المضمونة لالتقاط الطرفين). */
    // السبيكر لا يُجبَر افتراضيًا (مطابق لوضع ميكروفون كيوب). لو الطرف الثاني خافت، فعّله من الإعدادات.
    public boolean speakerForLine() { return false; } // 0.90: مقفول نهائياً — التسجيل بالموصّل فقط، بدون تصحيح لاسلكي ولا خيارات مطور
    public void setSpeakerForLine(boolean on) { sp.edit().putBoolean("speakerLine", on).apply(); }

    /** استخدام Shizuku (صلاحيات shell) لتسجيل مكالمات الخط بالطرفين. */
    public boolean useShizuku() { return false; } // 0.90: مقفول نهائياً — التسجيل بالموصّل فقط، بدون تصحيح لاسلكي ولا خيارات مطور
    public void setUseShizuku(boolean on) { sp.edit().putBoolean("useShizuku", on).apply(); }

    // الافتراضي الآن: مسار Cube (MediaRecorder + مصادر سامسونج + سبيكر) — بلا خيارات مطور، بلا روت.
    // ADB صار اختياريًا متقدمًا لمن يريد VOICE_CALL النقي عبر shell.
    public boolean useAdbLine() { return false; } // 0.90: مقفول نهائياً — التسجيل بالموصّل فقط، بدون تصحيح لاسلكي ولا خيارات مطور
    public void setUseAdbLine(boolean on) { sp.edit().putBoolean("useAdbLine", on).apply(); }

    // وضع الفحص التلقائي للمحرك الأصلي: يشغّل المُكتشِف تلقائياً مع بداية مكالمة الخط
    public boolean autoNativeProbe() { return false; } // 0.90: مقفول نهائياً — التسجيل بالموصّل فقط، بدون تصحيح لاسلكي ولا خيارات مطور
    public void setAutoNativeProbe(boolean on) { sp.edit().putBoolean("autoNativeProbe", on).apply(); }

    // وضع TCP الدائم (127.0.0.1:5555) — يعمل بدون واي فاي حتى إعادة التشغيل
    public boolean tcpMode() { return sp.getBoolean("tcpMode", false); }
    public void setTcpMode(boolean on) { sp.edit().putBoolean("tcpMode", on).apply(); }

    // التشغيل التلقائي بعد الريستارت (صدى يشغّل التصحيح اللاسلكي بنفسه عبر WRITE_SECURE_SETTINGS)
    public boolean autoStart() { return sp.getBoolean("autoStart", false); }
    public void setAutoStart(boolean on) { sp.edit().putBoolean("autoStart", on).apply(); }

    // رفع مستوى صوتي (الصادر) مقابل الطرف الثاني، نسبة مئوية. 100 = متساوٍ، 180 = أعلى بـ1.8×
    public int micBoost() { return sp.getInt("micBoost", 180); }
    public void setMicBoost(int pct) { sp.edit().putInt("micBoost", Math.max(100, Math.min(400, pct))).apply(); }

    /** فهرس مصدر MIC داخل SOURCES. */
    public int micSourceIndex() {
        for (int i = 0; i < SOURCES.length; i++) if (SOURCES[i] == MediaRecorder.AudioSource.MIC) return i;
        return 0;
    }

    public boolean biometricLock() { return sp.getBoolean("biometric", false); }
    public void setBiometricLock(boolean on) { sp.edit().putBoolean("biometric", on).apply(); }

    public int autoDeleteDays() { return sp.getInt("autoDelete", 0); } // 0 = لا حذف
    public void setAutoDeleteDays(int d) { sp.edit().putInt("autoDelete", d).apply(); }

    public boolean onboarded() { return sp.getBoolean("onboarded", false); }
    public void setOnboarded(boolean v) { sp.edit().putBoolean("onboarded", v).apply(); }

    /** دمج تسجيلات مكالمات الخط من مسجّل سامسونج داخل المكتبة. */
    public boolean mergeSamsung() { return sp.getBoolean("mergeSamsung", true); }
    public void setMergeSamsung(boolean on) { sp.edit().putBoolean("mergeSamsung", on).apply(); }

    /** مجلد تسجيلات مختار يدويًا (SAF tree URI) — عادةً مجلد كيوب. */
    public String safTree() { return sp.getString("safTree", null); }
    public void setSafTree(String uri) { sp.edit().putString("safTree", uri).apply(); }

    // ----- بيانات تنظيم لتسجيلات سامسونج الخارجية (مفتاحها مسار الملف) -----
    private File extMetaFile() { return new File(ctx.getFilesDir(), "ext_meta.json"); }

    private synchronized JSONObject extRoot() {
        try {
            File f = extMetaFile();
            if (f.exists()) return new JSONObject(Io.readText(f));
        } catch (Exception ignore) {}
        return new JSONObject();
    }

    /** معلومات كل الملفات الخارجية من قراءة وحدة للملف. */
    public synchronized void applyExtMeta(List<Rec> list) {
        try {
            JSONObject root = extRoot();
            for (Rec r : list) {
                if (!r.external) continue;
                JSONObject o = root.optJSONObject(r.file);
                if (o == null) continue;
                r.favorite = o.optBoolean("favorite");
                r.secret = o.optBoolean("secret");
                r.category = o.optString("category");
                r.note = o.optString("note");
            }
        } catch (Exception ignore) {}
    }

    public synchronized void applyExtMeta(Rec r) {
        try {
            JSONObject root = extRoot();
            JSONObject o = root.optJSONObject(r.file);
            if (o == null) return;
            r.favorite = o.optBoolean("favorite");
            r.secret = o.optBoolean("secret");
            r.category = o.optString("category");
            r.note = o.optString("note");
        } catch (Exception ignore) {}
    }

    public synchronized void saveExtMeta(Rec r) {
        try {
            JSONObject root = extRoot();
            JSONObject o = new JSONObject();
            o.put("favorite", r.favorite);
            o.put("secret", r.secret);
            o.put("category", r.category);
            o.put("note", r.note);
            root.put(r.file, o);
            Io.writeText(extMetaFile(), root.toString());
        } catch (Exception ignore) {}
    }

    /** مكتبة مدمجة: تسجيلات صدى + تسجيلات سامسونج (إن فُعّل الدمج)، مرتبة بالأحدث. */
    public List<Rec> merged() {
        List<Rec> list = all();
        int own = list.size(), sam = 0, saf = 0;
        if (mergeSamsung()) {
            try { List<Rec> x = new SamsungLibrary(ctx).scan(); sam = x.size(); list.addAll(x); } catch (Exception ignore) {}
        }
        if (safTree() != null) {
            try { List<Rec> x = new SafLibrary(ctx).scan(); saf = x.size(); list.addAll(x); } catch (Exception ignore) {}
        }
        Diag.log(ctx, "مكتبة", "صدى=" + own + " سامسونج/مجلدات=" + sam + " مجلد_مختار(كيوب)=" + saf);
        applyExtMeta(list);
        ExtDurations.apply(ctx, list);
        // أزل التكرارات بنفس المسار
        // ونفس الملف لو وصلناله مرتين (مجلد معتاد + مجلد مختار): بالاسم والحجم
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        java.util.HashSet<String> seenExt = new java.util.HashSet<>();
        List<Rec> dedup = new ArrayList<>();
        for (Rec r : list) {
            if (r.file == null || !seen.add(r.file)) continue;
            if (r.external && !seenExt.add(extKey(r))) continue;
            dedup.add(r);
        }
        java.util.Collections.sort(dedup, (a, b) -> Long.compare(b.time, a.time));
        synchronized (CACHE) { CACHE.clear(); for (Rec r : dedup) CACHE.put(r.file, r); }
        return dedup;
    }

    /** اسم الملف + حجمه، لمسار عادي أو content:// */
    static String extKey(Rec r) {
        String f = r.file;
        try { if (f.startsWith("content://")) f = java.net.URLDecoder.decode(f, "UTF-8"); } catch (Exception ignore) {}
        int k = Math.max(f.lastIndexOf('/'), f.lastIndexOf(':'));
        return f.substring(k + 1).toLowerCase(java.util.Locale.ROOT) + "#" + r.sizeBytes;
    }

    /** آخر مكتبة مدمجة (حتى يفتح المشغل والقص في لمح البصر بدون فحص مجلدات كيوب/سامسونج من جديد). */
    private static final java.util.Map<String, Rec> CACHE = new java.util.HashMap<>();

    /** المكتبة كما شافها المستخدم آخر مرة (بدون فحص المجلدات من جديد). */
    public List<Rec> library() {
        List<Rec> out;
        synchronized (CACHE) { out = new ArrayList<>(CACHE.values()); }
        if (out.isEmpty()) return merged();
        java.util.HashSet<String> have = new java.util.HashSet<>();
        for (Rec r : out) have.add(r.file);
        for (Rec r : all()) if (!have.contains(r.file)) out.add(r);
        java.util.Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    /** يلقى التسجيل بسرعة: الذاكرة ← فهرس صدى ← (آخر حل) فحص المكتبة كاملة. */
    public Rec find(String path) {
        if (path == null) return null;
        for (Rec r : all()) if (path.equals(r.file)) return r;
        synchronized (CACHE) { Rec c = CACHE.get(path); if (c != null) return c; }
        for (Rec r : merged()) if (path.equals(r.file)) return r;
        return null;
    }

    // ----- فهرس التسجيلات -----
    public File recDir() {
        File d = new File(ctx.getFilesDir(), "recordings");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private File indexFile() { return new File(ctx.getFilesDir(), "recordings.json"); }

    public synchronized List<Rec> all() {
        List<Rec> out = new ArrayList<>();
        try {
            File f = indexFile();
            if (!f.exists()) return out;
            String s = Io.readText(f);
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) out.add(Rec.fromJson(a.getJSONObject(i)));
        } catch (Exception ignore) {}
        return out;
    }

    /** الشاشة المفتوحة تسمع هنا: أي تسجيل ينحفظ أو يتبدل يبان على طول بدون ما تعاود تفتح. */
    static volatile Runnable listener;

    public synchronized void saveAll(List<Rec> list) {
        try {
            JSONArray a = new JSONArray();
            for (Rec r : list) a.put(r.toJson());
            Io.writeText(indexFile(), a.toString());
        } catch (Exception ignore) {}
        Runnable l = listener;
        if (l != null) try { l.run(); } catch (Throwable ignore) {}
    }

    public synchronized void add(Rec r) {
        List<Rec> list = all();
        list.add(0, r);
        saveAll(list);
    }

    public synchronized void update(Rec r) {
        List<Rec> list = all();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).file != null && list.get(i).file.equals(r.file)) {
                if ((r.pub == null || r.pub.isEmpty()) && list.get(i).pub != null) { r.pub = list.get(i).pub; r.pubSig = list.get(i).pubSig; }
                list.set(i, r);
                break;
            }
        }
        saveAll(list);
        syncCopyLater(r);
    }

    /** نسخة الكمبيوتر تتجدد بعد أي تغيير (اسم، رقم، قفل بالبصمة) في الخلفية. */
    private static final java.util.concurrent.ExecutorService COPY = java.util.concurrent.Executors.newSingleThreadExecutor();

    void syncCopyLater(Rec r) {
        if (r == null || r.external || r.file == null) return;
        final String file = r.file;
        COPY.execute(() -> {
            try {
                Rec x = null;
                for (Rec y : all()) if (file.equals(y.file)) { x = y; break; }
                if (x != null && PublicCopy.sync(ctx, x)) setPub(x.file, x.pub, x.pubSig);
            } catch (Throwable ignore) {}
        });
    }

    /** كل التسجيلات في طابور النسخ (نفس الخيط، فما يتكررش ملف). */
    void syncAllLater() {
        COPY.execute(() -> { try { PublicCopy.syncAll(ctx, this); } catch (Throwable ignore) {} });
    }

    /** التسجيل اتبدل ملفه (صدى 8): نبدلوا المسار في الفهرس ونحطوا البيانات الجديدة. */
    public synchronized void replaceFile(String oldFile, Rec r) {
        List<Rec> list = all();
        for (int i = 0; i < list.size(); i++) {
            Rec x = list.get(i);
            if (x.file != null && x.file.equals(oldFile)) {
                x.file = r.file; x.sizeBytes = r.sizeBytes; x.durationMs = r.durationMs;
                if (r.name != null && !r.name.isEmpty()) x.name = r.name;
                if (r.number != null && !r.number.isEmpty()) x.number = r.number;
                x.video = x.video || r.video;
                r.favorite = x.favorite; r.note = x.note; r.category = x.category; r.secret = x.secret; r.pub = x.pub; r.pubSig = x.pubSig;
                break;
            }
        }
        saveAll(list);
    }

    public synchronized boolean setPub(String file, String pub, String sig) {
        List<Rec> list = all();
        for (Rec x : list) if (x.file != null && x.file.equals(file)) { x.pub = pub == null ? "" : pub; x.pubSig = sig == null ? "" : sig; saveAll(list); return true; }
        // التسجيل انمسح وإحنا نحطوا نسخته: نمسحوها هي كمان
        if (pub != null && !pub.isEmpty()) { Rec g = new Rec(); g.pub = pub; PublicCopy.delete(ctx, g); }
        return false;
    }

    /** يكمل رقم واسم تسجيل بدون ما يمس باقي بياناته. */
    public synchronized boolean setSim(String file, String acc) {
        List<Rec> list = all();
        for (Rec x : list) if (x.file != null && x.file.equals(file)) {
            if (acc == null || acc.equals(x.sim)) return false;
            x.sim = acc;
            saveAll(list);
            return true;
        }
        return false;
    }

    public synchronized boolean setCaller(String file, String number, String name) {
        List<Rec> list = all();
        for (Rec x : list) if (x.file != null && x.file.equals(file)) {
            if (number != null && !number.isEmpty()) x.number = number;
            if (name != null && !name.isEmpty()) x.name = name;
            saveAll(list);
            syncCopyLater(x);
            return true;
        }
        return false;
    }

    public synchronized void delete(Rec r) {
        List<Rec> list = all();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).file != null && list.get(i).file.equals(r.file)) { PublicCopy.delete(ctx, list.get(i)); list.remove(i); }
        }
        PublicCopy.delete(ctx, r);
        saveAll(list);
        try { new File(r.file).delete(); } catch (Exception ignore) {}
        Transcripts.delete(ctx, r.file);
    }
}
