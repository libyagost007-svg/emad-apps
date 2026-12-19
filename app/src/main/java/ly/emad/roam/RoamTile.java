package ly.emad.roam;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** مربع في لوحة الإعدادات السريعة يقفل خط التجوال أو يفعّله. */
public class RoamTile extends TileService {
    @Override public void onStartListening() { refresh(); }

    private void refresh() {
        Tile t = getQsTile();
        if (t == null) return;
        String n = Lines.target(this);
        Lines.Line l = n == null ? null : Lines.find(this, n);
        t.setIcon(Icon.createWithResource(this, R.drawable.ic_tile));
        t.setLabel(n == null ? getString(R.string.app_name) : n);
        if (Build.VERSION.SDK_INT >= 29) t.setSubtitle(l == null ? "اختر خطًا" : (l.on() ? "مفعّل" : "موقوف"));
        t.setState(l == null ? Tile.STATE_UNAVAILABLE : (l.on() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE));
        t.updateTile();
    }

    @Override public void onClick() {
        String n = Lines.target(this);
        GuardService g = GuardService.self;
        if (g != null && n != null) { g.run(n, GuardService.TOGGLE, null); return; }
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34)
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
        else startActivityAndCollapse(i);
    }
}
