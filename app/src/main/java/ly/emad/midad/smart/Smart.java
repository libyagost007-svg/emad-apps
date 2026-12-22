package ly.emad.midad.smart;

import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import java.util.List;
import ly.emad.midad.core.Prefs;

import android.content.Intent;

import ly.emad.midad.core.Host;

/** Network / ML features. Owner: smart. */
public final class Smart {
    private Smart() { }

    /** Handles tool ids: translate, scan_text, handwriting, ai (+ ai_write), media, my_stickers, passwords, read_aloud, voice. Returns false if not handled. */
    public static boolean open(String id, Host h) {
        SmartBus.setHost(h);
        switch (id) {
            case "translate": h.showPanel(new TranslatePanel(h), "الترجمة"); return true;
            case "ai": h.showPanel(new AiPanel(h, false), "AI Keyboard"); return true;
            case "ai_write": h.showPanel(new AiPanel(h, true), "اكتب لي"); return true;
            case "voice":
                if (!Prefs.b(h.ctx(), "voice_in_keyboard", true) && switchToVoiceIme(h)) return true;
                h.showPanel(new VoicePanel(h), "الكتابة بالصوت");
                return true;
            case "handwriting": h.showPanel(new HandwritingPanel(h), "الكتابة بخط اليد"); return true;
            case "media": h.showPanel(new MediaPanel(h, MediaPanel.RECENT), "الملصقات وGIF"); return true;
            case "my_stickers": h.showPanel(new MediaPanel(h, MediaPanel.MINE), "ملصقاتي"); return true;
            case "passwords": h.showPanel(new VaultPanel(h), "كلمات المرور"); return true;
            case "scan_text": h.startActivity(new Intent(h.ctx(), ScanTextActivity.class), true); return true;
            case "read_aloud": ReadAloud.toggle(h); return true;
            default: return false;
        }
    }

    /** «الكتابة بالصوت داخل الكيبورد» off: the mic switches to the chosen voice input (or the first one on the phone). */
    static boolean switchToVoiceIme(Host h) {
        Context c = h.ctx();
        if (!(c instanceof InputMethodService)) return false;
        List<String[]> imes = SmartPages.voiceImes(c);
        String want = Prefs.s(c, "voice_ime", "");
        String id = null;
        for (String[] m : imes) if (m[0].equals(want)) id = m[0];
        if (id == null && !imes.isEmpty()) id = imes.get(0)[0];
        if (id == null) { h.toast("فعّل «الكتابة بالصوت من Google» أو «إدخال سامسونج الصوتي» من قائمة لوحات المفاتيح"); return false; }
        InputMethodSubtype voice = null;
        try {
            InputMethodManager imm = c.getSystemService(InputMethodManager.class);
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                if (!info.getId().equals(id)) continue;
                for (int i = 0; i < info.getSubtypeCount(); i++) if ("voice".equals(info.getSubtypeAt(i).getMode())) { voice = info.getSubtypeAt(i); break; }
            }
            ((InputMethodService) c).switchInputMethod(id, voice);
            return true;
        } catch (Exception e) { return false; }
    }

    /** Registers settings pages: translate, ai, ai_voice, passwords, my_stickers, voice (+ ai_tools). */
    public static void registerPages() { SmartPages.register(); }
}
