package ly.emad.midad.smart;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import ly.emad.midad.core.Prefs;

/** Records 16 kHz mono WAV with AudioRecord and turns it into text with the assistant provider. */
public final class AiVoice {
    public static final int RATE = 16000, MAX_SECONDS = 120;

    public interface Level { void level(float rms01); }

    private AudioRecord rec;
    private volatile boolean running;
    private final ByteArrayOutputStream pcm = new ByteArrayOutputStream();
    private Thread thread;

    /** Voice models per provider (spec): null when the provider can't transcribe. */
    public static String[] models(String provider) {
        switch (provider) {
            case "gemini": return new String[]{"gemini-2.5-flash", "gemini-flash-lite-latest"};
            case "groq": return new String[]{"whisper-large-v3-turbo", "whisper-large-v3"};
            case "openai": return new String[]{"gpt-4o-mini-transcribe", "gpt-4o-transcribe", "whisper-1"};
            case "custom": return new String[]{"whisper-1"};
            default: return null;
        }
    }

    public static String[] modelLabels(String provider) {
        switch (provider) {
            case "gemini": return new String[]{"ثابت ودقيق", "أخف وأسرع"};
            case "groq": return new String[]{"Groq مجاني بحد يومي، وهو الأسرع", "أدق قليلاً"};
            case "openai": return new String[]{"رخيص وسريع", "الأدق", "Whisper"};
            default: return new String[]{"Whisper"};
        }
    }

    public static String model(Context c) {
        String p = Ai.provider(c).id;
        String[] m = models(p);
        if (m == null) return null;
        String s = Prefs.s(c, "ai_voice_model_" + p, "");
        return s == null || s.isEmpty() ? m[0] : s;
    }

