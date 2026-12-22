package ly.emad.sada;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * التفريغ بـ Gemini لما فيه نت (أدق للهجة)، بمفتاح المستخدم نفسه المحفوظ في الإعدادات.
 * الصوت يمشي لقوقل بس لما المستخدم يحط مفتاحه ويفعّل الخيار. لو ما فيش نت أو فشل: المحرك الداخلي.
 */
public final class GeminiAsr {
    private GeminiAsr() {}

    /** للاختبار: سيرفر محلي بدل قوقل. */
    static volatile String BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
    static final String[] MODELS = {"gemini-flash-latest", "gemini-2.5-flash", "gemini-flash-lite-latest"};
    public static volatile String lastError;

    static final String PROMPT =
            "فرّغ تسجيل المكالمة الهاتفية هذا كلمة بكلمة كما قيل بالضبط، باللهجة الليبية الشرقية (بنغازي). "
            + "اكتب الكلام بنفس كلمات اللهجة (مثل: شن، شنو، توا، باهي، هلبا، نبي، زعما، لين، ما فيش، غدوة، العشية، قداش) "
            + "ولا تحوّله للفصحى ولا تصحّحه ولا تلخّصه. لا تكتب أي كلام غير مسموع: تجاهل السكوت والرنين والضجة والموسيقى، "
            + "ولا تكرر جملة. الأرقام والمبالغ اكتبها كما قيلت. قسّم الكلام لمقاطع قصيرة حسب المتكلم والتوقيت. "
            + "أرجع JSON فقط: مصفوفة عناصر {\"start\":\"دد:ثث\",\"end\":\"دد:ثث\",\"speaker\":1 أو 2,\"text\":\"...\"}. "
            + "لو ما فيش كلام أرجع [].";

    static boolean enabled(Context c) {
        Store st = new Store(c);
        return st.geminiOn() && !st.geminiKey().isEmpty();
    }

