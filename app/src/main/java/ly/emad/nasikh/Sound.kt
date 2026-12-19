package ly.emad.nasikh

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/** صوت الالتقاط «قفل الهدف»: بيبات تتسارع مع نزول خط الليزر، ثم نغمتان صاعدتان. */
object Sound {
    const val SCAN = .8f                // مدة نزول الخط بالثواني، والصوت مركّب عليها
    private const val RATE = 44100
    private val pcm: ShortArray by lazy { make() }
    private var track: AudioTrack? = null

    private fun make(): ShortArray {
        val T = SCAN; val buf = FloatArray((RATE * (T + .65f)).toInt())
        fun sq(ph: Double): Double { var v = 0.0; var k = 1; while (k <= 11) { v += sin(ph * k) / k; k += 2 }; return v * 4 / PI } // موجة مربعة بلا تشويش
        fun add(f: Double, start: Float, dur: Float, vol: Float, square: Boolean, hold: Float = 0f) {
            val a = (start * RATE).toInt(); val n = ((dur + hold) * RATE).toInt(); val atk = .01f * RATE
            for (i in 0 until n) { val j = a + i; if (j >= buf.size) break
                val e = if (i < atk) i / atk else if (i < hold * RATE) 1f else { val t = (i - hold * RATE) / ((dur - .01f) * RATE); exp(ln(1e-4) * t).toFloat() }
                val ph = 2 * PI * f * i / RATE; buf[j] += (vol * e * (if (square) sq(ph) else sin(ph))).toFloat() }
        }
        var s = 0f; var gap = .16f * (T / 1.1f)
        while (s < T * .72f) { add(1900.0, s, .045f, .06f, true); s += gap; gap = maxOf(.04f, gap * .78f) }
        add(1900.0, T * .72f, .05f, .05f, true, hold = T * .28f)
        add(1318.5, T + .06f, .16f, .18f, false); add(1975.5, T + .19f, .35f, .18f, false)
        return ShortArray(buf.size) { (buf[it] * 1.7f).coerceIn(-1f, 1f).times(32000).toInt().toShort() }
    }

    fun warm() { Thread { pcm }.start() }

    /** لا صوت إذا الهاتف على الصامت أو الهزاز. */
    fun capture(c: Context) {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        runCatching {
            track?.release()
            track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build().apply { write(pcm, 0, pcm.size); play() }
        }
    }
}
