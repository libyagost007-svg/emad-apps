package ly.emad.laqta

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.OverlaySettings
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SpeedParameters
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.DefaultGainProvider
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.Size
import androidx.media3.effect.DefaultVideoFrameProcessor
import androidx.media3.effect.SingleInputVideoGraph
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects

object Engine {
    const val FPS = 30
    /** Work in the picture's own colours, so the samples, the preview and the finished file look the same. */
    fun frames(): DefaultVideoFrameProcessor.Factory = DefaultVideoFrameProcessor.Factory.Builder().setSdrWorkingColorSpace(DefaultVideoFrameProcessor.WORKING_COLOR_SPACE_ORIGINAL).build()

    private fun speed(v: Float) = SpeedParameters(object : SpeedProvider {
        override fun getSpeed(timeUs: Long) = v
        override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
    }, true)

    private fun stereo(): AudioProcessor = ChannelMixingAudioProcessor().apply { for (n in 1..6) putChannelMixingMatrix(ChannelMixingMatrix.createForConstantPower(n, 2)) }
    private fun gain(level: Float, fades: List<Triple<Long, Long, Boolean>>): AudioProcessor {
        val g = DefaultGainProvider.Builder(level)
        for ((at, dur, up) in fades) g.addFadeAt(at, dur, if (up) DefaultGainProvider.FADE_IN_LINEAR else DefaultGainProvider.FADE_OUT_LINEAR)
        return GainProcessor(g.build())
    }

