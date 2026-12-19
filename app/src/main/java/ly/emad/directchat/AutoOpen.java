package ly.emad.directchat;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * يكمل فتح المحادثة داخل النسخة المكررة: محادثة جديدة، بحث، كتابة الرقم، ثم فتحه.
 * يعمل ثواني فقط بعد ضغطك على «واتساب المكرر»، ولا يضغط زر إرسال أو اتصال أبدًا.
 */
public class AutoOpen extends AccessibilityService {

    private static final int CHATS = 1;
    private static final int NEW_CHAT = 2;
    private static final int TYPE = 3;
    private static final int RESULT = 4;
    private static final int OPENED = 5;

    private static final long LIMIT_MS = 12000;
    private static final long TICK_MS = 50;
    /** مهلة تحميل واتساب قبل اعتبار الشاشة غريبة. */
    private static final long LOADING_MS = 4000;

    private static final String[] TAB = {"الدردشات", "دردشات", "المحادثات", "Chats"};
    private static final String[] FAB = {"دردشة جديدة", "محادثة جديدة", "رسالة جديدة",
            "إرسال رسالة", "New chat", "Send message", "New message"};
    private static final String[] SEARCH = {"بحث", "Search"};
    private static final String[] CHAT = {"دردشة", "مراسلة", "محادثة", "Chat", "Message"};
    private static final String[] INVITE = {"دعوة", "Invite"};
    private static final String[] CALL_SCREEN = {"مكالمة جديدة", "اتصال جديد", "New call"};

    /** صفوف ثابتة في شاشة «تحديد جهة اتصال»، ليست أشخاصًا. */
    private static final String[] MENU = {"جهة اتصال جديدة", "مجموعة جديدة", "مجتمع جديد",
            "مناسبة جديدة", "مشاركة رابط الدعوة", "دعوة", "المساعدة",
            "New contact", "New group", "New community", "New event", "Share invite link",
            "Invite", "Contacts help"};
    private static final String[] NEW_CONTACT = {"جهة اتصال جديدة", "New contact"};

    /** عنوانا قسم الأشخاص في نتائج البحث: ما بينهما هم الأشخاص المطابقون. */
    private static final String[] PEOPLE = {"جهات الاتصال في واتساب", "جهات الاتصال على واتساب",
            "جهات اتصال واتساب", "Contacts on WhatsApp"};
    private static final String[] NOT_PEOPLE = {"أرقام ليست", "لا توجد نتائج", "لم يتم العثور",
            "جارٍ البحث", "Not in your contacts", "No results", "Searching", "Looking"};
    private static final String[] MORE = {"المزيد", "More"};

    private static AutoOpen running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = this::tick;
    private final Runnable hideCover = this::uncover;

    private String target;
    private String phone;
    private int step;
    private long deadline;
    private long notBefore;
    private int backs;
    private long unknownUntil;
    private long stepStart;
    private long lastSeen;
    private long searchedAt;
    private Rect hitAt;
    private boolean tapped;
    private boolean sure; // ضغطنا زر المحادثة الجديدة من تبويب الدردشات نفسه
    private Cover cover;

    static boolean isOn() {
        return running != null;
    }

    /** يُستدعى قبل فتح النسخة المكررة مباشرة. */
    static void start(String packageName, String e164) {
        AutoOpen s = running;
        if (s == null) return;
        s.target = packageName;
        s.phone = e164;
        s.backs = 0;
        s.deadline = SystemClock.uptimeMillis() + LIMIT_MS;
        s.unknownUntil = SystemClock.uptimeMillis() + LOADING_MS;
        s.lastSeen = 0;
        s.searchedAt = 0;
        s.sure = false;
        s.tapped = false;
        s.hitAt = null;
        s.go(CHATS, 0);
        s.handler.removeCallbacks(s.hideCover);
        s.cover.show(e164);
        s.handler.removeCallbacks(s.ticker);
        s.handler.postDelayed(s.ticker, TICK_MS);
    }

