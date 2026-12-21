package ly.emad.zil;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * الذكاء الاصطناعي عبر Google Gemini: قراءة العربي من الصور، تحويل الصوتيات لنص، وتلخيص المحادثات.
 * مفتاح واحد مجاني من aistudio.google.com يكفي للثلاثة. يحتاج إنترنت.
 */
final class Ai {
    static final String MODEL = "gemini-2.5-flash";

    static final String OCR_PROMPT = "اكتب كل النص الموجود في هذه الصورة حرفياً كما هو، عربي وإنجليزي وأرقام، "
            + "بنفس ترتيب الأسطر. لا تضف أي شرح أو مقدمة أو تنسيق.";
    static final String VOICE_PROMPT = "اكتب نص هذه الرسالة الصوتية حرفياً كما قيلت، باللهجة نفسها (غالباً ليبية). "
            + "اكتب الأرقام بالأرقام. لا تضف أي شرح أو مقدمة.";
    static final String SUMMARY_PROMPT = "هذه رسائل محادثة واتساب، كل سطر: الوقت - المرسل: الرسالة. "
            + "لخّصها بالعربي في 3 إلى 6 نقاط قصيرة جداً تبدأ كل واحدة بـ «• »، وركّز على المطلوب مني والمواعيد "
            + "والأرقام والمبالغ. بعدها سطر يبدأ بـ «المطلوب منك:» لو فيه شي مطلوب. بدون أي مقدمة.\n\n";

    static final class AiException extends Exception {
        AiException(String m) { super(m); }
    }

    private Ai() {}

    static String key(Context c) {
        return c.getSharedPreferences("zil", Context.MODE_PRIVATE).getString("geminiKey", "").trim();
    }

    static boolean ready(Context c) { return !key(c).isEmpty(); }

    static String text(Context c, String prompt) throws AiException { return call(c, body(prompt, null, null)); }

    static String withFile(Context c, String prompt, byte[] data, String mime) throws AiException {
        return call(c, body(prompt, data, mime));
    }

    /** جسم الطلب: نص، ومعاه ملف (صورة أو صوت) لو موجود. */
    static String body(String prompt, byte[] data, String mime) {
        try {
            JSONArray parts = new JSONArray();
            if (data != null) {
                parts.put(new JSONObject().put("inline_data", new JSONObject()
                        .put("mime_type", mime).put("data", Base64.encodeToString(data, Base64.NO_WRAP))));
            }
            parts.put(new JSONObject().put("text", prompt));
            return new JSONObject()
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                    .put("generationConfig", new JSONObject().put("temperature", 0.1))
                    .toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** نص الرد، أو رسالة خطأ واضحة بالعربي. */
    static String parse(int code, String json) throws AiException {
        try {
            JSONObject o = new JSONObject(json);
            if (o.has("error")) {
                JSONObject e = o.getJSONObject("error");
                String status = e.optString("status");
                if (code == 400 && e.optString("message").toLowerCase().contains("api key"))
                    throw new AiException("مفتاح Gemini غير صحيح. راجعه من الإعدادات.");
                if (code == 403 || "PERMISSION_DENIED".equals(status))
                    throw new AiException("المفتاح مرفوض أو الخدمة غير متاحة في بلدك بدون VPN.");
                if (code == 429) throw new AiException("وصلت حد الاستخدام المجاني. جرّب بعد شوية.");
                throw new AiException("خطأ من Gemini: " + e.optString("message"));
            }
            JSONArray cands = o.optJSONArray("candidates");
            if (cands == null || cands.length() == 0) throw new AiException("ما رجعش رد. جرّب مرة ثانية.");
            JSONObject content = cands.getJSONObject(0).optJSONObject("content");
            JSONArray parts = content == null ? null : content.optJSONArray("parts");
            StringBuilder out = new StringBuilder();
            if (parts != null) for (int i = 0; i < parts.length(); i++) out.append(parts.getJSONObject(i).optString("text"));
            String t = out.toString().trim();
            if (t.isEmpty()) throw new AiException("الرد فاضي. ممكن الملف ما فيهوش كلام.");
            return t;
        } catch (JSONException e) {
            throw new AiException("رد غير مفهوم من الخادم (" + code + ").");
        }
    }

    private static String call(Context c, String body) throws AiException {
        String key = key(c);
        if (key.isEmpty()) throw new AiException("حط مفتاح Gemini من الإعدادات أول.");
        HttpURLConnection h = null;
        try {
            URL u = new URL("https://generativelanguage.googleapis.com/v1beta/models/" + MODEL + ":generateContent");
            h = (HttpURLConnection) u.openConnection();
            h.setConnectTimeout(20000);
            h.setReadTimeout(120000);
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            h.setRequestProperty("x-goog-api-key", key);
            try (OutputStream o = h.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            return parse(code, in == null ? "{}" : read(in));
        } catch (IOException e) {
            throw new AiException("ما فيش اتصال بالإنترنت، أو الخادم ما ردش.");
        } finally {
            if (h != null) h.disconnect();
        }
    }

    static String read(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int r;
        while ((r = in.read(buf)) > 0) b.write(buf, 0, r);
        return b.toString(StandardCharsets.UTF_8.name());
    }

    static String mimeOf(String path) {
        String p = path.toLowerCase();
        if (p.endsWith(".opus") || p.endsWith(".ogg")) return "audio/ogg";
        if (p.endsWith(".m4a") || p.endsWith(".aac")) return "audio/aac";
        if (p.endsWith(".mp3")) return "audio/mp3";
        if (p.endsWith(".wav")) return "audio/wav";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".webp")) return "image/webp";
        return "image/jpeg";
    }
}