    private fun sound(c: Clip, fades: List<Triple<Long, Long, Boolean>>): List<AudioProcessor> = listOf(stereo(), SonicAudioProcessor().apply { setOutputSampleRateHz(48000) }, gain(c.volume.coerceIn(0f, 2f), fades))
    /** The first row lies on top, so where it is empty it must be see-through. The second lies underneath and starts empty, which only the library's own black gap can do. */
    private fun empty(ctx: Context, b: EditedMediaItemSequence.Builder, row: Int, us: Long, w: Int, h: Int) { if (row == 0) b.addItem(nothing(ctx, us / 1000, w, h)) else b.addGap(us / 1000 * 1000) }
    private fun nothing(ctx: Context, ms: Long, w: Int, h: Int): EditedMediaItem {
        val f = java.io.File(ctx.cacheDir, "clear.png"); if (f.length() == 0L) f.outputStream().use { android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        return EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(f)).setImageDurationMs(ms).setMimeType(MimeTypes.IMAGE_PNG).build()).setDurationUs(ms * 1000).setFrameRate(FPS).setEffects(Effects(emptyList(), listOf(ClearLook(w, h)))).build()
    }
    /** Sound crosses over with the picture. */
    private fun fades(s: Timeline.Slot, next: Timeline.Slot?): List<Triple<Long, Long, Boolean>> { val f = ArrayList<Triple<Long, Long, Boolean>>(); if (s.transMs > 0) f += Triple(0L, s.transMs * 1000, true); if (next != null && next.transMs > 0) f += Triple((s.clip.playMs - next.transMs) * 1000, next.transMs * 1000, false); return f }

    private fun item(live: Live, s: Timeline.Slot, w: Int, h: Int, next: Timeline.Slot?): EditedMediaItem {
        val c = s.clip; val m = MediaItem.Builder().setUri(Uri.parse(c.uri)); val look: List<Effect> = listOf(ClipLook(live, c.id, w, h))
        if (c.photo) {
            m.setImageDurationMs(c.playMs).setMimeType(MimeTypes.IMAGE_JPEG)
            return EditedMediaItem.Builder(m.build()).setDurationUs(c.playMs * 1000).setFrameRate(FPS).setEffects(Effects(emptyList(), look)).build()
        }
        m.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.inMs).setEndPositionMs(c.outMs).build())
        val b = EditedMediaItem.Builder(m.build()).setDurationUs(c.srcMs * 1000).setFrameRate(FPS)
            .setEffects(Effects(sound(c, fades(s, next)), look))
        if (!c.hasAudio) b.setRemoveAudio(true)
        if (c.speed != 1f) b.setSpeed(speed(c.speed))
        return b.build()
    }

    /** Repeated until the picture ends, then a short fade. */
    private fun music(tl: Timeline): EditedMediaItemSequence? {
        val m = tl.p.music; if (m == null || m.volume <= 0f || m.durMs <= 300) return null
        val b = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)); var at = 0L
        while (at < tl.total) {
            val d = minOf(m.durMs, tl.total - at); val f = minOf(900L, d)
            b.addItem(EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.parse(m.uri)).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(d).build()).build())
                .setDurationUs(m.durMs * 1000).setRemoveVideo(true).setEffects(Effects(listOf(stereo(), SonicAudioProcessor().apply { setOutputSampleRateHz(48000) }, gain(m.volume, if (at + d >= tl.total) listOf(Triple((d - f) * 1000, f * 1000, false)) else emptyList())), emptyList())).build())
            at += d
        }
        return b.build()
    }

    fun twoRows(tl: Timeline) = tl.slots.any { it.transMs > 0 }

    /** Clips sit on two rows by turns so that neighbours can overlap; without overlaps one row is enough. */
    fun composition(ctx: Context, live: Live, short: Int, hdrMode: Int = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL): Composition {
        val tl = live.tl; val (w, h) = tl.p.shape.size(short); val both = setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO); val rows = if (twoRows(tl)) 2 else 1
        val seqs = ArrayList<EditedMediaItemSequence>()
        for (r in 0 until rows) {
            val b = EditedMediaItemSequence.Builder(both); var at = 0L
            for (s in tl.slots) if (s.i % rows == r) {
                val gap = s.start * 1000 - at; if (rows == 2 && gap >= 1000) { empty(ctx, b, r, gap, w, h); at += gap / 1000 * 1000 }
                b.addItem(item(live, s, w, h, tl.slots.getOrNull(s.i + 1))); at += if (s.clip.photo) s.clip.playMs * 1000 else ((s.clip.outMs - s.clip.inMs) * 1000 / s.clip.speed).toLong()
            }
            val left = tl.total * 1000 - at; if (rows == 2 && left > 1000) empty(ctx, b, r, left, w, h)
            seqs += b.build()
        }
        music(tl)?.let { seqs += it }
        return Composition.Builder(seqs).setHdrMode(hdrMode).setEffects(Effects(emptyList(), listOf(WordsLook(live, ctx))))
            .apply { if (rows == 2) setVideoCompositorSettings(object : VideoCompositorSettings {
                override fun getOutputSize(inputSizes: List<Size>) = Size(w, h)
                override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings = StaticOverlaySettings.Builder().build()
            }) }.build()
    }

    /** The preview: every picture in one row, so one decoder runs; the sounds keep their own two rows and cross over as they will in the film. */
    fun preview(ctx: Context, live: Live, short: Int, coming: Coming, hdrMode: Int): Composition {
        val tl = live.tl; val (w, h) = tl.p.shape.size(short); val apart = twoRows(tl); val seqs = ArrayList<EditedMediaItemSequence>()
        val v = EditedMediaItemSequence.Builder(if (apart) setOf(C.TRACK_TYPE_VIDEO) else setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO))
        for (s in tl.slots) { val c = s.clip; val look = listOf<Effect>(ClipLook(live, c.id, w, h, coming)); val m = MediaItem.Builder().setUri(Uri.parse(c.uri)); val ms = c.playMs - s.transMs
            if (c.photo) { v.addItem(EditedMediaItem.Builder(m.setImageDurationMs(ms).setMimeType(MimeTypes.IMAGE_JPEG).build()).setDurationUs(ms * 1000).setFrameRate(FPS).setEffects(Effects(emptyList(), look)).build()); continue }
            m.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.inMs + (s.transMs * c.speed).toLong()).setEndPositionMs(c.outMs).build())
            val b = EditedMediaItem.Builder(m.build()).setDurationUs(c.srcMs * 1000).setFrameRate(FPS).setRemoveAudio(apart || !c.hasAudio).setEffects(Effects(if (apart) emptyList() else sound(c, emptyList()), look)); if (c.speed != 1f) b.setSpeed(speed(c.speed)); v.addItem(b.build()) }
        seqs += v.build()
        if (apart) for (r in 0..1) { val b = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)); var at = 0L; var any = false
            for (s in tl.slots) if (s.i % 2 == r && s.clip.hasAudio && !s.clip.photo) { val c = s.clip; val gap = s.start * 1000 - at; if (gap > 0) { b.addGap(gap); at += gap }
                val e = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.parse(c.uri)).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.inMs).setEndPositionMs(c.outMs).build()).build()).setDurationUs(c.srcMs * 1000).setRemoveVideo(true).setEffects(Effects(sound(c, fades(s, tl.slots.getOrNull(s.i + 1))), emptyList()))
                if (c.speed != 1f) e.setSpeed(speed(c.speed)); b.addItem(e.build()); any = true; at += ((c.outMs - c.inMs) * 1000 / c.speed).toLong() }
            if (any) seqs += b.build() }
        music(tl)?.let { seqs += it }
        return Composition.Builder(seqs).setHdrMode(hdrMode).setEffects(Effects(emptyList(), listOf(WordsLook(live, ctx)))).build()
    }

    /** What a rebuild is needed for; everything else (looks, words, places) flows through [Live]. */
    fun shapeKey(tl: Timeline): String = tl.p.shape.key + tl.slots.joinToString { "${it.clip.id},${it.clip.uri},${it.clip.inMs},${it.clip.outMs},${it.clip.speed},${it.clip.volume},${it.start},${it.transMs}" } + tl.p.music?.let { "${it.uri},${it.volume}" }
}

