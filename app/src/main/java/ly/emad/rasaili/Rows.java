package ly.emad.rasaili;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/** صف المحادثة وصورة الشخص بنفس شكل قائمة رسائل سامسونق. */
final class Rows {
    private Rows() { }

    /** صورة دائرية: رمادية بأيقونة شخص للأرقام والمرسلين، وملونة بالحرف الأول لجهات الاتصال. */
    static final class Avatar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        String letter; int color;

        Avatar(Context c) { super(c); }

        void set(String name, String key, boolean contact) {
            if (contact && name != null && !name.isEmpty() && !Character.isDigit(name.charAt(0)) && name.charAt(0) != '+') {
                letter = name.substring(0, name.offsetByCodePoints(0, 1));
                color = Ui.avatarColor(key);
            } else { letter = null; color = Ui.dark ? 0xFF3A3A3C : 0xFFE7E6E9; }
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f;
            p.setColor(color);
            c.drawCircle(w / 2, h / 2, r, p);
            p.setColor(letter != null ? 0xFFFFFFFF : (Ui.dark ? 0xFF8E8D92 : 0xFFAEADB0));
            if (letter != null) {
                p.setTextSize(r * 0.95f);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(letter, w / 2, h / 2 - (p.descent() + p.ascent()) / 2, p);
            } else {
                c.drawCircle(w / 2, h / 2 - r * 0.17f, r * 0.17f, p);
                c.save();
                c.clipRect(0, 0, w, h / 2 + r * 0.33f);
                c.drawOval(w / 2 - r * 0.33f, h / 2 + r * 0.05f, w / 2 + r * 0.33f, h / 2 + r * 0.62f, p);
                c.restore();
            }
        }
    }

    static final class Holder {
        Avatar avatar; TextView name, date, snippet, badge; Icons lock;
    }

    /** صف محادثة بترتيب سامسونق: الصورة يمين، الاسم والنص في الوسط، وعمود التاريخ والعداد يسار (النص لا يمتد تحته). */
    static View threadRow(Context c) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.TOP);
        r.setPadding(Ui.dp(c, 16), Ui.dp(c, 13), Ui.dp(c, 16), Ui.dp(c, 13));
        r.setMinimumHeight(Ui.dp(c, 74));
        Holder h = new Holder();
        h.avatar = new Avatar(c);
        LinearLayout.LayoutParams ap = Ui.lp(Ui.dp(c, 40), Ui.dp(c, 40));
        ap.setMargins(0, Ui.dp(c, 2), 0, 0);
        ap.setMarginEnd(Ui.dp(c, 14));
        r.addView(h.avatar, ap);

        LinearLayout body = Ui.col(c);
        LinearLayout top = Ui.row(c);
        h.name = Ui.oneLine(Ui.text(c, "", 16.5f, Ui.TEXT, false));
        h.name.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        h.name.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
        h.name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        top.addView(h.name, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
        h.lock = new Icons(c, Icons.LOCK, Ui.SUB);
        h.lock.setVisibility(View.GONE);
        top.addView(h.lock, Ui.lp(Ui.dp(c, 16), Ui.dp(c, 16)));
        body.addView(top);
        h.snippet = Ui.text(c, "", 13.5f, Ui.SUB, false);
        h.snippet.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        h.snippet.setMaxLines(2);
        h.snippet.setEllipsize(android.text.TextUtils.TruncateAt.END);
        h.snippet.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
        h.snippet.setLineSpacing(Ui.dp(c, 1.5f), 1f);
        h.snippet.setPadding(0, Ui.dp(c, 2), 0, 0);
        body.addView(h.snippet);
        r.addView(body, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));

        // عمود التاريخ والعداد
        LinearLayout side = Ui.col(c);
        side.setGravity(Gravity.START);
        h.date = Ui.text(c, "", 12.5f, Ui.DATE, false);
        h.date.setPadding(0, Ui.dp(c, 2), 0, 0);
        h.date.setSingleLine(true);
        side.addView(h.date, Ui.lp(Ui.WRAP, Ui.WRAP));
        h.badge = Ui.text(c, "", 10.5f, 0xFFFFFFFF, false);
        h.badge.setGravity(Gravity.CENTER);
        h.badge.setMinWidth(Ui.dp(c, 18));
        h.badge.setPadding(Ui.dp(c, 5), 0, Ui.dp(c, 5), 0);
        h.badge.setBackground(Ui.round(Ui.BADGE, Ui.dp(c, 9)));
        LinearLayout.LayoutParams bp = Ui.lp(Ui.WRAP, Ui.dp(c, 18));
        bp.topMargin = Ui.dp(c, 8);
        bp.gravity = Gravity.LEFT;
        side.addView(h.badge, bp);
        LinearLayout.LayoutParams sp = Ui.lp(Ui.WRAP, Ui.WRAP);
        sp.setMarginStart(Ui.dp(c, 14));
        r.addView(side, sp);

        r.setTag(h);
        Ui.ripple(r, true);
        r.setClickable(false); // داخل القائمة: اللمس للقائمة نفسها حتى يعمل فتح المحادثة والضغط المطوّل
        r.setLongClickable(false);
        return r;
    }

    static void bind(Context c, View v, Sms.Thread t) {
        Holder h = (Holder) v.getTag();
        h.avatar.set(t.name, t.address, t.known);
        h.name.setText(t.name);
        h.date.setText(when(c, t.date));
        boolean locked = t.flags.locked;
        h.lock.setVisibility(locked ? View.VISIBLE : View.GONE);
        String s = locked ? "محادثة مقفلة بالبصمة" : t.snippet.replace('\n', ' ');
        if (t.lastType == Sms.FAILED) s = "⚠ لم تُرسل: " + s;
        h.snippet.setText(s);
        h.badge.setVisibility(t.unread > 0 ? View.VISIBLE : View.GONE);
        h.badge.setText(t.unread > 99 ? "99+" : String.valueOf(t.unread));
    }

    private static final ThreadLocal<java.util.HashMap<String, SimpleDateFormat>> FMT = ThreadLocal.withInitial(java.util.HashMap::new);
    static final Locale AR = new Locale("ar");

    /** نص التاريخ بأرقام لاتينية. القالب يُجهَّز مرة واحدة لكل خيط (تجهيزه لكل سطر كان يثقل القوائم الطويلة). */
    static String fmt(String pattern, Locale l, long t) {
        java.util.HashMap<String, SimpleDateFormat> m = FMT.get();
        String k = l.getLanguage() + pattern;
        SimpleDateFormat f = m.get(k);
        if (f == null) { f = new SimpleDateFormat(pattern, l); m.put(k, f); }
        f.setTimeZone(java.util.TimeZone.getDefault());
        return latinDigits(f.format(new java.util.Date(t)));
    }

    /** التاريخ بنفس أسلوب سامسونق: «2:21 ص» اليوم، «18 ديسمبر» هذا العام، وإلا التاريخ كاملاً. */
    static String when(Context c, long t) {
        Calendar now = Calendar.getInstance(), d = Calendar.getInstance();
        d.setTimeInMillis(t);
        if (DateUtils.isToday(t)) return time(t);
        if (now.get(Calendar.YEAR) == d.get(Calendar.YEAR)) return fmt("dd MMMM", AR, t);
        return fmt("dd/MM/yyyy", Locale.US, t);
    }

    static String time(long t) {
        Calendar d = Calendar.getInstance();
        d.setTimeInMillis(t);
        int h = d.get(Calendar.HOUR);
        if (h == 0) h = 12;
        return String.format(Locale.US, "%d:%02d %s", h, d.get(Calendar.MINUTE), d.get(Calendar.AM_PM) == Calendar.AM ? "ص" : "م");
    }

    /** «السبت 19 ديسمبر» لفواصل الأيام داخل المحادثة. */
    static String day(long t) {
        Calendar now = Calendar.getInstance(), d = Calendar.getInstance();
        d.setTimeInMillis(t);
        String f = now.get(Calendar.YEAR) == d.get(Calendar.YEAR) ? "EEEE d MMMM" : "EEEE d MMMM yyyy";
        return fmt(f, AR, t);
    }

    static String latinDigits(String s) { return Parse.norm(s); }
}
