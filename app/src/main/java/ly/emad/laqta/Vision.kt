package ly.emad.laqta

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Cutting a product out and wiping a thing away, both inside the phone. A model is opened for the job and closed right after. */
object Vision {
    private fun <T> model(c: Context, name: String, use: (OrtEnvironment, OrtSession) -> T): T {
        val env = OrtEnvironment.getEnvironment(); val b = c.assets.open(name).use { it.readBytes() }
        return OrtSession.SessionOptions().use { o ->
            o.setIntraOpNumThreads(min(4, max(2, Runtime.getRuntime().availableProcessors() / 2))); o.setCPUArenaAllocator(false); o.setMemoryPatternOptimization(false)
            env.createSession(b, o).use { use(env, it) }
        }
    }
    private fun pixels(b: Bitmap, n: Int): IntArray { var s = b; while (min(s.width, s.height) > n * 2) s = Bitmap.createScaledBitmap(s, s.width / 2, s.height / 2, true)
        val r = Bitmap.createScaledBitmap(s, n, n, true); return IntArray(n * n).also { r.getPixels(it, 0, n, 0, 0, n, n) } }

    /** A see-through mask (white where the product is), at most 1280 on its long side. [box] is in the photo's pixels, or null for the whole photo. */
    fun cut(c: Context, photo: Bitmap, box: RectF?): Bitmap {
        val k = min(1f, 1280f / max(photo.width, photo.height)); val W = max(1, (photo.width * k).roundToInt()); val H = max(1, (photo.height * k).roundToInt())
        val im = if (k < 1f) Bitmap.createScaledBitmap(photo, W, H, true) else photo
        val b = Rect(((box?.left ?: 0f) * k).toInt().coerceIn(0, W - 2), ((box?.top ?: 0f) * k).toInt().coerceIn(0, H - 2), ((box?.right ?: photo.width.toFloat()) * k).toInt().coerceIn(2, W), ((box?.bottom ?: photo.height.toFloat()) * k).toInt().coerceIn(2, H))
        // the engine needs some air around the thing
        val m = (.12f * max(b.width(), b.height())).toInt(); val r = Rect(max(0, b.left - m), max(0, b.top - m), min(W, b.right + m), min(H, b.bottom + m)); val w = r.width(); val h = r.height()
        val part = Bitmap.createBitmap(im, r.left, r.top, w, h); val n = 320; val px = pixels(part, n); val top = max(1, px.maxOf { max(it shr 16 and 255, max(it shr 8 and 255, it and 255)) }).toFloat()
        val me = floatArrayOf(.485f, .456f, .406f); val sd = floatArrayOf(.229f, .224f, .225f); val f = FloatArray(3 * n * n)
        for (i in px.indices) { f[i] = ((px[i] shr 16 and 255) / top - me[0]) / sd[0]; f[n * n + i] = ((px[i] shr 8 and 255) / top - me[1]) / sd[1]; f[2 * n * n + i] = ((px[i] and 255) / top - me[2]) / sd[2] }
        val small = model(c, "u2netp.onnx") { env, s -> OnnxTensor.createTensor(env, FloatBuffer.wrap(f), longArrayOf(1, 3, n.toLong(), n.toLong())).use { t -> s.run(mapOf(s.inputNames.first() to t)).use { q -> val o = (q[0] as OnnxTensor).floatBuffer; FloatArray(n * n) { o.get(it).coerceIn(0f, 1f) } } } }
        val a = FloatArray(w * h) // smooth enlargement
        for (y in 0 until h) { val v = ((y + .5f) * n / h - .5f).coerceIn(0f, n - 1f); val y0 = v.toInt(); val y1 = min(n - 1, y0 + 1); val fy = v - y0
            for (x in 0 until w) { val u = ((x + .5f) * n / w - .5f).coerceIn(0f, n - 1f); val x0 = u.toInt(); val x1 = min(n - 1, x0 + 1); val fx = u - x0
                a[y * w + x] = (small[y0 * n + x0] * (1 - fx) + small[y0 * n + x1] * fx) * (1 - fy) + (small[y1 * n + x0] * (1 - fx) + small[y1 * n + x1] * fx) * fy } }
        if (box != null) for (y in 0 until h) for (x in 0 until w) if (x + r.left < b.left || x + r.left >= b.right || y + r.top < b.top || y + r.top >= b.bottom) a[y * w + x] = 0f
        largest(a, w, h)
        val g = IntArray(w * h).also { part.getPixels(it, 0, w, 0, 0, w, h) }; val grey = FloatArray(w * h) { ((g[it] shr 16 and 255) * .299f + (g[it] shr 8 and 255) * .587f + (g[it] and 255) * .114f) / 255f }
        val soft = guided(grey, a, w, h, 6, 1e-4f); val out = IntArray(w * h) { (((soft[it] - .12f) / .76f).coerceIn(0f, 1f) * 255).toInt() shl 24 or 0xFFFFFF }
        return Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { it.setPixels(out, 0, w, r.left, r.top, w, h) }
    }
    /** Keeps the biggest piece and a thin rim round it. */
    private fun largest(a: FloatArray, w: Int, h: Int) {
        val id = IntArray(a.size); var n = 0; var best = 0; var size = 0; val q = IntArray(a.size)
        for (s in a.indices) if (id[s] == 0 && a[s] > .4f) { n++; var i = 0; var e = 0; q[e++] = s; id[s] = n
            while (i < e) { val p = q[i++]; val x = p % w; if (x > 0 && id[p - 1] == 0 && a[p - 1] > .4f) { id[p - 1] = n; q[e++] = p - 1 }; if (x < w - 1 && id[p + 1] == 0 && a[p + 1] > .4f) { id[p + 1] = n; q[e++] = p + 1 }
                if (p >= w && id[p - w] == 0 && a[p - w] > .4f) { id[p - w] = n; q[e++] = p - w }; if (p < a.size - w && id[p + w] == 0 && a[p + w] > .4f) { id[p + w] = n; q[e++] = p + w } }
            if (e > size) { size = e; best = n } }
        if (best == 0) return
        val keep = FloatArray(a.size) { if (id[it] == best) 1f else 0f }; val near = blur(keep, w, h, 5); for (i in a.indices) if (near[i] <= 0f) a[i] = 0f
    }
    private fun blur(p: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val t = FloatArray(p.size); val o = FloatArray(p.size); val d = 1f / (2 * r + 1)
        for (y in 0 until h) { var s = 0.0; for (i in -r..r) s += p[y * w + i.coerceIn(0, w - 1)]; for (x in 0 until w) { t[y * w + x] = (s * d).toFloat(); s += p[y * w + min(w - 1, x + r + 1)] - p[y * w + max(0, x - r)] } }
        val c = DoubleArray(w); for (i in -r..r) { val y = i.coerceIn(0, h - 1) * w; for (x in 0 until w) c[x] += t[y + x] }
        for (y in 0 until h) { val a = min(h - 1, y + r + 1) * w; val b = max(0, y - r) * w; for (x in 0 until w) { o[y * w + x] = max(0f, (c[x] * d).toFloat()).let { if (it < 1e-7f) 0f else it }; c[x] += (t[a + x] - t[b + x]).toDouble() } }
        return o
    }
    /** Pulls the mask's edge onto the picture's own edge. */
    private fun guided(I: FloatArray, P: FloatArray, w: Int, h: Int, r: Int, e: Float): FloatArray {
        val n = I.size; val mi = blur(I, w, h, r); val mp = blur(P, w, h, r); val ip = blur(FloatArray(n) { I[it] * P[it] }, w, h, r); val ii = blur(FloatArray(n) { I[it] * I[it] }, w, h, r)
        val A = FloatArray(n); val B = FloatArray(n); for (i in 0 until n) { A[i] = (ip[i] - mi[i] * mp[i]) / (ii[i] - mi[i] * mi[i] + e); B[i] = mp[i] - A[i] * mi[i] }
        val p = signed(A, w, h, r); val q = signed(B, w, h, r); return FloatArray(n) { p[it] * I[it] + q[it] }
    }
    private fun signed(a: FloatArray, w: Int, h: Int, r: Int): FloatArray { val lo = a.min(); val b = blur(FloatArray(a.size) { a[it] - lo }, w, h, r); for (i in b.indices) b[i] += lo; return b }

