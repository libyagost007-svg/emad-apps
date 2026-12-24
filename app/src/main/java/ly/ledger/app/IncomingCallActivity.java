package ly.ledger.app;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Full-screen incoming call on a locked or sleeping phone. Caller at the top, Decline / Answer low, within thumb reach. */
public class IncomingCallActivity extends Activity {
    private String id, mode, name;
    private final BroadcastReceiver ended = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String e = i.getStringExtra(RingService.EXTRA_ID);
            if (e == null || e.equals(id)) finish();
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true); setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        read(getIntent());
        setContentView(build());
        registerReceiver(ended, new IntentFilter(RingService.ACTION_RING_ENDED), Context.RECEIVER_NOT_EXPORTED);
        if (RingService.ringingId == null && !hasRingNotification()) finish();    // opened late, after the call ended
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); read(i); setContentView(build()); }

    private void read(Intent i) {
        id = i.getStringExtra(RingService.EXTRA_ID); mode = i.getStringExtra(RingService.EXTRA_MODE);
        name = i.getStringExtra(RingService.EXTRA_NAME); if (name == null || name.isEmpty()) name = "مدير الحسابات";
    }

    private boolean hasRingNotification() {
        for (android.service.notification.StatusBarNotification s : getSystemService(android.app.NotificationManager.class).getActiveNotifications())
            if (s.getId() == Notify.id("call", id)) return true;
        return false;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF17243B, 0xFF0B1220}));
        LinearLayout top = new LinearLayout(this); top.setOrientation(LinearLayout.VERTICAL); top.setGravity(Gravity.CENTER_HORIZONTAL);
        top.setPadding(dp(24), dp(64), dp(24), 0);
        top.addView(text("دفتر الحسابات", 14, 0xFFD7AF45, true));
        top.addView(text("video".equals(mode) ? "مكالمة فيديو واردة" : "مكالمة صوتية واردة", 16, 0xFFB7C2D6, false));
        TextView av = text(name.substring(0, 1), 54, 0xFF17243B, true);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFFF3DDA6, 0xFFB98927});
        g.setShape(GradientDrawable.OVAL); g.setStroke(dp(6), 0x33D7AF45); av.setBackground(g);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(132), dp(132)); ap.topMargin = dp(44); ap.gravity = Gravity.CENTER_HORIZONTAL;
        top.addView(av, ap);
        TextView nm = text(name, 30, Color.WHITE, true); LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2); np.topMargin = dp(22);
        top.addView(nm, np);
        top.addView(text("يرن…", 15, 0xFFB7C2D6, false));
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER);
        row.addView(button("رد", 0xFF2BD17E, v -> answer()));
        View gap = new View(this); row.addView(gap, new LinearLayout.LayoutParams(dp(110), 1));
        row.addView(button("رفض", 0xFFFF5A5F, v -> decline()));
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM); rp.bottomMargin = dp(72);
        root.addView(row, rp);
        return root;
    }

    private View button(String label, int color, View.OnClickListener l) {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView b = text(label.equals("رد") ? "✆" : "✕", 30, Color.WHITE, true);
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(color); b.setBackground(g);
        b.setContentDescription(label); b.setOnClickListener(l);
        col.addView(b, new LinearLayout.LayoutParams(dp(78), dp(78)));
        TextView t = text(label, 15, Color.WHITE, true); LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2); tp.topMargin = dp(10);
        col.addView(t, tp);
        return col;
    }

    /** The call screen opens over the lock screen (like WhatsApp); the private section stays behind its PIN. */
    private void answer() {
        RingService.stop(this, id);
        startActivity(MainActivity.callIntent(this, id, mode, name, "accept"));
        finish();
    }

    private void decline() {
        sendBroadcast(new Intent(this, ActionReceiver.class).setAction(ActionReceiver.DECLINE)
                .putExtra(RingService.EXTRA_ID, id).putExtra(RingService.EXTRA_MODE, mode).putExtra(RingService.EXTRA_NAME, name));
        finish();
    }

    @Override protected void onDestroy() { try { unregisterReceiver(ended); } catch (Exception ignored) { } super.onDestroy(); }
}
