package ly.emad.munazzif;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * يحسب شن يتغير في كل اسم، من غير ما يلمس شي.
 * - كل رقم ليبي يكون بصيغتين في نفس الاسم: 09… و+218…
 * - الصيغة الدولية ديما بعلامة + (00 تولي +)
 * - الاسم اللي فيه أكثر من رقم: الرقم الأول يقعد بالاسم، والباقي كل واحد في اسم جديد «الاسم 2»، «الاسم 3»…
 */
public final class Plan {

    public static final class Settings {
        public boolean landPairs = true;      // الأرضي الليبي بصيغتين
        public boolean foreignCounts = true;  // الأجنبي يتحسب رقم في الفصل
        public boolean copyPhoto = true;      // الصورة تنسخ للمفصول
    }

    public enum Cat { NONE, PAIRS, SPLIT, DECIDE }
    public enum Why { NONE, SIM, OTHER_CONTACT, BAD_NUMBER, NO_NAME }

    /** عملية وحدة على قاعدة الأسماء. */
    public static abstract class Op { }
    public static final class Update extends Op {
        public final long rawId, dataId; public final String from, to;
        Update(long rawId, long dataId, String from, String to) { this.rawId = rawId; this.dataId = dataId; this.from = from; this.to = to; }
    }
    public static final class Delete extends Op {
        public final long rawId; public final Model.Row row;
        Delete(long rawId, Model.Row row) { this.rawId = rawId; this.row = row; }
    }
    public static final class Insert extends Op {
        public final long rawId; public final String number; public final int type; public final String label;
        Insert(long rawId, String number, int type, String label) { this.rawId = rawId; this.number = number; this.type = type; this.label = label; }
    }
    public static final class SetName extends Op {
        public final long rawId; public final String name;
        SetName(long rawId, String name) { this.rawId = rawId; this.name = name; }
    }
    public static final class NewContact extends Op {
        public final String accountType, accountName, name;
        public final List<String> numbers = new ArrayList<>();
        public int type; public String label;
        public long photoFromContact = -1;
        public final List<Long> keepApartFrom = new ArrayList<>();
        NewContact(String accountType, String accountName, String name) { this.accountType = accountType; this.accountName = accountName; this.name = name; }
    }

    public static final class Change {
        public final Model.Contact contact;
        public Cat cat = Cat.NONE;
        public Why why = Why.NONE;
        public String whyNote = "";
        public final List<Op> ops = new ArrayList<>();
        public final List<String> before = new ArrayList<>();
        /** بعد: الاسم الأصلي وأرقامه، وبعده كل اسم جديد. */
        public final List<String> afterOriginal = new ArrayList<>();
        public final List<NewContact> splits = new ArrayList<>();
        public boolean selected = true;
        /** كم رقم مختلف فعلاً، وكم واحد منهم مكتوب بأكثر من صيغة. */
        public int distinct, multiForm;
        /** ملاحظات تبان في المعاينة: رقم ناقص ولا زايد اتصلح من الرقم الصحيح. */
        public final List<String> notes = new ArrayList<>();
        Change(Model.Contact c) { contact = c; }
        public int newContacts() { int n = 0; for (Op o : ops) if (o instanceof NewContact) n++; return n; }
    }

    public static final class Result {
        public final List<Change> pairs = new ArrayList<>(), splits = new ArrayList<>(), decide = new ArrayList<>();
        public int untouched, total;
        public int newContacts() { int n = 0; for (Change c : splits) if (c.selected) n += c.newContacts(); for (Change c : decide) if (c.selected) n += c.newContacts(); return n; }
    }

    /** قرارات المستخدم على حالات «تحتاج قرارك»: رقم الاسم ← قرار. */
    public static final class Decisions {
        public final Set<Long> processAnyway = new HashSet<>();   // الرقم عند اسم ثاني: رتبه عادي
        public final Set<Long> copySim = new HashSet<>();         // الشريحة: انسخه للجوال
        public final Map<Long, String> names = new HashMap<>();   // بدون اسم: الاسم الجديد
    }

