package ly.emad.khana

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.io.File

/** تحويل صور أو PDF إلى ملف Word يتعدّل ويطابق الأصل. */
object ToWord {
    enum class Stage { OPEN, READ, AI, WRITE }

    /** صفحات مش واضحة: نسألوا قبل ما تمشي لجيمناي. pages: أرقام الصفحات (من 1)، why: السبب بكلام قصير، sample: صورة أول صفحة منهم. */
    class Ask(val pages: List<Int>, val total: Int, val why: String, val sample: Bitmap)

    /**
     * النتيجة. unsure: كلمات متعلّمة بالأصفر، unread: كلمات ما انقرتش، aiPages: صفحات قراها جيمناي،
     * note: ملاحظة للمستخدم لو جيمناي ما خدمش (فصحى)، fonts: خطوط الأصل واللي حل مكانها، originals: صور صفحات الأصل بالترتيب.
     */
    class Done(val file: File, val pages: Int, val unsure: Int, val unread: Int, val aiPages: Int, val note: String?, val fonts: List<Pair<String, String>>, val originals: List<File>)

    /** غلط برسالة جاهزة للعرض. */
    sealed class Bad(why: String) : Exception(why) {
        object Broken : Bad("تعذّر فتح الملف، فقد يكون تالفًا")
        object NoText : Bad("لا يوجد في الصورة نص واضح يمكن تحويله")
        object TooBig : Bad("الملف كبير جدًا")
        object Cancelled : Bad("أُلغي التحويل")
    }

    /**
     * password(wrong): يطلب كلمة سر PDF مقفول (wrong = الكلمة اللي قبلها غلط)، null = إلغاء. ما تنحفظش.
     * askAi: يرجّع true لو المستخدم وافق تمشي الصفحات هذي لجيمناي المرة هذي بس.
     * الإلغاء بإلغاء الكوروتين.
     */
    suspend fun convert(c: Context, uris: List<Uri>, kind: Kind, name: String, password: suspend (wrong: Boolean) -> String?,
                        askAi: suspend (Ask) -> Boolean, progress: (Stage, Int, Int) -> Unit = { _, _, _ -> }): Done = TODO()
}
