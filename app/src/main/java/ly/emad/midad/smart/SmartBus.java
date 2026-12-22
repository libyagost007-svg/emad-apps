package ly.emad.midad.smart;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;

import java.lang.ref.WeakReference;

import ly.emad.midad.core.Host;

/** Shared bits: the keyboard that opened an activity, field text helpers, clipboard. */
public final class SmartBus {
    private SmartBus() { }
    private static WeakReference<Host> host = new WeakReference<>(null);

    public static void setHost(Host h) { host = new WeakReference<>(h); }
    public static Host host() { return host.get(); }

    /** Types text into the app's field after an activity of ours closes (the field gets its input connection back first). */
    public static void insertLater(String text) {
        Net.uiLater(() -> {
            Host h = host.get();
            if (h == null || h.ic() == null) return;
            h.ic().commitText(text, 1);
        }, 450);
    }

    public static boolean isPassword(EditorInfo ei) {
        if (ei == null) return false;
        int t = ei.inputType, cls = t & InputType.TYPE_MASK_CLASS, v = t & InputType.TYPE_MASK_VARIATION;
        if (cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) return true;
        return cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    }

    /** Whole field text (may be cut by the app for very long fields). */
    public static String fieldText(Host h) {
        InputConnection ic = h.ic();
        if (ic == null) return "";
        ExtractedTextRequest r = new ExtractedTextRequest();
        r.hintMaxChars = 20000;
        ExtractedText et = ic.getExtractedText(r, 0);
        if (et != null && et.text != null) return et.text.toString();
        String b = h.textBefore(10000), a = h.textAfter(10000);
        return (b == null ? "" : b) + (a == null ? "" : a);
    }

    /** Selection if any, else the whole field. */
    public static String selectionOrField(Host h) {
        String s = h.selected();
        if (s != null && !s.isEmpty()) return s;
        return fieldText(h);
    }

    /** Replaces the selection, or the whole field when nothing is selected. */
    public static void replaceSelectionOrField(Host h, String text) {
        InputConnection ic = h.ic();
        if (ic == null) return;
        String s = h.selected();
        ic.beginBatchEdit();
        if (s == null || s.isEmpty()) {
            String all = fieldText(h);
            ic.setSelection(0, all.length());
        }
        ic.commitText(text, 1);
        ic.endBatchEdit();
    }

    public static String clip(Context c) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip()) return "";
        ClipData d = cm.getPrimaryClip();
        if (d == null || d.getItemCount() == 0) return "";
        CharSequence t = d.getItemAt(0).coerceToText(c);
        return t == null ? "" : t.toString();
    }

    public static void copy(Context c, String label, String text, boolean sensitive) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        ClipData d = ClipData.newPlainText(label, text);
        if (sensitive) {
            android.os.PersistableBundle pb = new android.os.PersistableBundle();
            pb.putBoolean("android.content.extra.IS_SENSITIVE", true);
            d.getDescription().setExtras(pb);
        }
        cm.setPrimaryClip(d);
    }
}
