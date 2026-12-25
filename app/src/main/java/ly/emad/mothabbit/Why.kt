package ly.emad.mothabbit

/** What the phone answered, in words he can act on. The phone's own line is always shown beside it. */
object Why {
    class Say(val head: String, val what: String, val fix: String)
    fun of(status: Int, message: String, other: String?): Say {
        val m = message.uppercase(); fun has(vararg w: String) = w.any { it in m }
        val by = if (other.isNullOrBlank()) "" else " ($other)"
        return when {
            has("UPDATE_INCOMPATIBLE", "SIGNATURES DO NOT MATCH", "INCONSISTENT_CERTIFICATES") -> Say("توقيع مختلف", "على الهاتف نسخة من هذا التطبيق بتوقيع آخر، وقد تكون في المجلد الآمن أو في التطبيقات المزدوجة.", "احذف النسخة القديمة من كل الأماكن، ثم أعد التثبيت.")
            has("VERSION_DOWNGRADE") -> Say("النسخة أقدم", "المثبَّت على الهاتف أحدث من هذا الملف.", "نزّل أحدث نسخة، أو احذف المثبَّت أولًا.")
            has("CONFLICTING_PROVIDER") -> Say("تعارض مع تطبيق آخر", "تطبيق آخر$by يستعمل الاسم الداخلي نفسه.", "أرسل التقرير لتغيير الاسم.")
            has("DUPLICATE_PERMISSION") -> Say("تعارض مع تطبيق آخر", "تطبيق آخر$by يعرّف الصلاحية نفسها.", "أرسل التقرير لتغيير الاسم.")
            has("INSUFFICIENT_STORAGE") || status == 6 -> Say("المساحة لا تكفي", "لا توجد مساحة فارغة تكفي للتثبيت.", "أفرغ مساحة، ثم أعد المحاولة.")
            has("NO_MATCHING_ABIS") -> Say("لا يناسب معالج الهاتف", "بُني الملف لمعالج آخر.", "أرسل التقرير لبناء نسخة مناسبة.")
            has("OLDER_SDK", "NEWER_SDK", "DEPRECATED_SDK") -> Say("إصدار أندرويد لا يناسب", "الملف لا يناسب إصدار أندرويد على هذا الهاتف.", "أرسل التقرير لبناء نسخة مناسبة.")
            has("VERIFICATION") -> Say("منعه فحص الحماية", "رفض فاحص التطبيقات في الهاتف هذا الملف$by، والأغلب أنه «Play للحماية».", "افتح متجر Play، ثم صورتك، ثم «Play للحماية»، واقرأ ما كتبه عن التطبيق.")
            has("RESTRICTED") || status == 2 -> Say("منعه إعداد في الهاتف", "إعداد أو تطبيق في الهاتف يمنع التثبيت$by.", "راجع «الحظر التلقائي» في إعدادات الأمان والخصوصية.")
            has("SESSION_INVALID", "ABANDONED") -> Say("انقطع التثبيت", "أُغلق طلب التثبيت قبل أن يكتمل.", "أعد المحاولة وأبقِ الشاشة مفتوحة.")
            has("NO_CERTIFICATES", "NOT_APK", "BAD_MANIFEST", "UNEXPECTED_EXCEPTION", "MALFORMED", "PARSE", "INVALID_APK") -> Say("الملف غير سليم", "لم يقبل الهاتف محتوى الملف، والأغلب أنه تلف أثناء التنزيل.", "احذف الملف ونزّله من جديد.")
            status == 3 -> Say("لم يكتمل التأكيد", "أُلغي التثبيت من شاشة التأكيد، أو أوقفه الهاتف.", "أعد المحاولة. إن لم تُلغه أنت، فأرسل التقرير.")
            status == 8 -> Say("انتهى الوقت", "لم يُجب الهاتف في الوقت المحدد.", "أعد المحاولة بعد إعادة تشغيل الهاتف.")
            else -> Say("رفضه الهاتف", "ردّ الهاتف مكتوب أدناه كما هو$by.", "أرسل التقرير.")
        }
    }
    fun name(s: Int) = when (s) { 0 -> "SUCCESS"; 1 -> "FAILURE"; 2 -> "BLOCKED"; 3 -> "ABORTED"; 4 -> "INVALID"; 5 -> "CONFLICT"; 6 -> "STORAGE"; 7 -> "INCOMPATIBLE"; 8 -> "TIMEOUT"; else -> "STATUS_$s" }
}
