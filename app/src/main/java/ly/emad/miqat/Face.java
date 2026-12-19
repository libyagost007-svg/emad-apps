package ly.emad.miqat;

/** قائمة الواجهات: بعقارب ورقمية، مع ألوانها الافتراضية. */
final class Face {
    static final int SH_NONE = 0, SH_CIRCLE = 1, SH_SQUIRCLE = 2, SH_ROUND = 3;

    final int id;
    final String name, group;
    final boolean analog;
    final int shape, bg, bgA, accent, fg;
    final boolean seconds, date;

    private Face(int id, String name, String group, boolean analog, int shape, int bg, int bgA, int accent, int fg,
                 boolean seconds, boolean date) {
        this.id = id; this.name = name; this.group = group; this.analog = analog;
        this.shape = shape; this.bg = bg; this.bgA = bgA; this.accent = accent; this.fg = fg;
        this.seconds = seconds; this.date = date;
    }

    // واجهات العقارب
    static final int PHOTO = 0, IOS_LIGHT = 1, IOS_DARK = 2, IOS_STANDBY = 3, GX_DOTS = 4, GX_ONEUI = 5,
            ROYAL = 6, MASHRIQ = 7, CHRONO = 8, GLASS = 9, NEON = 10, MINIMAL = 11, ORBIT = 12, CRESCENT = 13,
            COMPASS = 14, BAUHAUS = 15, SQUARE = 16;
    // الواجهات الرقمية
    static final int D_LOCK = 100, D_STANDBY = 101, D_STACK = 102, D_THIN = 103, D_GOLD = 104, D_MONO = 105,
            D_POSTER = 106, D_DAY = 107;

    static final String G_CLASSIC = "كلاسيكية", G_IOS = "نمط آيفون", G_GALAXY = "نمط جالكسي", G_NEW = "مبتكرة";

    static final Face[] ALL = {
            new Face(PHOTO, "مثل ساعتك", G_CLASSIC, true, SH_CIRCLE, 0xFF272C40, 100, 0xFFE53935, 0xFFFFFFFF, true, false),
            new Face(IOS_LIGHT, "آيفون فاتح", G_IOS, true, SH_SQUIRCLE, 0xFFFFFFFF, 100, 0xFFFF9500, 0xFF000000, true, false),
            new Face(IOS_DARK, "آيفون داكن", G_IOS, true, SH_SQUIRCLE, 0xFF1C1C1E, 100, 0xFFFF9F0A, 0xFFFFFFFF, true, false),
            new Face(IOS_STANDBY, "آيفون الوضع الليلي", G_IOS, true, SH_SQUIRCLE, 0xFF000000, 100, 0xFFFF453A, 0xFFFFFFFF, true, false),
            new Face(SQUARE, "آيفون مربّع", G_IOS, true, SH_SQUIRCLE, 0xFF111214, 100, 0xFF34C759, 0xFFFFFFFF, true, false),
            new Face(GX_DOTS, "جالكسي نقاط", G_GALAXY, true, SH_CIRCLE, 0xFF000000, 35, 0xFF4FC3F7, 0xFFFFFFFF, true, false),
            new Face(GX_ONEUI, "جالكسي ون يو آي", G_GALAXY, true, SH_CIRCLE, 0xFF0B1220, 70, 0xFF3E91FF, 0xFFFFFFFF, true, false),
            new Face(ROYAL, "ملكي روماني", G_CLASSIC, true, SH_CIRCLE, 0xFF0B0F1A, 100, 0xFFE8C77E, 0xFFE8C77E, true, false),
            new Face(MASHRIQ, "مشرقي", G_CLASSIC, true, SH_CIRCLE, 0xFF3B2A14, 100, 0xFFB23A2B, 0xFF3B2A14, true, false),
            new Face(CHRONO, "كرونو رياضي", G_CLASSIC, true, SH_CIRCLE, 0xFF000000, 100, 0xFFFF6D00, 0xFFFFFFFF, true, false),
            new Face(MINIMAL, "بسيط", G_CLASSIC, true, SH_NONE, 0xFF000000, 30, 0xFFFF5252, 0xFFFFFFFF, true, false),
            new Face(GLASS, "زجاجي", G_NEW, true, SH_NONE, 0xFFFFFFFF, 20, 0xFFFFD54F, 0xFFFFFFFF, true, false),
            new Face(NEON, "نيون", G_NEW, true, SH_CIRCLE, 0xFF05060B, 90, 0xFFFFE14D, 0xFF2BF3FF, true, false),
            new Face(ORBIT, "مدار", G_NEW, true, SH_CIRCLE, 0xFF070B16, 100, 0xFFFFFFFF, 0xFFF5C26B, true, false),
            new Face(CRESCENT, "هلال", G_NEW, true, SH_CIRCLE, 0xFF0A1230, 100, 0xFFE8C77E, 0xFFE8C77E, true, false),
            new Face(COMPASS, "بوصلة", G_NEW, true, SH_CIRCLE, 0xFF2A2418, 100, 0xFF2A2418, 0xFFC0392B, true, false),
            new Face(BAUHAUS, "باوهاوس", G_NEW, true, SH_SQUIRCLE, 0xFFF2EBDD, 100, 0xFF2B59C3, 0xFF1A1A1A, true, false),

            new Face(D_LOCK, "آيفون شاشة القفل", G_IOS, false, SH_NONE, 0xFF000000, 25, 0xFFFFFFFF, 0xFFFFFFFF, false, true),
            new Face(D_STANDBY, "آيفون الوضع الليلي", G_IOS, false, SH_ROUND, 0xFF000000, 100, 0xFFFF453A, 0xFFFF453A, false, true),
            new Face(D_STACK, "جالكسي مكدّس", G_GALAXY, false, SH_NONE, 0xFF000000, 25, 0xFF8AB4FF, 0xFFFFFFFF, false, true),
            new Face(D_THIN, "رفيع", G_CLASSIC, false, SH_NONE, 0xFF000000, 25, 0xFFE8C77E, 0xFFFFFFFF, true, true),
            new Face(D_GOLD, "ملكي ذهبي", G_CLASSIC, false, SH_ROUND, 0xFF0B0F1A, 85, 0xFFC79A3E, 0xFFE8C77E, false, true),
            new Face(D_MONO, "طرفية", G_NEW, false, SH_ROUND, 0xFF050805, 90, 0xFF39FF88, 0xFF39FF88, true, true),
            new Face(D_POSTER, "ملصق", G_NEW, false, SH_NONE, 0xFF000000, 25, 0xFFFFC857, 0xFFFFFFFF, false, true),
            new Face(D_DAY, "يومي", G_NEW, false, SH_ROUND, 0xFF13224A, 70, 0xFFE8C77E, 0xFFFFFFFF, false, true),
    };

    static Face get(int id) {
        for (Face f : ALL) if (f.id == id) return f;
        return ALL[0];
    }
}
