package ly.emad.midad.smart;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import ly.emad.midad.core.Prefs;

/** AI providers, the user's encrypted key, and calls. Network only on user action. */
public final class Ai {
    private Ai() { }

    public static final class Provider {
        public final String id, name, base, keyPage;
        public final String[] models, labels;
        Provider(String id, String name, String base, String keyPage, String[] models, String[] labels) {
            this.id = id; this.name = name; this.base = base; this.keyPage = keyPage; this.models = models; this.labels = labels;
        }
        public boolean gemini() { return id.equals("gemini"); }
    }

    public static final Provider[] PROVIDERS = {
            new Provider("gemini", "Google Gemini (مفتاح مجاني)", "https://generativelanguage.googleapis.com/v1beta", "https://aistudio.google.com/apikey",
                    new String[]{"gemini-flash-latest", "gemini-2.5-flash", "gemini-flash-lite-latest", "gemini-2.5-pro"},
                    new String[]{"الأحدث، سريع وذكي", "ثابت، أقل انشغالاً", "الأخف والأسرع، حد مجاني أكبر", "الأذكى، حد مجاني أقل وأبطأ"}),
            new Provider("groq", "Groq (مفتاح مجاني)", "https://api.groq.com/openai/v1", "https://console.groq.com/keys",
                    new String[]{"llama-3.3-70b-versatile", "openai/gpt-oss-120b", "openai/gpt-oss-20b", "llama-3.1-8b-instant"},
                    new String[]{"متوازن، سريع جداً", "الأذكى", "خفيف وسريع", "الأسرع، حد مجاني أكبر"}),
            new Provider("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "https://openrouter.ai/keys",
                    new String[]{"openrouter/auto", "google/gemini-2.5-flash", "openai/gpt-4o-mini", "deepseek/deepseek-chat"},
                    new String[]{"", "", "", ""}),
            new Provider("openai", "OpenAI", "https://api.openai.com/v1", "https://platform.openai.com/api-keys",
                    new String[]{"gpt-4o-mini", "gpt-4.1-mini", "gpt-5-mini"},
                    new String[]{"رخيص وسريع", "أدق قليلاً", "الأحدث"}),
            new Provider("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "https://platform.deepseek.com/api_keys",
                    new String[]{"deepseek-chat", "deepseek-reasoner"}, new String[]{"", ""}),
            new Provider("custom", "خادم آخر متوافق مع OpenAI", "", null, new String[0], new String[0]),
    };

    public static Provider provider(String id) {
        for (Provider p : PROVIDERS) if (p.id.equals(id)) return p;
        return PROVIDERS[0];
    }

    public static Provider provider(Context c) { return provider(Prefs.s(c, "ai_provider", "gemini")); }

    public static String model(Context c) {
        Provider p = provider(c);
        String m = Prefs.s(c, "ai_model_" + p.id, "");
        if (m != null && !m.trim().isEmpty()) return m.trim();
        return p.models.length > 0 ? p.models[0] : "model-name";
    }