    @SuppressLint("MissingPermission")
    public boolean start(Level l) {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) { rec.release(); rec = null; return false; }
            rec.startRecording();
            if (rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) { rec.release(); rec = null; return false; }
        } catch (Exception e) { rec = null; return false; }
        running = true;
        pcm.reset();
        thread = new Thread(() -> {
            short[] buf = new short[RATE / 10];
            byte[] bytes = new byte[buf.length * 2];
            long max = (long) RATE * 2 * MAX_SECONDS;
            while (running) {
                int n = rec.read(buf, 0, buf.length);
                if (n <= 0) continue;
                double sum = 0;
                for (int i = 0; i < n; i++) { sum += buf[i] * (double) buf[i]; bytes[2 * i] = (byte) (buf[i] & 0xff); bytes[2 * i + 1] = (byte) ((buf[i] >> 8) & 0xff); }
                pcm.write(bytes, 0, n * 2);
                float rms = (float) Math.min(1, Math.sqrt(sum / n) / 6000);
                if (l != null) Net.ui(() -> l.level(rms));
                if (pcm.size() >= max) running = false;
            }
        }, "ai-voice");
        thread.start();
        return true;
    }

    public boolean recording() { return running; }

    /** Stops and returns the WAV bytes (null when too short). */
    public byte[] stop() {
        running = false;
        try { if (thread != null) thread.join(800); } catch (InterruptedException ignored) { }
        if (rec != null) { try { rec.stop(); } catch (Exception ignored) { } rec.release(); rec = null; }
        byte[] data = pcm.toByteArray();
        if (data.length < RATE / 2) return null; // < 0.25 s
        return wav(data);
    }

    public void cancel() { stop(); pcm.reset(); }

    static byte[] wav(byte[] pcm) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(pcm.length + 44);
        int byteRate = RATE * 2;
        writeStr(o, "RIFF"); writeInt(o, 36 + pcm.length); writeStr(o, "WAVE");
        writeStr(o, "fmt "); writeInt(o, 16); writeShort(o, 1); writeShort(o, 1); writeInt(o, RATE); writeInt(o, byteRate); writeShort(o, 2); writeShort(o, 16);
        writeStr(o, "data"); writeInt(o, pcm.length);
        o.write(pcm, 0, pcm.length);
        return o.toByteArray();
    }
    static void writeStr(ByteArrayOutputStream o, String s) { byte[] b = s.getBytes(StandardCharsets.US_ASCII); o.write(b, 0, b.length); }
    static void writeInt(ByteArrayOutputStream o, int v) { o.write(v & 0xff); o.write((v >> 8) & 0xff); o.write((v >> 16) & 0xff); o.write((v >> 24) & 0xff); }
    static void writeShort(ByteArrayOutputStream o, int v) { o.write(v & 0xff); o.write((v >> 8) & 0xff); }

    /** Blocking transcription. lang = "ar"/"en" or null for auto. */
    public static String transcribe(Context c, byte[] wav, String lang) throws Ai.AiError {
        Ai.Provider p = Ai.provider(c);
        String key = Ai.key(c);
        if (key == null || key.isEmpty()) throw new Ai.AiError(Ai.E_NOKEY, "");
        String model = model(c);
        if (model == null) throw new Ai.AiError(Ai.E_OTHER, p.name + " لا يحوّل الكلام إلى نص، اختر Gemini أو Groq أو OpenAI");
        String base = Ai.base(c);
        try {
            String text;
            if (p.gemini()) {
                String hint = lang == null ? "" : " The speech is in " + Langs.en(lang) + " (it may mix in other languages).";
                JSONObject body = new JSONObject();
                JSONArray parts = new JSONArray()
                        .put(new JSONObject().put("text", "Transcribe this speech exactly as spoken, word for word, in the language spoken (Arabic dialects stay in their dialect, written in Arabic letters)." + hint
                                + " Add normal punctuation. Reply with the transcript only. If there is no speech, reply with nothing."))
                        .put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", "audio/wav").put("data", Base64.encodeToString(wav, Base64.NO_WRAP))));
                body.put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)));
                JSONObject gen = new JSONObject().put("temperature", 0);
                if (model.startsWith("gemini-2.5-flash")) gen.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
                body.put("generationConfig", gen);
                Map<String, String> h = new HashMap<>();
                h.put("x-goog-api-key", key);
                Net.Resp r = Net.send("POST", base + "/models/" + model + ":generateContent", h, body.toString().getBytes(StandardCharsets.UTF_8), "application/json; charset=utf-8", 8000, 60000);
                Ai.check(r);
                JSONObject j = new JSONObject(r.body);
                StringBuilder sb = new StringBuilder();
                JSONArray cands = j.optJSONArray("candidates");
                if (cands != null && cands.length() > 0) {
                    JSONObject ct = cands.getJSONObject(0).optJSONObject("content");
                    JSONArray ps = ct == null ? null : ct.optJSONArray("parts");
                    if (ps != null) for (int i = 0; i < ps.length(); i++) sb.append(ps.getJSONObject(i).optString("text"));
                }
                JSONObject u = j.optJSONObject("usageMetadata");
                Ai.usage(c, u == null ? 0 : u.optInt("promptTokenCount"), u == null ? 0 : u.optInt("candidatesTokenCount"), r);
                text = sb.toString();
            } else {
                String boundary = "----midad" + UUID.randomUUID().toString().replace("-", "");
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                part(o, boundary, "model", model);
                if (lang != null) part(o, boundary, "language", lang);
                part(o, boundary, "response_format", "json");
                String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n";
                o.write(head.getBytes(StandardCharsets.UTF_8));
                o.write(wav);
                o.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
                Map<String, String> h = new HashMap<>();
                h.put("Authorization", "Bearer " + key);
                Net.Resp r = Net.send("POST", base + "/audio/transcriptions", h, o.toByteArray(), "multipart/form-data; boundary=" + boundary, 8000, 60000);
                Ai.check(r);
                text = new JSONObject(r.body).optString("text", "");
                Ai.usage(c, 0, 0, r);
            }
            return filter(text);
        } catch (Ai.AiError e) { throw e; }
        catch (java.io.IOException e) { throw new Ai.AiError(Net.noNet(e) ? Ai.E_NET : Ai.E_OTHER, String.valueOf(e.getMessage())); }
        catch (Exception e) { throw new Ai.AiError(Ai.E_OTHER, String.valueOf(e.getMessage())); }
    }

    static void part(ByteArrayOutputStream o, String b, String name, String value) throws java.io.IOException {
        o.write(("--" + b + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    /** Lines speech models invent on silence. */
    static final String[] JUNK = {
            "اشتركوا في القناة", "اشترك في القناة", "لا تنسوا الاشتراك", "شكرا على المشاهدة", "شكراً على المشاهدة", "شكرا للمشاهدة", "ترجمة نانسي قنقر",
            "نانسي قنقر", "سبحان الله وبحمده", "thank you for watching", "thanks for watching", "please subscribe", "subtitles by", "amara.org",
            "like and subscribe", "موسيقى", "[music]", "(music)"};

    public static String filter(String s) {
        if (s == null) return "";
        String t = s.trim();
        String low = t.toLowerCase(Locale.ROOT);
        for (String j : JUNK) {
            if (low.equals(j) || low.equals(j + ".") || low.equals(j + "!")) return "";
            int i = low.indexOf(j);
            if (i >= 0 && t.length() < j.length() + 25) { t = (t.substring(0, i) + t.substring(i + j.length())).trim(); low = t.toLowerCase(Locale.ROOT); }
        }
        return t.replaceAll("^[.،,!؟?\\s]+$", "");
    }
}
