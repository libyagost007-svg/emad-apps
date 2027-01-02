package ly.emad.zooprobe;

import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/** Everything a keyboard is given about a field. Study only, never shipped. */
public class Ime extends InputMethodService {
    private final Handler h = new Handler(Looper.getMainLooper());
    private JSONObject now;
    private String anchor = "none";

    @Override public View onCreateInputView() { View v = new View(this); v.setBackgroundColor(Color.DKGRAY); v.setMinimumHeight(700); return v; }

    @Override public void onStartInputView(EditorInfo i, boolean restarting) {
        super.onStartInputView(i, restarting);
        anchor = "none";
        try {
            JSONObject o = new JSONObject();
            o.put("pkg", i.packageName).put("type", i.inputType).put("ime", i.imeOptions).put("hint", String.valueOf(i.hintText)).put("label", String.valueOf(i.label))
                    .put("name", String.valueOf(i.fieldName)).put("id", i.fieldId).put("private", String.valueOf(i.privateImeOptions)).put("action", String.valueOf(i.actionLabel))
                    .put("actionId", i.actionId).put("extras", i.extras == null ? "null" : new JSONArray(i.extras.keySet()).toString())
                    .put("sel", i.initialSelStart + "," + i.initialSelEnd).put("locales", String.valueOf(i.hintLocales));
            now = o;
        } catch (Exception ignored) { }
        InputConnection c = getCurrentInputConnection();
        boolean asked = false;
        if (c != null) try {
            if (Build.VERSION.SDK_INT >= 33) asked = c.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE | InputConnection.CURSOR_UPDATE_MONITOR,
                    InputConnection.CURSOR_UPDATE_FILTER_EDITOR_BOUNDS | InputConnection.CURSOR_UPDATE_FILTER_INSERTION_MARKER | InputConnection.CURSOR_UPDATE_FILTER_CHARACTER_BOUNDS);
            if (!asked) asked = c.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE | InputConnection.CURSOR_UPDATE_MONITOR);
        } catch (Throwable ignored) { }
        final boolean a = asked;
        final long t = SystemClock.uptimeMillis();
        h.removeCallbacksAndMessages(null);
        Reader.ask(t, h, i.packageName);
        h.postDelayed(() -> { try { Log.i("PROBE", now.put("anchorAsked", a).put("anchor", anchor).toString()); } catch (Exception ignored) { } }, 900);
    }

    @Override public void onUpdateCursorAnchorInfo(CursorAnchorInfo c) {
        StringBuilder b = new StringBuilder();
        Matrix m = c.getMatrix();
        float[] p = {c.getInsertionMarkerHorizontal(), c.getInsertionMarkerTop()};
        boolean at = !Float.isNaN(p[0]);
        if (at) m.mapPoints(p);
        b.append("marker ").append(at ? Math.round(p[0]) + "," + Math.round(p[1]) : "-");
        if (Build.VERSION.SDK_INT >= 33 && c.getEditorBoundsInfo() != null && c.getEditorBoundsInfo().getEditorBounds() != null) {
            RectF r = new RectF(c.getEditorBoundsInfo().getEditorBounds());
            m.mapRect(r);
            b.append(" box ").append(Math.round(r.width())).append('x').append(Math.round(r.height())).append('@').append(Math.round(r.left)).append(',').append(Math.round(r.top));
        } else b.append(" box -");
        anchor = b.toString();
    }
}
