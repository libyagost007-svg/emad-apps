package ly.emad.matn.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.util.Random

class FontsTest {
    private val root = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/res/font/amiri.ttf").exists() }
    private val files get() = (File(root, "app/src/main/res/font").listFiles()!! + File(root, "paper/src/main/assets/f").listFiles()!! + (File(root, "app/src/main/assets/fonts").listFiles() ?: emptyArray())).filter { it.extension == "ttf" }.sorted()
    private fun why(b: ByteArray) = try { FontProbe.read(ByteBuffer.wrap(b)); null } catch (e: FontProbe.Refused) { e.why }

    @Test fun every_font_in_the_app_passes_its_own_check() {
        assertTrue("${files.size}", files.size >= 52)
        for (f in files) { val i = FontProbe.read(ByteBuffer.wrap(f.readBytes())); assertTrue("${f.name} letters", i.arabic || i.latin); assertTrue("${f.name} name", i.name.isNotBlank()) }
        val a = FontProbe.read(ByteBuffer.wrap(File(root, "app/src/main/res/font/amiri.ttf").readBytes())); assertEquals("Amiri", a.name); assertTrue(a.arabic && a.latin && !a.bold)
        assertTrue(FontProbe.read(ByteBuffer.wrap(File(root, "app/src/main/res/font/amiri_b.ttf").readBytes())).bold)
    }
    @Test fun a_broken_or_foreign_file_is_refused_with_its_reason() {
        val ok = File(root, "app/src/main/res/font/almarai.ttf").readBytes()
        assertEquals(FontProbe.Bad.EMPTY, why(ByteArray(0))); assertEquals(FontProbe.Bad.TYPE, why("wOFF".toByteArray() + ByteArray(60))); assertEquals(FontProbe.Bad.TYPE, why("PK\u0003\u0004".toByteArray() + ByteArray(60))); assertEquals(FontProbe.Bad.TYPE, why(ByteArray(5) { 7 }))
        for (part in listOf(20, 200, ok.size / 3, ok.size / 2, ok.size - 400)) assertEquals("cut at $part", FontProbe.Bad.DAMAGED, why(ok.copyOf(part)))
        assertEquals("only its header is right", FontProbe.Bad.DAMAGED, why(ok.copyOf(300) + ByteArray(ok.size - 300)))
    }
    /** ملف عشوائي الخلل يُقبل أو يُرفض، ولا يسبب عطلًا آخر ولا انتظارًا. */
    @Test fun random_damage_never_escapes_the_check() {
        val ok = File(root, "app/src/main/res/font/almarai.ttf").readBytes(); val r = Random(5); var refused = 0
        repeat(3000) { val b = ok.clone(); repeat(1 + r.nextInt(6)) { b[if (r.nextBoolean()) r.nextInt(400) else r.nextInt(b.size)] = r.nextInt(256).toByte() }; if (why(b) != null) refused++ }
        assertTrue("$refused", refused > 500)
    }
    @Test fun letters_and_numbers_go_to_their_language() {
        fun cut(t: String) = buildList { Scripts.of(t).forEach(0, t.length) { a, b, l -> add((if (l) "L:" else "A:") + t.substring(a, b)) } }
        assertEquals(listOf("A:نسبة 87% في ", "L:report v2.1 ", "A:يوم 5"), cut("نسبة 87% في report v2.1 يوم 5")); assertEquals(listOf("L:12 Meeting, Sunday 2026."), cut("12 Meeting, Sunday 2026.")); assertEquals(listOf("A:٥ مَرّات، نعم؟"), cut("٥ مَرّات، نعم؟"))
        assertEquals(listOf("A:2026 / 12"), cut("2026 / 12")); assertEquals(emptyList<String>(), cut("")); assertEquals(listOf("L:Éq Ägjp ß"), cut("Éq Ägjp ß"))
    }
    @Test fun a_font_name_survives_saving_even_when_its_file_is_gone() {
        val own = Face.of("u-0a1b2c3d4e5f")!!; assertTrue(own.own); assertSame(own, Face.of("u-0a1b2c3d4e5f")); assertSame(Face.CAIRO, Face.of("cairo"))
        for (bad in listOf("", "A b", "x;y", "\"", "x".repeat(41), "خط")) assertNull(bad, Face.of(bad))
        val r = Runs.Builder().add(3, Fmt(face = own, latin = Face.of("tinos"))).add(4, Fmt.PLAIN).add(2, Fmt(bold = true, latin = Face.of("lato"))).add(1, Fmt(size = 20)).build(); assertEquals(r, Codec.runs(Codec.runs(r), 10))
        // ما كتبه الإصدار 0.3 يُقرأ كما هو، وما نكتبه بلا خط لاتيني هو نص 0.3 نفسه
        val old = "[[0,3,\"b\",\"red\",\"\",\"cairo\",22]]"; val x = Codec.runs(old, 5); assertEquals(Fmt(true, ink = Ink.RED, face = Face.CAIRO, size = 22), x.at(1)); assertNull(x.at(1).latin); assertEquals(old, Codec.runs(x))
        val t = Rich("abc نص", Runs.Builder().add(3, Fmt(latin = Face.of("tinos"), face = own)).add(3, Fmt.PLAIN).build(), listOf(ParaStyle.PLAIN)); val h = Html.write(t) { true }; assertEquals(t.runs, Html.read(h)!!.runs)
        assertFalse(Fmt(latin = Face.CAIRO).plain)
    }
}
