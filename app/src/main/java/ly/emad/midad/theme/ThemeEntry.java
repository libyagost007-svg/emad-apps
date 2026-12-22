package ly.emad.midad.theme;

import java.util.Collections;
import java.util.List;

/** A theme in the gallery: id (the value of setting {@code theme}), Arabic name, main category and every category it fits. */
public final class ThemeEntry {
    public final String id, name, category;
    /** True for themes that change with the phone's day/night (the preview card shows both halves). */
    public final boolean auto;
    /** Every category this theme belongs to (its main category first); values from {@link ThemeBook#CATEGORIES}. */
    public final List<String> tags;

    ThemeEntry(String id, String name, String category, boolean auto, List<String> tags) {
        this.id = id; this.name = name; this.category = category; this.auto = auto; this.tags = Collections.unmodifiableList(tags);
    }

    @Override public String toString() { return id + " " + name + " [" + category + "]"; }
}
