package ly.emad.midad.smart;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;

/** Optional auto check (ai_auto_check): kb calls {@link #onPause} 2 s after typing stops; a fix is offered as a bar chip. */
public final class AiCheck {
    private AiCheck() { }
    public interface Offer { void offer(String original, String fixed, String chipLabel); }
    private static int seq;

    public static boolean enabled(Host h) {
        return Prefs.b(h.ctx(), "ai_auto_check", false) && !h.incognito() && !SmartBus.isPassword(h.editor()) && Ai.hasKey(h.ctx());
    }

    /** Checks the paragraph before the cursor. */
    public static void onPause(Host h, Offer o) {
        if (!enabled(h)) return;
        String before = h.textBefore(1500);
        if (before == null) return;
        int nl = before.lastIndexOf('\n');
        final String para = before.substring(nl + 1);
        if (para.trim().length() < 8) return;
        final int my = ++seq;
        final String sys = AiActions.system(h.ctx(), AiActions.BUILTIN[0], "en")
                + "If the text has no mistakes, reply with exactly the same text.";
        final android.content.Context ac = h.ctx().getApplicationContext();
        Net.io(() -> {
            try {
                String fixed = Ai.complete(ac, sys, para);
                if (fixed.equals(para.trim()) || fixed.equals(para)) return;
                int n = diffWords(para, fixed);
                Net.ui(() -> { if (my == seq) o.offer(para, fixed, "تصحيح مقترح (" + n + ") — اضغط لتطبيقه"); });
            } catch (Ai.AiError ignored) { }
        });
    }

    /** Any typing cancels a pending check. */
    public static void cancel() { seq++; }

    public static boolean apply(Host h, String original, String fixed) {
        String now = h.textBefore(original.length());
        if (now == null || !now.equals(original)) return false;
        h.ic().beginBatchEdit();
        h.ic().deleteSurroundingText(original.length(), 0);
        h.ic().commitText(fixed, 1);
        h.ic().endBatchEdit();
        return true;
    }

    static int diffWords(String a, String b) {
        String[] x = a.trim().split("\\s+"), y = b.trim().split("\\s+");
        int n = Math.abs(x.length - y.length);
        for (int i = 0; i < Math.min(x.length, y.length); i++) if (!x[i].equals(y[i])) n++;
        return Math.max(1, n);
    }
}
