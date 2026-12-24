package ly.emad.midad.app;

import java.util.LinkedHashMap;
import java.util.Map;

import ly.emad.midad.core.Prefs;

/** What «حفظ» and the page «الإعدادات المحفوظة» do, on top of a {@link Store} (the real settings file + profiles.json).
 *  His words: «ولما اصير تعديل آخر ويتم حقظ يسال قبل حفظ يحفظ علي نفس اعدادات او باسم اخر».
 *  - The first save ever writes straight to the profile in use («إعداداتي») — {@link #askBeforeSave()} is false.
 *  - Every later save asks: over the profile in use ({@link #saveOver}), as a new name ({@link #saveAsNew}), or drop the edits.
 *  - Switching applies all of a profile's settings to the real settings. Pure Java (unit-tested). */
public final class Saver {
    /** The real settings and profiles.json. */
    public interface Store {
        /** Present values of the known keys. */
        Map<String, Object> readPrefs();
        /** Replaces every known key: present in all → written, absent → removed. */
        void writePrefs(Map<String, Object> all);
        /** profiles.json text, or null. */
        String readProfiles();
        void writeProfiles(String json);
    }

    private final Store store;
    public final Draft draft;
    private Profiles profiles = new Profiles();

    public Saver(Store store, Draft draft) {
        this.store = store;
        this.draft = draft;
    }

    /** Reads the saved settings and profiles; makes sure the profile in use exists (a copy of the settings now). Drops edits. */
    public void load() {
        Map<String, Object> prefs = store.readPrefs();
        profiles = Profiles.parse(store.readProfiles());
        String name = nameOf(prefs);
        if (profiles.find(name) == null) {
            Profiles.Profile p = new Profiles.Profile(name);
            Profiles.fill(p, prefs);
            profiles.list.add(0, p);
            store.writeProfiles(profiles.toJson());
        }
        draft.reset(prefs);
    }

    private static String nameOf(Map<String, Object> prefs) {
        Object n = prefs == null ? null : prefs.get(Prefs.PROFILE);
        String s = n == null ? "" : String.valueOf(n).trim();
        return s.isEmpty() ? Keys.DEFAULT_PROFILE : s;
    }

    public Profiles profiles() { return profiles; }

    /** Name of the profile in use. */
    public String inUse() {
        Object n = draft.saved(Prefs.PROFILE);
        String s = n == null ? "" : String.valueOf(n).trim();
        return s.isEmpty() ? Keys.DEFAULT_PROFILE : s;
    }

    /** False only before the first save ever (that one goes straight to the profile in use). */
    public boolean askBeforeSave() { return profiles.savedOnce; }

    /** Saves the edits over the profile name (normally the one in use) and applies them. */
    public void saveOver(String name) {
        Map<String, Object> eff = draft.effective();
        eff.put(Prefs.PROFILE, name);
        Profiles.Profile p = profiles.find(name);
        if (p == null) { p = new Profiles.Profile(name); profiles.list.add(p); }
        Profiles.fill(p, eff);
        profiles.savedOnce = true;
        store.writePrefs(eff);
        store.writeProfiles(profiles.toJson());
        draft.reset(eff);
    }

    /** The first save, or «احفظ على «<in use>»». */
    public void saveInUse() { saveOver(inUse()); }

    /** Saves the edits as a new profile and makes it the one in use. Returns a name problem (nothing saved) or null. */
    public String saveAsNew(String name) {
        String err = profiles.nameError(name, null);
        if (err != null) return err;
        saveOver(name.trim());
        return null;
    }

    public void discard() { draft.discard(); }

    /** Applies all of a profile's settings to the real settings and makes it the one in use (edits are dropped). */
    public boolean switchTo(String name) {
        Profiles.Profile p = profiles.find(name);
        if (p == null) return false;
        Map<String, Object> all = new LinkedHashMap<>(p.values);
        all.put(Prefs.PROFILE, p.name);
        store.writePrefs(all);
        draft.reset(all);
        return true;
    }

    /** Returns a name problem or null. Renaming the profile in use renames the setting too. */
    public String rename(String from, String to) {
        Profiles.Profile p = profiles.find(from);
        if (p == null) return "الإعدادات غير موجودة";
        String n = to == null ? "" : to.trim();
        String err = profiles.nameError(n, from);
        if (err != null) return err;
        boolean current = from.equals(inUse());
        p.name = n;
        store.writeProfiles(profiles.toJson());
        if (current) {
            Map<String, Object> prefs = store.readPrefs();
            prefs.put(Prefs.PROFILE, n);
            store.writePrefs(prefs);
            draft.setBase(Prefs.PROFILE, n);
        }
        return null;
    }

    /** Deletes a profile; the one in use can't be deleted. Returns a problem or null. */
    public String delete(String name) {
        if (name == null || name.equals(inUse())) return "لا يمكنك حذف الإعدادات المستخدمة حاليًا";
        Profiles.Profile p = profiles.find(name);
        if (p == null) return "الإعدادات غير موجودة";
        profiles.list.remove(p);
        store.writeProfiles(profiles.toJson());
        return null;
    }
}
