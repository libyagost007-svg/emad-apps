package ly.emad.khana

import java.io.File
import java.io.RandomAccessFile

/** يقرا اسم الخط ونوعه (Regular, Bold…) من جدول الأسماء داخل ملف ttf/otf/ttc. */
object FontName {
    fun read(f: File): Pair<String, String>? = runCatching {
        RandomAccessFile(f, "r").use { r ->
            fun u16(at: Long): Int { r.seek(at); return r.readUnsignedShort() }
            fun u32(at: Long): Long { r.seek(at); return r.readInt().toLong() and 0xFFFFFFFFL }
            var base = 0L
            if (u32(0) == 0x74746366L) base = u32(12) // ttcf: أول خط في المجموعة
            val n = u16(base + 4)
            var name = -1L
            for (i in 0 until n) { val rec = base + 12 + i * 16L; if (u32(rec) == 0x6E616D65L) { name = u32(rec + 8); break } }
            if (name < 0) return null
            val count = u16(name + 2); val strs = name + u16(name + 4)
            val got = HashMap<Int, String>(); val score = HashMap<Int, Int>()
            for (i in 0 until count) {
                val rec = name + 6 + i * 12L
                val plat = u16(rec); val enc = u16(rec + 2); val lang = u16(rec + 4); val id = u16(rec + 6); val len = u16(rec + 8); val off = u16(rec + 10)
                if (id !in setOf(1, 2, 16, 17) || len == 0 || len > 512) continue
                val sc = when { plat == 3 && lang == 0x409 -> 3; plat == 3 -> 2; plat == 1 && enc == 0 -> 1; else -> 0 }
                if (sc == 0 || (score[id] ?: -1) >= sc) continue
                val b = ByteArray(len); r.seek(strs + off); r.readFully(b)
                got[id] = if (plat == 3) String(b, Charsets.UTF_16BE) else String(b, Charsets.ISO_8859_1); score[id] = sc
            }
            val fam = (got[16] ?: got[1])?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            fam to ((got[17] ?: got[2])?.trim() ?: "")
        }
    }.getOrNull()
}
