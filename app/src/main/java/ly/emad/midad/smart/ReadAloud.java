package ly.emad.midad.smart;

import android.content.Context;
import android.content.Intent;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

import ly.emad.midad.core.Host;

/** Reads the selection or the field text with the phone's TextToSpeech; tap again to stop. */
public final class ReadAloud {
    private ReadAloud() { }
    private static TextToSpeech tts;
    private static boolean ready;
    private static String pending;
    private static Host pendingHost;

    public static void toggle(Host h) {
        if (tts != null && ready && tts.isSpeaking()) { tts.stop(); h.toast("أُوقفت القراءة"); return; }
        if (SmartBus.isPassword(h.editor())) { h.toast("لا تُقرأ حقول كلمات المرور"); return; }
        String text = SmartBus.selectionOrField(h).trim();
        if (text.isEmpty()) { h.toast("لا يوجد نص لقراءته"); return; }
        if (tts == null) {
            pending = text;
            pendingHost = h;
            Context app = h.ctx().getApplicationContext();
            tts = new TextToSpeech(app, status -> {
                if (status != TextToSpeech.SUCCESS) {
                    Host ph = pendingHost;
                    tts = null;
                    if (ph != null) ph.toast("لا يوجد محرك لتحويل النص إلى كلام في جوالك");
                    return;
                }
                ready = true;
                if (pending != null) speak(pendingHost, pending);
                pending = null;
                pendingHost = null;
            });
            return;
        }
        if (!ready) { pending = text; pendingHost = h; return; }
        speak(h, text);
    }

    static void speak(Host h, String text) {
        Locale loc = PanelUi.hasArabic(text) ? new Locale("ar") : Locale.ENGLISH;
        int r = tts.setLanguage(loc);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            h.toast("لا يوجد صوت لهذه اللغة على جوالك، حمّله من إعدادات تحويل النص إلى كلام");
            try { h.startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA), true); } catch (Exception ignored) { }
            return;
        }
        int max = Math.max(200, TextToSpeech.getMaxSpeechInputLength() - 10);
        int i = 0, part = 0;
        while (i < text.length()) {
            int end = Math.min(text.length(), i + max);
            if (end < text.length()) {
                int cut = Math.max(text.lastIndexOf('.', end), Math.max(text.lastIndexOf('\n', end), text.lastIndexOf(' ', end)));
                if (cut > i + max / 2) end = cut + 1;
            }
            tts.speak(text.substring(i, end), part == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "midad_" + part);
            part++;
            i = end;
        }
    }

    public static void stop() { if (tts != null && ready) tts.stop(); }
}
