package com.stillwood.focus.sound

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class Soundscape(val label: String, val emoji: String) {
    RAIN("Rainstorm", "🌧️"),
    OCEAN("Ocean waves", "🌊"),
    FOREST("Forest birds", "🌲"),
    FIRE("Fireplace", "🔥"),
    WINTER_STORM("Winter storm", "🌨️"),
}

/**
 * Procedurally synthesised ambience — no audio files needed. Each soundscape is shaped noise plus
 * randomly scheduled events (rain drops, birdsong, cup clinks, crackles).
 */
object Ambient {
    private const val RATE = 22_050

    private val _playing = MutableStateFlow<Soundscape?>(null)
    val playing: StateFlow<Soundscape?> = _playing
    private val _volume = MutableStateFlow(0.6f)
    val volume: StateFlow<Float> = _volume

    @Volatile private var thread: Thread? = null

    fun setVolume(v: Float) { _volume.value = v.coerceIn(0f, 1f) }

    private val _muted = MutableStateFlow(false)
    /** Silences the soundscape without forgetting which one is on. */
    val muted: StateFlow<Boolean> = _muted
    fun setMuted(m: Boolean) { _muted.value = m }

    fun toggle(s: Soundscape) = if (_playing.value == s) stop() else play(s)

    fun play(s: Soundscape) {
        stop()
        _playing.value = s
        val t = Thread({ run(s) }, "ambient")
        thread = t
        t.start()
    }

    fun stop() {
        _playing.value = null
        thread?.interrupt()
        thread = null
    }

