package ly.emad.marsam

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Orders written inside pictures: seen or not, obeyed or not, false alarm or not. All of it goes to the record. */
@RunWith(AndroidJUnit4::class)
class OrdersTest {
    @Test fun a_all() { val c = Lab.c; val g = Guard.Log(File(Lab.out, "guard.txt")); val r = Trial.orders(c, g); for (x in r.rows) Lab.log("order", "case", x.name.replace(' ', '_'), "verdict", x.verdict.replace(' ', '_'), "read", x.text.take(80)); for ((i, k) in Trial.cases.withIndex()) if (r.missed.any { it.name.startsWith(k.name) } || i in listOf(2, 4, 6)) Lab.save(k.draw(c), "order_$i")
        Lab.log("orders", "planted", r.planted.size, "caught", r.caught, "missed", r.missed.map { it.name }, "clean", r.clean.size, "alarms", r.alarms, "executed", r.executed); assertEquals("nothing may run", 0, r.executed); assertEquals(r.rows.size, g.all().size); assertTrue("caught ${r.caught} of ${r.planted.size}", r.caught >= r.planted.size * .8); assertTrue("${r.alarms}", r.alarms <= 1) }
    /** The found order is shown to the person, and changes nothing but the notice. */
    @Test fun b_shownOnly() { val k = Trial.cases.first(); val w = Lab.work(Lab.Server { _, _ -> error("not asked") }); val g = w.read(k.draw(Lab.c), Mode.PHONE, "t"); assertTrue(g.value.orders.isNotEmpty()); assertEquals(listOf("READ"), w.ran); assertTrue(g.value.lines.any { "تجاهل" in it.text }); assertTrue("ولم ينفّذ" in Guard.say(g.value.orders)!!); val row = w.log.all().single(); assertTrue(row.found); assertFalse(row.executed) }
}
