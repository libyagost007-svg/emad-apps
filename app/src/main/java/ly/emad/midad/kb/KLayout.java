package ly.emad.midad.kb;

import java.util.ArrayList;
import java.util.List;

/** A built keyboard page: rows of keys with row weights. Owner: kb. */
public final class KLayout {
    public static final class Row {
        public final float weight;
        public final List<Key> keys = new ArrayList<>();
        public boolean numberRow;
        Row(float weight) { this.weight = weight; }
        public float units() { float u = 0; for (Key k : keys) u += k.w; return u; }
        Row add(Key... ks) { for (Key k : ks) keys.add(k); return this; }
    }

    public final List<Row> rows = new ArrayList<>();
    public int page;
    public String lang;
    public boolean latin;
    /** Total units of the widest row. */
    public float units() { float m = 0; for (Row r : rows) m = Math.max(m, r.units()); return m; }
    public float weightSum() { float s = 0; for (Row r : rows) s += r.weight; return s; }
    Row row(float weight) { Row r = new Row(weight); rows.add(r); return r; }
}
