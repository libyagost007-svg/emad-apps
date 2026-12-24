package ly.emad.matn

import androidx.test.ext.junit.runners.AndroidJUnit4
import ly.emad.matn.Kit.dev
import ly.emad.matn.Kit.log
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** الكتابة بلوحة المفاتيح مِداد نفسها، بضغط مفاتيحها على الشاشة. */
@RunWith(AndroidJUnit4::class)
class MidadTest {
    @get:org.junit.Rule val watch = Watch()
    @Test fun a_tapsBecomeLetters() {
        val pkg = Kit.sh("ime list -a -s").lines().firstOrNull { "midad" in it } ?: run { log("MIDAD is not installed"); fail("no keyboard"); return }
        Kit.sh("ime enable $pkg"); Kit.sh("ime set $pkg"); Thread.sleep(4000); Kit.clean(); Kit.start(); Kit.newDoc(); Thread.sleep(4000); val w = dev.displayWidth; val h = dev.displayHeight; Kit.shot("k_open")
        for (x in listOf(.75, .55, .35, .65, .45)) { dev.click((w * x).toInt(), (h * .77).toInt()); Thread.sleep(220) }; Thread.sleep(600); val typed = Kit.editor.text.orEmpty(); Kit.shot("k_typed"); log("MIDAD typed «$typed»"); assertTrue("typed «$typed»", typed.length >= 5); assertTrue(typed.any { it in '\u0600'..'\u06FF' })
        Kit.waitSaved(); assertEquals(typed, Kit.text(Kit.docs()[0].id))
    }
}
