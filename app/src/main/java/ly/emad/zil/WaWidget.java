package ly.emad.zil;

import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Adapter;
import android.widget.AdapterView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * يقرأ أداة «الرسائل غير المقروءة» التي يقدّمها واتساب نفسه للشاشة الرئيسية، كما يفعل أي مشغّل شاشة.
 * لا ضغط على أي صف ولا تشغيل لأي PendingIntent، فلا تُفتح محادثة ولا يُرسل إشعار قراءة.
 */
final class WaWidget {
    static final int HOST = 0x5A11;
    static final class Row { String conv = "", sender = "", text = "", time = ""; @Override public String toString() { return conv + "|" + sender + "|" + text + "|" + time; } }
    interface Done { void rows(List<Row> rows, int total, long ms); }

    final Context c;
    final Host host;
    final Handler ui = new Handler(Looper.getMainLooper());
    View view;
    int id;
    volatile int changes;
    Runnable onChange;

    final class V extends AppWidgetHostView {
        V(Context c) { super(c); }
        @Override public void updateAppWidget(android.widget.RemoteViews r) { super.updateAppWidget(r); bump(); }
    }
    final class Host extends AppWidgetHost {
        Host(Context c) { super(c, HOST); }
        @Override protected AppWidgetHostView onCreateView(Context c, int i, AppWidgetProviderInfo p) { return new V(c); }
    }
    void bump() { changes++; if (onChange != null) onChange.run(); }

    WaWidget(Context ctx) { c = ctx.getApplicationContext(); host = new Host(c); }

    /** أدوات واتساب المثبّتة التي يمكن تكبيرها؛ أداة الكاميرا تُستبعد لاحقًا لأنها بلا قائمة. */
    static List<AppWidgetProviderInfo> providers(Context c, String pkg) {
        List<AppWidgetProviderInfo> out = new ArrayList<>();
        for (AppWidgetProviderInfo p : AppWidgetManager.getInstance(c).getInstalledProviders())
            if (p.provider.getPackageName().equals(pkg)) out.add(p);
        out.sort((a, b) -> Integer.compare(b.minWidth * b.minHeight, a.minWidth * a.minHeight));
        return out;
    }

    void show(int id, AppWidgetProviderInfo p) {
        this.id = id;
        host.startListening();
        view = host.createView(c, id, p);
        layout();
    }
    void layout() {
        float d = c.getResources().getDisplayMetrics().density;
        view.measure(View.MeasureSpec.makeMeasureSpec((int) (360 * d), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((int) (640 * d), View.MeasureSpec.EXACTLY));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }

    static AdapterView<?> list(View v) {
        if (v instanceof AdapterView) return (AdapterView<?>) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { AdapterView<?> a = list(((ViewGroup) v).getChildAt(i)); if (a != null) return a; }
        return null;
    }
    static void texts(View v, List<TextView> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) { if (((TextView) v).getText().length() > 0) out.add((TextView) v); }
        else if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), out);
    }

    private static final Pattern TIME = Pattern.compile("^[\\d٠-٩]{1,2}[:.][\\d٠-٩]{2}(\\s*\\S{1,5})?$|^[\\d٠-٩]{1,4}[/.\\-‏][\\d٠-٩]{1,2}([/.\\-‏][\\d٠-٩]{1,4})?$|^أمس$|^الأمس$|^yesterday$", Pattern.CASE_INSENSITIVE);

    static Row parse(View v) {
        List<TextView> ts = new ArrayList<>();
        texts(v, ts);
        if (ts.size() < 2) return null;
        Row r = new Row();
        CharSequence body = null;
        for (TextView t : ts) {
            String s = Parse.plain(t.getText());
            if (r.time.isEmpty() && TIME.matcher(s).matches()) r.time = t.getText().toString();
            else if (r.conv.isEmpty()) r.conv = t.getText().toString();
            else if (body == null) body = t.getText();
        }
        if (body == null) return null;
        r.text = body.toString();
        if (body instanceof Spanned) for (StyleSpan sp : ((Spanned) body).getSpans(0, body.length(), StyleSpan.class)) {
            int a = ((Spanned) body).getSpanStart(sp), b = ((Spanned) body).getSpanEnd(sp);
            if (sp.getStyle() != Typeface.BOLD || a != 0) continue;
            String who = body.subSequence(0, b).toString().trim();
            if (!who.endsWith(":") && !(b < body.length() && body.charAt(b) == ':')) continue;
            r.sender = who.replaceAll(":$", "").trim();
            r.text = body.subSequence(b, body.length()).toString().replaceAll("^:?\\s*", "");
        }
        return r;
    }

    /** يقرأ كل الصفوف على دفعات، في خيط الواجهة بدون تجميده. */
    void read(Done done) { ui.post(() -> start(done, SystemClock.uptimeMillis())); }

    private void start(Done done, long t0) {
        layout();
        AdapterView<?> l = list(view);
        Adapter a = l == null ? null : l.getAdapter();
        if (a == null || a.getCount() == 0) {
            if (SystemClock.uptimeMillis() - t0 > 8000) done.rows(new ArrayList<>(), a == null ? -1 : 0, SystemClock.uptimeMillis() - t0);
            else ui.postDelayed(() -> start(done, t0), 100);
            return;
        }
        batch(done, t0, l, a, new ArrayList<>(), 0, a.getCount());
    }
    private void batch(Done done, long t0, AdapterView<?> l, Adapter a, List<Row> out, int from, int total) {
        int to = Math.min(total, from + 20);
        if (from >= total) { done.rows(out, total, SystemClock.uptimeMillis() - t0); return; }
        List<View> vs = new ArrayList<>();
        for (int i = from; i < to && i < a.getCount(); i++) vs.add(a.getView(i, null, l));
        long s = SystemClock.uptimeMillis();
        ui.postDelayed(new Runnable() { @Override public void run() {
            List<Row> rs = new ArrayList<>();
            for (View v : vs) { Row r = parse(v); if (r != null) rs.add(r); }
            if (rs.size() < vs.size() && SystemClock.uptimeMillis() - s < 3000) { ui.postDelayed(this, 20); return; }
            out.addAll(rs);
            batch(done, t0, l, a, out, to, total);
        } }, 0);
    }
}
