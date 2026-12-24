package ly.emad.laqta

import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.opengl.GLUtils
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import org.json.JSONArray
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Fx(val id: String, val ar: String, val kind: String, val frag: String)

/** Our own effects, filters and transitions; the shaders live in assets/fx.json. */
object FxBook {
    @Volatile private var all: List<Fx> = emptyList()
    fun load(c: Context): List<Fx> {
        if (all.isEmpty()) synchronized(this) {
            if (all.isEmpty()) { val a = JSONArray(c.assets.open("fx.json").use { it.readBytes().decodeToString() }); all = (0 until a.length()).map { val o = a.getJSONObject(it); Fx(o.getString("id"), o.getString("ar"), o.getString("kind"), o.getString("frag")) } }
        }
        return all
    }
    fun of(kind: String) = all.filter { it.kind == kind }
    fun get(kind: String, id: String?) = if (id == null) null else all.firstOrNull { it.kind == kind && it.id == id }
}

/** Light, contrast, colour and warmth, each -1..1. */
data class Adjust(val light: Float = 0f, val contrast: Float = 0f, val color: Float = 0f, val warm: Float = 0f) { val none get() = light == 0f && contrast == 0f && color == 0f && warm == 0f }

/** Everything one frame of one clip needs. */
class Shot(
    val sec: Float, val turn: Int = 0, val crop: Boolean = true, val filter: String? = null, val filterK: Float = 0f, val effect: String? = null, val effectK: Float = 0f, val beat: Float = 0f,
    val trans: List<Triple<String, Float, Int>> = emptyList(), val adjust: Adjust = Adjust(), val flip: Boolean = false
) { fun with(t: List<Triple<String, Float, Int>>, f: Boolean = flip) = Shot(sec, turn, crop, filter, filterK, effect, effectK, beat, t, adjust, f) }

/** Draws a clip: fit into the frame, then filter, effect and transition, through two spare textures. One GL context only. */
class Chain {
    private class Tex(val w: Int, val h: Int) {
        val id = GlUtil.createTexture(w, h, false); val fbo = GlUtil.createFboForTexture(id)
        fun free() { GlUtil.deleteFbo(fbo); GlUtil.deleteTexture(id) }
    }
    private val progs = HashMap<String, GlProgram>(); private val spare = arrayOfNulls<Tex>(2); private val small = arrayOfNulls<Tex>(2)

