package ly.emad.midad.clip;

/** 3.1.5 his words «تنقل بين حافظة وجمل مستخدمة بالمسح»: the rules for moving between the clipboard's tabs by a sideways
 *  swipe, kept apart from the view so they can be tested. The tabs read right to left (RTL): «الحافظة» on the right,
 *  «الجمل المستخدمة» to its left, so a finger moving to the right brings in the tab on the left, as in Arabic apps. */
final class TabSwipe {
    private TabSwipe() {}

    /** The tabs in their right-to-left order. */
    static final String[] ORDER = {"clip", "phrases", "pics"};

    /** The share of the page's width past which a slow drag turns the page. */
    static final float TURN_SHARE = 0.3f;

    /** A drag counts as a sideways swipe only once it is clearly sideways: past one and a half touch slops, and more than
     *  twice as far across as up or down, so a slanted scroll of the list never turns the page. */
    static boolean starts(float dx, float dy, float slop) {
        float ax = Math.abs(dx), ay = Math.abs(dy);
        return ax > 1.5f * slop && ax > 2f * ay;
    }

    /** The tab a drag of dx would bring in from tab, or null when there is none on that side. */
    static String target(String tab, float dx) {
        int i = indexOf(tab);
        if (i < 0 || dx == 0) return null;
        int j = dx > 0 ? i + 1 : i - 1;
        return j >= 0 && j < ORDER.length ? ORDER[j] : null;
    }

    /** Where the page sits under the finger: with it when a tab waits on that side, a short stretch when none does. */
    static float follow(float dx, boolean hasTarget, float width) {
        if (hasTarget) return Math.max(-width, Math.min(width, dx));
        float s = dx * 0.25f, cap = width * 0.12f;
        return Math.max(-cap, Math.min(cap, s));
    }

    /** On lifting the finger: turn the page when a tab waits on that side and the drag went past TURN_SHARE of the width,
     *  or was a quick flick the same way; otherwise the page springs back. */
    static boolean turns(float dx, float vx, float width, float flingMin, float slop, boolean hasTarget) {
        if (!hasTarget || width <= 0) return false;
        if (Math.abs(dx) > TURN_SHARE * width) return true;
        return Math.abs(vx) > flingMin && Math.signum(vx) == Math.signum(dx) && Math.abs(dx) > 2f * slop;
    }

    static int indexOf(String tab) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i].equals(tab)) return i;
        return -1;
    }
}
