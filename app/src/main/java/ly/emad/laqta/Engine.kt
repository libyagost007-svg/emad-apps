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
import androidx.media3.effect.MultipleInputVideoGraph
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

    private fun item(live: Live, s: Timeline.Slot, w: Int, h: Int, next: Timeline.Slot?): EditedMediaItem {
        val c = s.clip; val m = MediaItem.Builder().setUri(Uri.parse(c.uri)); val look: List<Effect> = listOf(ClipLook(live, c.id, w, h))
        if (c.photo) {
            m.setImageDurationMs(c.playMs).setMimeType(MimeTypes.IMAGE_JPEG)
            return EditedMediaItem.Builder(m.build()).setDurationUs(c.playMs * 1000).setFrameRate(FPS).setEffects(Effects(emptyList(), look)).build()
        }
        m.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.inMs).setEndPositionMs(c.outMs).build())
        val fades = ArrayList<Triple<Long, Long, Boolean>>() // sound crosses over with the picture
        if (s.transMs > 0) fades += Triple(0L, s.transMs * 1000, true)
        if (next != null && next.transMs > 0) fades += Triple((c.playMs - next.transMs) * 1000, next.transMs * 1000, false)
        val b = EditedMediaItem.Builder(m.build()).setDurationUs(c.srcMs * 1000).setFrameRate(FPS)
            .setEffects(Effects(listOf(stereo(), SonicAudioProcessor().apply { setOutputSampleRateHz(48000) }, gain(c.volume.coerceIn(0f, 2f), fades)), look))
        if (!c.hasAudio) b.setRemoveAudio(true)
        if (c.speed != 1f) b.setSpeed(speed(c.speed))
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
                val gap = s.start * 1000 - at; if (rows == 2 && gap > 0) { b.addGap(gap); at += gap }
                b.addItem(item(live, s, w, h, tl.slots.getOrNull(s.i + 1))); at += if (s.clip.photo) s.clip.playMs * 1000 else ((s.clip.outMs - s.clip.inMs) * 1000 / s.clip.speed).toLong()
            }
            val left = tl.total * 1000 - at; if (rows == 2 && left > 1000) b.addGap(left)
            seqs += b.build()
        }
        val m = tl.p.music
        if (m != null && m.volume > 0f && m.durMs > 300) { // repeated until the picture ends, then a short fade
            val b = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)); var at = 0L
            while (at < tl.total) {
                val d = minOf(m.durMs, tl.total - at); val f = minOf(900L, d)
                b.addItem(EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.parse(m.uri)).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(d).build()).build())
                    .setDurationUs(m.durMs * 1000).setRemoveVideo(true).setEffects(Effects(listOf(stereo(), SonicAudioProcessor().apply { setOutputSampleRateHz(48000) }, gain(m.volume, if (at + d >= tl.total) listOf(Triple((d - f) * 1000, f * 1000, false)) else emptyList())), emptyList())).build())
                at += d
            }
            seqs += b.build()
        }
        return Composition.Builder(seqs).setHdrMode(hdrMode).setEffects(Effects(emptyList(), listOf(WordsLook(live, ctx))))
            .apply { if (rows == 2) setVideoCompositorSettings(object : VideoCompositorSettings {
                override fun getOutputSize(inputSizes: List<Size>) = Size(w, h)
                override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings = StaticOverlaySettings.Builder().build()
            }) }.build()
    }

    /** What a rebuild is needed for; everything else (looks, words, places) flows through [Live]. */
    fun shapeKey(tl: Timeline): String = tl.p.shape.key + tl.slots.joinToString { "${it.clip.id},${it.clip.uri},${it.clip.inMs},${it.clip.outMs},${it.clip.speed},${it.clip.volume},${it.start},${it.transMs}" } + tl.p.music?.let { "${it.uri},${it.volume}" }
}

/** The live preview. Main thread only. Nothing here runs once it is released. */
class Preview(private val ctx: Context, val live: Live, private val short: Int, private val onState: (Preview) -> Unit) {
    var player: CompositionPlayer? = null; private set
    var error: String? = null; private set
    var ready = false; private set
    private var rows = 0; private var key = ""; private var attach: ((CompositionPlayer) -> Unit)? = null; private var hdr = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL
    val playing get() = player?.isPlaying == true
    val posMs get() = player?.currentPosition ?: 0L

    fun surface(a: (CompositionPlayer) -> Unit) { attach = a; player?.let(a) }
    private fun make(two: Boolean): CompositionPlayer {
        val f = Engine.frames()
        val p = CompositionPlayer.Builder(ctx).setLooper(Looper.getMainLooper()).setVideoGraphFactory(if (two) MultipleInputVideoGraph.Factory(f) else SingleInputVideoGraph.Factory(f))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).build()
        p.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { ready = p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_ENDED; onState(this@Preview) }
            override fun onPlayerError(e: PlaybackException) {
                if (hdr == Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL && live.tl.p.clips.any { it.hdr }) { hdr = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_MEDIACODEC; load(true, p.currentPosition); return }
                error = if (live.tl.p.clips.any { it.hdr }) "تعذّر عرض مقطع HDR على هذا الهاتف" else "تعذّر عرض أحد المقاطع"; lastCause = e; onState(this@Preview)
            }
        })
        return p
    }
    /** Puts the project's present shape in the player. Cheap when only looks changed. */
    fun load(force: Boolean = false, atMs: Long = posMs) {
        val tl = live.tl; val k = Engine.shapeKey(tl)
        if (tl.slots.isEmpty()) { release(); key = ""; onState(this); return }
        if (!force && k == key && player != null) { redraw(); return }
        val need = if (Engine.twoRows(tl)) 2 else 1; var p = player; val was = p?.playWhenReady == true && p.playbackState != Player.STATE_ENDED
        if (p == null || need != rows || error != null) { release(); p = make(need == 2); player = p; rows = need; attach?.invoke(p) }
        error = null; key = k; ready = false
        p.setComposition(Engine.composition(ctx, live, short, hdr), atMs.coerceIn(0, maxOf(0, tl.total - 40))); p.prepare(); p.playWhenReady = was; onState(this)
    }
    fun redraw() { val p = player ?: return; if (!p.isPlaying) p.seekTo(p.currentPosition.coerceAtMost(maxOf(0, live.tl.total - 40))) }
    fun play() { val p = player ?: return; if (p.playbackState == Player.STATE_ENDED || p.currentPosition >= live.tl.total - 60) p.seekTo(0); p.play() }
    fun pause() { player?.pause() }
    fun seek(ms: Long) { player?.seekTo(ms.coerceIn(0, maxOf(0, live.tl.total - 40))) }
    fun scrub(on: Boolean) { player?.isScrubbingModeEnabled = on }
    fun release() { player?.release(); player = null; ready = false; rows = 0; key = "" }
    companion object { @Volatile var lastCause: Throwable? = null }
}
