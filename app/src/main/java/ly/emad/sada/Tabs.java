package ly.emad.sada;

/** تبويبات المكتبة: 0 الكل، 1 صدى، 2 كيوب، 3 سامسونج، 4 خط، 5 تطبيقات، 6 مفضلة، 7 المعدلة، 8 وارد، 9 صادر. */
final class Tabs {
    private Tabs() {}

    /** هل التسجيل يدخل في التبويب i؟ */
    static boolean inTab(Rec r, int i) {
        boolean ext = r.external;
        String src = r.source == null || r.source.isEmpty() ? "خط" : r.source;
        switch (i) {
            case 1: return !ext;
            case 2: return ext && "كيوب".equals(src);
            case 3: return ext && "سامسونج".equals(src);
            case 4: return !ext && "خط".equals(src);
            case 5: return !ext && !"خط".equals(src);
            case 6: return r.favorite;
            case 7: return r.edited;
            case 8: return r.incoming;
            case 9: return !r.incoming;
            default: return true;
        }
    }

}