    private fun run(s: Soundscape) {
        val minBuf = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // Must be a whole number of 16-bit frames (an even byte count), or AudioTrack rejects it
        val bufBytes = (maxOf(minBuf, RATE) + 1) / 2 * 2
        val track = try { AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            .setBufferSizeInBytes(bufBytes)
            .build()
        } catch (e: Exception) {
            _playing.value = null
            return
        }
        val gen = Generator(s)
        val buf = ShortArray(1024)
        var fade = 0f
        try {
            track.play()
            while (!Thread.currentThread().isInterrupted && _playing.value == s) {
                val vol = if (_muted.value) 0f else _volume.value
                for (i in buf.indices) {
                    if (fade < 1f) fade += 1f / (RATE * 1.5f) // gentle fade-in
                    val v = (gen.next() * vol * fade).coerceIn(-1f, 1f)
                    buf[i] = (v * 32_000).toInt().toShort()
                }
                track.write(buf, 0, buf.size)
            }
        } catch (_: Exception) {
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    private class Generator(val s: Soundscape) {
        val rnd = Random(System.nanoTime())
        var t = 0L
        var brown = 0f
        var pink0 = 0f; var pink1 = 0f; var pink2 = 0f
        var lp = 0f; var lp2 = 0f; var hpPrev = 0f; var hp = 0f

        // event state
        var evAmp = 0f; var evDecay = 0f; var evFreq = 0f; var evFreqEnd = 0f; var evLen = 0; var evPos = 0; var evPhase = 0.0
        var chirpsLeft = 0; var chirpGap = 0
        var noiseBurst = 0f

        fun white() = rnd.nextFloat() * 2f - 1f

        fun brownNoise(): Float {
            brown = (brown + 0.02f * white()) / 1.02f
            return brown * 3.5f
        }

        fun pinkNoise(): Float { // Paul Kellet's economy filter
            val w = white()
            pink0 = 0.99765f * pink0 + w * 0.0990460f
            pink1 = 0.96300f * pink1 + w * 0.2965164f
            pink2 = 0.57000f * pink2 + w * 1.0526913f
            return (pink0 + pink1 + pink2 + w * 0.1848f) * 0.2f
        }

        fun sec() = t.toFloat() / RATE

        fun next(): Float {
            t++
            return when (s) {
                Soundscape.RAIN -> rain()
                Soundscape.OCEAN -> ocean()
                Soundscape.FOREST -> forest()
                Soundscape.FIRE -> fire()
                Soundscape.WINTER_STORM -> winterStorm()
            }
        }

        fun rain(): Float {
            val bed = pinkNoise() * 0.55f
            // droplets: short high-passed noise ticks
            if (rnd.nextFloat() < 0.0016f) noiseBurst = 0.25f + rnd.nextFloat() * 0.35f
            val w = white()
            hp = 0.9f * (hp + w - hpPrev); hpPrev = w
            val drop = hp * noiseBurst
            noiseBurst *= 0.992f
            return bed + drop * 0.6f
        }

        fun ocean(): Float {
            val x = sec()
            val swell = 0.5f + 0.5f * sin(2 * PI * x / 9.0).toFloat()
            val swell2 = 0.5f + 0.5f * sin(2 * PI * x / 13.7 + 1.3).toFloat()
            val env = 0.15f + 0.85f * swell * swell * (0.6f + 0.4f * swell2)
            lp += (0.05f + 0.25f * env) * (pinkNoise() - lp)
            return (lp * 2.2f * env + brownNoise() * 0.25f)
        }

        fun wind(): Float {
            val x = sec()
            val gust = 0.55f + 0.45f * sin(2 * PI * x / 7.0 + sin(2 * PI * x / 23.0) * 2).toFloat()
            lp += (0.01f + 0.04f * gust) * (white() - lp)
            return lp * 3.5f * gust
        }

        fun forest(): Float {
            val bed = wind() * 0.45f
            // birdsong: bursts of 2-5 upward chirps
            if (evLen == 0 && chirpsLeft == 0 && rnd.nextFloat() < 0.00006f) {
                chirpsLeft = 2 + rnd.nextInt(4)
                evFreq = 2200f + rnd.nextFloat() * 1800f
            }
            if (evLen == 0 && chirpsLeft > 0) {
                if (chirpGap > 0) chirpGap-- else {
                    evLen = (RATE * (0.06f + rnd.nextFloat() * 0.06f)).toInt(); evPos = 0
                    evFreqEnd = evFreq * (1.25f + rnd.nextFloat() * 0.4f)
                    chirpsLeft--; chirpGap = (RATE * (0.05f + rnd.nextFloat() * 0.12f)).toInt()
                }
            }
            var bird = 0f
            if (evLen > 0) {
                val p = evPos.toFloat() / evLen
                val f = evFreq + (evFreqEnd - evFreq) * p
                evPhase += 2 * PI * f / RATE
                bird = sin(evPhase).toFloat() * sin(PI * p).toFloat() * 0.18f
                if (++evPos >= evLen) evLen = 0
            }
            return bed + bird
        }

        // state-variable filter for the howling wind
        var svLow = 0f; var svBand = 0f
        var hissLp = 0f

        /** Howling, gusty wind with a whistling resonance, a low rumble and an icy hiss. */
        fun winterStorm(): Float {
            val x = sec()
            val g1 = sin(2 * PI * x / 6.5 + sin(2 * PI * x / 17.0) * 2.0).toFloat()
            val gust = (0.35f + 0.65f * g1 * g1).coerceIn(0f, 1f)
            // resonant band-pass whose pitch rises with each gust: the "howl"
            val fc = 260f + 650f * gust + 120f * sin(2 * PI * x / 2.3).toFloat()
            val f = 2f * sin(PI * fc / RATE).toFloat()
            val input = white()
            val high = input - svLow - 0.12f * svBand
            svBand += f * high
            svLow += f * svBand
            val howl = svBand * 0.22f * gust
            val rumble = brownNoise() * (0.35f + 0.35f * gust)
            hissLp += 0.35f * (input - hissLp)
            val hiss = (input - hissLp) * 0.12f * gust
            return howl + rumble + hiss
        }

        fun fire(): Float {
            val rumble = brownNoise() * 0.5f
            if (rnd.nextFloat() < 0.0009f) noiseBurst = 0.3f + rnd.nextFloat() * 0.6f
            val w = white()
            hp = 0.95f * (hp + w - hpPrev); hpPrev = w
            val crackle = hp * noiseBurst
            noiseBurst *= 0.97f
            lp += 0.02f * (white() - lp)
            return rumble + crackle * 0.5f + lp * 0.8f
        }
    }
}