    private fun prog(key: String, frag: () -> String) = progs.getOrPut(key) {
        GlProgram(VERT, frag()).also { it.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE) }
    }
    private fun tex(a: Array<Tex?>, i: Int, w: Int, h: Int): Tex { val t = a[i]; if (t != null && t.w == w && t.h == h) return t; t?.free(); return Tex(w, h).also { a[i] = it } }
    private fun run(g: GlProgram, tex: Int, fbo: Int, w: Int, h: Int, set: (GlProgram) -> Unit) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo); GLES20.glViewport(0, 0, w, h); GLES20.glDisable(GLES20.GL_BLEND)
        g.use(); g.setSamplerTexIdUniform("T", tex, 0); g.setFloatsUniformIfPresent("R", floatArrayOf(w.toFloat(), h.toFloat())); set(g)
        g.bindAttributesAndUniforms(); GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4); GlUtil.checkGlError()
    }

    /** Draws into the framebuffer that is bound when it is called, and leaves that one bound. */
    fun draw(src: Int, sw: Int, sh: Int, w: Int, h: Int, s: Shot) {
        val b = IntArray(1); GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, b, 0); val out = b[0]
        val turned = s.turn % 180 != 0; val pw = (if (turned) sh else sw).toFloat(); val ph = (if (turned) sw else sh).toFloat()
        val fill = maxOf(w / pw, h / ph); val fit = minOf(w / pw, h / ph); val bars = !s.crop && fill / fit > 1.01f
        val z = if (s.crop) fill else fit
        val passes = ArrayList<(Int, Int) -> Unit>()
        var back = 0
        if (bars) { // the empty sides carry a soft, dim copy of the picture itself
            val bw = if (w <= h) 72 else 128; val bh = maxOf(1, bw * h / w); val a = tex(small, 0, bw, bh); val c = tex(small, 1, bw, bh)
            run(prog("fit") { FIT }, src, a.fbo, bw, bh) { fitArgs(it, s, w / (pw * fill), h / (ph * fill), 0f); it.setSamplerTexIdUniform("B", src, 1) }
            repeat(2) { run(prog("soft") { SOFT }, a.id, c.fbo, bw, bh) { it.setFloatsUniform("d", floatArrayOf(1.6f / bw, 0f)) }; run(prog("soft") { SOFT }, c.id, a.fbo, bw, bh) { it.setFloatsUniform("d", floatArrayOf(0f, 1.6f / bh)) } }
            back = a.id
        }
        passes += { t, f -> run(prog("fit") { FIT }, t, f, w, h) { g -> fitArgs(g, s, w / (pw * z), h / (ph * z), if (bars) 1f else 0f); g.setSamplerTexIdUniform("B", if (bars) back else t, 1) } }
        if (!s.adjust.none) passes += { t, f -> run(prog("adjust") { ADJUST }, t, f, w, h) { it.setFloatsUniform("a", floatArrayOf(s.adjust.light, s.adjust.contrast, s.adjust.color, s.adjust.warm)) } }
        fun fx(kind: String, id: String?, k: Float, p: Float = 0f, m: Int = 0) {
            val x = FxBook.get(kind, id) ?: return
            passes += { t, f -> run(prog(kind + x.id) { x.frag }, t, f, w, h) { g -> for ((n, v) in listOf("t" to s.sec, "k" to k, "b" to s.beat, "p" to p, "m" to m.toFloat())) g.setFloatsUniformIfPresent(n, floatArrayOf(v)) } }
        }
        fx("filter", s.filter, s.filterK); fx("effect", s.effect, s.effectK)
        for ((id, p, m) in s.trans) fx("transition", id, 1f, p, m)
        var cur = src
        passes.forEachIndexed { i, pass -> if (i == passes.lastIndex) pass(cur, out) else { val t = tex(spare, i % 2, w, h); pass(cur, t.fbo); cur = t.id } }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, out); GLES20.glViewport(0, 0, w, h)
    }
    /** Lays a see-through picture over what is already drawn in the bound framebuffer. */
    fun over(tex: Int, w: Int, h: Int) {
        val b = IntArray(1); GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, b, 0); GLES20.glViewport(0, 0, w, h); GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE)
        val g = prog("copy") { "$H void main(){ gl_FragColor=texture2D(T,v); }" }; g.use(); g.setSamplerTexIdUniform("T", tex, 0); g.setFloatsUniformIfPresent("R", floatArrayOf(w.toFloat(), h.toFloat())); g.bindAttributesAndUniforms(); GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4); GLES20.glDisable(GLES20.GL_BLEND); GlUtil.checkGlError()
    }
    private fun fitArgs(g: GlProgram, s: Shot, x: Float, y: Float, bars: Float) {
        g.setFloatsUniform("z", floatArrayOf(x, y)); g.setFloatsUniform("q", floatArrayOf(s.turn.mod(360) / 90f)); g.setFloatsUniform("f", floatArrayOf(if (s.flip) 1f else 0f)); g.setFloatsUniform("o", floatArrayOf(bars))
    }
    fun release() { for (p in progs.values) runCatching { p.delete() }; progs.clear(); for (a in listOf(spare, small)) for (i in a.indices) { a[i]?.let { runCatching { it.free() } }; a[i] = null } }

    companion object {
        const val VERT = "attribute vec4 aFramePosition; varying vec2 v; void main(){ v = aFramePosition.xy*0.5+0.5; gl_Position = aFramePosition; }"
        private const val H = "precision highp float; varying vec2 v; uniform sampler2D T; uniform vec2 R;"
        private const val FIT = "$H uniform sampler2D B; uniform vec2 z; uniform float q,f,o; void main(){ vec2 d=(v-.5)*z; vec2 e=abs(d); vec2 s=d; if(q>.5&&q<1.5) s=vec2(-d.y,d.x); else if(q>1.5&&q<2.5) s=-d; else if(q>2.5) s=vec2(d.y,-d.x); s+=.5; if(f>.5) s.y=1.-s.y;" +
            " vec4 c; if(o>.5&&(e.x>.5||e.y>.5)) c=vec4(texture2D(B,v).rgb*.55,1.); else c=vec4(texture2D(T,clamp(s,0.,1.)).rgb,1.); gl_FragColor=c; }"
        private const val SOFT = "$H uniform vec2 d; void main(){ vec3 c=texture2D(T,v).rgb*.227; c+=(texture2D(T,v+d).rgb+texture2D(T,v-d).rgb)*.195; c+=(texture2D(T,v+d*2.).rgb+texture2D(T,v-d*2.).rgb)*.121; c+=(texture2D(T,v+d*3.).rgb+texture2D(T,v-d*3.).rgb)*.0705; gl_FragColor=vec4(c,1.); }"
        private const val ADJUST = "$H uniform vec4 a; void main(){ vec3 c=texture2D(T,v).rgb; c=pow(max(c,0.),vec3(exp2(-a.x*.9))); c=(c-.5)*(1.+a.y*.6)+.5; float l=dot(c,vec3(.299,.587,.114)); c=mix(vec3(l),c,1.+a.z); c*=vec3(1.+.16*a.w,1.+.02*a.w,1.-.18*a.w); gl_FragColor=vec4(clamp(c,0.,1.),1.); }"
    }
}

