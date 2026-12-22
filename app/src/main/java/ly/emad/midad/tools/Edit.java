package ly.emad.midad.tools;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;

import ly.emad.midad.core.Host;

/** Text-editing actions shared by the text-edit panel, the quick-actions row and the trackpad. */
final class Edit {
    private Edit() { }

    static final String[] QUICK_IDS = {"copy", "cut", "paste", "select_all", "select_word", "copy_word", "cut_word", "copy_all", "cut_all", "delete_all", "undo", "redo"};
    static final String[] QUICK_LABELS = {"نسخ", "قص", "لصق", "تحديد الكل", "تحديد الكلمة", "نسخ الكلمة", "قص الكلمة", "نسخ الكل", "قص الكل", "حذف الكل", "تراجع", "إعادة"};

    static String label(String id) {
        for (int i = 0; i < QUICK_IDS.length; i++) if (QUICK_IDS[i].equals(id)) return QUICK_LABELS[i];
        return null;
    }

    /** Runs a quick/text action by id. Returns false for unknown ids. */
    static boolean run(String id, Host h) {
        switch (id) {
            case "copy": copy(h, false); return true;
            case "cut": copy(h, true); return true;
            case "paste": paste(h); return true;
            case "select_all": selectAll(h); return true;
            case "select_word": selectWord(h); return true;
            case "copy_word": wordOp(h, false); return true;
            case "cut_word": wordOp(h, true); return true;
            case "copy_all": allOp(h, false, false); return true;
            case "cut_all": allOp(h, true, false); return true;
            case "delete_all": allOp(h, true, true); return true;
            case "undo": ctrl(h, KeyEvent.KEYCODE_Z, false); return true;
            case "redo": ctrl(h, KeyEvent.KEYCODE_Z, true); return true;
            case "to_start": toEdge(h, true, false); return true;
            case "to_end": toEdge(h, false, false); return true;
            default: return false;
        }
    }

    static ExtractedText ext(Host h) {
        InputConnection ic = h.ic();
        if (ic == null) return null;
        ExtractedTextRequest r = new ExtractedTextRequest();
        r.hintMaxChars = 200000;
        return ic.getExtractedText(r, 0);
    }

    static String all(Host h) {
        ExtractedText e = ext(h);
        if (e != null && e.text != null) return e.text.toString();
        return h.textBefore(10000) + h.selected() + h.textAfter(10000);
    }

