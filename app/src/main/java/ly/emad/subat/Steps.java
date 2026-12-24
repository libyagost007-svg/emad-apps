package ly.emad.subat;

/**
 * نصوص أزرار صفحة «معلومات التطبيق» التي يضغطها الموصّل، بالعربي والإنجليزي.
 * منطق خالص بلا أندرويد يُختبر على الحاسوب.
 */
final class Steps {
    private Steps() { }

    /** زر الإيقاف الإجباري (سامسونج: «فرض الإيقاف»). */
    static final String[] STOP = {"force stop", "فرض الايقاف", "فرض التوقف", "ايقاف اجباري", "ايقاف قسري",
            "ايقاف بالقوه", "توقف اجباري", "اجبار علي الايقاف", "اجبار الايقاف"};
    /** زر تأكيد نافذة الإيقاف. */
    static final String[] CONFIRM = {"ok", "موافق", "فرض الايقاف", "force stop", "ايقاف", "نعم"};
    /** زر تفعيل تطبيق معطّل (للمجمّدة من النسخ القديمة). */
    static final String[] ENABLE = {"enable", "تمكين", "تفعيل"};

    /** توحيد النص: حذف التشكيل والتطويل وعلامات الاتجاه، توحيد الألف والياء والهاء، أحرف صغيرة. */
    static String norm(CharSequence s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '\u064B' && c <= '\u065F') || c == '\u0670' || c == '\u0640'
                    || (c >= '\u200B' && c <= '\u200F') || (c >= '\u202A' && c <= '\u202E')) continue;
            if (c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ') c = 'ا';
            else if (c == 'ى') c = 'ي';
            else if (c == 'ة') c = 'ه';
            b.append(Character.toLowerCase(c));
        }
        return b.toString().replaceAll("[\\s\u00A0]+", " ").replaceAll("[?؟!.…:]+$", "").trim();
    }

    /** نص زر يطابق أحد المرشحين تمامًا (بعد التوحيد)، فلا تُضغط فقرة تحتوي الكلمة. */
    static boolean is(CharSequence text, String[] candidates) {
        String t = norm(text);
        if (t.isEmpty() || t.length() > 30) return false;
        for (String c : candidates) if (t.equals(norm(c))) return true;
        return false;
    }

    /** مثل is لكن يرفض العناوين والأسئلة («فرض الإيقاف؟») حتى لا يُضغط عنوان النافذة بدل زرها. */
    static boolean isButton(CharSequence text, String[] candidates) {
        if (text == null) return false;
        String raw = text.toString();
        if (raw.indexOf('?') >= 0 || raw.indexOf('؟') >= 0) return false;
        return is(text, candidates);
    }

    /** هل الصفحة لهذا التطبيق؟ (اسمه ظاهر فيها). */
    static boolean sameLabel(CharSequence text, String label) {
        String t = norm(text), l = norm(label);
        return !l.isEmpty() && t.equals(l);
    }
}
