package ly.emad.matn

import android.graphics.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.str
import ly.emad.matn.ui.ThemeChoice
import org.junit.After
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** كل زر يتسع للإصبع، ولا شيء خارج الشاشة، ولا كلمة فوق كلمة. */
fun touchable(where: String) {
        val d = Kit.app.resources.displayMetrics.density; val w = Kit.dev.displayWidth; val h = Kit.dev.displayHeight; val bad = ArrayList<String>(); val list = Kit.dev.findObjects(By.pkg(Kit.app.packageName).clickable(true)).mapNotNull { o -> runCatching { Triple(o.visibleBounds, (o.contentDescription ?: o.text ?: o.findObjects(By.clazz("android.widget.TextView")).firstOrNull()?.text ?: "").take(20), o.className) }.getOrNull() }
        for ((b, n, _) in list) { if (b.isEmpty) continue; if ((b.height() < 47 * d || b.width() < 47 * d) && b.bottom < h * .97 && b.top > h * .05) bad += "«$n» ${(b.width() / d).toInt()}x${(b.height() / d).toInt()}"; if (b.left < 0 || b.right > w || b.bottom > h) bad += "«$n» outside $b" }
        // كلمتان لا تركب إحداهما على الأخرى
        val texts = Kit.dev.findObjects(By.pkg(Kit.app.packageName).clazz("android.widget.TextView")).mapNotNull { o -> runCatching { o.text to o.visibleBounds }.getOrNull() }.filter { !it.first.isNullOrBlank() && !it.second.isEmpty }
        for (i in texts.indices) for (j in 0 until i) { val r = Rect(texts[i].second); if (r.intersect(texts[j].second) && r.width() > 6 * d && r.height() > 6 * d && !texts[i].second.contains(texts[j].second) && !texts[j].second.contains(texts[i].second)) bad += "«${texts[i].first.take(18)}» over «${texts[j].first.take(18)}»" }
        Kit.log("LOOK $where: ${list.size} touchable, problems $bad"); assertTrue("$where: $bad", bad.isEmpty())
    }

/** الشكل: الوضعان واللغتان وتكبير الخط إلى الضعف والشاشة الصغيرة. لا زر أصغر من 48 ولا شيء خارج الشاشة. */
@RunWith(AndroidJUnit4::class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
class LookTest {
    @get:org.junit.Rule val watch = Watch()
    @After fun back() { Kit.sh("settings put system font_scale 1.0"); Kit.sh("wm size reset"); Kit.sh("wm density reset"); Thread.sleep(1500) }
    private fun tour(tag: String) {
        Kit.shot("l_${tag}_home"); touchable("$tag home"); Kit.tapDesc(str(R.string.more)); Kit.need(By.text(str(R.string.delete))); Thread.sleep(600); Kit.shot("l_${tag}_menu"); touchable("$tag menu"); Kit.back(); Kit.dev.findObjects(By.pkg(Kit.app.packageName).textContains("report")).firstOrNull(); Kit.tap(By.textStartsWith("تقرير")); Kit.editor; Thread.sleep(500); Kit.shot("l_${tag}_edit"); touchable("$tag editor"); Kit.openEditor(); Thread.sleep(900); Kit.shot("l_${tag}_keys"); touchable("$tag keyboard")
        for ((n, id) in listOf("font" to R.string.font, "para" to R.string.para)) { Kit.tapText(str(id)); Thread.sleep(900); Kit.shot("l_${tag}_$n"); touchable("$tag $n panel") }; Kit.openEditor(); Thread.sleep(700); val e = Kit.engine(); Kit.ui { e.select(0, 5) }; Thread.sleep(500); Kit.shot("l_${tag}_select"); touchable("$tag selection"); Kit.tapText(str(R.string.colour)); Thread.sleep(900); Kit.shot("l_${tag}_colour"); touchable("$tag colour panel"); Kit.back(); Kit.ui { e.select(0) }; Thread.sleep(400)
        Kit.tapText(str(R.string.find)); Thread.sleep(1200); Kit.shot("l_${tag}_find"); touchable("$tag find"); Kit.tapDesc(str(R.string.find_close)); Thread.sleep(900); Kit.editor; Kit.tapText(str(R.string.options)); Thread.sleep(900); Kit.shot("l_${tag}_options"); touchable("$tag options"); Kit.back(); Kit.leave()
        Kit.tapText(str(R.string.tab_trash)); Thread.sleep(400); Kit.shot("l_${tag}_trash"); touchable("$tag trash"); Kit.tapText(str(R.string.tab_settings)); Thread.sleep(400); Kit.shot("l_${tag}_settings"); touchable("$tag settings"); Kit.tapText(str(R.string.tab_docs))
    }
    private fun fill() { io { Kit.make("خطة الرحلة إلى جبل نفوسة", listOf("خطة", "اليوم الأول: الانطلاق صباحًا والتوقف في الطريق")); Kit.make("Meeting notes", listOf("Meeting", "Sara will send the updated table by Sunday")); Kit.make("تقرير المتابعة الشهري", Kit.paragraphs(12), favorite = true); Kit.repo.trash(Kit.make("مسودة قديمة", listOf("x"))) } }

    @Test fun a_arabicLight() { Kit.clean(); fill(); Kit.start(); tour("ar") }
    @Test fun b_arabicDark() { Kit.clean(theme = ThemeChoice.DARK); fill(); Kit.start(); tour("dark") }
    @Test fun c_english() { Kit.clean(Language.ENGLISH); fill(); Kit.start(); assertTrue(Kit.hasText("Documents")); tour("en") }
    @Test fun d_doubleText() { Kit.clean(); fill(); Kit.sh("settings put system font_scale 2.0"); Thread.sleep(1500); Kit.start(); tour("big") }
    @Test fun e_smallPhone() { Kit.clean(); fill(); Kit.sh("wm size 720x1280"); Kit.sh("wm density 320"); Thread.sleep(2500); Kit.start(); tour("small") }
    @Test fun f_contrast() {
        fun ratio(a: Color, b: Color): Float { val x = a.luminance() + .05f; val y = b.luminance() + .05f; return maxOf(x, y) / minOf(x, y) }
        val f = Class.forName("ly.emad.matn.ui.ThemeKt").declaredFields.filter { it.type.simpleName == "Tones" }.onEach { it.isAccessible = true }.map { it.get(null) as ly.emad.matn.ui.Tones }; assertEquals(2, f.size)
        for (t in f) for ((n, a, b) in listOf(Triple("ink", t.ink, t.back), Triple("ink on soft", t.ink, t.soft), Triple("mute", t.mute, t.surface), Triple("mute back", t.mute, t.back), Triple("primary", t.primary, t.surface), Triple("button", t.onPrimary, t.primary), Triple("error", t.error, t.surface), Triple("danger", t.onError, t.error), Triple("ok", t.ok, t.okSoft), Triple("bad", t.error, t.errorSoft), Triple("selected", t.ink, t.selection), Triple("mute soft", t.mute, t.soft))) assertTrue("$n dark=${t.dark} ${ratio(a, b)}", ratio(a, b) >= 4.5f)
    }
}