    static void setClip(Context c, CharSequence text, boolean sensitive) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        ClipData d = ClipData.newPlainText("text", text);
        if (sensitive) {
            PersistableBundle b = new PersistableBundle();
            b.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            d.getDescription().setExtras(b);
        }
        cm.setPrimaryClip(d);
    }

    static String clipText(Context c) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip()) return null;
        ClipData d = cm.getPrimaryClip();
        if (d == null || d.getItemCount() == 0) return null;
        CharSequence s = d.getItemAt(0).coerceToText(c);
        return s == null || s.length() == 0 ? null : s.toString();
    }

    /** True when the current clip is marked sensitive (password managers). */
    static boolean clipSensitive(Context c) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return false;
        ClipDescription d = cm.getPrimaryClipDescription();
        return d != null && d.getExtras() != null && d.getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false);
    }

    static void copy(Host h, boolean cut) {
        String s = h.selected();
        if (s == null || s.isEmpty()) { h.toast("حدّد النص أولًا"); return; }
        setClip(h.ctx(), s, false);
        if (cut && h.ic() != null) h.ic().commitText("", 1);
    }

    static void paste(Host h) {
        String s = clipText(h.ctx());
        InputConnection ic = h.ic();
        if (s != null) { h.commit(s); try { TDb.get(h.ctx()).pastedText(s); } catch (Exception ignored) { } }
        else if (ic != null && !ic.performContextMenuAction(android.R.id.paste)) h.toast("الحافظة فارغة");
    }

    static void selectAll(Host h) {
        InputConnection ic = h.ic();
        if (ic == null) return;
        if (!ic.performContextMenuAction(android.R.id.selectAll)) {
            ExtractedText e = ext(h);
            if (e != null && e.text != null) ic.setSelection(e.startOffset, e.startOffset + e.text.length());
        }
    }

    /** {start, end} of the word at the cursor (absolute offsets), or null. Works with the cursor at the start, middle or end of a word. */
    static int[] wordAtCursor(Host h) {
        ExtractedText e = ext(h);
        if (e == null || e.text == null) return null;
        CharSequence t = e.text;
        int cur = Math.max(0, Math.min(t.length(), e.selectionStart));
        int s = cur, en = cur;
        while (s > 0 && isWordChar(t.charAt(s - 1))) s--;
        while (en < t.length() && isWordChar(t.charAt(en))) en++;
        if (s == en) { // cursor between spaces: take the word just before
            int k = cur;
            while (k > 0 && !isWordChar(t.charAt(k - 1))) k--;
            en = k; s = k;
            while (s > 0 && isWordChar(t.charAt(s - 1))) s--;
            if (s == en) return null;
        }
        return new int[]{s + e.startOffset, en + e.startOffset};
    }

    static boolean isWordChar(char c) { return Character.isLetterOrDigit(c) || c == '_' || (c >= 0x064B && c <= 0x065F) || c == 0x0640 || c == '\''; }

    static void selectWord(Host h) {
        int[] w = wordAtCursor(h);
        if (w == null) { h.toast("لا توجد كلمة عند المؤشر"); return; }
        h.ic().finishComposingText();
        h.ic().setSelection(w[0], w[1]);
    }

    static void wordOp(Host h, boolean cut) {
        int[] w = wordAtCursor(h);
        if (w == null) { h.toast("لا توجد كلمة عند المؤشر"); return; }
        InputConnection ic = h.ic();
        ic.finishComposingText();
        ic.setSelection(w[0], w[1]);
        CharSequence s = ic.getSelectedText(0);
        if (s != null) setClip(h.ctx(), s, false);
        if (cut) ic.commitText("", 1); else ic.setSelection(w[1], w[1]);
    }

    static void allOp(Host h, boolean remove, boolean silent) {
        InputConnection ic = h.ic();
        if (ic == null) return;
        String s = all(h);
        if (s.isEmpty()) { if (!silent) h.toast("لا يوجد نص"); return; }
        if (!silent) setClip(h.ctx(), s, false);
        if (remove) {
            ic.finishComposingText();
            ExtractedText e = ext(h);
            int start = e != null ? e.startOffset : 0;
            ic.setSelection(start, start + s.length());
            ic.commitText("", 1);
        }
        if (!silent) h.toast(remove ? "تم قص كل النص" : "تم نسخ كل النص");
    }

    static void ctrl(Host h, int code, boolean shift) {
        InputConnection ic = h.ic();
        if (ic == null) return;
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON | (shift ? KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON : 0);
        long t = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta));
        ic.sendKeyEvent(new KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0, meta));
    }

    /** Arrow key; with select the selection is extended (shift). */
    static void arrow(Host h, int code, boolean select) {
        InputConnection ic = h.ic();
        if (ic == null) return;
        ic.finishComposingText();
        int meta = select ? KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON : 0;
        long t = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta));
        ic.sendKeyEvent(new KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0, meta));
    }

    static void toEdge(Host h, boolean start, boolean select) {
        InputConnection ic = h.ic();
        ExtractedText e = ext(h);
        if (ic == null || e == null || e.text == null) return;
        ic.finishComposingText();
        int a = e.startOffset + e.selectionStart, b = e.startOffset + e.selectionEnd;
        int to = start ? e.startOffset : e.startOffset + e.text.length();
        if (select) ic.setSelection(start ? b : a, to);
        else ic.setSelection(to, to);
    }

    /** Replaces the whole field text (keeps the app's undo where it supports it). */
    static void replaceAll(Host h, String text) {
        InputConnection ic = h.ic();
        if (ic == null) return;
        ic.beginBatchEdit();
        ic.finishComposingText();
        ExtractedText e = ext(h);
        if (e != null && e.text != null) ic.setSelection(e.startOffset, e.startOffset + e.text.length());
        else ic.performContextMenuAction(android.R.id.selectAll);
        ic.commitText(text, 1);
        ic.endBatchEdit();
    }
}