    static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }

    public static Result build(List<Model.Contact> book, Settings st, Decisions dec) {
        if (dec == null) dec = new Decisions();
        Result res = new Result();
        res.total = book.size();
        Set<String> taken = new HashSet<>();
        Map<String, Integer> keyOwners = new HashMap<>();
        for (Model.Contact c : book) {
            taken.add(norm(c.name));
            Set<String> mine = new HashSet<>();
            for (Model.Raw r : c.raws) if (r.writable || r.sim) for (Model.Row row : r.rows) {
                Phone p = Phone.parse(row.number);
                if (p.real()) mine.add(p.key);
            }
            for (String k : mine) keyOwners.merge(k, 1, Integer::sum);
        }
        for (Model.Contact c : book) {
            Change ch = plan(c, st, dec, taken, keyOwners);
            switch (ch.cat) {
                case PAIRS: res.pairs.add(ch); break;
                case SPLIT: res.splits.add(ch); break;
                case DECIDE: ch.selected = !ch.ops.isEmpty(); res.decide.add(ch); break;
                default: res.untouched++;
            }
        }
        return res;
    }

    private static final class Ref {
        final Model.Raw raw; final Model.Row row; final Phone p;
        Ref(Model.Raw raw, Model.Row row) { this.raw = raw; this.row = row; this.p = Phone.parse(row.number); }
    }

    static Change plan(Model.Contact c, Settings st, Decisions dec, Set<String> taken, Map<String, Integer> keyOwners) {
        Change ch = new Change(c);
        List<Ref> refs = new ArrayList<>();
        List<Ref> simRefs = new ArrayList<>();
        for (Model.Raw r : c.raws) for (Model.Row row : r.rows) {
            if (r.writable) refs.add(new Ref(r, row));
            else if (r.sim) simRefs.add(new Ref(r, row));
        }
        // الرقم الأساسي (لو محدد) يجي الأول
        for (int i = 0; i < refs.size(); i++) if (refs.get(i).row.superPrimary) { refs.add(0, refs.remove(i)); break; }
        for (Ref r : refs) ch.before.add(r.row.number);

        if (refs.isEmpty()) {
            if (!simRefs.isEmpty()) {
                Phone p = simRefs.get(0).p;
                if (!p.real()) return ch;
                ch.cat = Cat.DECIDE; ch.why = Why.SIM; ch.whyNote = "الشريحة تحفظ رقمًا واحدًا لكل اسم";
                for (Ref r : simRefs) ch.before.add(r.row.number);
                if (dec.copySim.contains(c.id)) {
                    NewContact nc = new NewContact(null, null, c.name);
                    for (String f : p.forms(st.landPairs)) nc.numbers.add(f);
                    nc.type = simRefs.get(0).row.type; nc.label = simRefs.get(0).row.label;
                    ch.ops.add(nc);
                    ch.afterOriginal.addAll(nc.numbers);
                }
            }
            return ch;
        }

        // نجمعوا الأرقام: نفس الرقم بأي صيغة = مجموعة وحدة
        LinkedHashMap<String, List<Ref>> groups = new LinkedHashMap<>();
        for (Ref r : refs) if (r.p.real()) groups.computeIfAbsent(r.p.key, k -> new ArrayList<>()).add(r);

        // أرضي مكتوب ناقص رقم (8 بدل 9) وجنبه نفس الرقم كامل: هو نفسه، يتكمل من الكامل
        for (String k : new ArrayList<>(groups.keySet())) {
            Phone p = groups.get(k).get(0).p;
            if (p.kind != Phone.Kind.LY_LAND || p.rest.length() != 8) continue;
            String match = null; int hits = 0;
            for (String k2 : groups.keySet()) {
                Phone q = groups.get(k2).get(0).p;
                if (!k2.equals(k) && q.libyan() && q.rest.length() == 9 && Phone.oneMissingOrExtra(p.rest, q.rest)) { match = k2; hits++; }
            }
            if (hits == 1) {
                for (Ref r : groups.remove(k)) { groups.get(match).add(r); ch.notes.add(r.row.number + " ينقصه رقم: يُكمَل من " + groups.get(match).get(0).p.national); }
            }
        }
        // رقم ناقص ولا زايد: لو يشبه رقم صحيح واحد في نفس الاسم، يتكمل منه. غير هكي يقعد زي ما هو
        for (Ref r : refs) if (r.p.kind == Phone.Kind.BAD || (r.p.kind == Phone.Kind.OTHER && r.p.rest != null)) {
            String match = null; int hits = 0;
            if (r.p.rest != null) for (String k : groups.keySet()) {
                Phone q = groups.get(k).get(0).p;
                if (q.libyan() && Phone.oneMissingOrExtra(r.p.rest, q.rest)) { match = k; hits++; }
            }
            if (hits == 1) {
                boolean shorter = r.p.rest.length() < groups.get(match).get(0).p.rest.length();
                groups.get(match).add(r);
                ch.notes.add(r.row.number + (shorter ? " ينقصه رقم: يُكمَل من " : " فيه رقم زائد: يُصحَّح من ") + groups.get(match).get(0).p.national);
                continue;
            }
            if (r.p.kind == Phone.Kind.OTHER) continue; // ما يشبه شي: يقعد زي ما هو
            ch.cat = Cat.DECIDE; ch.why = Why.BAD_NUMBER;
            ch.whyNote = hits > 1 ? "رقم ناقص أو زائد يشبه أكثر من رقم: " + r.row.number : "رقم ناقص أو خاطئ: " + r.row.number;
            ch.notes.clear();
            return ch;
        }
        ch.distinct = groups.size();
        for (List<Ref> g : groups.values()) if (g.size() > 1) ch.multiForm++;

        List<String> keep = new ArrayList<>(), split = new ArrayList<>();
        for (String k : groups.keySet()) {
            Phone p = groups.get(k).get(0).p;
            boolean counts = p.kind != Phone.Kind.FOREIGN || st.foreignCounts;
            boolean firstCounted = false;
            for (String kk : keep) { Phone pp = groups.get(kk).get(0).p; if (pp.kind != Phone.Kind.FOREIGN || st.foreignCounts) { firstCounted = true; break; } }
            if (!counts || !firstCounted) keep.add(k); else split.add(k);
        }

        String name = c.name == null ? "" : c.name.trim();
        if (!split.isEmpty()) {
            if (name.isEmpty()) {
                String given = dec.names.get(c.id);
                if (given == null || given.trim().isEmpty()) {
                    ch.cat = Cat.DECIDE; ch.why = Why.NO_NAME; ch.whyNote = "لا يوجد اسم لإضافة 2 إليه";
                    return ch;
                }
                name = given.trim();
                taken.add(norm(name));
                ch.ops.add(new SetName(refs.get(0).raw.id, name));
            }
            if (!dec.processAnyway.contains(c.id)) {
                for (String k : groups.keySet()) {
                    Integer owners = keyOwners.get(k);
                    if (owners != null && owners > 1) {
                        ch.cat = Cat.DECIDE; ch.why = Why.OTHER_CONTACT;
                        ch.whyNote = "الرقم نفسه محفوظ في اسم آخر";
                        ch.ops.clear();
                        return ch;
                    }
                }
            }
        }

        for (String k : keep) pairOps(groups.get(k), st, ch);
        for (String k : keep) {
            Phone p = groups.get(k).get(0).p;
            for (String f : p.forms(st.landPairs)) ch.afterOriginal.add(f);
        }
        java.util.Set<Ref> grouped = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (List<Ref> g : groups.values()) grouped.addAll(g);
        for (Ref r : refs) if (!grouped.contains(r)) ch.afterOriginal.add(r.row.number);

        int n = 2;
        for (String k : split) {
            List<Ref> g = groups.get(k);
            for (Ref r : g) ch.ops.add(new Delete(r.raw.id, r.row));
            String nn;
            while (taken.contains(norm(nn = name + " " + n))) n++;
            taken.add(norm(nn));
            n++;
            Ref first = g.get(0);
            NewContact nc = new NewContact(first.raw.accountType, first.raw.accountName, nn);
            for (String f : first.p.forms(st.landPairs)) nc.numbers.add(f);
            nc.type = first.row.type; nc.label = first.row.label;
            if (st.copyPhoto && c.hasPhoto) nc.photoFromContact = c.id;
            for (Model.Raw r : c.raws) nc.keepApartFrom.add(r.id);
            ch.ops.add(nc);
            ch.splits.add(nc);
        }
        if (!ch.splits.isEmpty()) ch.cat = Cat.SPLIT;
        else if (!ch.ops.isEmpty()) ch.cat = Cat.PAIRS;
        return ch;
    }

    /** نفس الرقم: نخلّوا الصيغ المطلوبة بالضبط، نصلحوا الشكل، نشيلوا المكرر في نفس السجل، ونزيدوا الناقص. */
    static void pairOps(List<Ref> g, Settings st, Change ch) {
        Phone p = g.get(0).p;
        String[] forms = p.forms(st.landPairs);
        Set<String> have = new HashSet<>();
        Map<Long, Set<String>> perRaw = new HashMap<>();
        // أول: الصفوف اللي هي أصلاً صح
        List<Ref> rest = new ArrayList<>();
        for (Ref r : g) {
            String num = r.row.number;
            boolean exact = false;
            for (String f : forms) if (f.equals(num)) exact = true;
            Set<String> inRaw = perRaw.computeIfAbsent(r.raw.id, x -> new HashSet<>());
            if (exact && !inRaw.contains(num)) { have.add(num); inRaw.add(num); }
            else rest.add(r);
        }
        for (Ref r : rest) {
            Set<String> inRaw = perRaw.computeIfAbsent(r.raw.id, x -> new HashSet<>());
            String target = null;
            boolean looksIntl = looksIntl(r.row.number);
            for (String f : forms) if (!have.contains(f) && (f.startsWith("+") == looksIntl)) { target = f; break; }
            if (target == null) for (String f : forms) if (!have.contains(f)) { target = f; break; }
            if (target != null) {
                ch.ops.add(new Update(r.raw.id, r.row.id, r.row.number, target));
                have.add(target); inRaw.add(target);
            } else {
                // مكرر: نشيلوه لو في نفس السجل صيغة صح، ولو في سجل ثاني نخلّوه (سامسونج يعرضه مرة وحدة)
                String exactForm = null;
                for (String f : forms) if (f.equals(r.row.number)) exactForm = f;
                if (exactForm == null || inRaw.contains(exactForm)) ch.ops.add(new Delete(r.raw.id, r.row));
            }
        }
        Ref first = g.get(0);
        for (String f : forms) if (!have.contains(f)) {
            ch.ops.add(new Insert(first.raw.id, f, first.row.type, first.row.label));
            have.add(f);
        }
    }

    static boolean looksIntl(String s) {
        String t = Phone.digitsAscii(s == null ? "" : s).replaceAll("[^0-9+]", "");
        return t.startsWith("+") || t.startsWith("00") || t.startsWith("218");
    }
}
