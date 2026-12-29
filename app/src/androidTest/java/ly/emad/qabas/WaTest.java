package ly.emad.qabas;

import static ly.emad.qabas.Kit.*;
import static org.junit.Assert.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** The copies of WhatsApp, a contact with its number both ways, and the second icon. The chat app is an empty stand-in (chatstub); its double lives in the phone's own clone profile. Every number is invented. */
@RunWith(AndroidJUnit4.class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class WaTest {
    static final String MAIN = Chat.MAIN, WORK = Chat.WORK, N = "0910000123", D0 = "218910000123"; static String twin = "";
    @BeforeClass public static void up() { own(); assertTrue("the stand-ins are installed", sh("pm list packages com.whatsapp").contains(WORK)); }
    @AfterClass public static void end() { if (!twin.isEmpty()) sh("pm remove-user " + twin); }
    @After public void down() { Board.chats = null; shut(); on(MAIN, true); on(WORK, true); sh("am force-stop " + MAIN); sh("am force-stop " + WORK); sh("input keyevent 3"); nap(500); }
    static void on(String p, boolean y) { sh("pm " + (y ? "enable " : "disable-user --user 0 ") + p); nap(300); }
    static String heard() { return sh("logcat -d -s CHATSTUB:I -v raw"); }
    static void opened(String pkg, String user, String data) { must("chat in " + pkg + " of " + user, 15000, () -> heard().contains(pkg + " user=" + user + " data=" + data)); nap(900); }
    static void number(String... l) { lines(l); freeze(); }
    /** The phone's second profile, made the way the phone itself makes one for the double of an app. */
    static boolean twin() { if (twin.isEmpty()) { String s = sh("pm create-user --profileOf 0 --user-type android.os.usertype.profile.CLONE twin"); log("CLONE " + s); java.util.regex.Matcher m = java.util.regex.Pattern.compile("id (\\d+)").matcher(s); if (!m.find()) return false; twin = m.group(1); sh("am start-user -w " + twin); nap(2500); log("CLONE install " + sh("pm install-existing --user " + twin + " " + MAIN)); nap(1500); } return true; }
    static void rows(String w) { int s = ui(() -> C.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds().height()); for (String d : w.split("\\|")) { whole(d); View v = any(d); int y = ui(() -> { int[] a = new int[2]; v.getLocationOnScreen(a); return a[1]; }); assertTrue(d + " is low, under the thumb: " + y + " of " + s, y > s * .45f); } }

    @Test public void a_noneOnThePhone() { on(MAIN, false); on(WORK, false); number(N); stroke("l0"); shot("wa-none"); assertNull("no button without the app", any("واتساب")); for (String s : new String[]{"اتصال", "حفظ جهة", "نسخ الرقم", "المزيد"}) whole(s); }
    @Test public void b_onlyOne() { on(WORK, false); number(N); stroke("l0"); for (String s : new String[]{"تحديد النص", "اتصال", "واتساب", "حفظ جهة", "نسخ الرقم", "المزيد"}) whole(s); fits("wa-row"); shot("wa-row"); sh("logcat -c"); press("واتساب"); opened(MAIN, "0", "whatsapp://send?phone=" + D0); assertNull("closed behind it", board()); shot("wa-one"); }
    @Test public void c_twoOfThem() { number("ورشة الساحل", N); stroke("l1"); press("واتساب"); must("the list", 6000, () -> any("فتح المحادثة في واتساب") != null); nap(500); shot("wa-two"); fits("wa-two"); rows("فتح في WhatsApp|فتح في WA Business"); assertNotNull("the number stands over them", any("الرقم +" + D0)); assertNull(any("فتح النسخة المكررة والرقم")); sh("logcat -c"); press("فتح في WA Business"); opened(WORK, "0", "whatsapp://send?phone=" + D0); assertFalse(heard().contains(MAIN + " user"));
        // back closes the list first, and the frozen screen stays
        number(N); stroke("l0"); press("واتساب"); must("the list", 6000, () -> any("فتح المحادثة") != null); sh("input keyevent 4"); must("the list has gone", 5000, () -> any("فتح المحادثة") == null); nap(400); assertNotNull(board()); }
    @Test public void d_writtenInOtherWays() { String[][] l = {{"+218 91 000 0123", D0}, {"00218910000123", D0}, {"٠٩١٠٠٠٠١٢٣", D0}, {"+20 100 000 0123", "201000000123"}, {"01000000123", "201000000123"}, {"0612000123", "218612000123"}}; on(WORK, false); for (String[] q : l) { number(q[0]); stroke("l0"); log("WAYS " + q[0] + " " + state()); sh("logcat -c"); press("واتساب"); opened(MAIN, "0", "whatsapp://send?phone=" + q[1]); sh("am force-stop " + MAIN); }
        on(WORK, true); number("0612000123"); stroke("l0"); press("واتساب"); must("said of a land line", 6000, () -> any("هذا رقم أرضي") != null); shot("wa-wired"); fits("wa-wired"); shut();
        number("091000012", "099123456780012"); for (String s : new String[]{"l0", "l1"}) { stroke(s); assertNull("not for " + target(), any("واتساب")); } }
    @Test public void e_amongWordsAndNumbers() { number("للاستفسار اتصل على " + N); PlusTest.all(); shot("wa-words"); PlusTest.reach("واتساب"); must("the list", 6000, () -> any("الرقم +" + D0) != null); shut();
        number("المبيعات 0910000123", "الصيانة 0920000456"); PlusTest.all(); shot("wa-many"); fits("wa-many"); for (String s : new String[]{"نسخ 0920000456", "اتصال 0920000456", "واتساب 0920000456", "واتساب 0910000123"}) whole(s); press("واتساب 0920000456"); must("the list", 6000, () -> any("الرقم +218920000456") != null); shut(); }

    @Test public void w_theDouble() { Assume.assumeTrue("a phone with clone profiles", twin()); Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + D0)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(MAIN), send = new Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(MAIN), own = new Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=" + D0)).setPackage(MAIN); for (Intent i : new Intent[]{web, send, own}) log("TWIN query " + i.getAction() + " " + i.getData() + " => " + C.getPackageManager().queryIntentActivities(i, 0));
        List<Chat.Copy> l = Chat.INSTANCE.copies(C); for (Chat.Copy k : l) log("TWIN copy " + k.getPkg() + " | " + k.getName() + " | " + k.getNote() + " | " + k.getUser()); assertEquals(3, l.size()); assertTrue(l.get(2).getTwin());
        number(N); stroke("l0"); press("واتساب"); must("the list", 6000, () -> any("فتح المحادثة") != null); nap(500); shot("wa-three"); fits("wa-three"); rows("فتح في WhatsApp، النسخة الأصلية|فتح في WhatsApp، النسخة المكررة|فتح في WA Business");
        // the first one goes to the first one, though a double is there
        sh("logcat -c"); press("فتح في WhatsApp، النسخة الأصلية"); nap(1500); shot("wa-main-with-twin"); opened(MAIN, "0", "whatsapp://send?phone=" + D0); sh("am force-stop " + MAIN); }
    /** The phone's own question for the two: the double gets the very number. Before its address is known to the phone, with it chosen by hand, and with it verified as the real app has it. */
    @Test public void x_theDoubleByThePhonesList() { Assume.assumeTrue(twin()); prefs("own"); android.accessibilityservice.AccessibilityServiceInfo z = U.getServiceInfo(); z.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS; U.setServiceInfo(z);
        for (String how : new String[]{"plain", "chosen", "verified"}) { if (how.equals("chosen")) for (String u : new String[]{"0", twin}) sh("pm set-app-links-user-selection --user " + u + " --package " + MAIN + " true wa.me"); if (how.equals("verified")) log("LINKS " + sh("pm set-app-links --package " + MAIN + " 1 wa.me") + sh("pm get-app-links " + MAIN));
            number(N); stroke("l0"); press("واتساب"); sh("logcat -c"); press("فتح في WhatsApp، النسخة المكررة"); List<Rect> r = new ArrayList<>(); must("both are offered, " + how + " heard " + heard(), 9000, () -> { r.clear(); for (AccessibilityWindowInfo x : U.getWindows()) if (x.getRoot() != null && x.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) named(x.getRoot(), r); return r.size() == 2; }); nap(700); shot("wa-list-" + how); log("TWIN list " + how + " " + top() + " " + r);
            Rect q = r.get(1); sh("input tap " + q.centerX() + " " + q.centerY()); nap(600); if (!heard().contains(" user=")) PlusTest.node("(?i)just once", 4000); opened(MAIN, twin, "https://wa.me/" + D0); shot("wa-list-opened-" + how); log("TWIN heard " + how + " " + heard()); sh("am force-stop --user " + twin + " " + MAIN); sh("am force-stop " + MAIN); sh("input keyevent 3"); nap(700); } }
    static void named(AccessibilityNodeInfo n, List<Rect> r) { if (n.getText() != null && n.getText().toString().equals("WhatsApp")) { Rect q = new Rect(); n.getBoundsInScreen(q); r.add(q); } for (int i = 0; i < n.getChildCount(); i++) if (n.getChild(i) != null) named(n.getChild(i), r); }
    /** The other way: it opens on its first page with the number on the clipboard, and the next press goes there at once. */
    @Test public void y_theDoubleByItsOwnDoor() { Assume.assumeTrue(twin()); prefs("own"); for (int n = 0; n < 2; n++) { number(N); stroke("l0"); press("واتساب"); must("the list", 6000, () -> any("فتح المحادثة") != null); nap(500); if (n == 0) { shot("wa-door"); fits("wa-door"); rows("فتح في WhatsApp، النسخة المكررة|فتح النسخة المكررة والرقم منسوخ"); } else { shot("wa-door-again"); fits("wa-door-again"); whole("اختيار من نافذة الهاتف"); }
            sh("logcat -c"); acted(); press(n == 0 ? "فتح النسخة المكررة والرقم منسوخ" : "فتح في WhatsApp، النسخة المكررة"); must("the double in front", 15000, () -> heard().contains(MAIN + " user=" + twin + " data=null")); nap(900); shot("wa-door-opened-" + n); assertNull(board()); assertEquals("+" + D0, clip()); sh("am force-stop --user " + twin + " " + MAIN); } prefs("own"); }
    @Test public void i_manyCopies() { List<Chat.Copy> l = new ArrayList<>(); Drawable d = C.getPackageManager().getDefaultActivityIcon(); for (int i = 0; i < 6; i++) l.add(new Chat.Copy("com.whatsapp.n" + i, i == 3 ? "WhatsApp with a very long name of its own" : "WhatsApp " + i, "نسخة أخرى", d, null, null)); Board.chats = l; number(N); stroke("l0"); press("واتساب"); must("the list", 6000, () -> any("فتح المحادثة") != null); nap(500); shot("wa-six"); rows("فتح في WhatsApp 0|فتح في WhatsApp 1"); PlusTest.reach("فتح في WhatsApp 5"); nap(300); assertNotNull("one that is gone by now is said, and the screen stays", board()); }

    /** Kept for real on the phone's own page, and read back from its list of contacts. */
    @Test public void f_contactBothWays() { String[][] l = {{N, "+" + D0, N}, {"+218 92 000 0456", "+218920000456", "0920000456"}, {"+20 100 000 0123", "+201000000123", null}}; for (String[] q : l) { lines("ورشة الساحل", q[0]); freeze(); stroke("l1"); PlusTest.Catch k = new PlusTest.Catch(); press("حفظ جهة"); Intent i = k.one("the contact page"); assertEquals(q[1], i.getStringExtra("phone")); assertEquals(q[2], i.getStringExtra("secondary_phone")); closed(); }
        sh("pm grant " + ME + ".test android.permission.READ_CONTACTS"); sh("content delete --uri content://com.android.contacts/raw_contacts"); lines("ورشة الساحل", N); freeze(); PlusTest.all(); PlusTest.reach("حفظ جهة"); nap(5000); shot("contact-page"); log("CONTACT page " + top()); for (int t = 0; t < 4 && !phones().replaceAll("[ -]", "").contains(D0); t++) { boolean y = PlusTest.node("(?i)(save|حفظ|continue|skip|don.t allow|not now|cancel|ok|got it)", 6000); nap(2500); shot("contact-" + t); log("CONTACT pressed " + y + " " + top()); }
        String p = phones(); log("CONTACT kept " + p); assertTrue(p, p.replaceAll("[ -]", "").contains("+" + D0) && p.replaceAll("[ -]", "").contains("=" + N)); shot("contact-kept"); sh("content delete --uri content://com.android.contacts/raw_contacts"); }
    static String phones() { return sh("content query --uri content://com.android.contacts/data/phones --projection display_name:data1:contact_id"); }

    /** The second sign: its own name and look, the same press; the first one is what it was. */
    @Test public void g_secondIcon() { PackageManager pm = C.getPackageManager(); Map<String, ResolveInfo> m = new TreeMap<>(); for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(ME), 0)) m.put(r.activityInfo.name, r); log("ICONS " + m.keySet()); assertEquals(new TreeSet<>(Arrays.asList(ME + ".Go", ME + ".Main", ME + ".Smart")), new TreeSet<>(m.keySet())); assertEquals("التقاط ذكي", m.get(ME + ".Smart").loadLabel(pm).toString()); assertEquals("قَبَس", m.get(ME + ".Go").loadLabel(pm).toString()); assertEquals("قَبَس", pm.getApplicationLabel(C.getApplicationInfo()).toString());
        // whichever way a side panel looks the sign up, by the page, by the page behind it or by the app alone, this name comes with the light one
        assertNull("a page of its own", m.get(ME + ".Smart").activityInfo.targetActivity);
        for (String s : new String[]{"Go", "Smart", "app"}) { Drawable d = s.equals("app") ? pm.getApplicationIcon(C.getApplicationInfo()) : m.get(ME + "." + s).loadIcon(pm); Bitmap b = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, 432, 432); d.draw(new Canvas(b)); keep("icon-" + s, b); int p = b.getPixel(216, 60); assertEquals(s, !s.equals("Go"), Color.red(p) > 240 && Color.blue(p) > 240); }
        for (String s : new String[]{"Smart", "Go"}) { lines(N); sh("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n " + ME + "/." + s); frozen(); stroke("l0"); assertEquals(s, N, target()); shut(); }
        // and from a side panel that opens apps in half a screen
        lines(N); half("Smart"); frozen(); assertNotNull(board()); shot("smart-half"); }
}
