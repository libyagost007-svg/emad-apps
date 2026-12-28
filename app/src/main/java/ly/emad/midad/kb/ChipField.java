package ly.emad.midad.kb;

import ly.emad.midad.keys.KeyRules;

/** 3.1.20 his video: a number copied in قَبَس was the newest thing in the clipboard, but Google's search field showed no pill,
 *  while other apps did. The pill followed the flag that keeps word suggestions away (search boxes, number and phone fields
 *  ask for that), as if every such field were a password. A field that wants no suggestions can still be pasted into: now the
 *  pill has its own rule, what the field is for. Pure Java, unit-tested. */
final class ChipField {
    private ChipField() { }

    /** True where the pill never shows: every type of password field, and a plain field that says it asks for a password. */
    static boolean secret(int type, CharSequence hint, CharSequence label, String name) {
        int cls = type & 0xf, var = type & 0xff0;
        if (cls == 0x1 && (var == 0x80 || var == 0x90 || var == 0xe0) || cls == 0x2 && var == 0x10) return true;
        return KeyRules.asksPass(hint, label, name);
    }

    /** Number, phone and date fields: they keep digits only, and take no pictures. */
    static boolean digitsOnly(int type) {
        int cls = type & 0xf;
        return cls == 0x2 || cls == 0x3 || cls == 0x4;
    }

    /** A copy with no digit in it can't go into such a field: nothing to offer there (it waits for a field that takes it). */
    static boolean takes(int type, String text) {
        if (!digitsOnly(type)) return true;
        if (text != null) for (int i = 0; i < text.length(); i++) if (Character.isDigit(text.charAt(i))) return true;
        return false;
    }

    /** What the tap types. A number field never holds a space, and some apps drop the whole paste for one: a number copied in
     *  groups («5550 1234») goes in without them. Anything else goes in as it was copied. */
    static String forField(int type, String text) {
        if (text == null || (type & 0xf) != 0x2) return text;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.getType(c) == Character.FORMAT) continue;
            if (!Character.isDigit(c)) return text;
            b.append(c);
        }
        return b.length() == 0 ? text : b.toString();
    }

    /** A short run of digits in a number field may be a code for one-digit boxes: the rest goes on to the next boxes. */
    static boolean maybeBoxes(int type, String text) {
        if (text == null || (type & 0xf) != 0x2 || text.length() < 4 || text.length() > 8) return false;
        for (int i = 0; i < text.length(); i++) if (!Character.isDigit(text.charAt(i))) return false;
        return true;
    }
}