/** The live preview. Main thread only. Nothing here runs once it is released. */
class Preview(private val ctx: Context, val live: Live, private val short: Int, private val onState: (Preview) -> Unit) {
    var player: CompositionPlayer? = null; private set
    var error: String? = null; private set
    var ready = false; private set
    private var aim = 0L; private var unseen = false; private var again = 0; private var tries = 0; private var pending = false; private var go = false; private var quiet = false; private val h = android.os.Handler(Looper.getMainLooper()); private var waiting = false; private val coming = Coming(ctx); private var key = ""; private var attach: ((CompositionPlayer) -> Unit)? = null; private var hdr = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL
    private val builder = Runnable { build() }; private val watcher = Runnable { watch() }
    val playing get() = player?.isPlaying == true
    val posMs get() = if (pending) aim else player?.currentPosition ?: aim

    fun surface(a: (CompositionPlayer) -> Unit) { attach = a; player?.let(a) }
    private fun make(): CompositionPlayer {
        val f = Engine.frames()
        val p = CompositionPlayer.Builder(ctx).setLooper(Looper.getMainLooper()).setVideoGraphFactory(SingleInputVideoGraph.Factory(f))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).build()
        p.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { if (p !== this@Preview.player) return; val st = p.playbackState; if (st != Player.STATE_BUFFERING) quiet = false
                ready = st == Player.STATE_READY || st == Player.STATE_ENDED || quiet; if (st == Player.STATE_READY) { again = 0; tries = 0; h.removeCallbacks(watcher) }; if (st == Player.STATE_READY && unseen) { unseen = false; h.postDelayed({ redraw() }, 250); h.postDelayed({ redraw() }, 700) }; onState(this@Preview) }
            override fun onPlayerError(e: PlaybackException) {
                if (p !== this@Preview.player) return // it is being let go, its last words concern nobody
                if (e.errorCode == PlaybackException.ERROR_CODE_TIMEOUT && again < 3) { again++; val at = if (p.playWhenReady) p.currentPosition else aim; h.post { load(true, at) }; return } // a busy phone let the old picture go too slowly: start afresh
                if (hdr == Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL && live.tl.p.clips.any { it.hdr }) { hdr = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_MEDIACODEC; val at = p.currentPosition; h.post { load(true, at) }; return }
                error = if (live.tl.p.clips.any { it.hdr }) "تعذّر عرض مقطع HDR على هذا الهاتف" else "تعذّر عرض أحد المقاطع"; lastCause = e; onState(this@Preview)
            }
        })
        return p
    }
    /** The screen for the picture is new or changed: a frame drawn before it was there would be lost, so it is drawn once more. */
    fun shown() { if (player?.playbackState == Player.STATE_READY) { h.postDelayed({ redraw() }, 250); h.postDelayed({ redraw() }, 700) } else unseen = true } // the first frame after a change of size still has the old size
    /** Puts the project's present shape in the player. Cheap when only looks changed. Edits that follow each other quickly make one new picture, and each shape gets a player of its own: one that is loaded again while it still works can wait for ever. */
    fun load(force: Boolean = false, atMs: Long = posMs) {
        val tl = live.tl; val k = Engine.shapeKey(tl)
        if (tl.slots.isEmpty()) { h.removeCallbacks(builder); pending = false; drop(); onState(this); return }
        if (!force && k == key && (player != null || pending)) { redraw(); return }
        val p = player; if (!pending) go = p?.playWhenReady == true && p.playbackState != Player.STATE_ENDED
        error = null; key = k; ready = false; quiet = false; aim = atMs.coerceIn(0, maxOf(0, tl.total - 40)); pending = true; h.removeCallbacks(builder); h.removeCallbacks(watcher)
        if (p == null) build() else h.postDelayed(builder, 60); near(aim); onState(this)
    }
    private fun build() {
        pending = false; val tl = live.tl; if (tl.slots.isEmpty()) return; drop(); key = Engine.shapeKey(tl); val p = make(); player = p; attach?.invoke(p)
        aim = aim.coerceIn(0, maxOf(0, tl.total - 40)); unseen = true; p.setComposition(Engine.preview(ctx, live, short, coming, hdr), aim); p.prepare(); p.playWhenReady = go; h.postDelayed(watcher, 9000); onState(this)
    }
    /** Should the picture not come at all, it is asked for anew, twice at most. */
    private fun watch() { if (!ready && !pending && error == null && player != null && tries < 2) { tries++; load(true, aim) } }
    /** Prepares the openings of the clips that come next. */
    fun near(ms: Long = posMs) { coming.ready(live.tl, ms) { h.post { val at = posMs; if (live.tl.slots.any { it.transMs > 0 && at in it.start..it.start + it.transMs }) redraw() } } }
    /** Draws the paused frame again with its present looks. A seek to the very same place does nothing, so it goes one thousandth of a second aside, never into another clip, and back the next time. */
    fun redraw() { val p = player ?: return; if (p.isPlaying || waiting || pending) return; waiting = true
        h.postDelayed({ waiting = false; val q = player; if (q != null && !pending && !q.isPlaying && q.playbackState != Player.STATE_IDLE) { if (Math.abs(q.currentPosition - aim) > 1) aim = q.currentPosition; aim = aim.coerceIn(0, maxOf(0, live.tl.total - 41)); val aside = if ((live.tl.at(aim)?.end ?: Long.MAX_VALUE) > aim + 1) aim + 1 else aim - 1; quiet = ready; q.seekTo(if (q.currentPosition == aim) aside else aim) } }, 40) }
    fun play() { if (pending) { go = true; return }; val p = player ?: return; if (p.playbackState == Player.STATE_ENDED || p.currentPosition >= live.tl.total - 60) p.seekTo(0); p.play() }
    fun pause() { go = false; player?.pause(); aim = posMs }
    fun seek(ms: Long) { near(ms); aim = ms.coerceIn(0, maxOf(0, live.tl.total - 40)); if (!pending) player?.seekTo(aim) }
    fun scrub(on: Boolean) { player?.isScrubbingModeEnabled = on }
    private fun drop() { val q = player; player = null; ready = false; key = ""; q?.release() }
    fun release() { h.removeCallbacksAndMessages(null); pending = false; drop(); coming.close() }
    companion object { @Volatile var lastCause: Throwable? = null }
}