/** The project as it is right now. Look changes reach running players through here, with no rebuild. */
class Live(@Volatile var tl: Timeline)

fun shotAt(tl: Timeline, s: Timeline.Slot, ms: Long, joins: Boolean = true): Shot {
    val c = s.clip; val tr = ArrayList<Triple<String, Float, Int>>()
    val top = s.i % 2 == 0; val next = if (joins) tl.slots.getOrNull(s.i + 1) else null
    if (joins && s.transMs > 0 && ms < s.start + s.transMs && c.trans != null) tr += Triple(c.trans, ((ms - s.start) / s.transMs.toFloat()).coerceIn(0f, 1f), if (top) 1 else 3)
    if (next != null && next.transMs > 0 && ms >= next.start && next.clip.trans != null) tr += Triple(next.clip.trans, ((ms - next.start) / next.transMs.toFloat()).coerceIn(0f, 1f), if (top) 2 else 0)
    val m = tl.p.music
    return Shot(ms / 1000f, c.turn, c.crop, c.filter, c.filterK, c.effect, c.effectK, Sums.beat(m?.beats ?: emptyList(), m?.durMs ?: 0, ms), tr)
}

/** The first moments of clips that open with a transition, ready before the preview reaches them. The preview then needs one decoder only. */
class Coming(private val ctx: Context) {
    class Reel(val step: Long, val pics: List<Bitmap>) { fun at(ms: Long): Bitmap? = pics.getOrNull((ms / step).toInt().coerceIn(0, maxOf(0, pics.size - 1))) }
    private val reels = java.util.concurrent.ConcurrentHashMap<String, Reel>(); private val busy = java.util.concurrent.ConcurrentHashMap.newKeySet<String>(); private val exec = java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun key(c: Clip, ms: Long) = "${c.uri}|${c.inMs}|${c.speed}|$ms"
    fun get(c: Clip, ms: Long): Reel? = reels[key(c, ms)]
    /** Looks a few seconds ahead of [pos]; what lies far behind is let go. */
    fun ready(tl: Timeline, pos: Long, then: () -> Unit) {
        val want = tl.slots.filter { it.transMs > 0 && it.start + it.transMs >= pos && it.start < pos + 12_000 }.take(3); if (reels.size > 4) { val keep = want.map { key(it.clip, it.transMs) }.toSet(); reels.keys.retainAll(keep) }
        for (s in want) { val k = key(s.clip, s.transMs); if (reels.containsKey(k) || !busy.add(k)) continue
            runCatching { exec.execute { try {
                val n = if (s.clip.photo) 1 else (s.transMs / 100).toInt().coerceIn(1, 12); val first = Media.frame(ctx, s.clip, s.clip.inMs, 640, true)
                if (first != null) { reels[k] = Reel(s.transMs, listOf(first)); then(); if (n > 1) reels[k] = Reel(100, listOf(first) + (1 until n).map { Media.frame(ctx, s.clip, s.clip.inMs + (it * 100 * s.clip.speed).toLong(), 640, true) ?: first }) }; then()
            } finally { busy.remove(k) } } } }
    }
    fun close() { exec.shutdownNow(); reels.clear() }
}

