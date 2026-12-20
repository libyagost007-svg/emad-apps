package ly.emad.midad;

import android.content.Context;
import android.content.res.Configuration;

/** ثيمات الكيبورد (من تصميمنا). */
final class Theme {
    final String name;
    final int bg, key, keyText, special, specialText, shadow, accent, bar, barText, popup, hint;
    final boolean glass;

    Theme(String name, int bg, int key, int keyText, int special, int specialText, int shadow, int accent, int bar, int barText, int popup, int hint, boolean glass) {
        this.name = name; this.bg = bg; this.key = key; this.keyText = keyText; this.special = special; this.specialText = specialText;
        this.shadow = shadow; this.accent = accent; this.bar = bar; this.barText = barText; this.popup = popup; this.hint = hint; this.glass = glass;
    }

    static final Theme LIGHT = new Theme("فاتح", 0xFFD3D6DC, 0xFFFFFFFF, 0xFF0B0B0C, 0xFFAEB3BD, 0xFF0B0B0C, 0x59000000, 0xFF0A84FF, 0xFFD3D6DC, 0xFF1C1C1E, 0xFFFFFFFF, 0xFF7C8088, false);
    static final Theme DARK = new Theme("داكن", 0xFF1E1E20, 0xFF4E4E52, 0xFFFFFFFF, 0xFF2F2F32, 0xFFFFFFFF, 0x80000000, 0xFF0A84FF, 0xFF1E1E20, 0xFFEDEDED, 0xFF5E5E63, 0xFFA5A5AA, false);
    static final Theme NAVY_GOLD = new Theme("كحلي ذهبي", 0xFF0B1226, 0xFF1A2546, 0xFFF3DFA2, 0xFF111a35, 0xFFD4AF37, 0x99000000, 0xFFD4AF37, 0xFF0B1226, 0xFFF3DFA2, 0xFF24305A, 0xFF8E96B5, false);
    static final Theme GLASS = new Theme("زجاجي", 0xFF0F1218, 0x24FFFFFF, 0xFFFFFFFF, 0x14FFFFFF, 0xFFFFFFFF, 0x00000000, 0xFF7FD3FF, 0xFF0F1218, 0xFFEFEFEF, 0xFF2A2F3A, 0xFF9AA3B5, true);
    static final Theme EMERALD = new Theme("زمردي", 0xFF0D2B24, 0xFF164036, 0xFFEAF7F1, 0xFF0F3229, 0xFF7FE0C0, 0x80000000, 0xFF2BD6A0, 0xFF0D2B24, 0xFFEAF7F1, 0xFF1D5446, 0xFF8FB8AC, false);

    static final String[] KEYS = {"auto", "light", "dark", "navy_gold", "glass", "emerald"};
    static final String[] NAMES = {"تلقائي (حسب الجوال)", "فاتح", "داكن", "كحلي ذهبي", "زجاجي", "زمردي"};

    static Theme current(Context c) {
        String k = P.get(c).getString(P.THEME, "auto");
        switch (k) {
            case "light": return LIGHT;
            case "dark": return DARK;
            case "navy_gold": return NAVY_GOLD;
            case "glass": return GLASS;
            case "emerald": return EMERALD;
            default:
                boolean night = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                return night ? DARK : LIGHT;
        }
    }
}
