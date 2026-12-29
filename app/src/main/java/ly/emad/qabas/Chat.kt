package ly.emad.qabas

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.UserHandle

/** Every copy of WhatsApp on this phone, and the ways to open the chat of a number in one of them. Nothing is sent: only the chat's page opens, on his press. */
object Chat {
    const val MAIN = "com.whatsapp"; const val WORK = "com.whatsapp.w4b"
    /** [user] and [door] are only set for a copy that the phone keeps in a profile of its own, like the double that Samsung makes. */
    class Copy(val pkg: String, val name: String, val note: String, val icon: Drawable?, val user: UserHandle? = null, val door: ComponentName? = null) { val twin get() = user != null }

    /** The whole number with its country, digits only: the way a chat is addressed. Null: no phone number. */
    fun digits(n: String): String? { val p = Kind.phone(Kind.west(n).filter { it in '0'..'9' || it == '+' }) ?: return null; return if (p.startsWith("+")) p.drop(1) else if (p.startsWith("0")) "218" + p.drop(1) else null }
    /** The way it is read: the country, then the rest in small groups. */
    fun show(d: String): String = if (d.startsWith("218") && d.length in 11..12) "+218 ${d.substring(3, 5)} ${d.substring(5, d.length - 4)} ${d.takeLast(4)}" else "+$d"
    /** A land line in Libya: most have no WhatsApp on them. */
    fun wired(d: String) = d.startsWith("218") && !d.startsWith("2189")

    private fun plain(d: String) = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$d"))
    private fun web(d: String) = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$d")).addCategory(Intent.CATEGORY_BROWSABLE)

    /** The copies that stand among the ordinary apps: the two known ones, and any other that opens such a chat and names itself so. */
    private fun here(c: Context): List<String> { val pm = c.packageManager; val more = runCatching { pm.queryIntentActivities(plain("0"), 0).map { it.activityInfo.packageName }.filter { "whatsapp" in it.lowercase() } }.getOrDefault(emptyList()); return (listOf(MAIN, WORK) + more).distinct().filter { p -> runCatching { pm.getApplicationInfo(p, 0).enabled }.getOrDefault(false) } }
    fun copies(c: Context): List<Copy> { val pm = c.packageManager; val o = ArrayList<Copy>(); val own = here(c)
        for (p in own) o += Copy(p, runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrDefault("واتساب"), if (p == WORK) "نسخة الأعمال" else if (p == MAIN) "النسخة الأصلية" else "نسخة أخرى", runCatching { pm.getApplicationIcon(p) }.getOrNull())
        val la = c.getSystemService(LauncherApps::class.java); val me = Process.myUserHandle()
        for (u in runCatching { la.profiles }.getOrDefault(emptyList())) if (u != me) for (p in (listOf(MAIN, WORK) + own).distinct()) runCatching { la.getActivityList(p, u).firstOrNull() }.getOrNull()?.let { a ->
            val job = Build.VERSION.SDK_INT >= 35 && runCatching { la.getLauncherUserInfo(u)?.userType == "android.os.usertype.profile.MANAGED" }.getOrDefault(false)
            o += Copy(p, a.label?.toString().orEmpty().ifEmpty { "واتساب" }, if (job) "نسخة ملف العمل" else if (p == WORK) "نسخة الأعمال المكررة" else "النسخة المكررة", runCatching { a.getBadgedIcon(0) }.getOrNull(), u, a.componentName) }
        return o }

    /** An ordinary copy: straight to the chat, and to that copy alone. */
    fun straight(k: Copy, d: String): Intent = plain(d).setPackage(k.pkg)
    /** The phone's own small list for one app and its double. Only where the phone itself says that it would offer both: otherwise it would open the first one without a word. */
    fun choice(c: Context, k: Copy, d: String): Intent? { if (deaf) return null; val i = web(d).setPackage(k.pkg); val l = runCatching { c.packageManager.queryIntentActivities(i, 0) }.getOrDefault(emptyList()); return if (l.size >= 2) Intent.createChooser(i, "اختر النسخة") else null }
    /** For the tests: a phone that doesn't speak of the double in its lists. */
    @JvmField @Volatile var deaf = false
    /** The phone's own list, for a double that it doesn't speak of. */
    fun any(d: String): Intent = Intent.createChooser(web(d), "اختر النسخة")
    /** The double itself, on its first page: the phone lets no app hand it a number there. */
    fun door(c: Context, k: Copy) = c.getSystemService(LauncherApps::class.java).startMainActivity(k.door, k.user, null, null)
}