/** All of a clip's looks as one step in the video pipeline. With [coming] (the preview) it also draws the next clip over this one's end. */
class ClipLook(private val live: Live, private val clipId: String, private val w: Int, private val h: Int, private val coming: Coming? = null) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = object : BaseGlShaderProgram(useHdr, 1) {
        val chain = Chain(); var second: Chain? = null; var iw = 0; var ih = 0; var pic = 0; var held: Bitmap? = null; var side = 0; var sideFbo = 0
        override fun configure(a: Int, b: Int): Size { iw = a; ih = b; return Size(w, h) }
        override fun drawFrame(tex: Int, us: Long) {
            try { val tl = live.tl; val s = tl.slot(clipId); val ms = us / 1000; lastUs = us; frames++
                if (s == null) { chain.draw(tex, iw, ih, w, h, Shot(0f)); return }
                if (coming == null) { chain.draw(tex, iw, ih, w, h, shotAt(tl, s, ms)); return }
                val n = tl.slots.getOrNull(s.i + 1)?.takeIf { it.transMs > 0 && ms >= it.start }; val b = n?.let { coming.get(it.clip, it.transMs)?.at(ms - it.start) }; val me = shotAt(tl, s, ms, false)
                if (n == null || b == null) { chain.draw(tex, iw, ih, w, h, me); return }
                val p = ((ms - n.start) / n.transMs.toFloat()).coerceIn(0f, 1f); chain.draw(tex, iw, ih, w, h, me.with(listOf(Triple(n.clip.trans!!, p, 0))))
                val out = IntArray(1); GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, out, 0)
                if (held !== b) { if (pic != 0) GlUtil.deleteTexture(pic); pic = GlUtil.createTexture(b); held = b }; if (side == 0) { side = GlUtil.createTexture(w, h, false); sideFbo = GlUtil.createFboForTexture(side) }
                val c2 = second ?: Chain().also { second = it }; GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, sideFbo); c2.draw(pic, b.width, b.height, w, h, shotAt(tl, n, ms, false).with(listOf(Triple(n.clip.trans, p, 1)), true))
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, out[0]); c2.over(side, w, h)
            } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e, us) }
        }
        override fun release() { super.release(); chain.release(); second?.release(); runCatching { if (pic != 0) GlUtil.deleteTexture(pic); if (side != 0) { GlUtil.deleteFbo(sideFbo); GlUtil.deleteTexture(side) } } }
    }
    companion object { @Volatile var lastUs = 0L; @Volatile var frames = 0 }
}

/** Draws nothing at all: see-through from edge to edge. */
class ClearLook(private val w: Int, private val h: Int) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = object : BaseGlShaderProgram(useHdr, 1) {
        override fun configure(a: Int, b: Int) = Size(w, h)
        override fun drawFrame(tex: Int, us: Long) { GLES20.glClearColor(0f, 0f, 0f, 0f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT) }
    }
}

