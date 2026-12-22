package ly.emad.midad.smart;

/** A text box inside a smart panel (translate, AI request, passwords search) that wants the keyboard's typing.
 *  kb: when {@link #current()} is not null, send typed text / delete / enter here instead of the app field. */
public final class TypeSink {
    private TypeSink() { }
    public interface Target {
        void type(CharSequence s);
        void delete();
        /** Return true when handled (false = let the keyboard send Enter to the app). */
        boolean enter();
    }
    private static Target cur;
    public static Target current() { return cur; }
    public static void set(Target t) { cur = t; }
    public static void clear(Target t) { if (cur == t) cur = null; }
}