    public static String base(Context c) {
        Provider p = provider(c);
        String b = p.id.equals("custom") ? Prefs.s(c, "ai_url", "") : p.base;
        if (b == null) b = "";
        b = b.trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    static String keyFile(String provider) { return "ai_key_" + provider + ".bin"; }

    public static String key(Context c) { return key(c, provider(c).id); }
    public static String key(Context c, String provider) { return KeyBox.loadSecret(c, keyFile(provider), KeyBox.AI); }
    public static boolean setKey(Context c, String provider, String key) { return KeyBox.saveSecret(c, keyFile(provider), KeyBox.AI, key); }
    public static boolean hasKey(Context c) {
        String k = key(c);
        if (k == null || k.isEmpty()) return false;
        return !provider(c).id.equals("custom") || !base(c).isEmpty();
    }

    // ---------------------------------------------------------------- errors
    public static final int E_KEY = 1, E_MODEL = 2, E_BUSY = 3, E_LIMIT = 4, E_NET = 5, E_REFUSED = 6, E_OTHER = 7, E_NOKEY = 8, E_IMAGE = 9;

    public static final class AiError extends Exception {
        public final int kind;
        public AiError(int kind, String detail) { super(detail); this.kind = kind; }
        public String arabic() {
            switch (kind) {
                case E_KEY: return "المفتاح غير صحيح أو انتهت صلاحيته. راجعه في إعدادات المساعد.";
                case E_MODEL: return "النموذج أو رابط الخادم غير موجود. اختر نموذجاً آخر.";
                case E_BUSY: return "الخدمة مشغولة الآن، حاول بعد قليل.";
                case E_LIMIT: return "وصلت للحد المسموح لمفتاحك الآن، حاول لاحقاً أو اختر نموذجاً آخر.";
                case E_NET: return "لا يوجد اتصال بالإنترنت.";
                case E_REFUSED: return "رفضت الخدمة هذا الطلب.";
                case E_NOKEY: return "أضف مفتاح المساعد أولاً من الإعدادات.";
                case E_IMAGE: return "هذا النموذج لا يقرأ الصور. اختر نموذجاً يدعم الصور مثل Gemini.";
                default: return "تعذّر الوصول للمساعد الآن." + (getMessage() != null && !getMessage().isEmpty() ? " (" + shortMsg(getMessage()) + ")" : "");
            }
        }
    }

    static String shortMsg(String s) { return s.length() > 120 ? s.substring(0, 120) + "…" : s; }

    // ---------------------------------------------------------------- calls
    /** Blocking text call. Run off the main thread. */
    public static String complete(Context c, String system, String user) throws AiError {
        return call(c, system, user, null, null);
    }

    /** Blocking call with an image (JPEG bytes). */
    public static String vision(Context c, String prompt, byte[] jpeg) throws AiError {
        return call(c, "You read text from images precisely.", prompt, jpeg, "image/jpeg");
    }

    static String call(Context c, String system, String user, byte[] media, String mime) throws AiError {
        String key = key(c);
        Provider p = provider(c);
        if (key == null || key.isEmpty()) throw new AiError(E_NOKEY, "");
        String base = base(c);
        if (base.isEmpty()) throw new AiError(E_MODEL, "");
        if (user != null && user.length() > 4000) user = user.substring(0, 4000);
        String model = model(c);
        String[] chain = p.gemini() ? new String[]{model, "gemini-2.5-flash", "gemini-flash-lite-latest"} : new String[]{model};
        AiError last = null;
        for (int ci = 0; ci < chain.length; ci++) {
            if (ci > 0 && chain[ci].equals(chain[0])) continue;
            try { return clean(retrying(c, p, base, key, chain[ci], system, user, media, mime)); }
            catch (AiError e) { last = e; if (e.kind != E_BUSY) throw e; }
        }
        throw last;
    }

    static String retrying(Context c, Provider p, String base, String key, String model, String system, String user, byte[] media, String mime) throws AiError {
        long[] waits = {1000, 2500};
        for (int attempt = 0; ; attempt++) {
            try { return once(c, p, base, key, model, system, user, media, mime); }
            catch (AiError e) {
                if ((e.kind == E_BUSY || e.kind == E_LIMIT && attempt == 0) && attempt < waits.length) {
                    try { Thread.sleep(waits[attempt]); } catch (InterruptedException ie) { throw e; }
                    continue;
                }
                throw e;
            }
        }
    }

    /** Set on each call so check() can record when the key reached its limit. */
    static volatile Context appCtx;

    static String once(Context c, Provider p, String base, String key, String model, String system, String user, byte[] media, String mime) throws AiError {
        appCtx = c.getApplicationContext();
        try {
            Map<String, String> h = new HashMap<>();
            Net.Resp r;
            if (p.gemini()) {
                JSONObject body = new JSONObject();
                body.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", system))));
                JSONArray parts = new JSONArray().put(new JSONObject().put("text", user));
                if (media != null) parts.put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", mime).put("data", Base64.encodeToString(media, Base64.NO_WRAP))));
                body.put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)));
                JSONObject gen = new JSONObject().put("temperature", 0.4);
                if (model.startsWith("gemini-2.5-flash")) gen.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
                body.put("generationConfig", gen);
                h.put("x-goog-api-key", key);
                r = Net.send("POST", base + "/models/" + model + ":generateContent", h, body.toString().getBytes(StandardCharsets.UTF_8), "application/json; charset=utf-8", 8000, 45000);
                check(r);
                JSONObject j = new JSONObject(r.body);
                JSONObject pf = j.optJSONObject("promptFeedback");
                if (pf != null && pf.has("blockReason")) throw new AiError(E_REFUSED, pf.optString("blockReason"));
                JSONArray cands = j.optJSONArray("candidates");
                StringBuilder sb = new StringBuilder();
                if (cands != null && cands.length() > 0) {
                    JSONObject content = cands.getJSONObject(0).optJSONObject("content");
                    JSONArray ps = content == null ? null : content.optJSONArray("parts");
                    if (ps != null) for (int i = 0; i < ps.length(); i++) {
                        JSONObject pp = ps.getJSONObject(i);
                        if (!pp.optBoolean("thought")) sb.append(pp.optString("text"));
                    }
                    if (sb.length() == 0 && "SAFETY".equals(cands.getJSONObject(0).optString("finishReason"))) throw new AiError(E_REFUSED, "safety");
                }
                JSONObject u = j.optJSONObject("usageMetadata");
                usage(c, u == null ? 0 : u.optInt("promptTokenCount"), u == null ? 0 : u.optInt("candidatesTokenCount"), r);
                if (sb.length() == 0) throw new AiError(E_OTHER, "empty");
                return sb.toString();
            } else {
                JSONObject body = new JSONObject();
                body.put("model", model);
                JSONArray msgs = new JSONArray();
                msgs.put(new JSONObject().put("role", "system").put("content", system));
                if (media != null) {
                    JSONArray content = new JSONArray();
                    content.put(new JSONObject().put("type", "text").put("text", user));
                    content.put(new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", "data:" + mime + ";base64," + Base64.encodeToString(media, Base64.NO_WRAP))));
                    msgs.put(new JSONObject().put("role", "user").put("content", content));
                } else msgs.put(new JSONObject().put("role", "user").put("content", user));
                body.put("messages", msgs);
                if (!model.startsWith("gpt-5") && !model.contains("reasoner") && !model.startsWith("o")) body.put("temperature", 0.4);
                h.put("Authorization", "Bearer " + key);
                r = Net.send("POST", base + "/chat/completions", h, body.toString().getBytes(StandardCharsets.UTF_8), "application/json; charset=utf-8", 8000, 60000);
                if (media != null && r.code == 400 && r.body != null && r.body.toLowerCase(Locale.ROOT).contains("image")) throw new AiError(E_IMAGE, "");
                check(r);
                JSONObject j = new JSONObject(r.body);
                JSONArray ch = j.optJSONArray("choices");
                String out = "";
                if (ch != null && ch.length() > 0) {
                    JSONObject m = ch.getJSONObject(0).optJSONObject("message");
                    if (m != null) out = m.optString("content", "");
                    if ("content_filter".equals(ch.getJSONObject(0).optString("finish_reason"))) throw new AiError(E_REFUSED, "filter");
                }
                JSONObject u = j.optJSONObject("usage");
                usage(c, u == null ? 0 : u.optInt("prompt_tokens"), u == null ? 0 : u.optInt("completion_tokens"), r);
                if (out == null || out.trim().isEmpty()) throw new AiError(E_OTHER, "empty");
                return out;
            }
        } catch (AiError e) { throw e; }
        catch (java.io.IOException e) { throw new AiError(Net.noNet(e) ? E_NET : E_OTHER, String.valueOf(e.getMessage())); }
        catch (Exception e) { throw new AiError(E_OTHER, String.valueOf(e.getMessage())); }
    }

    /** Maps HTTP errors to our error kinds. */
    static void check(Net.Resp r) throws AiError {
        if (r.ok()) return;
        if (r.code == 429 || r.code == 402) { Context ac = appCtx; if (ac != null) { Prefs.put(ac, "ai_lim_hit", System.currentTimeMillis()); limits(ac, r); } }
        String b = r.body == null ? "" : r.body;
        String lb = b.toLowerCase(Locale.ROOT);
        String msg = b;
        try { JSONObject e = new JSONObject(b).optJSONObject("error"); if (e != null) msg = e.optString("message", b); } catch (Exception ignored) { }
        if (r.code == 401 || lb.contains("api key not valid") || lb.contains("api_key_invalid") || lb.contains("invalid api key") || lb.contains("incorrect api key")) throw new AiError(E_KEY, msg);
        if (r.code == 403) throw new AiError(lb.contains("permission") || lb.contains("key") ? E_KEY : E_REFUSED, msg);
        if (r.code == 404) throw new AiError(E_MODEL, msg);
        if (r.code == 429) {
            if (lb.contains("quota") || lb.contains("limit")) throw new AiError(lb.contains("per minute") || lb.contains("rate") ? E_BUSY : E_LIMIT, msg);
            throw new AiError(E_BUSY, msg);
        }
        if (r.code == 402) throw new AiError(E_LIMIT, msg);
        if (r.code >= 500) throw new AiError(E_BUSY, msg);
        if (r.code == 400 && (lb.contains("model") && (lb.contains("not found") || lb.contains("does not exist") || lb.contains("not supported")))) throw new AiError(E_MODEL, msg);
        throw new AiError(E_OTHER, "HTTP " + r.code + " " + shortMsg(msg));
    }

    /** Removes wrapping quotes and code fences around the reply. */
    public static String clean(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.startsWith("```")) {
            int nl = t.indexOf('\n');
            if (nl > 0 && t.endsWith("```")) t = t.substring(nl + 1, t.length() - 3).trim();
        }
        String[][] q = {{"\"", "\""}, {"«", "»"}, {"“", "”"}, {"'", "'"}};
        for (String[] p : q)
            if (t.length() > 1 && t.startsWith(p[0]) && t.endsWith(p[1]) && t.indexOf(p[1], 1) == t.length() - 1) t = t.substring(1, t.length() - 1).trim();
        return t;
    }

    // ---------------------------------------------------------------- usage counters
    static String month() { return new SimpleDateFormat("yyyyMM", Locale.US).format(new Date()); }

    static synchronized void usage(Context c, int in, int out, Net.Resp r) {
        String m = month();
        if (!m.equals(Prefs.s(c, "ai_usage_month", ""))) {
            Prefs.put(c, "ai_usage_month", m);
            Prefs.put(c, "ai_usage_req", 0);
            Prefs.put(c, "ai_usage_in", 0L);
            Prefs.put(c, "ai_usage_out", 0L);
        }
        Prefs.put(c, "ai_usage_req", Prefs.i(c, "ai_usage_req", 0) + 1);
        Prefs.put(c, "ai_usage_in", Prefs.get(c).getLong("ai_usage_in", 0) + in);
        Prefs.put(c, "ai_usage_out", Prefs.get(c).getLong("ai_usage_out", 0) + out);
        if (r != null) limits(c, r);
    }

    /** What the provider says about its limits (x-ratelimit-* headers), kept with the time it said it. */
    static void limits(Context c, Net.Resp r) {
        String remR = r.header("x-ratelimit-remaining-requests"), limR = r.header("x-ratelimit-limit-requests");
        String remT = r.header("x-ratelimit-remaining-tokens"), limT = r.header("x-ratelimit-limit-tokens");
        if (remR == null && remT == null) return;
        Prefs.put(c, "ai_rl_remaining", remR);
        Prefs.put(c, "ai_rl_limit", limR);
        Prefs.put(c, "ai_rl_tok_remaining", remT);
        Prefs.put(c, "ai_rl_tok_limit", limT);
        Prefs.put(c, "ai_rl_at", System.currentTimeMillis());
    }

    /** {requests, tokens in, tokens out} for this month on this phone. */
    public static long[] monthUsage(Context c) {
        boolean same = month().equals(Prefs.s(c, "ai_usage_month", ""));
        return new long[]{same ? Prefs.i(c, "ai_usage_req", 0) : 0, same ? Prefs.get(c).getLong("ai_usage_in", 0) : 0, same ? Prefs.get(c).getLong("ai_usage_out", 0) : 0};
    }

    /** «ما يقوله المزوّد»: remaining tokens / requests and when, or null when the provider never sent its limits. */
    public static String providerLimits(Context c) {
        long at = Prefs.get(c).getLong("ai_rl_at", 0);
        if (at == 0) return null;
        java.util.List<String> l = new java.util.ArrayList<>();
        String remT = Prefs.s(c, "ai_rl_tok_remaining", null), limT = Prefs.s(c, "ai_rl_tok_limit", null);
        String remR = Prefs.s(c, "ai_rl_remaining", null), limR = Prefs.s(c, "ai_rl_limit", null);
        if (remT != null) l.add("باقي " + remT + " من " + (limT == null ? "?" : limT) + " رمز");
        if (remR != null) l.add("باقي " + remR + " من " + (limR == null ? "?" : limR) + " طلب");
        l.add(ago(at));
        return String.join(" • ", l);
    }

    /** When the key last hit its limit (0 = never). */
    public static long limitHitAt(Context c) { return Prefs.get(c).getLong("ai_lim_hit", 0); }

    public static String ago(long t) {
        long m = Math.max(0, (System.currentTimeMillis() - t) / 60000);
        if (m < 1) return "الآن";
        if (m < 60) return "قبل " + m + " دقيقة";
        if (m < 1440) return "قبل " + (m / 60) + " ساعة";
        return "قبل " + (m / 1440) + " يوم";
    }

    public static String usageText(Context c) {
        long[] u = monthUsage(c);
        return u[0] + " طلب • " + u[1] + " رمز مُرسل • " + u[2] + " رمز مُستلم";
    }

    public static void resetUsage(Context c) {
        Prefs.put(c, "ai_usage_req", 0);
        Prefs.put(c, "ai_usage_in", 0L);
        Prefs.put(c, "ai_usage_out", 0L);
        Prefs.put(c, "ai_rl_remaining", null);
        Prefs.put(c, "ai_rl_limit", null);
        Prefs.put(c, "ai_rl_tok_remaining", null);
        Prefs.put(c, "ai_rl_tok_limit", null);
        Prefs.put(c, "ai_rl_at", 0L);
        Prefs.put(c, "ai_lim_hit", 0L);
    }
}