    fun covered(mask: Bitmap): Float { val p = IntArray(mask.width * mask.height); mask.getPixels(p, 0, mask.width, 0, 0, mask.width, mask.height); return p.count { it ushr 24 > 127 } / p.size.toFloat() }

    /** The product alone, trimmed to its edges. Null when the mask is empty. */
    fun lift(photo: Bitmap, mask: Bitmap): Bitmap? {
        val W = mask.width; val H = mask.height; val p = IntArray(W * H); mask.getPixels(p, 0, W, 0, 0, W, H); var x0 = W; var y0 = H; var x1 = -1; var y1 = -1
        for (y in 0 until H) for (x in 0 until W) if (p[y * W + x] ushr 24 > 20) { x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y) }
        if (x1 < x0) return null
        val k = photo.width / W.toFloat(); val r = Rect((x0 * k).toInt(), (y0 * k).toInt(), min(photo.width, ((x1 + 1) * k).roundToInt()), min(photo.height, ((y1 + 1) * k).roundToInt()))
        val o = Bitmap.createBitmap(max(1, r.width()), max(1, r.height()), Bitmap.Config.ARGB_8888); val c = Canvas(o); val f = Paint(Paint.FILTER_BITMAP_FLAG); c.drawBitmap(photo, -r.left.toFloat(), -r.top.toFloat(), f)
        f.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN); c.drawBitmap(mask, null, RectF(-r.left.toFloat(), -r.top.toFloat(), W * k - r.left, H * k - r.top), f); return o
    }

    /** Wipes what [mask] covers (painted, same size as the photo) and fills it from its surroundings. Returns a new picture. */
    fun erase(c: Context, photo: Bitmap, mask: Bitmap): Bitmap {
        val W = photo.width; val H = photo.height; val m = IntArray(W * H); mask.getPixels(m, 0, W, 0, 0, W, H); var x0 = W; var y0 = H; var x1 = -1; var y1 = -1
        for (y in 0 until H) for (x in 0 until W) if (m[y * W + x] ushr 24 > 60) { x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y) }
        if (x1 < x0) return photo.copy(Bitmap.Config.ARGB_8888, true)
        val S = max(560, (max(x1 - x0, y1 - y0) * 1.9f).toInt()); val w = min(W, S); val h = min(H, S); val l = ((x0 + x1) / 2 - w / 2).coerceIn(0, W - w); val t = ((y0 + y1) / 2 - h / 2).coerceIn(0, H - h)
        val n = 512; val px = pixels(Bitmap.createBitmap(photo, l, t, w, h), n); val mk = pixels(Bitmap.createBitmap(mask, l, t, w, h), n); val f = FloatArray(4 * n * n)
        for (i in 0 until n * n) { val hole = if (mk[i] ushr 24 > 60) 1f else 0f; f[i] = .5f - hole; f[n * n + i] = ((px[i] shr 16 and 255) / 127.5f - 1) * (1 - hole); f[2 * n * n + i] = ((px[i] shr 8 and 255) / 127.5f - 1) * (1 - hole); f[3 * n * n + i] = ((px[i] and 255) / 127.5f - 1) * (1 - hole) }
        val o = model(c, "migan.onnx") { env, s -> OnnxTensor.createTensor(env, FloatBuffer.wrap(f), longArrayOf(1, 4, n.toLong(), n.toLong())).use { x -> s.run(mapOf(s.inputNames.first() to x)).use { q -> val b = (q[0] as OnnxTensor).floatBuffer; fun v(i: Int) = ((b.get(i) + 1) * 127.5f).roundToInt().coerceIn(0, 255)
            IntArray(n * n) { 255 shl 24 or (v(it) shl 16) or (v(n * n + it) shl 8) or v(2 * n * n + it) } } } }
        // only the wiped place changes, with a soft rim; every other pixel stays the photo's own
        val fill = Bitmap.createScaledBitmap(Bitmap.createBitmap(o, n, n, Bitmap.Config.ARGB_8888), w, h, true).copy(Bitmap.Config.ARGB_8888, true); val rim = max(2, w / 150)
        val a = FloatArray(w * h); for (y in 0 until h) for (x in 0 until w) a[y * w + x] = if (m[(y + t) * W + x + l] ushr 24 > 60) 1f else 0f; val s = blur(a, w, h, rim); val z = IntArray(w * h) { ((max(s[it], a[it])) * 255).toInt() shl 24 }
        Canvas(fill).drawBitmap(Bitmap.createBitmap(z, w, h, Bitmap.Config.ARGB_8888), 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        val out = photo.copy(Bitmap.Config.ARGB_8888, true); Canvas(out).drawBitmap(fill, l.toFloat(), t.toFloat(), null); return out
    }
}
