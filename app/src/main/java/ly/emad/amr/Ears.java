package ly.emad.amr;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.speech.RecognitionService;

import java.util.ArrayList;
import java.util.List;

/** محركات التعرّف على الكلام في الجهاز: نختار قوقل مباشرة لو موجود، أو اللي تختاره من الإعدادات. */
final class Ears {
    private Ears() {}

    static final String GOOGLE = "com.google.android.googlequicksearchbox";

    static List<ComponentName> engines(Context c) {
        List<ComponentName> out = new ArrayList<>();
        try {
            for (ResolveInfo r : c.getPackageManager().queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE), PackageManager.GET_META_DATA))
                if (r.serviceInfo != null) out.add(new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name));
        } catch (RuntimeException ignored) { }
        return out;
    }

    static String name(Context c, ComponentName cn) {
        if (cn == null) return "افتراضي الجهاز";
        try {
            CharSequence l = c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(cn.getPackageName(), 0));
            String n = l.toString();
            if (cn.getPackageName().equals(GOOGLE)) n = "قوقل";
            else if (cn.getPackageName().equals("com.google.android.tts")) n = "خدمات قوقل للكلام";
            else if (cn.getPackageName().startsWith("com.samsung")) n = "سامسونج (" + n + ")";
            return n;
        } catch (Exception e) { return cn.getPackageName(); }
    }

    static ComponentName systemDefault(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "voice_recognition_service");
        return s == null || s.isEmpty() ? null : ComponentName.unflattenFromString(s);
    }

    /** المحرك المستعمل: اختيارك، وإلا قوقل، وإلا افتراضي الجهاز (null). */
    static ComponentName pick(Context c) {
        List<ComponentName> all = engines(c);
        String chosen = Prefs.of(c).getString("engine", "");
        if (chosen.equals("system")) return null;
        if (!chosen.isEmpty()) for (ComponentName cn : all) if (cn.flattenToString().equals(chosen)) return cn;
        for (ComponentName cn : all) if (cn.getPackageName().equals(GOOGLE)) return cn;
        for (ComponentName cn : all) if (cn.getPackageName().equals("com.google.android.tts")) return cn;
        return null;
    }

    /**
     * سلسلة المحركات بالترتيب. لو واحد فشل (لغة مش مدعومة، علق، أو يسمع صوت وما يطلّع كلام)
     * ننتقلوا للي بعده في نفس الضغطة بدون ما توقف. «ondevice» = التعرّف على الجهاز، «system» = افتراضي الجهاز.
     */
    static List<String> chain(Context c) {
        List<String> out = new ArrayList<>();
        List<ComponentName> all = engines(c);
        if (Prefs.on(c, Prefs.OFFLINE) && android.os.Build.VERSION.SDK_INT >= 31) {
            try { if (android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) out.add("ondevice"); } catch (RuntimeException ignored) { }
        }
        String chosen = Prefs.of(c).getString("engine", "");
        if (chosen.equals("system")) out.add("system");
        else if (!chosen.isEmpty()) for (ComponentName cn : all) if (cn.flattenToString().equals(chosen)) out.add(chosen);
        for (ComponentName cn : all) if (cn.getPackageName().equals(GOOGLE) && !out.contains(cn.flattenToString())) out.add(cn.flattenToString());
        for (ComponentName cn : all) if (cn.getPackageName().equals("com.google.android.tts") && !out.contains(cn.flattenToString())) out.add(cn.flattenToString());
        ComponentName def = systemDefault(c);
        if (def != null && !out.contains(def.flattenToString())) out.add(def.flattenToString());
        for (ComponentName cn : all) if (!out.contains(cn.flattenToString())) out.add(cn.flattenToString());
        if (out.isEmpty() || (!out.contains("system") && def == null)) out.add("system");
        return out;
    }

    static String keyName(Context c, String key) {
        if ("ondevice".equals(key)) return "على الجهاز (بدون نت)";
        if ("system".equals(key)) return "افتراضي الجهاز";
        return name(c, ComponentName.unflattenFromString(key));
    }

    /** اللغات اللي نجربوها بالترتيب لو المحرك ما فهمش. */
    static String[] langs(Context c) {
        String first = Prefs.lang(c);
        List<String> l = new ArrayList<>();
        l.add(first);
        for (String s : new String[]{"ar-SA", "ar-EG", "ar"}) if (!l.contains(s)) l.add(s);
        return l.toArray(new String[0]);
    }
}
