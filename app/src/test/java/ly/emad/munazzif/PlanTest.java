package ly.emad.munazzif;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class PlanTest {
    static long ids = 1000;

    /** جوال وهمي: يطبّق العمليات زي ما يطبقها التطبيق على قاعدة الأسماء. */
    static final class Book {
        final List<Model.Contact> cs = new ArrayList<>();
        Model.Contact add(String name, String acct, String... nums) {
            Model.Contact c = new Model.Contact(ids++, name);
            boolean sim = acct != null && acct.contains("sim");
            boolean ro = "com.whatsapp".equals(acct);
            Model.Raw r = new Model.Raw(ids++, acct, acct == null ? null : "me", !sim && !ro, sim);
            for (String n : nums) r.rows.add(new Model.Row(ids++, n, 2, null, false));
            c.raws.add(r); cs.add(c); return c;
        }
        Model.Contact byName(String n) { for (Model.Contact c : cs) if (c.name.equals(n)) return c; return null; }
        List<String> nums(String name) {
            List<String> l = new ArrayList<>();
            for (Model.Raw r : byName(name).raws) if (r.writable || r.sim) for (Model.Row row : r.rows) l.add(row.number);
            return l;
        }
        Model.Raw raw(long id) { for (Model.Contact c : cs) for (Model.Raw r : c.raws) if (r.id == id) return r; return null; }
        void apply(Plan.Result res) {
            List<Plan.Change> all = new ArrayList<>(res.pairs); all.addAll(res.splits); all.addAll(res.decide);
            for (Plan.Change ch : all) if (ch.selected) for (Plan.Op o : ch.ops) {
                if (o instanceof Plan.Update) { Plan.Update u = (Plan.Update) o; for (Model.Row row : raw(u.rawId).rows) if (row.id == u.dataId) row.number = u.to; }
                else if (o instanceof Plan.Delete) { Plan.Delete d = (Plan.Delete) o; raw(d.rawId).rows.removeIf(x -> x.id == d.row.id); }
                else if (o instanceof Plan.Insert) { Plan.Insert i = (Plan.Insert) o; raw(i.rawId).rows.add(new Model.Row(ids++, i.number, i.type, i.label, false)); }
                else if (o instanceof Plan.SetName) { ch.contact.name = ((Plan.SetName) o).name; }
                else if (o instanceof Plan.NewContact) {
                    Plan.NewContact n = (Plan.NewContact) o;
                    Model.Contact c = new Model.Contact(ids++, n.name);
                    Model.Raw r = new Model.Raw(ids++, n.accountType, n.accountName, true, false);
                    for (String s : n.numbers) r.rows.add(new Model.Row(ids++, s, n.type, n.label, false));
                    c.raws.add(r); cs.add(c);
                }
            }
        }
    }

    static Plan.Result plan(Book b) { return Plan.build(b.cs, new Plan.Settings(), null); }

    @Test public void completesPairInSameContact() {
        Book b = new Book();
        b.add("أحمد", "com.google", "0912345678");
        b.add("سالم", "com.google", "+218925550123");
        b.add("علي", null, "00218 94 555 7788");
        b.add("مكتب", null, "061 222 3344");
        Plan.Result r = plan(b);
        assertEquals(4, r.pairs.size());
        b.apply(r);
        assertEquals(Arrays.asList("0912345678", "+218912345678"), b.nums("أحمد"));
        assertEquals(Arrays.asList("+218925550123", "0925550123"), b.nums("سالم"));
        assertEquals(Arrays.asList("+218945557788", "0945557788"), b.nums("علي"));
        assertEquals(Arrays.asList("0612223344", "+218612223344"), b.nums("مكتب"));
        assertEquals(0, plan(b).pairs.size() + plan(b).splits.size());
    }

    @Test public void sameNumberTwoFormsIsOneNumber() {
        Book b = new Book();
        b.add("خالد", "com.google", "0913765064", "+218913765064");
        Plan.Result r = plan(b);
        assertEquals(0, r.pairs.size() + r.splits.size() + r.decide.size());
        assertEquals(1, r.untouched);
    }

    @Test public void duplicatesRemoved() {
        Book b = new Book();
        b.add("خالد", "com.google", "0913765064", "091 376 5064", "0913765064", "+218913765064", "00218913765064");
        b.apply(plan(b));
        List<String> n = b.nums("خالد");
        assertEquals(2, n.size());
        assertTrue(n.contains("0913765064") && n.contains("+218913765064"));
    }

    @Test public void splitTwoAndThree() {
        Book b = new Book();
        b.add("محمد", "com.google", "0913334455", "+218913334455", "0927778899", "00201001234567");
        b.add("رمضان", null, "0921112233", "0931112233");
        Plan.Result r = plan(b);
        assertEquals(2, r.splits.size());
        assertEquals(3, r.newContacts());
        b.apply(r);
        assertEquals(Arrays.asList("0913334455", "+218913334455"), b.nums("محمد"));
        assertEquals(Arrays.asList("0927778899", "+218927778899"), b.nums("محمد 2"));
        assertEquals(Arrays.asList("+201001234567"), b.nums("محمد 3"));
        assertEquals("com.google", b.byName("محمد 2").raws.get(0).accountType);
        assertEquals(Arrays.asList("0921112233", "+218921112233"), b.nums("رمضان"));
        assertEquals(Arrays.asList("0931112233", "+218931112233"), b.nums("رمضان 2"));
        Plan.Result again = plan(b);
        assertEquals(0, again.pairs.size() + again.splits.size() + again.decide.size());
    }

    @Test public void fourNumbersMakeFourContacts() {
        Book b = new Book();
        b.add("المصرف", null, "0911111111", "0922222222", "0933333333", "0944444444");
        b.apply(plan(b));
        for (String n : new String[]{"المصرف", "المصرف 2", "المصرف 3", "المصرف 4"}) assertEquals(n, 2, b.nums(n).size());
    }

    @Test public void takenNameSkipsToNextNumber() {
        Book b = new Book();
        b.add("أحمد", null, "0911111111", "0922222222");
        b.add("أحمد 2", null, "0955555555");
        b.apply(plan(b));
        assertEquals(Arrays.asList("0922222222", "+218922222222"), b.nums("أحمد 3"));
        assertEquals(Arrays.asList("0955555555", "+218955555555"), b.nums("أحمد 2"));
    }

    @Test public void superPrimaryStaysWithOriginal() {
        Book b = new Book();
        Model.Contact c = b.add("هند", null, "0911111111", "0922222222");
        c.raws.get(0).rows.get(1).superPrimary = true;
        b.apply(plan(b));
        assertEquals(Arrays.asList("0922222222", "+218922222222"), b.nums("هند"));
        assertEquals(Arrays.asList("0911111111", "+218911111111"), b.nums("هند 2"));
    }

    @Test public void foreignOptionAndLandOption() {
        Book b = new Book();
        b.add("سامي", null, "0911111111", "+201001234567");
        Plan.Settings st = new Plan.Settings(); st.foreignCounts = false; st.landPairs = false;
        Plan.Result r = Plan.build(b.cs, st, null);
        assertEquals(0, r.splits.size());
        assertEquals(1, r.pairs.size());
        Book l = new Book();
        l.add("مكتب", null, "061 2223344");
        Plan.Result rl = Plan.build(l.cs, st, null);
        assertEquals(1, rl.pairs.size()); // تتصلح المسافات بس
        l.apply(rl);
        assertEquals(Arrays.asList("0612223344"), l.nums("مكتب"));
    }

    @Test public void shortCodesStayOnOriginal() {
        Book b = new Book();
        b.add("ليبيانا", null, "1415", "*123#", "0921234567");
        b.apply(plan(b));
        assertEquals(Arrays.asList("1415", "*123#", "0921234567", "+218921234567"), b.nums("ليبيانا"));
        assertTrue(b.byName("ليبيانا 2") == null);
    }

    @Test public void decisionsDefaultUntouched() {
        Book b = new Book();
        b.add("حسن", "vnd.sec.contact.sim", "0915556677");
        b.add("بلال", null, "091234567", "0922222222");
        b.add("", null, "0922223344", "0933334455");
        b.add("عبدالله", null, "0948889900", "0911119999");
        b.add("عبدالله بنقازي", null, "0948889900");
        Plan.Result r = plan(b);
        assertEquals(4, r.decide.size());
        for (Plan.Change c : r.decide) { assertFalse(c.selected); assertTrue(c.ops.isEmpty()); }
        assertEquals(1, r.pairs.size()); // عبدالله بنقازي: رقم واحد، يكمل صيغته عادي
        b.apply(r);
        assertEquals(Arrays.asList("091234567", "0922222222"), b.nums("بلال"));
        assertEquals(Arrays.asList("0915556677"), b.nums("حسن"));
    }

    @Test public void decisionsWhenChosen() {
        Book b = new Book();
        Model.Contact sim = b.add("حسن", "vnd.sec.contact.sim", "0915556677");
        Model.Contact nn = b.add("", null, "0922223344", "0933334455");
        Model.Contact ab = b.add("عبدالله", null, "0948889900", "0911119999");
        b.add("عبدالله بنقازي", null, "0948889900");
        Plan.Decisions d = new Plan.Decisions();
        d.copySim.add(sim.id); d.names.put(nn.id, "فرج"); d.processAnyway.add(ab.id);
        Plan.Result r = Plan.build(b.cs, new Plan.Settings(), d);
        for (Plan.Change c : r.decide) assertTrue(c.selected);
        b.apply(r);
        assertEquals(Arrays.asList("0922223344", "+218922223344"), b.nums("فرج"));
        assertEquals(Arrays.asList("0933334455", "+218933334455"), b.nums("فرج 2"));
        assertEquals(Arrays.asList("0911119999", "+218911119999"), b.nums("عبدالله 2"));
        Model.Contact copy = null;
        for (Model.Contact c : b.cs) if (c.name.equals("حسن") && c.raws.get(0).writable) copy = c;
        assertTrue(copy != null);
    }

    @Test public void readOnlyAppsIgnored() {
        Book b = new Book();
        Model.Contact c = b.add("أنس", null, "0911111111");
        Model.Raw wa = new Model.Raw(ids++, "com.whatsapp", "WhatsApp", false, false);
        wa.rows.add(new Model.Row(ids++, "+218911111111", 2, null, false));
        wa.rows.add(new Model.Row(ids++, "+218922222222", 2, null, false));
        c.raws.add(wa);
        Plan.Result r = plan(b);
        assertEquals(0, r.splits.size());
        assertEquals(1, r.pairs.size());
        for (Plan.Op o : r.pairs.get(0).ops) {
            if (o instanceof Plan.Insert) assertEquals(c.raws.get(0).id, ((Plan.Insert) o).rawId);
        }
    }

    @Test public void linkedGoogleAndSamsungAlreadyComplete() {
        Book b = new Book();
        Model.Contact c = b.add("نوري", "com.google", "0911111111");
        Model.Raw sam = new Model.Raw(ids++, "com.osp.app.signin", "me", true, false);
        sam.rows.add(new Model.Row(ids++, "+218911111111", 2, null, false));
        c.raws.add(sam);
        Plan.Result r = plan(b);
        assertEquals(1, r.untouched);
    }

    @Test public void thousandsFast() {
        Book b = new Book();
        for (int i = 0; i < 3000; i++) b.add("اسم " + i, "com.google", String.format("091%07d", i), String.format("092%07d", i));
        long t = System.nanoTime();
        Plan.Result r = plan(b);
        long ms = (System.nanoTime() - t) / 1_000_000;
        assertEquals(3000, r.splits.size());
        assertTrue("خطة 3000 اسم خذت " + ms + "ms", ms < 2000);
        b.apply(r);
        Plan.Result again = plan(b);
        assertEquals(0, again.pairs.size() + again.splits.size());
    }

    // ---------- نسخة 1.1 ----------
    @Test public void missingDigitCompletedFromCorrectNumber() {
        Book b = new Book();
        b.add("عبدالرازق", null, "0918030874", "091803087");
        Plan.Result r = plan(b);
        assertEquals(0, r.splits.size()); assertEquals(0, r.decide.size()); assertEquals(1, r.pairs.size());
        assertEquals(1, r.pairs.get(0).notes.size());
        b.apply(r);
        assertEquals(Arrays.asList("0918030874", "+218918030874"), b.nums("عبدالرازق"));
    }

    @Test public void extraDigitFixedAndIntlMissingDigit() {
        Book b = new Book();
        b.add("سالم", null, "0925550123", "09255501233");
        b.add("فرج", null, "+218918030874", "+21891803087", "0918030874");
        b.add("نوري", null, "0918030874", "002189180308744");
        b.apply(plan(b));
        assertEquals(Arrays.asList("0925550123", "+218925550123"), b.nums("سالم"));
        assertEquals(2, b.nums("فرج").size());
        assertTrue(b.nums("فرج").contains("0918030874") && b.nums("فرج").contains("+218918030874"));
        assertEquals(Arrays.asList("0918030874", "+218918030874"), b.nums("نوري"));
        assertTrue(b.byName("سالم 2") == null && b.byName("فرج 2") == null);
    }

    @Test public void typoKeepsBothFormsWhenAlreadyComplete() {
        Book b = new Book();
        b.add("هاني", null, "0918030874", "+218918030874", "91803087");
        b.apply(plan(b));
        assertEquals(Arrays.asList("0918030874", "+218918030874"), b.nums("هاني"));
    }

    @Test public void typoMatchingTwoNumbersGoesToDecisions() {
        Book b = new Book();
        b.add("مريم", null, "0911234567", "0911234568", "091123456");
        Plan.Result r = plan(b);
        assertEquals(1, r.decide.size());
        assertEquals(Plan.Why.BAD_NUMBER, r.decide.get(0).why);
        b.apply(r);
        assertEquals(3, b.nums("مريم").size());
    }

    @Test public void typoWithNothingToMatchStays() {
        Book b = new Book();
        b.add("بلال", null, "091234567", "0922222222");
        Plan.Result r = plan(b);
        assertEquals(1, r.decide.size());
    }

    @Test public void sameLengthOneDigitDifferentIsTwoNumbers() {
        Book b = new Book();
        b.add("عبدالرازق قروض", null, "0918030874", "00218918030874", "0928030874");
        Plan.Result r = plan(b);
        assertEquals(1, r.splits.size());
        Plan.Change ch = r.splits.get(0);
        assertEquals(2, ch.distinct); assertEquals(1, ch.multiForm);
        b.apply(r);
        assertEquals(Arrays.asList("0918030874", "+218918030874"), b.nums("عبدالرازق قروض"));
        assertEquals(Arrays.asList("0928030874", "+218928030874"), b.nums("عبدالرازق قروض 2"));
    }

    @Test public void landlineMissingDigitMerged() {
        Book b = new Book();
        b.add("مكتب", null, "0612223344", "+21861222334");
        Plan.Result r = plan(b);
        assertEquals(0, r.splits.size());
        b.apply(r);
        assertEquals(Arrays.asList("0612223344", "+218612223344"), b.nums("مكتب"));
    }

    @Test public void foreignLocalNumbersLeftAlone() {
        Book b = new Book();
        b.add("عمر عمّان", null, "0791234567");
        b.add("حسام القاهرة", null, "01001234567");
        b.add("سامي", null, "0911111111", "0791234567");
        b.add("تونسي", null, "98123456");
        Plan.Result r = plan(b);
        assertEquals(0, r.decide.size());
        b.apply(r);
        assertEquals(Arrays.asList("0791234567"), b.nums("عمر عمّان"));
        assertEquals(Arrays.asList("01001234567"), b.nums("حسام القاهرة"));
        assertEquals(Arrays.asList("98123456"), b.nums("تونسي"));
        assertEquals(Arrays.asList("0911111111", "0791234567", "+218911111111"), b.nums("سامي"));
    }
}
