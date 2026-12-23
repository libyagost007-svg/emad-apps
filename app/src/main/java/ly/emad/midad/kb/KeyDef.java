package ly.emad.midad.kb;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One key of a design. A key either types text (cmd null) or runs a command (cmd = one of {@link Cmd}).
 *  Every key can be edited in the key editor: label, output, width, height, text size, colours, long-press list, long-press command. */
public final class KeyDef {
    /** Stable id inside its design ("k" + counter); tests and the editor address keys by it. */
    public String id = "";
    /** Text typed by a tap ("" for a command key). */
    public String out = "";
    /** Command run by a tap (see {@link Cmd}), or null. */
    public String cmd;
    /** What the key shows; null = {@link #out}, or the command's icon. */
    public String label;
    /** Small symbol in the top corner (shown when symbol hints are on); also the first long-press choice. null = none. */
    public String hint;
    /** Long-press choices in order (the editor adds, removes and reorders them). */
    public final List<String> pops = new ArrayList<>();
    /** Command run by a long press instead of the choices (e.g. {@link Cmd#TEXT_MENU}), or null. */
    public String longCmd;
    /** Width in units; a full row of 10 letters is 10 units. */
    public float w = 1f;
    /** Height factor of the key (the row is as tall as its tallest key; 1 = normal). */
    public float h = 1f;
    /** Text size factor (1 = normal). */
    public float ts = 1f;
    /** Key colour and text colour as ARGB; 0 = the keyboard's own colours. */
    public int bg, fg;
    /** The corner symbol on this key: {@link #HINT_SETTING} (the setting «إظهار الرموز على الحروف»), always or never. */
    public int hintShow;
    public static final int HINT_SETTING = 0, HINT_ALWAYS = 1, HINT_NEVER = 2;

    public boolean isCmd() { return cmd != null && !cmd.isEmpty(); }

    public KeyDef copy() {
        KeyDef k = new KeyDef();
        k.id = id; k.out = out; k.cmd = cmd; k.label = label; k.hint = hint; k.pops.addAll(pops); k.longCmd = longCmd;
        k.w = w; k.h = h; k.ts = ts; k.bg = bg; k.fg = fg; k.hintShow = hintShow;
        return k;
    }

    /** Long-press choices as shown: the corner symbol first (when shown), then the list, without repeats. */
    public List<String> popChoices(boolean hintsOn) {
        List<String> l = new ArrayList<>();
        if (hintsOn && hint != null && !hint.isEmpty()) l.add(hint);
        for (String p : pops) if (p != null && !p.isEmpty() && !l.contains(p)) l.add(p);
        return l;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            if (out != null && !out.isEmpty()) o.put("o", out);
            if (cmd != null) o.put("c", cmd);
            if (label != null) o.put("l", label);
            if (hint != null) o.put("hi", hint);
            if (!pops.isEmpty()) o.put("p", new JSONArray(pops));
            if (longCmd != null) o.put("lc", longCmd);
            if (w != 1f) o.put("w", (double) w);
            if (h != 1f) o.put("h", (double) h);
            if (ts != 1f) o.put("ts", (double) ts);
            if (bg != 0) o.put("bg", bg);
            if (fg != 0) o.put("fg", fg);
            if (hintShow != 0) o.put("hs", hintShow);
        } catch (Exception ignored) { }
        return o;
    }

    public static KeyDef fromJson(JSONObject o) {
        KeyDef k = new KeyDef();
        if (o == null) return k;
        k.id = o.optString("id", "");
        k.out = o.optString("o", "");
        k.cmd = o.has("c") ? o.optString("c") : null;
        k.label = o.has("l") ? o.optString("l") : null;
        k.hint = o.has("hi") ? o.optString("hi") : null;
        JSONArray p = o.optJSONArray("p");
        if (p != null) for (int i = 0; i < p.length(); i++) k.pops.add(p.optString(i));
        k.longCmd = o.has("lc") ? o.optString("lc") : null;
        k.w = clamp((float) o.optDouble("w", 1), 0.3f, 10f);
        k.h = clamp((float) o.optDouble("h", 1), 0.5f, 3f);
        k.ts = clamp((float) o.optDouble("ts", 1), 0.4f, 3f);
        k.bg = o.optInt("bg", 0);
        k.fg = o.optInt("fg", 0);
        k.hintShow = Math.max(0, Math.min(2, o.optInt("hs", 0)));
        return k;
    }

    static float clamp(float v, float lo, float hi) { return Float.isNaN(v) ? 1f : Math.max(lo, Math.min(hi, v)); }
}
