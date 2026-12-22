package ly.emad.cards;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;

/** لغة الواجهة داخل التطبيق (عربي أو إنجليزي)، مستقلة عن لغة الهاتف. */
final class Lang {

    static boolean en;

    private Lang() {}

    static Context wrap(Context base) {
        String code = base.getSharedPreferences("cards", Context.MODE_PRIVATE).getString("lang", "ar");
        en = "en".equals(code);
        Banks.useEnglish(en);
        Locale l = new Locale(en ? "en" : "ar");
        Locale.setDefault(l);
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.setLocale(l);
        c.setLayoutDirection(l);
        return base.createConfigurationContext(c);
    }

    static void set(Context c, boolean english) {
        c.getSharedPreferences("cards", Context.MODE_PRIVATE).edit()
                .putString("lang", english ? "en" : "ar").apply();
    }
}
