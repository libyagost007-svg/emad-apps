package ly.emad.midad.smart;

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
                if (ly.emad.midad.app.VoiceIme.external(h.ctx())) return true; // app hook: «الكتابة بالصوت داخل الكيبورد» off
                h.showPanel(new VoicePanel(h), "الكتابة بالصوت"); return true;
            case "handwriting": h.showPanel(new HandwritingPanel(h), "الكتابة بخط اليد"); return true;
            case "media": h.showPanel(new MediaPanel(h, MediaPanel.RECENT), "الملصقات وGIF"); return true;
            case "my_stickers": h.showPanel(new MediaPanel(h, MediaPanel.MINE), "ملصقاتي"); return true;
            case "passwords": h.showPanel(new VaultPanel(h), "كلمات المرور"); return true;
            case "scan_text": h.startActivity(new Intent(h.ctx(), ScanTextActivity.class), true); return true;
            case "read_aloud": ReadAloud.toggle(h); return true;
            default: return false;
        }
    }

    /** Registers settings pages: translate, ai, ai_voice, passwords, my_stickers, voice (+ ai_tools). */
    public static void registerPages() { SmartPages.register(); }
}
