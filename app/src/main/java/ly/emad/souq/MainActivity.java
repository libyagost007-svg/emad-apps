package ly.emad.souq;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    static final int HOME = 0, CHART = 1, ALERTS = 2, SOURCES = 3;
    static final String SUB_CHEQUE = "cheque", SUB_DISCOVER = "discover";
    static final ZoneId LY = ZoneId.of("Africa/Tripoli");
    /** عرض أعمدة الموازي والرسمي في «عملات تانية»، والمسافة بينهم. */
    static final int COL_P = 72, COL_O = 60, COL_GAP = 10;

    final Handler h = new Handler(Looper.getMainLooper());
    final ExecutorService bg = Executors.newSingleThreadExecutor();
    FrameLayout content;
    LinearLayout nav;
    int tab = HOME;
    String sub;
    int range = 30;
    String chequeCity = Parser.BGZ;
    boolean busy, discovering;
    String progress = "";
    static volatile MainActivity current;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Notify.channels(this);
        RefreshJob.schedule(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        getWindow().setStatusBarColor(Ui.BG2);
        getWindow().setNavigationBarColor(0xFF0C111B);
        build();
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    @Override protected void onResume() {
        super.onResume();
        current = this;
        render();
        if (System.currentTimeMillis() - Store.getLong(this, "last_fetch", 0) > 10 * 60_000L) refresh(false);
    }

    @Override protected void onPause() { super.onPause(); if (current == this) current = null; }

    // ───────────── التنقل بين التبويبات بالسحب ─────────────

    android.view.GestureDetector swipe;

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (swipe == null) swipe = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onFling(android.view.MotionEvent a, android.view.MotionEvent b, float vx, float vy) {
                if (a == null || b == null || sub != null) return false;
                float dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
                if (Math.abs(dx) < Ui.dp(MainActivity.this, 70) || Math.abs(dx) < Math.abs(dy) * 1.5f || Math.abs(vx) < Ui.dp(MainActivity.this, 250)) return false;
                // الواجهة من اليمين للشمال: السحب لليمين يجيب التبويب اللي بعده (على الشمال)
                int next = tab + (dx > 0 ? 1 : -1);
                if (next < HOME || next > SOURCES) return false;
                tab = next;
                render();
                return true;
            }
        });
        swipe.onTouchEvent(e);
        return super.dispatchTouchEvent(e);
    }

    @Override public void onBackPressed() {
        if (sub != null) { sub = null; render(); return; }
        if (tab != HOME) { tab = HOME; render(); return; }
        super.onBackPressed();
    }

    // ───────────── الهيكل ─────────────

    void build() {
        LinearLayout root = Ui.col(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.BG2, Ui.BG1}));
        content = new FrameLayout(this);
        root.addView(content, Ui.lp(-1, 0, 1));
        View line = new View(this);
        line.setBackgroundColor(0x26D9B46C);
        root.addView(line, Ui.lp(-1, 1));
        nav = Ui.row(this);
        nav.setBackgroundColor(0xFF0C111B);
        nav.setPadding(0, Ui.dpi(this, 6), 0, Ui.dpi(this, 8));
        root.addView(nav, Ui.lp(-1, -2));
        setContentView(root);
    }

    void buildNav() {
        nav.removeAllViews();
        String[] labels = {"الرئيسية", "الرسم", "التنبيهات", "المصادر"};
        String[] tags = {"tab_home", "tab_chart", "tab_alerts", "tab_sources"};
        for (int i = 0; i < 4; i++) {
            final int t = i;
            boolean act = tab == i;
            LinearLayout cell = Ui.col(this);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            View bar = new View(this);
            bar.setBackground(Ui.round(this, act ? Ui.GOLD : Color.TRANSPARENT, 0, 0, 2));
            cell.addView(bar, Ui.margins(this, Ui.dpi(this, 28), Ui.dpi(this, 3), 0, 0, 0, 6));
            cell.addView(new NavIcon(this, i, act ? Ui.GOLD : Ui.MUTE), Ui.lp(Ui.dpi(this, 26), Ui.dpi(this, 26)));
            TextView l = Ui.text(this, labels[i], 11.5f, act ? Ui.bold : Ui.reg, act ? Ui.GOLD : Ui.MUTE);
            l.setPadding(0, Ui.dpi(this, 4), 0, 0);
            cell.addView(l);
            cell.setTag(tags[i]);
            cell.setOnClickListener(v -> { tab = t; sub = null; render(); });
            nav.addView(cell, Ui.lp(0, -2, 1));
        }
    }

    void render() {
        buildNav();
        content.removeAllViews();
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout b = Ui.col(this);
        b.setPadding(Ui.dpi(this, 18), Ui.dpi(this, 18), Ui.dpi(this, 18), Ui.dpi(this, 26));
        sv.addView(b);
        content.addView(sv);
        if (SUB_CHEQUE.equals(sub)) cheque(b);
        else if (SUB_DISCOVER.equals(sub)) discover(b);
        else if (tab == HOME) home(b);
        else if (tab == CHART) chart(b);
        else if (tab == ALERTS) alerts(b);
        else sources(b);
        b.setTag("screen_" + (sub != null ? sub : new String[]{"home", "chart", "alerts", "sources"}[tab]));
    }

    View header(LinearLayout b, String title, String subtitle, View side, boolean back) {
        LinearLayout r = Ui.row(this);
        if (back) {
            TextView bk = circle("→");
            bk.setTag("back");
            bk.setOnClickListener(v -> { sub = null; render(); });
            r.addView(bk, Ui.margins(this, Ui.dpi(this, 40), Ui.dpi(this, 40), 0, 0, 0, 12));
        }
        LinearLayout tcol = Ui.col(this);
        TextView t = Ui.text(this, title, back ? 25 : 30, Ui.bold, Ui.GOLD_L);
        tcol.addView(t);
        r.addView(tcol, Ui.lp(0, -2, 1));
        if (side != null) r.addView(side, Ui.lp(Ui.dpi(this, 40), Ui.dpi(this, 40)));
        b.addView(r);
        if (subtitle != null) {
            TextView s = Ui.text(this, subtitle, 13, Ui.reg, Ui.SUB);
            s.setPadding(0, Ui.dpi(this, 6), 0, Ui.dpi(this, 16));
            b.addView(s);
        }
        return r;
    }

    TextView circle(String glyph) {
        TextView c = Ui.text(this, glyph, 19, Ui.bold, Ui.GOLD);
        c.setGravity(Gravity.CENTER);
        c.setBackground(Ui.round(this, Ui.CARD, 0x66D9B46C, 1, 20));
        return c;
    }

    TextView section(LinearLayout b, String title, String side) {
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dpi(this, 18), 0, Ui.dpi(this, 8));
        r.addView(Ui.text(this, title, 15, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
        TextView s = Ui.text(this, side == null ? "" : side, 11.5f, Ui.reg, Ui.MUTE);
        r.addView(s);
        b.addView(r);
        return s;
    }

    // ───────────── الرئيسية ─────────────

    void home(LinearLayout b) {
        Map<String, Double> p = Store.nowParallel(this), pt = Store.nowTripoli(this), o = Store.nowOfficial(this);
        Double usd = p.get(Parser.USD), tusd = pt.get(Parser.USD), ousd = o.get(Parser.USD);
        TextView ref = circle(busy ? "…" : "↻");
        ref.setTag("refresh");
        ref.setOnClickListener(v -> refresh(true));
        header(b, "سعر الدولار الآن", "بنغازي وطرابلس · " + dateLabel(System.currentTimeMillis()), ref, false);

        // الكرت الكبير: كاش بنغازي وكاش المشير جنب بعض
        LinearLayout hero = Ui.col(this);
        hero.setBackground(Ui.card(this, 28, true));
        hero.setPadding(Ui.dpi(this, 18), Ui.dpi(this, 16), Ui.dpi(this, 18), Ui.dpi(this, 14));
        hero.setElevation(Ui.dp(this, 8));
        LinearLayout top = Ui.row(this);
        top.addView(Ui.text(this, "الدولار كاش · الموازي", 14, Ui.med, Ui.SUB), Ui.lp(0, -2, 1));
        Double gap = Agg.gapPercent(usd != null ? usd : tusd, ousd);
        if (gap != null) top.addView(Ui.pill(this, "فوق المركزي " + Math.round(gap) + "%", Ui.GOLD, 11.5f));
        hero.addView(top);
        LinearLayout cities = Ui.row(this);
        cities.setPadding(0, Ui.dpi(this, 12), 0, Ui.dpi(this, 4));
        cities.addView(cityCol(Parser.BGZ, p), Ui.lp(0, -2, 1));
        View div = new View(this);
        div.setBackgroundColor(Ui.TRACK);
        cities.addView(div, Ui.margins(this, Ui.dpi(this, 1), Ui.dpi(this, 96), 6, 0, 6, 0));
        cities.addView(cityCol(Parser.TIP, pt), Ui.lp(0, -2, 1));
        hero.addView(cities);
        Double hu = usd != null ? usd : tusd;
        if (hu != null && hu > 0) {
            TextView x = new Views.Fit(this, "100 د.ل = " + per100(100 / hu) + " دولار  ·  100 دولار = " + per100(100 * hu) + " د.ل"
                    + (usd == null ? " · المشير" : ""), 12, Ui.med, Ui.CREAM);
            x.setGravity(Gravity.CENTER);
            x.setTag("x100_usd");
            hero.addView(x, Ui.margins(this, -1, -2, 0, 4, 0, 2));
        }
        Views.Chart sp = new Views.Chart(this, true);
        List<Views.Series> ss = new ArrayList<>();
        ss.add(new Views.Series(series(Parser.USD, 14), Ui.GOLD, false, true));
        ss.add(new Views.Series(series(Parser.TIP + "." + Parser.USD, 14), Ui.CREAM, true, false));
        sp.set(ss, "", "");
        hero.addView(sp, Ui.margins(this, -1, Ui.dpi(this, 48), 0, 6, 0, 6));
        LinearLayout foot = Ui.row(this);
        long t = Store.nowTime(this);
        String upd;
        if (usd == null && tusd == null) upd = busy ? "يجيب الأسعار…" : "ما وصلش سعر بعد · اضغط ↻";
        else if (usd != null && tusd != null && Math.abs(usd - tusd) >= 0.005) upd = "الفرق بين المدينتين " + Notify.f2(Math.abs(usd - tusd)) + " · " + hm(Store.getLong(this, "last_fetch", t));
        else upd = "آخر تحديث " + hm(Store.getLong(this, "last_fetch", t)) + " · " + sourcesLabel(Store.nowCount(this));
        foot.addView(Ui.text(this, upd, 11.5f, Ui.reg, Ui.SUB), Ui.lp(0, -2, 1));
        foot.addView(Ui.text(this, "● بنغازي  ", 10.5f, Ui.reg, Ui.GOLD));
        foot.addView(Ui.text(this, "┅ المشير", 10.5f, Ui.reg, Ui.CREAM));
        hero.addView(foot);
        hero.setTag("hero");
        hero.setOnClickListener(v -> converter(Parser.USD));
        b.addView(hero);

        // الرسمي
        LinearLayout c2 = Ui.row(this);
        c2.setBackground(Ui.card(this, 20, false));
        c2.setPadding(Ui.dpi(this, 18), Ui.dpi(this, 12), Ui.dpi(this, 18), Ui.dpi(this, 12));
        LinearLayout c2t = Ui.col(this);
        c2t.addView(Ui.text(this, "سعر المركزي", 13, Ui.med, Ui.SUB));
        Agg.Reading off = freshestOfficial();
        c2t.addView(Ui.text(this, off == null ? "الرسمي" : "الرسمي · " + ago(off.time), 10.5f, Ui.reg, Ui.MUTE), Ui.margins(this, -2, -2, 0, 4, 0, 0));
        c2.addView(c2t, Ui.lp(0, -2, 1));
        c2.addView(Ui.num(this, ousd == null ? "—" : Notify.f2(ousd), 26, Ui.BLUE));
        b.addView(c2, Ui.margins(this, -1, -2, 0, 12, 0, 0));

        // تنبيه الكاش
        Agg.Rule up = null;
        for (Agg.Rule r : Store.rules(this)) if (r.enabled && Parser.USD.equals(r.key) && r.above) { up = r; break; }
        if (up != null && usd != null) {
            LinearLayout al = Ui.row(this);
            al.setBackground(Ui.round(this, Ui.CARD2, Ui.LINE, 1, 18));
            al.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 14), Ui.dpi(this, 16), Ui.dpi(this, 14));
            al.addView(new NavIcon(this, ALERTS, Ui.GOLD), Ui.lp(Ui.dpi(this, 22), Ui.dpi(this, 22)));
            double left = up.threshold - usd;
            TextView at = Ui.text(this, "  تنبيهك: الكاش فوق " + Notify.f2(up.threshold) + (left > 0 ? " · باقي " + Notify.f2(left) : " · عدّاه"), 13, Ui.bold, Ui.TXT);
            al.addView(at, Ui.lp(0, -2, 1));
            al.addView(progressBar(Math.max(0, Math.min(1, 1 - left / Math.max(0.5, up.threshold * 0.08)))), Ui.lp(Ui.dpi(this, 70), Ui.dpi(this, 6)));
            al.setOnClickListener(v -> { tab = ALERTS; render(); });
            b.addView(al, Ui.margins(this, -1, -2, 0, 12, 0, 0));
        }

        // عملات تانية: عمود الموازي وعمود الرسمي، والجنيه والتونسي موازي بس
        LinearLayout ch = Ui.row(this);
        ch.setPaddingRelative(Ui.dpi(this, 16), Ui.dpi(this, 18), Ui.dpi(this, 12), Ui.dpi(this, 8));
        ch.addView(Ui.text(this, "عملات تانية", 15, Ui.bold, Ui.TXT), Ui.lp(0, -2, 1));
        TextView hp = Ui.text(this, "موازي", 11.5f, Ui.med, Ui.GOLD), ho = Ui.text(this, "رسمي", 11.5f, Ui.med, Ui.BLUE);
        hp.setGravity(Gravity.CENTER); ho.setGravity(Gravity.CENTER);
        ch.addView(hp, Ui.margins(this, Ui.dpi(this, COL_P), -2, 0, 0, COL_GAP, 0));
        ch.addView(ho, Ui.lp(Ui.dpi(this, COL_O), -2));
        b.addView(ch);
        String[][] rows = {{Parser.EUR, "يورو", "€"}, {Parser.GBP, "باوند", "£"}, {Parser.EGP, "جنيه مصري", "E£"}, {Parser.TND, "دينار تونسي", "DT"}};
        for (String[] r : rows) {
            boolean parOnly = Parser.EGP.equals(r[0]) || Parser.TND.equals(r[0]);
            Double pv = p.get(r[0]) != null ? p.get(r[0]) : pt.get(r[0]), ov = parOnly ? null : o.get(r[0]); // لو بنغازي ما عندهاش، من طرابلس
            LinearLayout box = Ui.col(this), row = Ui.row(this);
            box.setBackground(Ui.round(this, Ui.CARD, 0xFF222B3B, 1, 14));
            box.setPaddingRelative(Ui.dpi(this, 12), Ui.dpi(this, 10), Ui.dpi(this, 12), Ui.dpi(this, 10));
            TextView sym = Ui.text(this, r[2], r[2].length() > 1 ? 11 : 14, Ui.bold, Ui.GOLD);
            sym.setGravity(Gravity.CENTER);
            sym.setTextDirection(View.TEXT_DIRECTION_LTR);
            sym.setBackground(Ui.round(this, 0xFF232C3D, 0, 0, 14));
            row.addView(sym, Ui.lp(Ui.dpi(this, 28), Ui.dpi(this, 28)));
            TextView name = new Views.Fit(this, r[1], 14, Ui.med, Ui.TXT);
            name.setTag("cur_n_" + r[0]);
            LinearLayout.LayoutParams nlp = Ui.margins(this, 0, -2, 10, 0, 6, 0);
            nlp.weight = 1;
            nlp.gravity = Gravity.CENTER_VERTICAL;
            row.addView(name, nlp);
            TextView pt2 = Ui.num(this, pv == null ? "—" : Notify.f2(pv), 15, Ui.GOLD_L), ot = Ui.num(this, ov == null ? "" : Notify.f2(ov), 13, Ui.BLUE);
            pt2.setGravity(Gravity.CENTER); ot.setGravity(Gravity.CENTER);
            pt2.setSingleLine(true); ot.setSingleLine(true);
            pt2.setTag("cur_p_" + r[0]); ot.setTag("cur_o_" + r[0]);
            row.addView(pt2, Ui.margins(this, Ui.dpi(this, COL_P), -2, 0, 0, COL_GAP, 0));
            row.addView(ot, Ui.lp(Ui.dpi(this, COL_O), -2));
            box.addView(row);
            if (pv != null && pv > 0) {
                String unit = UNIT.get(r[0]);
                TextView fw = new Views.Fit(this, "100 د.ل = " + per100(100 / pv) + " " + unit, 11.5f, Ui.med, Ui.GOLD);
                fw.setTag("x100_" + r[0]);
                box.addView(fw, Ui.margins(this, -1, -2, 38, 6, 0, 0));
                TextView rv = new Views.Fit(this, "100 " + unit + " = " + per100(100 * pv) + " د.ل", 11.5f, Ui.reg, Ui.CREAM);
                rv.setTag("r100_" + r[0]);
                box.addView(rv, Ui.margins(this, -1, -2, 38, 2, 0, 0));
            }
            box.setTag("cur_row_" + r[0]);
            final String key = r[0];
            box.setOnClickListener(v -> converter(key));
            row = box;
            b.addView(row, Ui.margins(this, -1, -2, 0, 0, 0, 8));
        }
        TextView tip = Ui.text(this, "اضغط على أي عملة عشان تحوّل من وإلى الدينار.", 11, Ui.reg, Ui.MUTE);
        tip.setPadding(0, Ui.dpi(this, 4), 0, 0);
        b.addView(tip);
    }

    /** عمود مدينة في الكرت الكبير: الاسم، الكاش، التغيير، والصك. */
    View cityCol(String city, Map<String, Double> m) {
        LinearLayout c = Ui.col(this);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        boolean bgz = Parser.BGZ.equals(city);
        TextView name = Ui.text(this, bgz ? "بنغازي" : "سوق المشير", 13, Ui.bold, bgz ? Ui.GOLD : Ui.CREAM);
        name.setGravity(Gravity.CENTER);
        c.addView(name);
        Double usd = m.get(Parser.USD), chq = m.get(Parser.CHQ);
        TextView price = Ui.num(this, usd == null ? "—" : Notify.f2(usd), 38, Ui.GOLD_L);
        price.setGravity(Gravity.CENTER);
        price.setTag(bgz ? "hero_bgz" : "hero_tip");
        c.addView(price, Ui.margins(this, -2, -2, 0, 8, 0, 4));
        Double y = yesterday(bgz ? Parser.USD : Parser.TIP + "." + Parser.USD);
        String chg = "";
        int col = Ui.MUTE;
        if (usd != null && y != null && Math.abs(usd - y) >= 0.005) { chg = (usd > y ? "▲ " : "▼ ") + Notify.f2(Math.abs(usd - y)); col = usd > y ? Ui.UP : Ui.DOWN; }
        else if (usd != null && Store.fromGeneral(this, city, Parser.USD)) { chg = "ليبيا عامة"; }
        TextView ch = Ui.num(this, chg, 11, col);
        ch.setGravity(Gravity.CENTER);
        c.addView(ch);
        TextView q = Ui.text(this, chq == null ? "صك —" : "صك " + Notify.f2(chq), 12.5f, Ui.med, Ui.SUB);
        q.setGravity(Gravity.CENTER);
        q.setPadding(Ui.dpi(this, 8), Ui.dpi(this, 6), Ui.dpi(this, 8), Ui.dpi(this, 2));
        q.setTag(bgz ? "chq_bgz" : "chq_tip");
        q.setOnClickListener(v -> { chequeCity = city; sub = SUB_CHEQUE; render(); });
        c.addView(q);
        Double buy = m.get(Parser.BUY), sell = m.get(Parser.SELL);
        if (buy != null || sell != null) {
            String bs = (buy != null ? "شراء " + Notify.f2(buy) : "") + (buy != null && sell != null ? " · " : "") + (sell != null ? "بيع " + Notify.f2(sell) : "");
            TextView bsv = Ui.text(this, bs, 11.5f, Ui.med, Ui.CREAM);
            bsv.setGravity(Gravity.CENTER);
            bsv.setTag(bgz ? "bs_bgz" : "bs_tip");
            c.addView(bsv, Ui.margins(this, -2, -2, 0, 2, 0, 0));
        }
        long when = Store.cityTime(this, city);
        TextView w, src = null;
        if (usd == null || when == 0) {
            w = Ui.text(this, "ما فيش مصدر · أضفه", 11, Ui.med, Ui.GOLD);
            w.setOnClickListener(v -> { tab = SOURCES; sub = null; render(); });
        } else {
            boolean old = Store.cityOld(this, city);
            w = Ui.text(this, (old ? "قديم · " : "") + whenLabel(when), 11, Ui.reg, old ? STALE_COL : Ui.MUTE);
            src = Ui.text(this, "\u2066" + Store.citySource(this, city) + "\u2069", 10.5f, Ui.reg, Ui.MUTE);
            src.setGravity(Gravity.CENTER);
            src.setSingleLine(true);
            src.setEllipsize(android.text.TextUtils.TruncateAt.END);
            src.setTag(bgz ? "src_bgz" : "src_tip");
        }
        w.setGravity(Gravity.CENTER);
        w.setSingleLine(true);
        w.setTag(bgz ? "when_bgz" : "when_tip");
        c.addView(w, Ui.margins(this, -1, -2, 0, 6, 0, 0));
        if (src != null) c.addView(src, Ui.margins(this, -1, -2, 0, 1, 0, 0));
        return c;
    }

    // ───────────── التحويل: أي عملة من وإلى الدينار ─────────────

    static volatile View lastConverter;
    static volatile android.app.Dialog lastDialog;

    void converter(String key) {
        final String[] state = {Parser.USD.equals(key) ? "cash" : "", Store.nowParallel(this).get(Parser.USD) == null && Store.nowTripoli(this).get(Parser.USD) != null ? Parser.TIP : Parser.BGZ};
        final boolean[] lock = {false};
        LinearLayout v = Ui.col(this);
        v.setPadding(Ui.dpi(this, 20), Ui.dpi(this, 18), Ui.dpi(this, 20), Ui.dpi(this, 18));
        v.setBackground(Ui.round(this, 0xFF131A27, 0x59D9B46C, 1, 26));
        v.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        String name = currencyName(key);
        v.addView(Ui.text(this, name + " ⇄ دينار ليبي", 20, Ui.bold, Ui.GOLD_L));
        v.addView(Ui.text(this, "اكتب في أي خانة، والثانية تتحسب", 11.5f, Ui.reg, Ui.SUB), Ui.margins(this, -2, -2, 0, 6, 0, 10));
        LinearLayout chips = Ui.row(this);
        EditText a = amountField("conv_a"), bb = amountField("conv_b");
        TextView rate = Ui.text(this, "", 12, Ui.reg, Ui.SUB), extra = Ui.text(this, "", 12, Ui.reg, Ui.MUTE), back = Ui.text(this, "", 12, Ui.med, Ui.CREAM);
        rate.setTag("conv_rate");
        Runnable[] upd = new Runnable[2];
        java.util.function.Supplier<Double> rateNow = () -> {
            Map<String, Double> m = Parser.TIP.equals(state[1]) ? Store.nowTripoli(this) : Store.nowParallel(this);
            String k = "chq".equals(state[0]) ? Parser.CHQ : key;
            Double r = m.get(k);
            if (r == null && !Parser.USD.equals(key)) r = (Parser.TIP.equals(state[1]) ? Store.nowParallel(this) : Store.nowTripoli(this)).get(k);
            return r;
        };
        upd[0] = () -> { // من العملة للدينار
            if (lock[0]) return;
            Double r = rateNow.get(), x = num(a.getText().toString());
            lock[0] = true;
            bb.setText(r == null || x == null ? "" : amount(x * r));
            lock[0] = false;
            info(key, state, r, x, rate, extra, back);
        };
        upd[1] = () -> { // من الدينار للعملة
            if (lock[0]) return;
            Double r = rateNow.get(), y = num(bb.getText().toString());
            lock[0] = true;
            a.setText(r == null || y == null || r == 0 ? "" : amount(y / r));
            lock[0] = false;
            info(key, state, r, num(a.getText().toString()), rate, extra, back);
        };
        if (Parser.USD.equals(key)) {
            String[][] cs = {{"cash", "كاش"}, {"chq", "صك"}, {Parser.BGZ, "بنغازي"}, {Parser.TIP, "المشير"}};
            List<TextView> views = new ArrayList<>();
            for (String[] c : cs) {
                TextView t = Ui.text(this, c[1], 13, Ui.bold, Ui.SUB);
                t.setGravity(Gravity.CENTER);
                t.setPadding(Ui.dpi(this, 14), Ui.dpi(this, 7), Ui.dpi(this, 14), Ui.dpi(this, 7));
                t.setTag("conv_" + c[0]);
                views.add(t);
                chips.addView(t, Ui.margins(this, -2, -2, 0, 0, 8, 0));
            }
            Runnable paint = () -> {
                for (int i = 0; i < cs.length; i++) {
                    boolean act = cs[i][0].equals(state[0]) || cs[i][0].equals(state[1]);
                    views.get(i).setTextColor(act ? Ui.INK : Ui.SUB);
                    views.get(i).setBackground(act ? Ui.goldFill(this, 16) : Ui.round(this, Ui.CARD, Ui.LINE, 1, 16));
                }
            };
            paint.run();
            for (int i = 0; i < cs.length; i++) {
                final int idx = i;
                views.get(i).setOnClickListener(x -> { if (idx < 2) state[0] = cs[idx][0]; else state[1] = cs[idx][0]; paint.run(); upd[0].run(); });
            }
            v.addView(chips, Ui.margins(this, -2, -2, 0, 0, 0, 12));
        }
        v.addView(fieldBox(name, a, true));
        TextView swap = Ui.text(this, "⇅", 16, Ui.bold, Ui.GOLD);
        swap.setGravity(Gravity.CENTER);
        swap.setBackground(Ui.round(this, Ui.CARD, 0x99D9B46C, 1, 17));
        LinearLayout sw = Ui.row(this);
        sw.setGravity(Gravity.CENTER);
        sw.addView(swap, Ui.lp(Ui.dpi(this, 34), Ui.dpi(this, 34)));
        v.addView(sw, Ui.margins(this, -1, -2, 0, 6, 0, 6));
        v.addView(fieldBox("دينار ليبي", bb, false));
        v.addView(rate, Ui.margins(this, -2, -2, 0, 14, 0, 0));
        v.addView(extra, Ui.margins(this, -2, -2, 0, 6, 0, 0));
        v.addView(back, Ui.margins(this, -2, -2, 0, 6, 0, 0));
        a.addTextChangedListener(watcher(upd[0]));
        bb.addTextChangedListener(watcher(upd[1]));
        swap.setOnClickListener(x -> { bb.requestFocus(); bb.setSelection(bb.getText().length()); });
        a.setText(Parser.USD.equals(key) ? "1000" : Parser.EGP.equals(key) ? "1000" : "100");
        android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        d.setContentView(v);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setGravity(Gravity.BOTTOM);
            d.getWindow().setLayout(-1, -2);
            d.getWindow().setDimAmount(0.62f);
        }
        d.setOnDismissListener(x -> lastConverter = null);
        d.show();
        lastConverter = v;
        lastDialog = d;
    }

    void info(String key, String[] state, Double r, Double x, TextView rate, TextView extra, TextView back) {
        if (r == null) { rate.setText("ما فيش سعر لهالعملة الآن"); extra.setText(""); back.setText(""); return; }
        String where = Parser.USD.equals(key) ? (Parser.TIP.equals(state[1]) ? " · المشير" : " · بنغازي") : "";
        String kind = Parser.USD.equals(key) ? ("chq".equals(state[0]) ? " صك" : " كاش") : " موازي";
        rate.setText("السعر: " + Notify.f2(r) + kind + where + " · آخر تحديث " + hm(Store.nowTime(this)));
        if (Parser.USD.equals(key) && x != null) {
            Map<String, Double> m = Parser.TIP.equals(state[1]) ? Store.nowTripoli(this) : Store.nowParallel(this);
            Double other = m.get("chq".equals(state[0]) ? Parser.USD : Parser.CHQ), off = Store.nowOfficial(this).get(Parser.USD);
            StringBuilder s = new StringBuilder();
            if (other != null) s.append("chq".equals(state[0]) ? "بالكاش " : "بالصك ").append(String.format(Locale.US, "%,.0f", x * other)).append(" د.ل");
            if (off != null) s.append(s.length() > 0 ? " · " : "").append("بالرسمي ").append(String.format(Locale.US, "%,.0f", x * off)).append(" د.ل");
            extra.setText(s);
        } else extra.setText("");
        String unit = Parser.EGP.equals(key) ? "جنيه" : Parser.USD.equals(key) ? "$" : currencyName(key);
        back.setText("ولو عندك 100 د.ل تطلع " + amount(100 / r) + " " + unit);
    }

    static String currencyName(String key) {
        switch (key) {
            case Parser.EUR: return "اليورو";
            case Parser.GBP: return "الباوند";
            case Parser.EGP: return "الجنيه المصري";
            case Parser.TND: return "الدينار التونسي";
            default: return "الدولار";
        }
    }

    /** رقم للخانة: بدون فواصل الآلاف عشان يتعدّل بسهولة. */
    static String amount(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.005) return String.format(Locale.US, "%d", Math.round(v));
        return String.format(Locale.US, "%.2f", v);
    }

    EditText amountField(String tag) {
        EditText e = new EditText(this);
        e.setTag(tag);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setTextColor(Ui.TXT);
        e.setTypeface(Ui.bold);
        e.setTextSize(24);
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        e.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        e.setBackground(null);
        e.setSingleLine(true);
        return e;
    }

    View fieldBox(String label, EditText e, boolean gold) {
        LinearLayout box = Ui.col(this);
        box.setBackground(Ui.round(this, 0xFF0F1520, gold ? 0xCCD9B46C : Ui.LINE, 1, 18));
        box.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 10), Ui.dpi(this, 16), Ui.dpi(this, 4));
        box.addView(Ui.text(this, label, 12, Ui.med, gold ? Ui.GOLD : Ui.SUB));
        box.addView(e, Ui.lp(-1, -2));
        return box;
    }

    static TextWatcher watcher(Runnable r) {
        return new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            public void onTextChanged(CharSequence s, int a, int c, int d) { }
            public void afterTextChanged(Editable e) { r.run(); }
        };
    }

    View progressBar(double f) {
        FrameLayout fr = new FrameLayout(this);
        View tr = new View(this);
        tr.setBackground(Ui.round(this, Ui.TRACK, 0, 0, 3));
        fr.addView(tr, new FrameLayout.LayoutParams(-1, -1));
        View fill = new View(this);
        fill.setBackground(Ui.goldFill(this, 3));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (Ui.dp(this, 70) * f), -1);
        lp.gravity = Gravity.START;
        fr.addView(fill, lp);
        return fr;
    }

    // ───────────── الصك حسب المصرف ─────────────

    void cheque(LinearLayout b) {
        Map<String, Double> p = Store.nowCity(this, chequeCity);
        Double usd = p.get(Parser.USD), chq = p.get(Parser.CHQ);
        header(b, "الدولار بالصك", "سعر الصك يختلف حسب المصرف اللي عليه الصك", null, true);
        LinearLayout cc = Ui.row(this);
        for (String c : new String[]{Parser.BGZ, Parser.TIP}) {
            boolean act = c.equals(chequeCity);
            TextView t = Ui.text(this, Parser.BGZ.equals(c) ? "بنغازي" : "سوق المشير", 13, Ui.bold, act ? Ui.INK : Ui.SUB);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 8), Ui.dpi(this, 16), Ui.dpi(this, 8));
            t.setBackground(act ? Ui.goldFill(this, 17) : Ui.round(this, Ui.CARD, Ui.LINE, 1, 17));
            t.setTag("chq_city_" + c);
            t.setOnClickListener(v -> { chequeCity = c; render(); });
            cc.addView(t, Ui.margins(this, -2, -2, 0, 0, 8, 0));
        }
        b.addView(cc, Ui.margins(this, -1, -2, 0, 0, 0, 12));
        LinearLayout cmp = Ui.row(this);
        cmp.setBackground(Ui.card(this, 26, true));
        cmp.setPadding(Ui.dpi(this, 8), Ui.dpi(this, 18), Ui.dpi(this, 8), Ui.dpi(this, 18));
        String[][] cols = {{"كاش", usd == null ? "—" : Notify.f2(usd)}, {"صك · المتوسط", chq == null ? "—" : Notify.f2(chq)},
                {"الفرق", usd != null && chq != null ? Notify.f2(chq - usd) : "—"}};
        int[] colors = {Ui.GOLD_L, Ui.CREAM, Ui.GOLD};
        for (int i = 0; i < 3; i++) {
            LinearLayout c = Ui.col(this);
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.addView(Ui.text(this, cols[i][0], 12, Ui.med, Ui.SUB));
            c.addView(Ui.num(this, cols[i][1], 25, colors[i]), Ui.margins(this, -2, -2, 0, 10, 0, 0));
            cmp.addView(c, Ui.lp(0, -2, 1));
        }
        b.addView(cmp);
        if (usd != null && chq != null) {
            TextView n = Ui.text(this, "الصك أغلى من الكاش بـ " + String.format(Locale.US, "%.1f", (chq / usd - 1) * 100) + "%", 11.5f, Ui.reg, Ui.MUTE);
            n.setGravity(Gravity.CENTER);
            n.setPadding(0, Ui.dpi(this, 8), 0, 0);
            b.addView(n, Ui.lp(-1, -2));
        }
        section(b, "حسب المصرف", "4 مصارف");
        for (int i = 0; i < Parser.BANKS.length; i++) {
            String k = Parser.BANKS[i];
            Double v = p.get(k), yv = yesterday(k);
            LinearLayout row = Ui.row(this);
            row.setBackground(Ui.round(this, Ui.CARD, 0xFF222B3B, 1, 16));
            row.setPadding(Ui.dpi(this, 12), Ui.dpi(this, 13), Ui.dpi(this, 16), Ui.dpi(this, 13));
            row.addView(new BankIcon(this), Ui.lp(Ui.dpi(this, 34), Ui.dpi(this, 34)));
            TextView nm = Ui.text(this, "  " + Parser.BANK_NAMES[i], 14.5f, Ui.bold, Ui.TXT);
            row.addView(nm, Ui.lp(0, -2, 1));
            if (v == null) row.addView(Ui.text(this, "ما وصلش سعر اليوم", 11.5f, Ui.reg, Ui.MUTE));
            else {
                if (yv != null && Math.abs(v - yv) >= 0.005) {
                    double d = v - yv;
                    row.addView(Ui.num(this, (d > 0 ? "▲ " : "▼ ") + String.format(Locale.US, "%.2f", Math.abs(d)), 11.5f, d > 0 ? Ui.UP : Ui.DOWN), Ui.margins(this, -2, -2, 0, 0, 16, 0));
                }
                row.addView(Ui.num(this, Notify.f2(v), 17, Ui.CREAM));
            }
            b.addView(row, Ui.margins(this, -1, -2, 0, 0, 0, 8));
        }
        TextView f = Ui.text(this, "أسعار الصك من قنوات الصرافة والقروبات اللي تختارها في «المصادر».", 11.5f, Ui.reg, Ui.MUTE);
        f.setGravity(Gravity.CENTER);
        f.setPadding(0, Ui.dpi(this, 8), 0, 0);
        b.addView(f, Ui.lp(-1, -2));
    }

    // ───────────── الرسم ─────────────

    void chart(LinearLayout b) {
        header(b, "الرسم البياني", "بنغازي والمشير مقابل المركزي", null, false);
        LinearLayout tabs = Ui.row(this);
        int[] days = {7, 30, 90, 365};
        String[] names = {"أسبوع", "شهر", "3 شهور", "سنة"};
        for (int i = 0; i < 4; i++) {
            final int d = days[i];
            boolean act = range == d;
            TextView t = Ui.text(this, names[i], 13, act ? Ui.bold : Ui.med, act ? Ui.INK : Ui.SUB);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dpi(this, 9), 0, Ui.dpi(this, 9));
            t.setBackground(act ? Ui.goldFill(this, 18) : Ui.round(this, Ui.CARD, Ui.LINE, 1, 18));
            t.setOnClickListener(v -> { range = d; render(); });
            LinearLayout.LayoutParams lp = Ui.lp(0, -2, 1);
            lp.setMargins(Ui.dpi(this, 3), 0, Ui.dpi(this, 3), 0);
            tabs.addView(t, lp);
        }
        b.addView(tabs);
        LinearLayout card = Ui.col(this);
        card.setBackground(Ui.card(this, 26, true));
        card.setPadding(Ui.dpi(this, 14), Ui.dpi(this, 14), Ui.dpi(this, 14), Ui.dpi(this, 10));
        LinearLayout leg = Ui.row(this);
        leg.addView(Ui.text(this, "الدولار كاش", 13, Ui.med, Ui.SUB), Ui.lp(0, -2, 1));
        leg.addView(Ui.text(this, "● بنغازي   ", 11.5f, Ui.reg, Ui.GOLD));
        leg.addView(Ui.text(this, "┅ المشير   ", 11.5f, Ui.reg, Ui.CREAM));
        leg.addView(Ui.text(this, "● رسمي", 11.5f, Ui.reg, Ui.BLUE));
        card.addView(leg);
        Views.Chart ch = new Views.Chart(this, false);
        ch.setTag("chart");
        List<Views.Series> ss = new ArrayList<>();
        double[] usd = series(Parser.USD, range);
        ss.add(new Views.Series(usd, Ui.GOLD, false, true));
        ss.add(new Views.Series(series(Parser.TIP + "." + Parser.USD, range), Ui.CREAM, true, false));
        ss.add(new Views.Series(series("o_" + Parser.USD, range), Ui.BLUE, false, false));
        String[] ends = rangeEnds(range);
        ch.set(ss, ends[0], ends[1]);
        card.addView(ch, Ui.margins(this, -1, Ui.dpi(this, 240), 0, 10, 0, 0));
        b.addView(card, Ui.margins(this, -1, -2, 0, 14, 0, 0));

        double hi = Double.NaN, lo = Double.NaN, sum = 0, first = Double.NaN, last = Double.NaN;
        int n = 0;
        for (double v : usd) {
            if (Double.isNaN(v)) continue;
            if (Double.isNaN(first)) first = v;
            last = v; n++; sum += v;
            hi = Double.isNaN(hi) ? v : Math.max(hi, v);
            lo = Double.isNaN(lo) ? v : Math.min(lo, v);
        }
        String[][] st = {{"أعلى", n == 0 ? "—" : Notify.f2(hi)}, {"أقل", n == 0 ? "—" : Notify.f2(lo)},
                {"المتوسط", n == 0 ? "—" : Notify.f2(sum / n)}, {"التغير", n < 2 ? "—" : String.format(Locale.US, "%+.1f%%", (last / first - 1) * 100)}};
        int[] colors = {Ui.UP, Ui.DOWN, Ui.GOLD_L, n >= 2 && last >= first ? Ui.UP : Ui.DOWN};
        for (int r = 0; r < 2; r++) {
            LinearLayout row = Ui.row(this);
            for (int c = 0; c < 2; c++) {
                int i = r * 2 + c;
                LinearLayout k = Ui.col(this);
                k.setBackground(Ui.card(this, 18, false));
                k.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 12), Ui.dpi(this, 16), Ui.dpi(this, 12));
                k.addView(Ui.text(this, st[i][0], 12, Ui.med, Ui.SUB));
                k.addView(Ui.num(this, st[i][1], 21, colors[i]), Ui.margins(this, -2, -2, 0, 8, 0, 0));
                LinearLayout.LayoutParams lp = Ui.lp(0, -2, 1);
                lp.setMargins(c == 0 ? 0 : Ui.dpi(this, 5), Ui.dpi(this, 10), c == 0 ? Ui.dpi(this, 5) : 0, 0);
                row.addView(k, lp);
            }
            b.addView(row);
        }

        // حاسبة
        Map<String, Double> p = Store.nowParallel(this), o = Store.nowOfficial(this);
        LinearLayout calc = Ui.col(this);
        calc.setBackground(Ui.warm(this, 22));
        calc.setPadding(Ui.dpi(this, 18), Ui.dpi(this, 14), Ui.dpi(this, 18), Ui.dpi(this, 14));
        calc.addView(Ui.text(this, "حاسبة سريعة", 14, Ui.bold, Ui.GOLD));
        LinearLayout cr = Ui.row(this);
        EditText amt = new EditText(this);
        amt.setTag("calc_amount");
        amt.setText("1000");
        amt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amt.setTextColor(Ui.TXT);
        amt.setTypeface(Ui.bold);
        amt.setTextSize(20);
        amt.setTextDirection(View.TEXT_DIRECTION_LTR);
        amt.setBackground(Ui.round(this, 0x22000000, Ui.LINE, 1, 12));
        amt.setPadding(Ui.dpi(this, 12), Ui.dpi(this, 6), Ui.dpi(this, 12), Ui.dpi(this, 6));
        cr.addView(Ui.text(this, "$ ", 18, Ui.bold, Ui.TXT));
        cr.addView(amt, Ui.lp(Ui.dpi(this, 120), -2));
        cr.addView(Ui.text(this, "  =  ", 18, Ui.med, Ui.SUB));
        LinearLayout res = Ui.col(this);
        TextView rp = Ui.num(this, "", 16, Ui.GOLD_L), rc = Ui.text(this, "", 11.5f, Ui.reg, Ui.CREAM), ro = Ui.text(this, "", 11.5f, Ui.reg, Ui.BLUE);
        rp.setTag("calc_result");
        res.addView(rp); res.addView(rc); res.addView(ro);
        cr.addView(res, Ui.lp(0, -2, 1));
        calc.addView(cr, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        Runnable upd = () -> {
            double a;
            try { a = Double.parseDouble(Parser.norm(amt.getText().toString()).replace(',', '.')); } catch (Exception e) { a = 0; }
            Double u = p.get(Parser.USD), q = p.get(Parser.CHQ), of = o.get(Parser.USD);
            rp.setText(u == null ? "—" : String.format(Locale.US, "%,.0f LYD", a * u));
            rc.setText(q == null ? "" : "بالصك " + String.format(Locale.US, "%,.0f", a * q) + " د.ل");
            ro.setText(of == null ? "" : "بالرسمي " + String.format(Locale.US, "%,.0f", a * of) + " د.ل");
        };
        upd.run();
        amt.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            public void onTextChanged(CharSequence s, int a, int c, int d) { }
            public void afterTextChanged(Editable e) { upd.run(); }
        });
        b.addView(calc, Ui.margins(this, -1, -2, 0, 12, 0, 0));
    }

    // ───────────── التنبيهات ─────────────

    void alerts(LinearLayout b) {
        header(b, "التنبيهات", "ينبهك لما السعر يتحرك", null, false);
        b.addView(Ui.text(this, "هكي يوصلك التنبيه", 11.5f, Ui.reg, Ui.MUTE));
        Map<String, Double> p = Store.nowParallel(this), o = Store.nowOfficial(this);
        LinearLayout pre = Ui.row(this);
        pre.setBackground(Ui.round(this, 0xFFF2EEE6, 0, 0, 22));
        pre.setPadding(Ui.dpi(this, 14), Ui.dpi(this, 14), Ui.dpi(this, 14), Ui.dpi(this, 14));
        pre.setElevation(Ui.dp(this, 6));
        TextView ic = Ui.text(this, "س", 16, Ui.bold, Ui.GOLD);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(Ui.round(this, 0xFF0F1520, 0, 0, 8));
        pre.addView(ic, Ui.lp(Ui.dpi(this, 30), Ui.dpi(this, 30)));
        LinearLayout pc = Ui.col(this);
        pc.setPadding(Ui.dpi(this, 12), 0, 0, 0);
        pc.addView(Ui.text(this, "سوق · هسا", 11.5f, Ui.reg, 0xFF6B6355));
        pc.addView(Ui.text(this, "الدولار كاش طلع فوق 12.00", 15, Ui.bold, 0xFF151515), Ui.margins(this, -2, -2, 0, 4, 0, 4));
        Double gap = Agg.gapPercent(p.get(Parser.USD), o.get(Parser.USD));
        pc.addView(Ui.text(this, "12.05 د.ل في بنغازي" + (gap != null ? " · الفرق عن المركزي " + Math.round(Agg.gapPercent(12.05, o.get(Parser.USD))) + "%" : ""), 11.5f, Ui.reg, 0xFF4A4438));
        pre.addView(pc, Ui.lp(0, -2, 1));
        b.addView(pre, Ui.margins(this, -1, -2, 0, 6, 0, 14));

        List<Agg.Rule> rules = Store.rules(this);
        for (Agg.Rule r : rules) {
            LinearLayout row = Ui.row(this);
            row.setBackground(Ui.card(this, 20, false));
            row.setPadding(Ui.dpi(this, 14), Ui.dpi(this, 14), Ui.dpi(this, 16), Ui.dpi(this, 14));
            String rk = Notify.base(r);
            int col = "gap".equals(rk) ? Ui.GOLD : Parser.CHQ.equals(rk) ? Ui.CREAM : r.above ? Ui.UP : Ui.DOWN;
            String sym = "gap".equals(rk) ? "%" : Parser.CHQ.equals(rk) ? "ص" : r.above ? "▲" : "▼";
            TextView s = Ui.text(this, sym, 14, Ui.bold, col);
            s.setGravity(Gravity.CENTER);
            s.setBackground(Ui.round(this, (col & 0x00FFFFFF) | 0x24000000, 0, 0, 17));
            row.addView(s, Ui.lp(Ui.dpi(this, 34), Ui.dpi(this, 34)));
            LinearLayout t = Ui.col(this);
            t.setPadding(Ui.dpi(this, 12), 0, Ui.dpi(this, 8), 0);
            t.addView(Ui.text(this, ruleLabel(r), 13, Ui.med, Ui.SUB));
            String val = "gap".equals(rk) ? Math.round(r.threshold) + "%" : Notify.f2(r.threshold) + " د.ل";
            t.addView(Ui.text(this, val, 19, Ui.bold, r.enabled ? Ui.TXT : Ui.MUTE), Ui.margins(this, -2, -2, 0, 5, 0, 0));
            row.addView(t, Ui.lp(0, -2, 1));
            Views.Toggle tg = new Views.Toggle(this, r.enabled);
            tg.listener = on -> { List<Agg.Rule> l = Store.rules(this); for (Agg.Rule x : l) if (x.id.equals(r.id)) { x.enabled = on; x.armed = true; } Store.saveRules(this, l); render(); };
            row.addView(tg, Ui.lp(Ui.dpi(this, 46), Ui.dpi(this, 26)));
            t.setOnClickListener(v -> editRule(r));
            row.setOnLongClickListener(v -> { deleteRule(r); return true; });
            b.addView(row, Ui.margins(this, -1, -2, 0, 0, 0, 10));
        }

        LinearLayout set = Ui.col(this);
        set.setBackground(Ui.round(this, Ui.CARD2, Ui.LINE, 1, 20));
        set.setPadding(Ui.dpi(this, 18), Ui.dpi(this, 6), Ui.dpi(this, 18), Ui.dpi(this, 6));
        set.addView(settingRow("يفحص السعر كل", intervalLabel(Store.interval(this)) + " ›", v -> chooseInterval()));
        View ln = new View(this);
        ln.setBackgroundColor(Ui.TRACK);
        set.addView(ln, Ui.lp(-1, 1));
        set.addView(settingRow("صوت التنبيه", "رنة ذهبية + اهتزاز ›", v -> {
            Intent i = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID, Notify.CH);
            try { startActivity(i); } catch (Exception ignored) { }
        }));
        View ln2 = new View(this);
        ln2.setBackgroundColor(Ui.TRACK);
        set.addView(ln2, Ui.lp(-1, 1));
        set.addView(settingRow("جرّب التنبيه", "اسمع الرنة ›", v -> {
            Agg.Rule demo = new Agg.Rule("demo", Parser.USD, true, 12.00, true);
            Notify.alert(this, demo, 12.05, p, Agg.gapPercent(12.05, o.get(Parser.USD)));
        }));
        b.addView(set, Ui.margins(this, -1, -2, 0, 4, 0, 14));
        TextView add = Ui.goldButton(this, "+ تنبيه جديد");
        add.setTag("add_rule");
        add.setOnClickListener(v -> newRule());
        b.addView(add);
        TextView hint = Ui.text(this, "اضغط على الرقم عشان تغيّره، واضغط مطوّل على التنبيه عشان تمسحه.", 11, Ui.reg, Ui.MUTE);
        hint.setPadding(0, Ui.dpi(this, 10), 0, 0);
        b.addView(hint);
    }

    View settingRow(String label, String value, View.OnClickListener l) {
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dpi(this, 14), 0, Ui.dpi(this, 14));
        r.addView(Ui.text(this, label, 13.5f, Ui.med, Ui.SUB), Ui.lp(0, -2, 1));
        r.addView(Ui.text(this, value, 13.5f, Ui.bold, Ui.GOLD));
        r.setOnClickListener(l);
        return r;
    }

    static String ruleLabel(Agg.Rule r) {
        String k = Notify.base(r), where = Notify.tip(r) ? " في المشير" : " في بنغازي";
        if ("gap".equals(k)) return (r.above ? "لو الفرق عن المركزي فات" : "لو الفرق عن المركزي نزل تحت") + (Notify.tip(r) ? " (المشير)" : "");
        String w = Parser.CHQ.equals(k) ? "الصك" : "الكاش";
        return "لو " + w + where + (r.above ? " طلع فوق" : " نزل تحت");
    }

    static String sourcesLabel(int n) { return n == 1 ? "مصدر واحد" : n == 2 ? "مصدرين" : n + " مصادر"; }

    static String intervalLabel(int m) { return m < 60 ? m + " دقيقة" : m == 60 ? "ساعة" : (m / 60) + " ساعات"; }

    void chooseInterval() {
        int[] opts = {15, 30, 60, 180};
        String[] labels = new String[opts.length];
        for (int i = 0; i < opts.length; i++) labels[i] = intervalLabel(opts[i]);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("يفحص السعر كل")
                .setItems(labels, (d, w) -> { Store.setInterval(this, opts[w]); RefreshJob.schedule(this); render(); }).show();
    }

    EditText numberField(String value) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(value);
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        e.setSelectAllOnFocus(true);
        return e;
    }

    static Double num(String s) {
        try { return Double.parseDouble(Parser.norm(s).replace(',', '.').trim()); } catch (Exception e) { return null; }
    }

    void editRule(Agg.Rule r) {
        EditText e = numberField("gap".equals(r.key) ? String.valueOf(Math.round(r.threshold)) : Notify.f2(r.threshold));
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(ruleLabel(r)).setView(pad(e))
                .setPositiveButton("حفظ", (d, w) -> {
                    Double v = num(e.getText().toString());
                    if (v == null) return;
                    List<Agg.Rule> l = Store.rules(this);
                    for (Agg.Rule x : l) if (x.id.equals(r.id)) { x.threshold = v; x.armed = true; x.enabled = true; }
                    Store.saveRules(this, l);
                    Refresh.recompute(this);
                    render();
                }).setNegativeButton("إلغاء", null).show();
    }

    void deleteRule(Agg.Rule r) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("نمسح التنبيه؟").setMessage(ruleLabel(r))
                .setPositiveButton("امسح", (d, w) -> {
                    List<Agg.Rule> l = Store.rules(this);
                    l.removeIf(x -> x.id.equals(r.id));
                    Store.saveRules(this, l);
                    render();
                }).setNegativeButton("لا", null).show();
    }

    void newRule() {
        String[] labels = {"الكاش في بنغازي فوق", "الكاش في بنغازي تحت", "الكاش في المشير فوق", "الكاش في المشير تحت",
                "الصك في بنغازي فوق", "الصك في المشير فوق", "الفرق عن المركزي فات"};
        String[] keys = {Parser.USD, Parser.USD, "tip.usd", "tip.usd", Parser.CHQ, "tip.chq", "gap"};
        boolean[] above = {true, false, true, false, true, true, true};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("نبهني لو…").setItems(labels, (d, w) -> {
            Double cur = "gap".equals(keys[w]) ? Agg.gapPercent(Store.nowParallel(this).get(Parser.USD), Store.nowOfficial(this).get(Parser.USD))
                    : keys[w].startsWith("tip.") ? Store.nowTripoli(this).get(keys[w].substring(4)) : Store.nowParallel(this).get(keys[w]);
            EditText e = numberField(cur == null ? "" : "gap".equals(keys[w]) ? String.valueOf(Math.round(cur)) : Notify.f2(cur));
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(labels[w]).setView(pad(e))
                    .setPositiveButton("حفظ", (d2, w2) -> {
                        Double v = num(e.getText().toString());
                        if (v == null) return;
                        List<Agg.Rule> l = Store.rules(this);
                        l.add(new Agg.Rule("r" + System.currentTimeMillis(), keys[w], above[w], v, true));
                        Store.saveRules(this, l);
                        Refresh.recompute(this);
                        render();
                    }).setNegativeButton("إلغاء", null).show();
        }).show();
    }

    View pad(View v) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(Ui.dpi(this, 22), Ui.dpi(this, 8), Ui.dpi(this, 22), 0);
        f.addView(v);
        return f;
    }

    // ───────────── المصادر ─────────────

    void sources(LinearLayout b) {
        header(b, "المصادر", "منين ياخذ التطبيق السعر", null, false);
        LinearLayout info = Ui.col(this);
        info.setBackground(Ui.warm(this, 18));
        info.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 12), Ui.dpi(this, 16), Ui.dpi(this, 12));
        info.addView(Ui.text(this, "السعر المعروض = الوسط بين المصادر الشغالة", 13, Ui.bold, Ui.TXT));
        info.addView(Ui.text(this, "ويعلّم أي مصدر سعره بعيد عن الباقي بأكثر من 0.15", 11.5f, Ui.reg, Ui.SUB), Ui.margins(this, -2, -2, 0, 5, 0, 0));
        b.addView(info, Ui.margins(this, -1, -2, 0, 0, 0, 12));

        if (!GroupListener.enabled(this)) {
            LinearLayout perm = Ui.row(this);
            perm.setBackground(Ui.round(this, 0x1FFF7A6B, 0x66FF7A6B, 1, 18));
            perm.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 12), Ui.dpi(this, 16), Ui.dpi(this, 12));
            perm.addView(Ui.text(this, "شغّل قراية الإشعارات عشان «سوق» يلقط السعر من القروبات وصفحات فيسبوك", 12.5f, Ui.med, Ui.TXT), Ui.lp(0, -2, 1));
            perm.addView(Ui.text(this, "  شغّل ›", 13, Ui.bold, Ui.GOLD));
            perm.setTag("listener_perm");
            perm.setOnClickListener(v -> { try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } catch (Exception ignored) { } });
            b.addView(perm, Ui.margins(this, -1, -2, 0, 0, 0, 12));
        }

        Map<String, Double> mid = Store.nowParallel(this);
        long now = System.currentTimeMillis();
        List<String> outl = Agg.outliers(parallelReadings(), mid, Parser.USD, now, Agg.FRESH_PARALLEL);
        for (Store.Source s : Store.sources(this)) {
            if (Store.T_MANUAL.equals(s.type)) continue;
            b.addView(sourceRow(s, outl.contains(s.id)), Ui.margins(this, -1, -2, 0, 0, 0, 10));
        }
        // القروبات وفيسبوك
        int groups = 0;
        for (Store.Source s : Store.sources(this)) if (Store.T_GROUP.equals(s.type) && s.on) groups++;
        LinearLayout g = Ui.row(this);
        g.setBackground(Ui.round(this, Ui.CARD2, Ui.LINE, 1, 18));
        g.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 14), Ui.dpi(this, 16), Ui.dpi(this, 14));
        LinearLayout gt = Ui.col(this);
        gt.addView(Ui.text(this, "قروبات واتساب وتيليجرام وصفحات فيسبوك", 13.5f, Ui.bold, Ui.TXT));
        gt.addView(Ui.text(this, groups == 0 ? "اختار القروبات اللي ينزل فيها السعر · من الإشعارات" : groups + " مختارة · من الإشعارات", 11, Ui.reg, Ui.MUTE), Ui.margins(this, -2, -2, 0, 5, 0, 0));
        g.addView(gt, Ui.lp(0, -2, 1));
        g.addView(Ui.text(this, "اختار ›", 13, Ui.bold, Ui.GOLD));
        g.setTag("groups_btn");
        g.setOnClickListener(v -> pickGroups());
        b.addView(g, Ui.margins(this, -1, -2, 0, 0, 0, 10));

        Agg.Reading man = Store.reading(this, "manual");
        if (man != null && now - man.time <= Agg.FRESH_PARALLEL) {
            Store.Source ms = Store.source(this, "manual");
            if (ms != null) b.addView(sourceRow(ms, outl.contains("manual")), Ui.margins(this, -1, -2, 0, 0, 0, 10));
        }

        LinearLayout btns = Ui.row(this);
        TextView disc = Ui.lineButton(this, "اكتشف مصادر موثوقة");
        disc.setTag("discover_btn");
        disc.setOnClickListener(v -> { sub = SUB_DISCOVER; render(); });
        TextView man2 = Ui.goldButton(this, "+ سعر من السوق");
        man2.setTag("manual_btn");
        man2.setOnClickListener(v -> manualEntry());
        btns.addView(man2, Ui.lp(0, -2, 1));
        View sp = new View(this);
        btns.addView(sp, Ui.lp(Ui.dpi(this, 10), 1));
        btns.addView(disc, Ui.lp(0, -2, 1));
        b.addView(btns, Ui.margins(this, -1, -2, 0, 6, 0, 0));
        TextView addTg = Ui.text(this, "+ أضف قناة تيليجرام بالاسم", 13, Ui.bold, Ui.GOLD);
        addTg.setGravity(Gravity.CENTER);
        addTg.setPadding(0, Ui.dpi(this, 16), 0, 0);
        addTg.setOnClickListener(v -> addTelegram());
        b.addView(addTg, Ui.lp(-1, -2));
    }

    View sourceRow(Store.Source s, boolean outlier) {
        LinearLayout row = Ui.row(this);
        row.setBackground(Ui.card(this, 18, false));
        row.setPadding(Ui.dpi(this, 12), Ui.dpi(this, 13), Ui.dpi(this, 14), Ui.dpi(this, 13));
        boolean off = Store.T_OFFICIAL.equals(s.type);
        String letter = s.id.equals("ean") ? "ع" : s.id.equals("wasat") ? "و" : s.id.equals("cbl") ? "م" : s.id.startsWith("tg:") ? "ت"
                : s.id.startsWith("grp:") ? "ق" : "س";
        int col = off ? Ui.BLUE : Ui.GOLD;
        TextView badge = Ui.text(this, letter, 16, Ui.bold, col);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.round(this, (col & 0x00FFFFFF) | 0x22000000, 0, 0, 11));
        row.addView(badge, Ui.lp(Ui.dpi(this, 38), Ui.dpi(this, 38)));
        LinearLayout t = Ui.col(this);
        t.setPadding(Ui.dpi(this, 12), 0, Ui.dpi(this, 8), 0);
        t.addView(Ui.text(this, s.name, 14.5f, Ui.bold, s.on ? Ui.TXT : Ui.SUB));
        String st = Store.status(this, s.id);
        String cityTxt = off ? "" : Parser.cityName(s.city) + " · ";
        TextView d = Ui.text(this, outlier ? "سعره بعيد عن باقي المصادر" : st.isEmpty() ? cityTxt + s.desc : st, 11, Ui.reg, outlier || !st.isEmpty() ? Ui.UP : Ui.MUTE);
        if (!off && !"manual".equals(s.id)) {
            badge.setTag("city_" + s.id);
            badge.setOnClickListener(v -> {
                String next = Parser.BGZ.equals(s.city) ? Parser.TIP : Parser.TIP.equals(s.city) ? "" : Parser.BGZ;
                Store.setCity(this, s.id, next, true);
                Refresh.recompute(this);
                Toast.makeText(this, s.name + ": " + Parser.cityName(next), Toast.LENGTH_SHORT).show();
                render();
            });
        }
        d.setMaxLines(2);
        t.addView(d, Ui.margins(this, -2, -2, 0, 5, 0, 0));
        row.addView(t, Ui.lp(0, -2, 1));
        Agg.Reading r = Store.reading(this, s.id);
        if (s.id.equals("wasat") && r == null) r = Store.reading(this, "wasat_o");
        if (r != null && s.on) {
            LinearLayout v = Ui.col(this);
            v.setGravity(Gravity.END);
            Double val = GroupListener.first(r.values, Parser.USD);
            if (val == null) val = GroupListener.first(r.values, Parser.CHQ);
            v.addView(Ui.num(this, val == null ? "—" : Notify.f2(val), 16, off ? Ui.BLUE : outlier ? Ui.UP : Ui.GOLD_L));
            v.addView(Ui.text(this, ago(r.time), 10.5f, Ui.reg, Ui.MUTE), Ui.margins(this, -2, -2, 0, 4, 0, 0));
            row.addView(v, Ui.margins(this, -2, -2, 0, 0, 10, 0));
        }
        Views.Toggle tg = new Views.Toggle(this, s.on);
        tg.setTag("toggle_" + s.id);
        tg.listener = on -> { Store.setOn(this, s.id, on); Refresh.recompute(this); render(); };
        row.addView(tg, Ui.lp(Ui.dpi(this, 40), Ui.dpi(this, 24)));
        if (s.id.startsWith("tg:") || s.id.startsWith("grp:")) {
            row.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("نشيل المصدر؟").setMessage(s.name)
                        .setPositiveButton("شيله", (dd, w) -> { Store.removeSource(this, s.id); Refresh.recompute(this); render(); })
                        .setNegativeButton("لا", null).show();
                return true;
            });
        }
        return row;
    }

    void pickGroups() {
        List<Store.Seen> seen = Store.seen(this);
        if (seen.isEmpty()) {
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("ما شفناش قروبات بعد")
                    .setMessage(GroupListener.enabled(this)
                            ? "أول ما يجيك إشعار فيه سعر من قروب واتساب أو تيليجرام أو صفحة فيسبوك، يبان هني وتختاره. القروب لازم ما يكونش مكتوم."
                            : "شغّل قراية الإشعارات أول، وبعدها أي قروب أو صفحة ينزل فيها سعر تبان هني.")
                    .setPositiveButton("تمام", null).show();
            return;
        }
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dpi(this, 18), Ui.dpi(this, 6), Ui.dpi(this, 18), 0);
        List<CheckBox> boxes = new ArrayList<>();
        for (Store.Seen s : seen) {
            CheckBox cb = new CheckBox(this);
            Store.Source src = Store.source(this, s.id());
            cb.setChecked(src != null && src.on);
            cb.setText(GroupListener.appName(s.pkg) + " · " + s.title + "\n" + s.preview + " · " + ago(s.time));
            cb.setTextSize(13.5f);
            boxes.add(cb);
            l.addView(cb);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("اختار القروبات والصفحات").setView(sv)
                .setPositiveButton("حفظ", (d, w) -> {
                    for (int i = 0; i < seen.size(); i++) {
                        Store.Seen s = seen.get(i);
                        if (boxes.get(i).isChecked()) Store.addSource(this, new Store.Source(s.id(), Store.T_GROUP, s.title, GroupListener.appName(s.pkg) + " · من الإشعارات", true, Parser.cityOf(s.title)));
                        else if (Store.source(this, s.id()) != null) Store.removeSource(this, s.id());
                    }
                    Refresh.recompute(this);
                    render();
                }).setNegativeButton("إلغاء", null).show();
    }

    void manualEntry() {
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dpi(this, 22), Ui.dpi(this, 8), Ui.dpi(this, 22), 0);
        TextView a = new TextView(this); a.setText("الدولار كاش"); l.addView(a);
        EditText cash = numberField(""); cash.setTag("manual_cash"); cash.setHint("مثلاً 11.60"); l.addView(cash);
        TextView b2 = new TextView(this); b2.setText("الدولار بالصك (لو تعرفه)"); l.addView(b2);
        EditText chq = numberField(""); chq.setTag("manual_chq"); chq.setHint("مثلاً 11.90"); l.addView(chq);
        android.widget.RadioGroup rg = new android.widget.RadioGroup(this);
        rg.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.RadioButton rb = new android.widget.RadioButton(this), rt = new android.widget.RadioButton(this);
        rb.setText("بنغازي"); rt.setText("سوق المشير");
        rb.setId(View.generateViewId()); rt.setId(View.generateViewId());
        rg.addView(rb); rg.addView(rt);
        rb.setChecked(true);
        l.addView(rg);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("سعر سمعته من السوق").setView(l)
                .setPositiveButton("ضيفه", (d, w) -> {
                    Map<String, Double> v = new java.util.LinkedHashMap<>();
                    Double c = num(cash.getText().toString()), q = num(chq.getText().toString());
                    double[] r = Parser.range(Parser.USD, false);
                    String pre = (rt.isChecked() ? Parser.TIP : Parser.BGZ) + ".";
                    if (c != null && c >= r[0] && c <= r[1]) v.put(pre + Parser.USD, c);
                    if (q != null && q >= r[0] && q <= r[1]) v.put(pre + Parser.CHQ, q);
                    if (v.isEmpty()) { Toast.makeText(this, "الرقم مش منطقي", Toast.LENGTH_SHORT).show(); return; }
                    addManual(this, v);
                    render();
                }).setNegativeButton("إلغاء", null).show();
    }

    static void addManual(Context c, Map<String, Double> v) {
        Store.Source s = Store.source(c, "manual");
        if (s == null) Store.addSource(c, new Store.Source("manual", Store.T_MANUAL, "سعر من السوق", "تدخله انت لما تسمع سعر", true));
        else if (!s.on) Store.setOn(c, "manual", true);
        Store.saveReading(c, new Agg.Reading("manual", System.currentTimeMillis(), v), true);
        Refresh.recompute(c);
    }

    void addTelegram() {
        EditText e = new EditText(this);
        e.setHint("@اسم_القناة أو رابطها");
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("قناة تيليجرام عامة").setView(pad(e))
                .setPositiveButton("ضيفها", (d, w) -> {
                    String s = e.getText().toString().trim().replaceFirst("^@", "").replaceFirst("^https?://(t|telegram)\\.me/(s/)?", "").replaceAll("[/?#].*$", "");
                    if (!s.matches("[A-Za-z][A-Za-z0-9_]{3,31}")) { Toast.makeText(this, "الاسم مش صحيح", Toast.LENGTH_SHORT).show(); return; }
                    Store.addSource(this, new Store.Source("tg:" + s, Store.T_TG, "@" + s, "قناة تيليجرام · @" + s, true));
                    render();
                    refresh(true);
                }).setNegativeButton("إلغاء", null).show();
    }

    // ───────────── اكتشاف المصادر ─────────────

    void discover(LinearLayout b) {
        header(b, "مصادر موثوقة", "«سوق» يدوّر بروحه ويقترحلك، وانت توافق", null, true);
        LinearLayout how = Ui.col(this);
        how.setBackground(Ui.warm(this, 20));
        how.setPadding(Ui.dpi(this, 18), Ui.dpi(this, 14), Ui.dpi(this, 18), Ui.dpi(this, 14));
        how.addView(Ui.text(this, "كيف يحكم على المصدر", 14, Ui.bold, Ui.GOLD));
        for (String s : new String[]{"سعره قريب من باقي المصادر", "ينشر كل يوم وفي وقته", "يذكر ليبيا وبنغازي والصك"})
            how.addView(Ui.text(this, "✓  " + s, 12.5f, Ui.med, Ui.TXT), Ui.margins(this, -2, -2, 0, 8, 0, 0));
        how.addView(Ui.text(this, "يراجع آخر منشورات القناة قبل ما يقترحها، ويرفض أي قناة أسعارها لبلاد ثانية.", 11, Ui.reg, Ui.MUTE), Ui.margins(this, -2, -2, 0, 10, 0, 0));
        b.addView(how);

        List<Store.Candidate> cands = Store.candidates(this);
        int good = 0;
        for (Store.Candidate k : cands) if (!k.rejected) good++;
        LinearLayout st = Ui.row(this);
        st.setPadding(0, Ui.dpi(this, 16), 0, Ui.dpi(this, 10));
        long last = Store.getLong(this, "last_discover", 0);
        String status = discovering ? progress : last == 0 ? "ما دوّرش بعد" : "لقى " + good + " مصادر · آخر بحث " + ago(last);
        TextView stt = Ui.text(this, status, 12, Ui.med, Ui.SUB);
        stt.setTag("discover_status");
        st.addView(stt, Ui.lp(0, -2, 1));
        TextView again = Ui.text(this, discovering ? "" : last == 0 ? "دوّر الآن ↻" : "دوّر تاني ↻", 13, Ui.bold, Ui.GOLD);
        again.setTag("discover_run");
        again.setOnClickListener(v -> runDiscover());
        st.addView(again);
        b.addView(st);
        if (last == 0 && !discovering) {
            TextView go = Ui.goldButton(this, "دوّر على مصادر موثوقة");
            go.setOnClickListener(v -> runDiscover());
            b.addView(go, Ui.margins(this, -1, -2, 0, 0, 0, 10));
        }
        for (Store.Candidate k : cands) b.addView(candidateRow(k), Ui.margins(this, -1, -2, 0, 0, 0, 10));
        TextView f = Ui.text(this, "ما يضيف حتى مصدر من غير موافقتك", 11.5f, Ui.reg, Ui.MUTE);
        f.setGravity(Gravity.CENTER);
        f.setPadding(0, Ui.dpi(this, 6), 0, 0);
        b.addView(f, Ui.lp(-1, -2));
    }

    View candidateRow(Store.Candidate k) {
        LinearLayout row = Ui.row(this);
        row.setBackground(k.rejected ? Ui.round(this, 0xFF141820, 0xFF1E2430, 1, 18) : Ui.card(this, 18, false));
        row.setPadding(Ui.dpi(this, 12), Ui.dpi(this, 12), Ui.dpi(this, 14), Ui.dpi(this, 12));
        int col = k.rejected ? Ui.UP : k.score < 0 ? Ui.BLUE : k.score >= 80 ? Ui.DOWN : Ui.GOLD;
        row.addView(new Views.Ring(this, k.score, col), Ui.lp(Ui.dpi(this, 40), Ui.dpi(this, 40)));
        LinearLayout t = Ui.col(this);
        t.setPadding(Ui.dpi(this, 12), 0, Ui.dpi(this, 8), 0);
        TextView name = Ui.text(this, k.title, 14, Ui.bold, k.rejected ? Ui.SUB : Ui.TXT);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(name);
        boolean fb = "fb".equals(k.platform);
        TextView chip = Ui.pill(this, fb ? "فيسبوك" : "تيليجرام", fb ? 0xFF7C93E0 : 0xFF5FA8E8, 10.5f);
        LinearLayout cr = Ui.row(this);
        cr.addView(chip);
        t.addView(cr, Ui.margins(this, -2, -2, 0, 6, 0, 6));
        t.addView(Ui.text(this, k.desc, 11, Ui.reg, k.rejected ? Ui.UP : Ui.MUTE));
        row.addView(t, Ui.lp(0, -2, 1));
        if (k.rejected) row.addView(Ui.text(this, "مخفية", 12, Ui.med, Ui.MUTE));
        else {
            TextView add = Ui.text(this, fb ? "افتحها" : "أضيف", 13, Ui.bold, Ui.INK);
            add.setGravity(Gravity.CENTER);
            add.setPadding(Ui.dpi(this, 14), Ui.dpi(this, 8), Ui.dpi(this, 14), Ui.dpi(this, 8));
            add.setBackground(Ui.goldFill(this, 16));
            add.setOnClickListener(v -> {
                Discover.accept(this, k);
                if (fb) {
                    Toast.makeText(this, "تابع الصفحة وشغّل إشعاراتها، وبعدها اختارها من «القروبات والصفحات»", Toast.LENGTH_LONG).show();
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.facebook.com/" + k.handle))); } catch (Exception ignored) { }
                } else refresh(true);
                render();
            });
            row.addView(add);
        }
        return row;
    }

    void runDiscover() {
        if (discovering) return;
        discovering = true;
        progress = "يبدا البحث…";
        render();
        bg.execute(() -> {
            if (Store.nowParallel(this).get(Parser.USD) == null) Refresh.fetchAll(this);
            Discover.Result r = Discover.run(this, s -> h.post(() -> { progress = s; if (SUB_DISCOVER.equals(sub)) {
                View v = content.findViewWithTag("discover_status"); if (v instanceof TextView) ((TextView) v).setText(s); } }));
            h.post(() -> {
                discovering = false;
                if (r.engineOk == 0) Toast.makeText(this, "محركات البحث ما ردتش الآن، جرّب بعد شوية", Toast.LENGTH_LONG).show();
                render();
            });
        });
    }

    // ───────────── التحديث ─────────────

    void refresh(boolean manual) {
        if (busy) return;
        busy = true;
        if (tab == HOME && sub == null) render();
        bg.execute(() -> {
            int ok = Refresh.fetchAll(this);
            // أول مرة: يدوّر على مصادر موثوقة ويخليها اقتراحات جاهزة (ما يضيفهاش)
            if (Store.getLong(this, "last_discover", 0) == 0 && Store.nowParallel(this).get(Parser.USD) != null) {
                try { Discover.run(this, null); } catch (Exception ignored) { }
            }
            h.post(() -> {
                busy = false;
                if (manual && ok == 0) Toast.makeText(this, "ما قدرناش نوصل للمصادر، تأكد من النت", Toast.LENGTH_SHORT).show();
                render();
            });
        });
    }

    // ───────────── مساعدات ─────────────

    List<Agg.Reading> parallelReadings() {
        List<Agg.Reading> out = new ArrayList<>();
        java.util.Set<String> on = new java.util.HashSet<>();
        for (Store.Source s : Store.sources(this)) if (s.on) on.add(s.id);
        for (Agg.Reading r : Store.readings(this)) if (on.contains(r.source) && !Refresh.isOfficial(r.source)) out.add(r);
        return out;
    }

    Agg.Reading freshestOfficial() {
        Agg.Reading best = null;
        for (Agg.Reading r : Store.readings(this))
            if (Refresh.isOfficial(r.source) && r.values.containsKey(Parser.USD) && (best == null || r.time > best.time)) best = r;
        return best;
    }

    Double yesterday(String key) {
        TreeMap<String, Map<String, Double>> hist = Store.history(this);
        String today = Store.day(System.currentTimeMillis());
        Map.Entry<String, Map<String, Double>> e = hist.lowerEntry(today);
        while (e != null) {
            Double v = e.getValue().get(key);
            if (v != null) return v;
            e = hist.lowerEntry(e.getKey());
        }
        return null;
    }

    /** قيم آخر N يوم (NaN لليوم اللي ما فيهوش سعر). */
    double[] series(String key, int days) {
        TreeMap<String, Map<String, Double>> hist = Store.history(this);
        double[] out = new double[days];
        long now = System.currentTimeMillis();
        for (int i = 0; i < days; i++) {
            Map<String, Double> d = hist.get(Store.day(now - (long) (days - 1 - i) * Agg.DAY));
            Double v = d == null ? null : d.get(key);
            out[i] = v == null ? Double.NaN : v;
        }
        return out;
    }

    static final String[] MONTHS = {"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};
    static final String[] DAYS = {"الإثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد"};

    static String dateLabel(long t) {
        ZonedDateTime z = Instant.ofEpochMilli(t).atZone(LY);
        return DAYS[z.getDayOfWeek().getValue() - 1] + " " + z.getDayOfMonth() + " " + MONTHS[z.getMonthValue() - 1];
    }

    static String[] rangeEnds(int days) {
        long now = System.currentTimeMillis();
        ZonedDateTime a = Instant.ofEpochMilli(now - (long) (days - 1) * Agg.DAY).atZone(LY), b = Instant.ofEpochMilli(now).atZone(LY);
        return new String[]{a.getDayOfMonth() + " " + MONTHS[a.getMonthValue() - 1], b.getDayOfMonth() + " " + MONTHS[b.getMonthValue() - 1]};
    }

    static final int STALE_COL = 0xFFE8A33D;

    static final Map<String, String> UNIT = new java.util.HashMap<>();
    static {
        UNIT.put(Parser.USD, "دولار"); UNIT.put(Parser.EUR, "يورو"); UNIT.put(Parser.GBP, "باوند");
        UNIT.put(Parser.EGP, "جنيه"); UNIT.put(Parser.TND, "دينار تونسي");
    }

    /** رقم لسطر «100 = كذا»: فوق المية بدون كسور وبفواصل، وتحتها برقمين بعد الفاصلة (ونشيلهم لو صحيح). */
    static String per100(double v) {
        if (v >= 100) return String.format(Locale.US, "%,.0f", v);
        return amount(v);
    }

    /** وقت المنشور: «اليوم 21:40» أو «أمس 19:05» أو «20/12 08:15». */
    static String whenLabel(long t) {
        ZonedDateTime z = Instant.ofEpochMilli(t).atZone(LY), n = ZonedDateTime.now(LY);
        if (z.toLocalDate().equals(n.toLocalDate())) return "اليوم " + hm(t);
        if (z.toLocalDate().equals(n.toLocalDate().minusDays(1))) return "أمس " + hm(t);
        return String.format(Locale.US, "%d/%d ", z.getDayOfMonth(), z.getMonthValue()) + hm(t);
    }

    static String hm(long t) {
        ZonedDateTime z = Instant.ofEpochMilli(t).atZone(LY);
        return String.format(Locale.US, "%02d:%02d", z.getHour(), z.getMinute());
    }

    static String ago(long t) {
        long d = System.currentTimeMillis() - t;
        if (d < 2 * 60_000L) return "هسا";
        if (d < Agg.HOUR) return "قبل " + d / 60_000L + " دقيقة";
        if (d < Agg.DAY) { long hh = d / Agg.HOUR; return hh == 1 ? "قبل ساعة" : "قبل " + hh + " ساعات"; }
        long dd = d / Agg.DAY;
        return dd == 1 ? "أمس" : "قبل " + dd + " أيام";
    }

    /** أيقونات الشريط السفلي مرسومة باليد. */
    static final class NavIcon extends View {
        final int kind, color;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        NavIcon(Context c, int kind, int color) { super(c); this.kind = kind; this.color = color; }

        @Override protected void onDraw(Canvas cv) {
            float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2;
            p.setColor(color); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND);
            Path path = new Path();
            if (kind == HOME) {
                path.moveTo(cx - 10 * d, cy); path.lineTo(cx, cy - 9 * d); path.lineTo(cx + 10 * d, cy);
                path.lineTo(cx + 10 * d, cy + 10 * d); path.lineTo(cx - 10 * d, cy + 10 * d); path.close();
                cv.drawPath(path, p);
            } else if (kind == CHART) {
                path.moveTo(cx - 11 * d, cy + 8 * d); path.lineTo(cx - 4 * d, cy); path.lineTo(cx + 2 * d, cy + 4 * d); path.lineTo(cx + 11 * d, cy - 8 * d);
                cv.drawPath(path, p);
            } else if (kind == ALERTS) {
                path.moveTo(cx - 8 * d, cy + 6 * d); path.quadTo(cx - 8 * d, cy - 9 * d, cx, cy - 9 * d); path.quadTo(cx + 8 * d, cy - 9 * d, cx + 8 * d, cy + 6 * d); path.close();
                cv.drawPath(path, p);
                p.setStyle(Paint.Style.FILL); cv.drawCircle(cx, cy + 10 * d, 2.2f * d, p);
            } else {
                cv.drawCircle(cx, cy, 10 * d, p);
                cv.drawOval(new RectF(cx - 4.5f * d, cy - 10 * d, cx + 4.5f * d, cy + 10 * d), p);
                cv.drawLine(cx - 10 * d, cy, cx + 10 * d, cy, p);
            }
        }
    }

    /** أيقونة مصرف (أعمدة وسقف). */
    static final class BankIcon extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        BankIcon(Context c) { super(c); }

        @Override protected void onDraw(Canvas cv) {
            float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x1FD9B46C);
            cv.drawRoundRect(new RectF(0, 0, w, h), 10 * d, 10 * d, p);
            p.setColor(Ui.GOLD);
            float cx = w / 2, top = h * 0.24f;
            Path roof = new Path();
            roof.moveTo(cx - 10 * d, top + 6 * d); roof.lineTo(cx, top); roof.lineTo(cx + 10 * d, top + 6 * d); roof.close();
            cv.drawPath(roof, p);
            for (int i = 0; i < 4; i++) cv.drawRect(cx - 8.5f * d + i * 5 * d, top + 8 * d, cx - 6 * d + i * 5 * d, top + 17 * d, p);
            cv.drawRoundRect(new RectF(cx - 10 * d, top + 18 * d, cx + 10 * d, top + 20.4f * d), d, d, p);
        }
    }

}