    @Override
    protected void onServiceConnected() {
        cover = new Cover(this);
        running = this;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(ticker);
        running = null;
        if (cover != null) cover.hide();
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // تغيّرت شاشة واتساب: نتابع فورًا بدل انتظار النبضة. لا شيء إن لم يضغط المستخدم
        if (phone == null) return;
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    @Override
    public void onInterrupt() {
        finish();
    }

    private void go(int next, long wait) {
        step = next;
        stepStart = SystemClock.uptimeMillis();
        notBefore = stepStart + wait;
    }

    private void uncover() {
        if (cover != null) cover.hide();
    }

    private void finish() {
        phone = null;
        cover.hide();
        handler.removeCallbacks(ticker);
    }

    private void tick() {
        if (phone == null) return;
        long now = SystemClock.uptimeMillis();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        boolean here = root != null && target.contentEquals(
                root.getPackageName() == null ? "" : root.getPackageName());
        if (here) lastSeen = now;
        if (step == OPENED && now - stepStart > 2500) {
            if (here && editable(read(root)) != null && byId(root, "entry") == null) {
                deadline = 0; // ما زلنا في البحث: لم تُفتح المحادثة
            } else {
                finish();
                return;
            }
        }
        if (lastSeen > 0 && now - lastSeen > 2500) {
            finish(); // خرج المستخدم من واتساب بنفسه
            return;
        }
        if (now > deadline) {
            saveReport();
            phone = null;
            handler.removeCallbacks(ticker);
            cover.fail(getString(R.string.auto_stopped, step));
            handler.removeCallbacks(hideCover);
            handler.postDelayed(hideCover, 2500);
            return;
        }
        if (here && now >= notBefore) {
            try {
                act(root);
            } catch (RuntimeException ignored) {
                // تغيّرت الشاشة أثناء القراءة، نعيد في النبضة التالية
            }
        }
        if (phone != null) handler.postDelayed(ticker, TICK_MS);
    }

    /** الطريق السريع: بأسماء العناصر المعروفة، دون قراءة الشاشة كلها. */
    private boolean quick(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo fab = step <= TYPE ? byId(root, "fab") : null;
        if (step == CHATS || step == NEW_CHAT) {
            if (fab == null || byId(root, "conversations_row_contact_name") == null
                    || byId(root, "entry") != null || !click(fab)) {
                return false;
            }
            sure = true;
            go(TYPE, 0);
            return true;
        }
        if (step == TYPE && fab == null) {
            AccessibilityNodeInfo field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (field != null && field.isEditable()) return type(field);
            AccessibilityNodeInfo search = searchedAt == 0 ? byId(root, "menuitem_search") : null;
            if (search != null && click(search)) {
                searchedAt = SystemClock.uptimeMillis();
                return true;
            }
        }
        return false;
    }

    private boolean type(AccessibilityNodeInfo field) {
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, phone);
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) return false;
        go(RESULT, 0);
        return true;
    }

    private void act(AccessibilityNodeInfo root) {
        if (quick(root)) return;
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collect(root, all, 0);
        if (!sure && (step == TYPE || step == RESULT) && labelled(all, CALL_SCREEN) != null) {
            back(); // شاشة مكالمات، ليست ما نريد
            return;
        }
        switch (step) {
            case CHATS: {
                if (byId(root, "entry") != null) {
                    back(); // فُتحت على محادثة سابقة
                    break;
                }
                if (labelled(all, NEW_CONTACT) != null && labelled(all, CALL_SCREEN) == null) {
                    go(TYPE, 0); // بقيت شاشة البحث مفتوحة من مرة سابقة
                    break;
                }
                AccessibilityNodeInfo tab = starting(all, TAB);
                if (tab != null && !isSelected(tab) && click(tab)) {
                    go(NEW_CHAT, 150);
                } else if (tab != null || isHome(root)) {
                    go(NEW_CHAT, 0);
                } else if (SystemClock.uptimeMillis() > unknownUntil) {
                    back(); // شاشة أخرى بقيت مفتوحة، لا شاشة تحميل
                }
                break;
            }
            case NEW_CHAT: {
                AccessibilityNodeInfo fab = byId(root, "fab");
                if (fab == null) fab = starting(all, FAB);
                if (fab == null) fab = floatingButton(all, starting(all, TAB));
                if (fab != null && click(fab)) go(TYPE, 100);
                break;
            }
            case TYPE: {
                if (starting(all, TAB) != null) {
                    // ما زلنا في القائمة: ننتظر الانتقال، أو نعيد الضغط إن ضاع
                    if (SystemClock.uptimeMillis() - stepStart > 1500) go(NEW_CHAT, 0);
                    break;
                }
                AccessibilityNodeInfo field = editable(all);
                if (field != null) {
                    type(field);
                    break;
                }
                // ضغطة واحدة ثم ننتظر ظهور الحقل
                if (SystemClock.uptimeMillis() - searchedAt < 1200) break;
                AccessibilityNodeInfo search = byId(root, "menuitem_search");
                if (search == null) search = labelled(all, SEARCH);
                if (search != null && click(search)) searchedAt = SystemClock.uptimeMillis();
                break;
            }
            case RESULT: {
                AccessibilityNodeInfo hit = result(root, all);
                if (hit != null && press(hit)) {
                    go(OPENED, 0);
                    break;
                }
                AccessibilityNodeInfo typed = editable(all);
                if (typed != null && !samePhone(typed.getText())
                        && SystemClock.uptimeMillis() - stepStart > 700) {
                    go(TYPE, 0); // لم يُقبل الرقم في الحقل
                }
                break;
            }
            default: // OPENED
                if (byId(root, "entry") != null) {
                    finish();
                } else if (!tapped && SystemClock.uptimeMillis() - stepStart > 700
                        && stillSearching(all)) {
                    tapped = true; // لم يستجب الصف لأمر الضغط، ننقر مكانه
                    Tap.at(this, hitAt);
                    go(OPENED, 0);
                }
        }
    }

    private static List<AccessibilityNodeInfo> read(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collect(root, all, 0);
        return all;
    }

    private boolean stillSearching(List<AccessibilityNodeInfo> all) {
        AccessibilityNodeInfo field = editable(all);
        return hitAt != null && field != null && samePhone(field.getText());
    }

    /** ضغط نتيجة البحث: أمر الضغط أولًا، ثم نقرة في مكانها. */
    private boolean press(AccessibilityNodeInfo n) {
        hitAt = new Rect();
        n.getBoundsInScreen(hitAt);
        if (click(n)) return true;
        tapped = true;
        return Tap.at(this, hitAt);
    }

    /**
     * رقم محفوظ باسم: أول شخص تحت «جهات الاتصال في واتساب».
     * كُتب الرقم كاملًا، فكل من يظهر هنا هو صاحبه.
     */
    private AccessibilityNodeInfo personInSection(List<AccessibilityNodeInfo> all) {
        AccessibilityNodeInfo field = editable(all);
        if (field == null || !samePhone(field.getText())) return null;
        Rect typed = bounds(field);
        AccessibilityNodeInfo head = starting(all, PEOPLE);
        AccessibilityNodeInfo more = labelled(all, MORE);
        AccessibilityNodeInfo add = labelled(all, NEW_CONTACT);
        int from = head != null ? bounds(head).bottom : typed.bottom;
        // «جهة اتصال جديدة» فوق الأشخاص تعني أن القائمة لم تُصفَّ بعد
        if (add != null && bounds(add).top < from) return null;
        AccessibilityNodeInfo below = more != null ? more : add;
        if (below == null && (head == null
                || SystemClock.uptimeMillis() - stepStart < 900)) return null;
        int to = below == null ? Integer.MAX_VALUE : bounds(below).top;

        AccessibilityNodeInfo best = null;
        int highest = Integer.MAX_VALUE;
        for (AccessibilityNodeInfo n : all) {
            // النص المكتوب فقط: للصورة وصف باسم الشخص، وضغطها يفتح بطاقته لا محادثته
            CharSequence t = n.getText();
            if (n.isEditable() || !n.isVisibleToUser() || clean(t).isEmpty()) continue;
            Rect b = bounds(n);
            if (b.bottom <= b.top || b.top < from - 2 || b.bottom > to + 2) continue;
            if (begins(t, PEOPLE) || begins(t, MENU) || begins(t, NOT_PEOPLE)) continue;
            if (b.top < highest) {
                highest = b.top;
                best = n;
            }
        }
        return best;
    }

    private static Rect bounds(AccessibilityNodeInfo n) {
        Rect b = new Rect();
        n.getBoundsInScreen(b);
        return b;
    }

    /** دون علامات الاتجاه الخفية والمسافات الخاصة التي يضيفها واتساب. */
    private static String clean(CharSequence t) {
        return t == null ? "" : PhoneResolver.normalize(t).trim();
    }

    private static boolean begins(CharSequence text, String[] labels) {
        String t = clean(text);
        for (String label : labels) {
            if (t.startsWith(label)) return true;
        }
        return false;
    }

    private void back() {
        if (backs >= 3) return;
        backs++;
        performGlobalAction(GLOBAL_ACTION_BACK);
        unknownUntil = SystemClock.uptimeMillis() + LOADING_MS;
        go(CHATS, 900);
    }

    private boolean isHome(AccessibilityNodeInfo root) {
        return byId(root, "fab") != null || byId(root, "my_search_bar") != null
                || byId(root, "bottom_nav") != null
                || byId(root, "conversations_row_contact_name") != null;
    }

    /** زر المحادثة الجديدة بمكانه: أسفل زر مربع بلا نص فوق شريط التبويبات. */
    private static AccessibilityNodeInfo floatingButton(
            List<AccessibilityNodeInfo> all, AccessibilityNodeInfo tab) {
        if (tab == null) return null;
        Rect tabs = new Rect();
        tab.getBoundsInScreen(tabs);
        AccessibilityNodeInfo best = null;
        int lowest = tabs.top * 3 / 4;
        for (AccessibilityNodeInfo n : all) {
            if (!n.isClickable() || !n.isVisibleToUser() || n.getText() != null) continue;
            Rect b = new Rect();
            n.getBoundsInScreen(b);
            int w = b.right - b.left;
            int h = b.bottom - b.top;
            boolean square = h > 0 && w > h * 3 / 4 && w < h * 4 / 3;
            boolean atEdge = b.left < tabs.top / 12 || b.right > tabs.top / 3;
            if (square && atEdge && h > tabs.top / 24 && h < tabs.top / 8
                    && b.bottom <= tabs.top && b.bottom > lowest) {
                lowest = b.bottom;
                best = n;
            }
        }
        return best;
    }

    /** أسماء عناصر الشاشة وأماكنها فقط، دون نصوص المحادثات أو الأسماء. يبقى في هاتفك. */
    private void saveReport() {
        StringBuilder out = new StringBuilder("v" + Version.of(this) + " step=" + step + " backs=" + backs);
        AccessibilityNodeInfo root = getRootInActiveWindow();
        out.append(" window=").append(root == null ? "none" : root.getPackageName());
        if (root != null && target.contentEquals(
                root.getPackageName() == null ? "" : root.getPackageName())) {
            List<AccessibilityNodeInfo> all = new ArrayList<>();
            collect(root, all, 0);
            int lines = 0;
            out.append("\nsection=").append(starting(all, PEOPLE) != null)
                    .append(" more=").append(labelled(all, MORE) != null)
                    .append(" add=").append(labelled(all, NEW_CONTACT) != null)
                    .append(" field=").append(editable(all) != null
                            && samePhone(editable(all).getText()))
                    .append(" person=").append(personInSection(all) != null)
                    .append(" tapped=").append(tapped);
            for (AccessibilityNodeInfo n : all) {
                if (!n.isClickable() && !n.isEditable()) continue;
                if (++lines > 60) break;
                Rect b = new Rect();
                n.getBoundsInScreen(b);
                out.append('\n').append(n.getViewIdResourceName())
                        .append(' ').append(n.getClassName())
                        .append(' ').append(b.left).append(',').append(b.top)
                        .append('-').append(b.right).append(',').append(b.bottom);
            }
        }
        getSharedPreferences("auto", MODE_PRIVATE).edit()
                .putString("report", out.toString()).apply();
    }

    /** نتيجة الرقم نفسه، أو جهة الاتصال الوحيدة إن كان محفوظًا باسم. */
    private AccessibilityNodeInfo result(AccessibilityNodeInfo root, List<AccessibilityNodeInfo> all) {
        for (AccessibilityNodeInfo n : all) {
            if (n.isEditable() || !samePhone(n.getText())) continue;
            AccessibilityNodeInfo row = n;
            // نصعد قليلًا لنرى ما في الصف نفسه: زر «دردشة» أم «دعوة»
            for (int i = 0; i < 4 && row != null; i++) {
                List<AccessibilityNodeInfo> inside = new ArrayList<>();
                collect(row, inside, 0);
                if (editable(inside) != null) break;
                if (labelled(inside, INVITE) != null) return null;
                AccessibilityNodeInfo chat = labelled(inside, CHAT);
                if (chat != null) return chat;
                if (row.isClickable()) return row;
                row = row.getParent();
            }
        }
        AccessibilityNodeInfo person = personInSection(all);
        if (person != null) return person;
        // قبل انتهاء البحث قد تكون القائمة ناقصة
        if (SystemClock.uptimeMillis() - stepStart < 900) return null;
        List<AccessibilityNodeInfo> names =
                root.findAccessibilityNodeInfosByViewId(target + ":id/contactpicker_row_name");
        if (names != null && names.size() == 1) return names.get(0);
        return names == null || names.isEmpty() ? onlyPerson(root, all) : null;
    }

    /** رقم محفوظ باسم: يظهر الاسم لا الرقم، فنأخذ صف الشخص إن كان وحده في النتائج. */
    private AccessibilityNodeInfo onlyPerson(
            AccessibilityNodeInfo root, List<AccessibilityNodeInfo> all) {
        AccessibilityNodeInfo field = editable(all);
        if (field == null || !samePhone(field.getText())) return null;
        Rect screen = new Rect();
        Rect typed = new Rect();
        root.getBoundsInScreen(screen);
        field.getBoundsInScreen(typed);
        int width = screen.right - screen.left;

        AccessibilityNodeInfo person = null;
        Rect last = new Rect();
        for (AccessibilityNodeInfo n : all) {
            if (!n.isClickable() || !n.isVisibleToUser() || n.isEditable()) continue;
            Rect b = new Rect();
            n.getBoundsInScreen(b);
            boolean row = b.right - b.left > width * 3 / 5
                    && b.bottom - b.top > width / 12 && b.bottom - b.top < width / 3;
            if (!row || b.top < typed.bottom) continue;
            if (person != null && b.top >= last.top && b.bottom <= last.bottom) continue;
            List<AccessibilityNodeInfo> inside = new ArrayList<>();
            collect(n, inside, 0);
            if (starting(inside, MENU) != null || textStarting(inside, MENU)) continue;
            if (person != null) return null; // أكثر من شخص، لا نخمّن
            person = n;
            last = b;
        }
        return person;
    }

    private static boolean textStarting(List<AccessibilityNodeInfo> all, String[] labels) {
        for (AccessibilityNodeInfo n : all) {
            if (begins(n.getText(), labels)) return true;
        }
        return false;
    }

    private boolean samePhone(CharSequence text) {
        if (text == null) return false;
        String digits = PhoneResolver.normalize(text).replaceAll("\\D", "");
        return digits.equals(phone.substring(1));
    }

    private AccessibilityNodeInfo byId(AccessibilityNodeInfo root, String id) {
        List<AccessibilityNodeInfo> found =
                root.findAccessibilityNodeInfosByViewId(target + ":id/" + id);
        return found == null || found.isEmpty() ? null : found.get(0);
    }

    private static AccessibilityNodeInfo editable(List<AccessibilityNodeInfo> all) {
        for (AccessibilityNodeInfo n : all) {
            if (n.isEditable() && n.isVisibleToUser()) return n;
        }
        return null;
    }

    private static AccessibilityNodeInfo labelled(List<AccessibilityNodeInfo> all, String[] labels) {
        for (String label : labels) {
            for (AccessibilityNodeInfo n : all) {
                if (n.isVisibleToUser() && !n.isEditable()
                        && (is(n.getText(), label) || is(n.getContentDescription(), label))) {
                    return n;
                }
            }
        }
        return null;
    }

    /** مثل labelled لكن يقبل زيادة بعد الاسم، مثل «الدردشات، 45 غير مقروءة». */
    private static AccessibilityNodeInfo starting(List<AccessibilityNodeInfo> all, String[] labels) {
        AccessibilityNodeInfo exact = labelled(all, labels);
        if (exact != null) return exact;
        for (String label : labels) {
            for (AccessibilityNodeInfo n : all) {
                if (n.isVisibleToUser() && !n.isEditable()
                        && (clean(n.getContentDescription()).startsWith(label)
                        || clean(n.getText()).startsWith(label))) {
                    return n;
                }
            }
        }
        return null;
    }

    private static boolean is(CharSequence text, String label) {
        return text != null && clean(text).equalsIgnoreCase(label);
    }

    private static boolean isSelected(AccessibilityNodeInfo n) {
        for (int i = 0; i < 3 && n != null; i++) {
            if (n.isSelected()) return true;
            n = n.getParent();
        }
        return false;
    }

    /** يضغط العنصر أو أقرب أب قابل للضغط. */
    private static boolean click(AccessibilityNodeInfo n) {
        for (int i = 0; i < 6 && n != null; i++) {
            if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            n = n.getParent();
        }
        return false;
    }

    private static void collect(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int depth) {
        if (n == null || depth > 40 || out.size() > 1500) return;
        out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out, depth + 1);
    }
}
