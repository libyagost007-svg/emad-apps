package ly.emad.munazzif;

import java.util.ArrayList;
import java.util.List;

/** صورة الأسماء زي ما قريناها من الجوال (من غير أندرويد، باش تتجرب على الحاسوب). */
public final class Model {
    private Model() { }

    public static final class Row {
        public long id;
        public String number;
        public int type;
        public String label;
        public boolean superPrimary;
        public Row(long id, String number, int type, String label, boolean superPrimary) {
            this.id = id; this.number = number; this.type = type; this.label = label; this.superPrimary = superPrimary;
        }
    }

    public static final class Raw {
        public long id;
        public String accountType, accountName;
        public boolean writable, sim;
        public int version;
        public final List<Row> rows = new ArrayList<>();
        public Raw(long id, String accountType, String accountName, boolean writable, boolean sim) {
            this.id = id; this.accountType = accountType; this.accountName = accountName; this.writable = writable; this.sim = sim;
        }
    }

    public static final class Contact {
        public long id;
        public String name;
        public String lookup;
        public boolean hasPhoto;
        public final List<Raw> raws = new ArrayList<>();
        public Contact(long id, String name) { this.id = id; this.name = name == null ? "" : name; }
    }
}
