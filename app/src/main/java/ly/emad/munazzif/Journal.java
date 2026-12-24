package ly.emad.munazzif;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * سجل آخر مرة، سطر سطر (يتكتب قبل وبعد كل اسم ويتثبت على الذاكرة).
 * منه نعرفوا نرجّعوا كل شي، ولو الجوال طفى في النص نعرفوا وين وقفنا.
 */
final class Journal {
    private Journal() { }

    static final class Op {
        final String kind;
        final JSONObject o = new JSONObject();
        Op(String kind) { this.kind = kind; }
        Op put(String k, Object v) { try { o.put(k, v); } catch (JSONException ignored) { } return this; }
        long l(String k) { return o.optLong(k, -1); }
        String s(String k) { return o.optString(k, ""); }
        boolean b(String k) { return o.optBoolean(k, false); }
    }

    static Op op(String kind) { return new Op(kind); }

    static final class Entry {
        long contactId;
        String name = "";
        final List<Op> undo = new ArrayList<>();
        final Set<Long> raws = new LinkedHashSet<>();
        final Map<Long, String> snap = new LinkedHashMap<>();
        int added, removed, created;

        JSONObject json() throws JSONException {
            JSONArray u = new JSONArray();
            for (Op o : undo) { JSONObject j = new JSONObject(o.o.toString()); j.put("k", o.kind); u.put(j); }
            JSONObject s = new JSONObject();
            for (Map.Entry<Long, String> e : snap.entrySet()) s.put(String.valueOf(e.getKey()), e.getValue());
            return new JSONObject().put("t", "done").put("cid", contactId).put("name", name).put("undo", u).put("snap", s);
        }

        static Entry from(JSONObject j) throws JSONException {
            Entry e = new Entry();
            e.contactId = j.getLong("cid");
            e.name = j.optString("name");
            JSONArray u = j.getJSONArray("undo");
            for (int i = 0; i < u.length(); i++) {
                JSONObject o = u.getJSONObject(i);
                Op op = new Op(o.getString("k"));
                for (Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); if (!"k".equals(k)) op.put(k, o.get(k)); }
                e.undo.add(op);
                if ("new".equals(op.kind)) e.created++;
                else if ("ins".equals(op.kind)) e.added++;
                else if ("del".equals(op.kind)) e.removed++;
            }
            JSONObject s = j.getJSONObject("snap");
            for (Iterator<String> it = s.keys(); it.hasNext(); ) { String k = it.next(); e.snap.put(Long.parseLong(k), s.getString(k)); e.raws.add(Long.parseLong(k)); }
            return e;
        }
    }

    /** آخر مرة. */
    static final class Run {
        JSONObject start;
        final List<Entry> done = new ArrayList<>();
        final Set<Long> pending = new LinkedHashSet<>();
        String state = "none"; // none, running, end, stopped, undone
        boolean interrupted() { return "running".equals(state) && !ApplyService.running; }
        boolean undoable() { return start != null && !"undone".equals(state) && !done.isEmpty(); }
        int changes() { int n = 0; for (Entry e : done) n += e.undo.size(); return n; }
    }

    static File file(Context c) { return new File(c.getFilesDir(), "journal.jsonl"); }

    static synchronized void write(Context c, JSONObject line, boolean fresh) throws IOException {
        try (FileOutputStream f = new FileOutputStream(file(c), !fresh)) {
            f.write((line.toString() + "\n").getBytes(StandardCharsets.UTF_8));
            f.getFD().sync();
        }
    }

    static void start(Context c, JSONObject meta) throws IOException, JSONException { write(c, meta.put("t", "start"), true); }
    static void pending(Context c, long cid) throws IOException, JSONException { write(c, new JSONObject().put("t", "pending").put("cid", cid), false); }
    static void done(Context c, Entry e) throws IOException, JSONException { write(c, e.json(), false); }
    static void mark(Context c, String t) throws IOException, JSONException { write(c, new JSONObject().put("t", t), false); }
    static void undone(Context c, long cid) throws IOException, JSONException { write(c, new JSONObject().put("t", "undone1").put("cid", cid), false); }

    static Run load(Context c) {
        Run r = new Run();
        File f = file(c);
        if (!f.exists()) return r;
        Map<Long, Entry> done = new LinkedHashMap<>();
        Set<Long> undoneOne = new java.util.HashSet<>();
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                JSONObject j;
                try { j = new JSONObject(line); } catch (JSONException bad) { continue; } // سطر ناقص لو طفى في النص
                switch (j.optString("t")) {
                    case "start": r.start = j; r.state = "running"; break;
                    case "pending": r.pending.add(j.optLong("cid")); break;
                    case "done":
                        try { Entry e = Entry.from(j); done.put(e.contactId, e); r.pending.remove(e.contactId); } catch (JSONException ignored) { }
                        break;
                    case "undone1": undoneOne.add(j.optLong("cid")); break;
                    case "resume": r.state = "running"; break;
                    case "end": case "stopped": case "undone": r.state = j.optString("t"); break;
                    default:
                }
            }
        } catch (IOException ignored) { }
        for (Entry e : done.values()) if (!undoneOne.contains(e.contactId)) r.done.add(e);
        return r;
    }

    static Map<String, Object> nothing() { return new HashMap<>(); }
}
