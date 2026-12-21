package ly.emad.rasaili;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** «إرسال موقعي»: يحدد موقعك الحالي، يوريك الخريطة والدقة، ويبعته رابط خرائط في رسالة وحدة. */
final class LocSend {
    private LocSend() { }

    static final int REQ = 31;

    static boolean allowed(Activity a) {
        return a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || a.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static void start(Activity a, Consumer<String> send) {
        if (!allowed(a)) {
            a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ);
            return;
        }
        LocationManager lm = a.getSystemService(LocationManager.class);
        if (lm == null) { Ui.toast(a, "الموقع غير متاح في الجوال هذا"); return; }
        if (Build.VERSION.SDK_INT >= 28 && !lm.isLocationEnabled()) {
            Ui.dialog(a, "الموقع مطفي", Ui.text(a, "شغّل الموقع من إعدادات الجوال، وبعدين ارجع واضغط «إرسال موقعي».", 15, Ui.TEXT, false),
                    "فتح الإعدادات", () -> { try { a.startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); } catch (Exception ignored) { } }, "إلغاء");
            return;
        }
        sheet(a, lm, send);
    }

    private static void sheet(Activity a, LocationManager lm, Consumer<String> send) {
        LinearLayout box = Ui.col(a);
        LinearLayout head = Ui.row(a);
        head.addView(Ui.text(a, "موقعي الحالي", 19, Ui.TEXT, true), Ui.lpw(1));
        TextView acc = Ui.text(a, "جاري التحديد…", 13.5f, Ui.SUB, false);
        head.addView(acc);
        box.addView(head);
        MapThumb map = new MapThumb(a, 20);
        map.setContentDescription("خريطة موقعي");
        LinearLayout.LayoutParams mp = Ui.lp(Ui.MATCH, Ui.dp(a, 190));
        mp.topMargin = Ui.dp(a, 12);
        box.addView(map, mp);
        TextView coords = Ui.text(a, "", 13, Ui.SUB, false);
        coords.setTextDirection(View.TEXT_DIRECTION_LTR);
        coords.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_END);
        coords.setPadding(0, Ui.dp(a, 6), 0, 0);
        box.addView(coords, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView lab = Ui.start(Ui.text(a, "نص الرسالة", 13, Ui.SUB, false));
        lab.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 6));
        box.addView(lab);
        TextView preview = Ui.start(Ui.text(a, "…", 14, Ui.TEXT, false));
        preview.setBackground(Ui.round(Ui.dark ? 0xFF2E2E31 : 0xFFF2F2F5, Ui.dp(a, 14)));
        preview.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        box.addView(preview, Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout btns = Ui.row(a);
        TextView go = Lines.button(a, "إرسال", true);
        go.setContentDescription("إرسال الموقع");
        go.setAlpha(0.45f);
        TextView again = Lines.button(a, "تحديث الموقع", false);
        LinearLayout.LayoutParams bp = Ui.lpw(1);
        bp.setMarginEnd(Ui.dp(a, 8));
        btns.addView(go, bp);
        btns.addView(again, Ui.lpw(1));
        LinearLayout.LayoutParams blp = Ui.lp(Ui.MATCH, Ui.WRAP);
        blp.topMargin = Ui.dp(a, 14);
        box.addView(btns, blp);
        TextView foot = Ui.start(Ui.text(a, "رسالة وحدة. اللي يستلمها يفتح الرابط في الخرائط من أي تلفون.", 12, Ui.SUB, false));
        foot.setPadding(0, Ui.dp(a, 8), 0, 0);
        box.addView(foot);

        Location[] best = {null};
        Handler h = new Handler(Looper.getMainLooper());
        List<CancellationSignal> cancels = new ArrayList<>();
        List<LocationListener> listeners = new ArrayList<>();
        Runnable[] timeout = {null};
        AlertDialog d = Ui.dialog(a, null, box, null, null, null);
        Consumer<Location> got = l -> {
            if (l == null || d == null || !d.isShowing()) return;
            Location b = best[0];
            if (b != null && l.getAccuracy() > b.getAccuracy() && l.getTime() - b.getTime() < 60_000) return;
            best[0] = l;
            acc.setText("● الدقة " + Math.max(1, Math.round(l.getAccuracy())) + " متر");
            acc.setTextColor(l.getAccuracy() <= 50 ? 0xFF1A8F5A : 0xFFE0A12B);
            map.set(l.getLatitude(), l.getLongitude(), l.getAccuracy(), true);
            coords.setText(String.format(Locale.US, "%.5f, %.5f", l.getLatitude(), l.getLongitude()));
            preview.setText(ChatActivity.shownText(Find.locationMessage(l.getLatitude(), l.getLongitude())));
            go.setAlpha(1f);
        };
        Runnable request = () -> {
            for (CancellationSignal cs : cancels) cs.cancel();
            cancels.clear();
            for (LocationListener ll : listeners) { try { lm.removeUpdates(ll); } catch (Exception ignored) { } }
            listeners.clear();
            List<String> provs = new ArrayList<>();
            if (Build.VERSION.SDK_INT >= 31) provs.add(LocationManager.FUSED_PROVIDER);
            provs.add(LocationManager.GPS_PROVIDER);
            provs.add(LocationManager.NETWORK_PROVIDER);
            for (String pv : provs) {
                try {
                    if (!lm.getAllProviders().contains(pv) || !lm.isProviderEnabled(pv)) continue;
                    if (Build.VERSION.SDK_INT >= 30) {
                        CancellationSignal cs = new CancellationSignal();
                        cancels.add(cs);
                        lm.getCurrentLocation(pv, cs, a.getMainExecutor(), got);
                    } else {
                        LocationListener ll = new LocationListener() {
                            @Override public void onLocationChanged(Location l) { got.accept(l); }
                            @Override public void onStatusChanged(String s, int i, Bundle b) { }
                            @Override public void onProviderEnabled(String s) { }
                            @Override public void onProviderDisabled(String s) { }
                        };
                        listeners.add(ll);
                        lm.requestSingleUpdate(pv, ll, Looper.getMainLooper());
                    }
                } catch (SecurityException | IllegalArgumentException ignored) { }
            }
            if (timeout[0] != null) h.removeCallbacks(timeout[0]);
            timeout[0] = () -> { if (best[0] == null) acc.setText("ما قدرتش نحدد موقعك. جرّب «تحديث الموقع»"); };
            h.postDelayed(timeout[0], 25_000);
        };
        // آخر موقع معروف يطلع فوراً، وبعدها نطلب موقع جديد أدق
        try {
            for (String pv : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(pv);
                if (l != null && System.currentTimeMillis() - l.getTime() < 10 * 60_000L) got.accept(l);
            }
        } catch (SecurityException ignored) { }
        request.run();
        again.setOnClickListener(v -> { acc.setText("جاري التحديد…"); acc.setTextColor(Ui.SUB); request.run(); });
        go.setOnClickListener(v -> {
            Location l = best[0];
            if (l == null) { Ui.toast(a, "لسه ما تحددش موقعك"); return; }
            d.dismiss();
            send.accept(Find.locationMessage(l.getLatitude(), l.getLongitude()));
        });
        d.setOnDismissListener(x -> {
            for (CancellationSignal cs : cancels) cs.cancel();
            for (LocationListener ll : listeners) { try { lm.removeUpdates(ll); } catch (Exception ignored) { } }
            if (timeout[0] != null) h.removeCallbacks(timeout[0]);
        });
    }

    /** فتح الموقع في تطبيق الخرائط. */
    static void open(Activity a, double lat, double lng) {
        String q = String.format(Locale.US, "%.6f,%.6f", lat, lng);
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:" + q + "?q=" + q))); return; } catch (Exception ignored) { }
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Find.mapsLink(lat, lng)))); } catch (Exception e) { Ui.toast(a, "ما فيش تطبيق خرائط"); }
    }
}
