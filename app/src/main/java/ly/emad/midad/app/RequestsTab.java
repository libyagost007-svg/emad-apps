package ly.emad.midad.app;

import android.app.ActivityManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import ly.emad.midad.core.Prefs;

/** Requests tab: «طلب جديد» (local form handed to WhatsApp / email through the share sheet) and «طلباتي» (saved on this device). */
final class RequestsTab extends MainActivity.Tab {
    static final String[][] TYPES = {{"feature", "طلب ميزة", "idea", "ما الميزة التي تريدها؟ وكيف ستفيدك؟"},
            {"bug", "بلاغ مشكلة", "bug", "ماذا حدث؟ وما الخطوات التي أوصلتك للمشكلة؟"},
            {"suggestion", "اقتراح", "request", "اكتب اقتراحك هنا…"}};

    final FrameLayout content;
    View formView, listView;
    int type = 0;
    Uri image;
    EditText name, title, details, contact;
    TextView imageLabel;
    View imageRemove;
    LinearLayout typeRow;

    RequestsTab(MainActivity a) {
        super(a, "مِداد");
        Widgets.Segmented seg = new Widgets.Segmented(a, new String[]{"طلب جديد", "طلباتي"}, 0);
        LinearLayout.LayoutParams sl = Ui.lp(Ui.MATCH, Ui.WRAP);
        sl.setMargins(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 6));
        body.addView(seg, sl);
        content = new FrameLayout(a);
        body.addView(content, Ui.lp(Ui.MATCH, Ui.WRAP));
        formView = form();
        content.addView(formView);
        seg.setListener(i -> {
            if (i == 0) { show(formView); }
            else { if (listView != null) content.removeView(listView); listView = myRequests(); content.addView(listView); show(listView); }
            Prefs.put(a, "requests_updated", false);
        });
    }

    void show(View v) {
        for (int i = 0; i < content.getChildCount(); i++) {
            View c = content.getChildAt(i);
            c.setVisibility(c == v ? View.VISIBLE : View.GONE);
        }
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(200).start();
    }

    View form() {
        Page p = new Page(a, "requests_form");
        p.section("نوع الطلب");
        typeRow = Ui.hbox(a);
        typeRow.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), 0);
        fillTypes();
        p.fullView(typeRow);

        p.section("التفاصيل");
        LinearLayout box = Ui.vbox(a);
        box.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14));
        name = field(box, "اسمك", Prefs.s(a, "request_name", ""), false);
        title = field(box, "عنوان قصير", null, false);
        details = field(box, TYPES[0][3], null, true);
        contact = field(box, "إيميل أو رقم للتواصل (اختياري)", Prefs.s(a, "request_contact", ""), false);
        p.view(box);

        p.section("صورة (اختيارية)");
        LinearLayout img = Ui.hbox(a);
        img.setPaddingRelative(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        Ui.Bubble ib = new Ui.Bubble(a, "image");
        LinearLayout.LayoutParams il = Ui.lp(Ui.dp(a, 40), Ui.dp(a, 40));
        il.setMarginEnd(Ui.dp(a, 14));
        img.addView(ib, il);
        imageLabel = Ui.text(a, "إرفاق صورة", 15, 500, Ui.TEXT);
        img.addView(imageLabel, Ui.lp(0, Ui.WRAP, 1));
        imageRemove = Ui.textButton(a, "إزالة", Ui.DANGER, v -> { image = null; updateImage(); });
        img.addView(imageRemove);
        Ui.pressable(img, 0.98f);
        img.setContentDescription("إرفاق صورة");
        img.setOnClickListener(v -> a.launch(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),
                d -> { image = d.getData(); updateImage(); }));
        p.view(img);
        updateImage();

        p.section("معلومات الجهاز المرسلة مع طلبك");
        for (String[] r : deviceInfo()) p.info(r[0], r[1]);
        p.note("يُرسل طلبك من خلال التطبيق الذي تختاره (واتساب أو البريد)، ومعه اسمك ومعلومات الجهاز أعلاه فقط.");
        p.button("إرسال الطلب", this::send);
        return p.content;
    }

    EditText field(LinearLayout box, String hint, String init, boolean multi) {
        EditText e = Sheets.field(a, hint, init, multi);
        LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
        l.bottomMargin = Ui.dp(a, 10);
        box.addView(e, l);
        return e;
    }

    void fillTypes() {
        typeRow.removeAllViews();
        for (int i = 0; i < TYPES.length; i++) {
            final int idx = i;
            LinearLayout c = Ui.vbox(a);
            c.setGravity(Gravity.CENTER);
            c.setPadding(Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 14));
            Ui.card(c, Ui.dpf(a, 22));
            Ui.Bubble b = new Ui.Bubble(a, TYPES[i][2]);
            if (i != type) b.colors(Ui.ink(0.10f), Ui.ink(0.04f), Ui.MUTED);
            c.addView(b, Ui.lp(Ui.dp(a, 40), Ui.dp(a, 40)));
            TextView t = Ui.text(a, TYPES[i][1], 13, i == type ? 600 : 500, i == type ? Ui.ACCENT : Ui.TEXT2);
            t.setGravity(Gravity.CENTER);
            t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            t.setPadding(0, Ui.dp(a, 8), 0, 0);
            c.addView(t);
            if (i == type) c.setForeground(selectedRing());
            c.setContentDescription(TYPES[i][1]);
            c.setOnClickListener(v -> {
                type = idx;
                details.setHint(TYPES[idx][3]);
                fillTypes();
            });
            Ui.pressScale(c, 0.96f);
            LinearLayout.LayoutParams l = Ui.lp(0, Ui.WRAP, 1);
            l.setMargins(Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6));
            typeRow.addView(c, l);
        }
    }

    android.graphics.drawable.Drawable selectedRing() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Ui.dpf(a, 22));
        g.setStroke(Ui.dp(a, 2), Ui.ACCENT);
        return g;
    }

    void updateImage() {
        imageLabel.setText(image == null ? "إرفاق صورة" : "صورة مرفقة");
        imageRemove.setVisibility(image == null ? View.GONE : View.VISIBLE);
    }

    List<String[]> deviceInfo() {
        List<String[]> l = new ArrayList<>();
        l.add(new String[]{"الجهاز", Build.MANUFACTURER + " " + Build.MODEL});
        l.add(new String[]{"أندرويد", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"});
        l.add(new String[]{"نسخة التطبيق", Backup.appVersion(a)});
        l.add(new String[]{"لغة التطبيق", "العربية"});
        List<String> langs = new ArrayList<>();
        for (String c : Langs.enabled(a)) langs.add(Langs.name(c));
        l.add(new String[]{"لغات الكتابة", String.join("، ", langs)});
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        l.add(new String[]{"الشاشة", dm.widthPixels + "×" + dm.heightPixels + " · " + dm.densityDpi + "dpi"});
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        a.getSystemService(ActivityManager.class).getMemoryInfo(mi);
        l.add(new String[]{"الذاكرة", String.format(Locale.ROOT, "%.1f GB", mi.totalMem / 1073741824.0)});
        return l;
    }

    void send() {
        String n = name.getText().toString().trim(), t = title.getText().toString().trim(), d = details.getText().toString().trim(),
                c = contact.getText().toString().trim();
        if (n.isEmpty()) { Sheets.toast(a, "اكتب اسمك"); name.requestFocus(); return; }
        if (t.isEmpty()) { Sheets.toast(a, "اكتب عنواناً قصيراً للطلب"); title.requestFocus(); return; }
        if (d.length() < 8) { Sheets.toast(a, "اشرح طلبك بجملة واحدة على الأقل"); details.requestFocus(); return; }
        Prefs.put(a, "request_name", n);
        Prefs.put(a, "request_contact", c);
        StringBuilder sb = new StringBuilder();
        sb.append("مِداد — ").append(TYPES[type][1]).append("\n");
        sb.append("العنوان: ").append(t).append("\n\n").append(d).append("\n\n");
        sb.append("الاسم: ").append(n).append("\n");
        if (!c.isEmpty()) sb.append("للتواصل: ").append(c).append("\n");
        sb.append("\n— معلومات الجهاز —\n");
        for (String[] r : deviceInfo()) sb.append(r[0]).append(": ").append(r[1]).append("\n");
        Intent i = new Intent(Intent.ACTION_SEND);
        i.putExtra(Intent.EXTRA_SUBJECT, "مِداد: " + TYPES[type][1] + " — " + t);
        i.putExtra(Intent.EXTRA_TEXT, sb.toString());
        if (image != null) {
            i.setType("image/*");
            i.putExtra(Intent.EXTRA_STREAM, image);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            i.setType("text/plain");
        }
        try {
            a.startActivity(Intent.createChooser(i, "إرسال الطلب"));
        } catch (Exception e) {
            Sheets.toast(a, "لا يوجد تطبيق للإرسال");
            return;
        }
        save(t, d);
        title.setText("");
        details.setText("");
        image = null;
        updateImage();
    }

    void save(String t, String d) {
        try {
            JSONArray arr = new JSONArray(Prefs.s(a, "my_requests", "[]"));
            JSONObject o = new JSONObject();
            o.put("type", TYPES[type][0]);
            o.put("title", t);
            o.put("body", d);
            o.put("at", System.currentTimeMillis());
            o.put("image", image != null);
            arr.put(o);
            Prefs.put(a, "my_requests", arr.toString());
        } catch (Exception ignored) { }
    }

    View myRequests() {
        Page p = new Page(a, "requests_list");
        JSONArray arr;
        try { arr = new JSONArray(Prefs.s(a, "my_requests", "[]")); } catch (Exception e) { arr = new JSONArray(); }
        if (arr.length() == 0) {
            p.space(30);
            p.footer("لم ترسل أي طلب بعد. اكتب طلبك من «طلب جديد».");
            return p.content;
        }
        p.section(arr.length() + " طلب");
        SimpleDateFormat f = new SimpleDateFormat("d MMM yyyy", new Locale("ar"));
        for (int i = arr.length() - 1; i >= 0; i--) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            final int idx = i;
            String ty = o.optString("type");
            String icon = "request", label = "";
            for (String[] t : TYPES) if (t[0].equals(ty)) { icon = t[2]; label = t[1]; }
            LinearLayout card = Ui.vbox(a);
            card.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 12));
            LinearLayout top = Ui.hbox(a);
            Ui.Bubble b = new Ui.Bubble(a, icon);
            LinearLayout.LayoutParams bl = Ui.lp(Ui.dp(a, 36), Ui.dp(a, 36));
            bl.setMarginEnd(Ui.dp(a, 12));
            top.addView(b, bl);
            LinearLayout tx = Ui.vbox(a);
            tx.addView(Ui.text(a, o.optString("title"), 15, 600, Ui.TEXT));
            tx.addView(Ui.text(a, label + " · " + f.format(new Date(o.optLong("at"))) + (o.optBoolean("image") ? " · مع صورة مرفقة" : ""), 12, 400, Ui.MUTED));
            top.addView(tx, Ui.lp(0, Ui.WRAP, 1));
            TextView chip = Ui.pill(a, "أُرسل");
            top.addView(chip);
            card.addView(top);
            TextView bodyT = Ui.text(a, o.optString("body"), 13, 400, Ui.TEXT2);
            bodyT.setPadding(0, Ui.dp(a, 10), 0, 0);
            Ui.ellipsize(bodyT, 4);
            card.addView(bodyT);
            TextView del = Ui.textButton(a, "حذف", Ui.DANGER, v -> {
                try {
                    JSONArray cur = new JSONArray(Prefs.s(a, "my_requests", "[]"));
                    cur.remove(idx);
                    Prefs.put(a, "my_requests", cur.toString());
                } catch (Exception ignored) { }
                content.removeView(listView);
                listView = myRequests();
                content.addView(listView);
            });
            LinearLayout.LayoutParams dl = Ui.lp(Ui.WRAP, Ui.WRAP);
            dl.gravity = Gravity.END;
            card.addView(del, dl);
            p.view(card);
        }
        p.note("طلباتك محفوظة على هذا الجهاز فقط.");
        return p.content;
    }
}