/** Lays the words over the finished picture. Its bitmap is redrawn only when a word or its movement changes. */
class WordsLook(private val live: Live, private val ctx: Context) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = object : BaseGlShaderProgram(useHdr, 1) {
        val copy = GlProgram(Chain.VERT, "precision highp float; varying vec2 v; uniform sampler2D T; uniform sampler2D W; uniform vec2 y; void main(){ vec4 c=texture2D(T,v); float q=(v.y-y.x)/(y.y-y.x); if(q>0.&&q<1.){ vec4 w=texture2D(W,vec2(v.x,1.-q)); c.rgb=w.rgb+c.rgb*(1.-w.a);} gl_FragColor=vec4(c.rgb,1.); }")
            .also { it.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE) }
        val pen = Words(ctx); var tex = 0; var bmp: Bitmap? = null; var shown = ""; var w = 0; var h = 0
        override fun configure(a: Int, b: Int): Size { w = a; h = b; return Size(a, b) }
        override fun drawFrame(t: Int, us: Long) {
            try {
                ExportService.breathe(); val tl = live.tl; val ms = us / 1000; val line = tl.line(ms); var top = 2f; var bottom = 3f
                if (line != null) {
                    val key = pen.key(line, tl.p.look, ms); val bh = pen.bandHeight(w, h)
                    val b = bmp?.takeIf { it.width == w && it.height == bh } ?: Bitmap.createBitmap(w, bh, Bitmap.Config.ARGB_8888).also { bmp?.recycle(); bmp = it; shown = ""; if (tex != 0) GlUtil.deleteTexture(tex); tex = 0 }
                    if (key != shown || tex == 0) {
                        b.eraseColor(0); pen.draw(android.graphics.Canvas(b), w, h, line, tl.p.look, ms)
                        if (tex == 0) tex = GlUtil.createTexture(b) else { GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex); GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, b) }
                        shown = key; uploads++
                    }
                    val c = pen.centre(tl.p.look, h); top = 1f - (c - bh / 2f) / h; bottom = 1f - (c + bh / 2f) / h
                }
                GLES20.glDisable(GLES20.GL_BLEND); copy.use(); copy.setSamplerTexIdUniform("T", t, 0); copy.setSamplerTexIdUniform("W", if (tex != 0) tex else t, 1); copy.setFloatsUniform("y", floatArrayOf(bottom, top))
                copy.bindAttributesAndUniforms(); GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4); GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e, us) }
        }
        override fun release() { super.release(); runCatching { copy.delete(); if (tex != 0) GlUtil.deleteTexture(tex) }; bmp?.recycle(); bmp = null }
    }
    companion object { @Volatile var uploads = 0 }
}

/** Draws looks onto still pictures, away from the screen. Use it from one thread at a time. */
class GlPic : AutoCloseable {
    private val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); private val ctx: android.opengl.EGLContext; private val surf: android.opengl.EGLSurface
    private val chain: Chain; private var tex = 0; private var held: Bitmap? = null; private var fbo = 0; private var outTex = 0; private var ow = 0; private var oh = 0
    init {
        val v = IntArray(2); EGL14.eglInitialize(dpy, v, 0, v, 1); val cfg = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        EGL14.eglChooseConfig(dpy, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE), 0, cfg, 0, 1, n, 0)
        ctx = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        surf = EGL14.eglCreatePbufferSurface(dpy, cfg[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        focus(); chain = Chain()
    }
    private fun focus() { check(EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) { "egl ${EGL14.eglGetError()}" } }
    fun draw(b: Bitmap, w: Int, h: Int, s: Shot): Bitmap {
        focus()
        if (held !== b) { if (tex != 0) GlUtil.deleteTexture(tex); tex = GlUtil.createTexture(b); held = b }
        if (ow != w || oh != h) { if (fbo != 0) { GlUtil.deleteFbo(fbo); GlUtil.deleteTexture(outTex) }; outTex = GlUtil.createTexture(w, h, false); fbo = GlUtil.createFboForTexture(outTex); ow = w; oh = h }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        // the picture comes in upside down and is read back upside down, so it is drawn the way it lies
        chain.draw(tex, b.width, b.height, w, h, Shot(s.sec, s.turn, s.crop, s.filter, s.filterK, s.effect, s.effectK, s.beat, s.trans, s.adjust, true))
        val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder()); GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf); GlUtil.checkGlError()
        val raw = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); raw.copyPixelsFromBuffer(buf)
        val m = android.graphics.Matrix().apply { postScale(1f, -1f) }
        return Bitmap.createBitmap(raw, 0, 0, w, h, m, false).also { if (it !== raw) raw.recycle() }
    }
    fun maxSize(): Int { focus(); val a = IntArray(1); GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, a, 0); return a[0] }
    override fun close() {
        runCatching { focus(); chain.release(); if (tex != 0) GlUtil.deleteTexture(tex); if (fbo != 0) { GlUtil.deleteFbo(fbo); GlUtil.deleteTexture(outTex) } }; held = null
        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglDestroySurface(dpy, surf); EGL14.eglDestroyContext(dpy, ctx)
    }
}
