package ly.emad.sada;

import org.json.JSONException;
import org.json.JSONObject;

/** تسجيل مكالمة واحد مع بياناته. */
public class Rec {
    public String file;      // المسار الكامل لملف الصوت
    public String name;      // اسم المتصل أو الرقم
    public String number;    // الرقم إن توفر
    public String source;    // خط | واتساب | تيلجرام | ماسنجر | فايبر
    public String line;      // اسم الخط (للمكالمات العادية)
    public boolean incoming; // وارد/صادر
    public long time;        // وقت البداية
    public long durationMs;  // المدة
    public long sizeBytes;   // الحجم
    public boolean favorite;
    public boolean secret;
    public boolean silent;    // لم يُلتقط صوت (مصدر صامت)
    public boolean external;  // من مسجّل سامسونج (وقت التشغيل فقط، لا يُحفظ في الفهرس)
    public String category = "";
    public String note = "";
    public boolean video;     // مكالمة فيديو (نسجلوا صوتها بس)
    public String pub = "";   // نسخة الكمبيوتر في Recordings/صدى (content://)
    public String pubSig = ""; // حجم ووقت الملف الأصلي لما انحطت النسخة
    public String sim = "";
    public String appVar = ""; // نسخة التطبيق: العادي / المكرّر (Dual Messenger) / أعمال   // حساب الاتصال (الشريحة) من سجل المكالمات — لمكالمات الخط
    public transient int talk = -1; // كيوب: 1 فيها كلام، 0 رنين بس/ما ردّوش، -1 ما انفحصتش (وقت التشغيل بس)
    public boolean edited;    // نسخة معدّلة (قص/حذف أجزاء/دمج) — تظهر في تبويب «المعدلة»

    public Rec() {}

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("file", file);
        o.put("name", name == null ? "" : name);
        o.put("number", number == null ? "" : number);
        o.put("source", source == null ? "" : source);
        o.put("line", line == null ? "" : line);
        o.put("incoming", incoming);
        o.put("time", time);
        o.put("durationMs", durationMs);
        o.put("sizeBytes", sizeBytes);
        o.put("favorite", favorite);
        o.put("secret", secret);
        o.put("silent", silent);
        o.put("category", category);
        o.put("note", note);
        o.put("edited", edited);
        o.put("video", video);
        o.put("pub", pub == null ? "" : pub);
        o.put("pubSig", pubSig == null ? "" : pubSig);
        o.put("sim", sim == null ? "" : sim);
        o.put("appVar", appVar == null ? "" : appVar);
        return o;
    }

    public static Rec fromJson(JSONObject o) {
        Rec r = new Rec();
        r.file = o.optString("file");
        r.name = o.optString("name");
        r.number = o.optString("number");
        r.source = o.optString("source");
        r.line = o.optString("line");
        r.incoming = o.optBoolean("incoming");
        r.time = o.optLong("time");
        r.durationMs = o.optLong("durationMs");
        r.sizeBytes = o.optLong("sizeBytes");
        r.favorite = o.optBoolean("favorite");
        r.secret = o.optBoolean("secret");
        r.silent = o.optBoolean("silent");
        r.category = o.optString("category");
        if ("شغل".equals(r.category)) r.category = "عمل"; // اسم التصنيف القديم قبل 1.04
        r.note = o.optString("note");
        r.edited = o.optBoolean("edited");
        r.video = o.optBoolean("video");
        r.pub = o.optString("pub");
        r.pubSig = o.optString("pubSig");
        r.sim = o.optString("sim");
        r.appVar = o.optString("appVar");
        return r;
    }
}
