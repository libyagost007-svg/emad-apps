package ly.emad.midad.app;

import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Prefs;

/** «الكتابة بالصوت داخل الكيبورد» off: the mic opens a voice keyboard of the phone instead (pref voice_ime = its id, "" = the
 *  first enabled one with a voice subtype). Used by the settings page and, as a hook, by the keyboard's mic. Owner: app. */
public final class VoiceIme {
    private VoiceIme() { }

    /** Enabled input methods that offer voice typing: {id, label}. */
    public static List<String[]> list(Context c) {
        List<String[]> out = new ArrayList<>();
        try {
            InputMethodManager imm = c.getSystemService(InputMethodManager.class);
            if (imm == null) return out;
            for (InputMethodInfo i : imm.getEnabledInputMethodList()) {
                if (i.getPackageName().equals(c.getPackageName())) continue;
                if (voiceSubtype(imm, i) == null) continue;
                out.add(new String[]{i.getId(), String.valueOf(i.loadLabel(c.getPackageManager()))});
            }
        } catch (Throwable ignored) { }
        return out;
    }

    static InputMethodSubtype voiceSubtype(InputMethodManager imm, InputMethodInfo i) {
        for (InputMethodSubtype s : imm.getEnabledInputMethodSubtypeList(i, true)) if ("voice".equals(s.getMode())) return s;
        for (int k = 0; k < i.getSubtypeCount(); k++) if ("voice".equals(i.getSubtypeAt(k).getMode())) return i.getSubtypeAt(k);
        return null;
    }

    /** Keyboard hook: true when voice typing must leave the keyboard and the switch to the phone's voice input was made. */
    public static boolean external(Context c) {
        if (Prefs.b(c, "voice_in_keyboard", true)) return false;
        if (!(c instanceof InputMethodService)) return false;
        try {
            InputMethodManager imm = c.getSystemService(InputMethodManager.class);
            String want = Prefs.s(c, "voice_ime", "");
            InputMethodInfo pick = null;
            for (InputMethodInfo i : imm.getEnabledInputMethodList()) {
                if (i.getPackageName().equals(c.getPackageName()) || voiceSubtype(imm, i) == null) continue;
                if (want.isEmpty() || want.equals(i.getId())) { pick = i; break; }
            }
            if (pick == null) return false;
            InputMethodSubtype st = voiceSubtype(imm, pick);
            ((InputMethodService) c).switchInputMethod(pick.getId(), st);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}
