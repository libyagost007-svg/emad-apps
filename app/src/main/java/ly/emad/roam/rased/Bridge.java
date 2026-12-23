package ly.emad.roam.rased;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** «باقتي» تقرا من «رصيد»: الباقي حسب الشركة في آخر استعلام (من غير ما تطلب أي كود). */
public final class Bridge {
    private Bridge() { }

    /** الباقي بالميقا في آخر قراءة للخط (subId)، ولا null لو ما فيش. */
    public static Double dataLeftMb(Context c, int subId) {
        Store.Snap s = Store.snap(c, "s" + subId);
        if (s.r.dataMb != null) return s.r.dataMb;
        double sum = 0; boolean any = false;
        for (Store.Pkg p : s.pkgs) if (p.mb != null) { sum += p.mb; any = true; }
        return any ? sum : null;
    }

    public static long readAt(Context c, int subId) { return Store.snap(c, "s" + subId).at; }

    /** «آخر استعلام 8:40» ولا «آخر استعلام 22/12». */
    public static String when(Context c, int subId) {
        long at = readAt(c, subId);
        if (at <= 0) return "";
        boolean today = System.currentTimeMillis() - at < 20 * 3_600_000L;
        return "آخر استعلام " + new SimpleDateFormat(today ? "H:mm" : "d/M", Locale.US).format(new Date(at));
    }

    /** للاختبار بس: يحط قراءة وهمية. */
    public static void putForTest(Context c, int subId, double mb, long at) {
        Store.Snap s = new Store.Snap();
        s.r.dataMb = mb; s.at = at;
        Store.putSnap(c, "s" + subId, s);
    }
}
