package ly.emad.qabas

/** While the phone takes a split away it lays a plain sheet with the app's icon over the half that leaves, though it has already said that the half is gone. In a picture: a thin dark bar right across the middle, and on one side of it nothing but one colour. The middle columns hold the icon and the bar's handle, so they are left out. */
object Veil {
    /** [q]: the picture made [w] by [h], one shade of grey for each point. */
    fun on(q: IntArray, w: Int, h: Int): Boolean { val l = w * 6 / 100; val r = w * 94 / 100; val a = w * 34 / 100; val b = w * 66 / 100; val n = h * 15 / 1000; val side = h * 25 / 1000
        fun span(from: Int, to: Int): IntArray { var lo = 999; var hi = -1; for (y in from until to) for (x in l until r) if (x < a || x > b) { val v = q[y * w + x]; if (v < lo) lo = v; if (v > hi) hi = v }; return intArrayOf(lo, hi) }
        fun mean(y: Int): Int { var s = 0; var k = 0; for (x in l until r) if (x < a || x > b) { s += q[y * w + x]; k++ }; return s / k }
        fun plain(from: Int, to: Int) = span(from, to).let { it[1] - it[0] <= 8 }
        for (y in h * 30 / 100 until h * 70 / 100) { val e = span(y, y + 1); if (e[1] > 28 || e[1] - e[0] > 8) continue; val m = mean(y); if (mean(y - n) - m < 14 || mean(y + n) - m < 14) continue; if (plain(y + side, h * 94 / 100) || plain(h * 6 / 100, y - side)) return true }
        return false }
}