    static boolean online(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Throwable t) { return false; }
    }

    /** الملف كما هو لو Ogg/MP3/WAV/AAC، وإلا نحولوه Opus صغير. يرجع {ملف، نوع}. */
    private static Object[] audioFor(Context c, String path) throws Exception {
        String n = path.toLowerCase(java.util.Locale.ROOT);
        if (!path.startsWith("content://")) {
            if (n.endsWith(".ogg") || n.endsWith(".opus")) return new Object[]{new File(path), "audio/ogg"};
            if (n.endsWith(".mp3")) return new Object[]{new File(path), "audio/mp3"};
            if (n.endsWith(".wav")) return new Object[]{new File(path), "audio/wav"};
            if (n.endsWith(".aac")) return new Object[]{new File(path), "audio/aac"};
        }
        AudioEdit.Pcm p = AudioEdit.decode(c, path);
        File out = new File(c.getCacheDir(), "gem_" + System.nanoTime() + ".ogg");
        AudioEdit.encode(AudioEdit.resample(p, 16000), out, Store.FMT_OPUS, 16000);
        return new Object[]{out, "audio/ogg"};
    }

    /** يرجع المقاطع، أو null مع lastError. */
    static List<Asr.Seg> transcribe(Context c, String path) {
        lastError = null;
        String key = new Store(c).geminiKey();
        if (key.isEmpty()) { lastError = "ما فيش مفتاح Gemini"; return null; }
        File tmp = null;
        try {
            Object[] a = audioFor(c, path);
            File f = (File) a[0];
            if (!f.getPath().equals(path)) tmp = f;
            if (f.length() > 18L * 1024 * 1024) { lastError = "التسجيل كبير على Gemini"; return null; }
            String b64 = Base64.encodeToString(Files.readAllBytes(f.toPath()), Base64.NO_WRAP);
            JSONObject body = new JSONObject();
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", a[1]).put("data", b64)));
            parts.put(new JSONObject().put("text", PROMPT));
            body.put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)));
            body.put("generationConfig", new JSONObject().put("temperature", 0).put("responseMimeType", "application/json"));
            byte[] req = body.toString().getBytes(StandardCharsets.UTF_8);
            for (String m : MODELS) {
                HttpURLConnection con = (HttpURLConnection) new URL(BASE + m + ":generateContent").openConnection();
                try {
                    con.setRequestMethod("POST");
                    con.setConnectTimeout(20000);
                    con.setReadTimeout(180000);
                    con.setDoOutput(true);
                    con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    con.setRequestProperty("x-goog-api-key", key);
                    try (OutputStream o = con.getOutputStream()) { o.write(req); }
                    int code = con.getResponseCode();
                    if (code == 404) { lastError = "النموذج " + m + " مش متوفر"; continue; }
                    if (code != 200) {
                        lastError = code == 400 || code == 403 ? "مفتاح Gemini مرفوض (" + code + ")" : code == 429 ? "Gemini: تعدّيت الحد المسموح (429)" : "Gemini رد بـ " + code;
                        return null;
                    }
                    String resp;
                    try (InputStream in = con.getInputStream()) { resp = new String(readAll(in), StandardCharsets.UTF_8); }
                    List<Asr.Seg> segs = parse(resp);
                    if (segs == null) { lastError = "رد Gemini مش مفهوم"; return null; }
                    return segs;
                } finally { con.disconnect(); }
            }
            return null;
        } catch (Throwable t) {
            lastError = "Gemini: " + t.getClass().getSimpleName();
            return null;
        } finally {
            if (tmp != null) tmp.delete();
        }
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[1 << 14]; int r;
        while ((r = in.read(buf)) > 0) b.write(buf, 0, r);
        return b.toByteArray();
    }

    /** رد generateContent ← مقاطع. يقبل JSON داخل ```json ... ``` كمان. */
    static List<Asr.Seg> parse(String resp) {
        try {
            JSONObject o = new JSONObject(resp);
            JSONArray cands = o.optJSONArray("candidates");
            if (cands == null || cands.length() == 0) return null;
            JSONArray ps = cands.getJSONObject(0).getJSONObject("content").getJSONArray("parts");
            StringBuilder t = new StringBuilder();
            for (int i = 0; i < ps.length(); i++) t.append(ps.getJSONObject(i).optString("text"));
            return parseSegments(t.toString());
        } catch (Throwable e) { return null; }
    }

    static List<Asr.Seg> parseSegments(String text) {
        try {
            String s = text.trim();
            int a = s.indexOf('['), b = s.lastIndexOf(']');
            if (a < 0 || b < a) return null;
            JSONArray arr = new JSONArray(s.substring(a, b + 1));
            List<Asr.Seg> out = new ArrayList<>();
            int lastSpeaker = 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.getJSONObject(i);
                String txt = Asr.clean(x.optString("text"));
                if (txt.isEmpty()) continue;
                long t0 = mmss(x.optString("start")), t1 = mmss(x.optString("end"));
                if (t1 < t0) t1 = t0;
                int sp = x.optInt("speaker", 0);
                // تبدّل المتكلم: نحط شرطة في أول المقطع عشان يبان الحوار
                if (sp > 0 && lastSpeaker > 0 && sp != lastSpeaker) txt = "— " + txt;
                if (sp > 0) lastSpeaker = sp;
                out.add(new Asr.Seg(t0, t1, txt));
            }
            return Asr.dropRepeats(new ArrayList<>(), out);
        } catch (Throwable e) { return null; }
    }

    /** «دد:ثث» أو «س:دد:ثث» أو ثواني ← مل ثانية. */
    static long mmss(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        try {
            String[] p = s.trim().split(":");
            double sec = 0;
            for (String x : p) sec = sec * 60 + Double.parseDouble(x);
            return Math.round(sec * 1000);
        } catch (Exception e) { return 0; }
    }
}
