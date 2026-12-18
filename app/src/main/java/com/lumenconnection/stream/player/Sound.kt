package com.lumenconnection.stream.player

import androidx.annotation.StringRes
import com.lumenconnection.stream.R
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Controles de volume, iguais aos do desktop: equalizador e normalização. */

val EQ_LABELS = listOf("60Hz", "150Hz", "400Hz", "1kHz", "2.4kHz", "15kHz")
internal val EQ_FREQUENCIES = floatArrayOf(60f, 150f, 400f, 1000f, 2400f, 15000f)
const val EQ_BANDS = 6
const val EQ_RANGE_DB = 12f
val EQ_FLAT: List<Float> = List(EQ_BANDS) { 0f }

/** Volume médio que a normalização persegue (os mesmos três do Spotify). */
@Serializable
enum class VolumeLevel(val targetLufs: Float) {
    Quiet(-19f), Normal(-14f), Loud(-11f);

    /**
     * Ganho em dB para uma música medida. Fora do "alto", só aumenta o quanto
     * couber abaixo do pico: música baixa não é empurrada contra o teto.
     */
    fun gainDb(l: Loudness): Float {
        var gain = targetLufs - l.lufs
        if (this != Loud && gain > 0f) gain = min(gain, max(-1f - l.peakDb, 0f))
        return gain.coerceIn(-24f, 24f)
    }
}

@Serializable
data class EqPreset(val name: String, val gains: List<Float>)

@Serializable
data class SoundSettings(
    val normalize: Boolean = false,
    val level: VolumeLevel = VolumeLevel.Normal,
    val eqOn: Boolean = false,
    val gains: List<Float> = EQ_FLAT,
    val presets: List<EqPreset> = emptyList(),
) {
    /** As faixas a aplicar, ou nulo com o equalizador desligado. */
    val activeEq: FloatArray?
        get() = if (eqOn) FloatArray(EQ_BANDS) { clampDb(gains.getOrElse(it) { 0f }) } else null

    val activeLevel: VolumeLevel? get() = level.takeIf { normalize }

    fun withBand(index: Int, db: Float) =
        copy(gains = List(EQ_BANDS) { if (it == index) clampDb(db) else gains.getOrElse(it) { 0f } })

    /** Guarda as faixas de agora com um nome; o mesmo nome é substituído. */
    fun savePreset(name: String): SoundSettings {
        val clean = name.trim()
        if (clean.isEmpty()) return this
        val at = presets.indexOfFirst { it.name.equals(clean, ignoreCase = true) }
        return copy(
            presets = if (at < 0) presets + EqPreset(clean, gains)
            else presets.mapIndexed { i, p -> if (i == at) p.copy(gains = gains) else p },
        )
    }
}

fun clampDb(v: Float): Float = if (v.isFinite()) v.coerceIn(-EQ_RANGE_DB, EQ_RANGE_DB) else 0f

fun sameGains(a: List<Float>, b: List<Float>) = a.size == b.size && a.indices.all { abs(a[it] - b[it]) < 0.05f }

class BuiltinPreset(@param:StringRes val name: Int, vararg values: Float) {
    val gains: List<Float> = values.toList()
}

val BUILTIN_PRESETS = listOf(
    BuiltinPreset(R.string.eq_flat, 0f, 0f, 0f, 0f, 0f, 0f),
    BuiltinPreset(R.string.eq_acoustic, 4f, 3f, 1f, 1f, 2f, 3f),
    BuiltinPreset(R.string.eq_bass_boost, 6f, 4f, 1f, 0f, 0f, 0f),
    BuiltinPreset(R.string.eq_bass_cut, -6f, -4f, -1f, 0f, 0f, 0f),
    BuiltinPreset(R.string.eq_classical, 4f, 3f, -1f, 0f, 0f, 3f),
    BuiltinPreset(R.string.eq_dance, 5f, 6f, 1f, 0f, 2f, 3f),
    BuiltinPreset(R.string.eq_electronic, 5f, 3f, 0f, -1f, 2f, 5f),
    BuiltinPreset(R.string.eq_hiphop, 6f, 4f, 0f, -1f, 1f, 3f),
    BuiltinPreset(R.string.eq_jazz, 3f, 2f, -1f, -1f, 1f, 3f),
    BuiltinPreset(R.string.eq_pop, -1f, 1f, 4f, 4f, 1f, -1f),
    BuiltinPreset(R.string.eq_rnb, 4f, 6f, 2f, -1f, 1f, 2f),
    BuiltinPreset(R.string.eq_rock, 5f, 3f, -1f, 0f, 2f, 4f),
    BuiltinPreset(R.string.eq_treble_boost, 0f, 0f, 0f, 1f, 3f, 6f),
    BuiltinPreset(R.string.eq_treble_cut, 0f, 0f, 0f, -1f, -3f, -6f),
    BuiltinPreset(R.string.eq_vocal, -2f, -2f, 1f, 4f, 3f, 0f),
    BuiltinPreset(R.string.eq_small_speakers, 5f, 4f, 2f, 0f, -1f, -2f),
)

/** Quadros entre um ajuste de coeficientes e outro (~5 ms). */
private const val BLOCK = 256
private const val EQ_STEP_DB = 0.5f
private const val GAIN_STEP_DB = 0.15f
internal const val CEILING = 0.99f

/**
 * Os filtros, o ganho e o limitador de um fluxo de áudio. É o mesmo cálculo do
 * desktop (`music/sound.rs`); mudou um, mude o outro.
 */
class Equalizing(private val rate: Int, private val channels: Int) {
    // b0, b1, b2, a1, a2 de cada faixa.
    private val coefficients = Array(EQ_BANDS) { doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0) }
    private val memory = Array(channels) { Array(EQ_BANDS) { DoubleArray(2) } }
    private val bands = FloatArray(EQ_BANDS)
    private var gainDb = 0f
    private var limit = 1f
    private var fresh = true

    /** Depois de um salto na música: os filtros recomeçam já no valor pedido. */
    fun reset() {
        fresh = true
        limit = 1f
        memory.forEach { channel -> channel.forEach { it.fill(0.0) } }
    }

    /** Aplica em [count] amostras intercaladas. Sem nada ligado, não toca no áudio. */
    fun process(samples: FloatArray, count: Int, eq: FloatArray?, targetGainDb: Float) {
        val target = eq ?: FloatArray(EQ_BANDS)
        if (fresh) {
            fresh = false
            gainDb = targetGainDb
            target.copyInto(bands)
            for (i in 0 until EQ_BANDS) design(i)
        }
        if (target.all { it == 0f } && bands.all { it == 0f } && targetGainDb == 0f && gainDb == 0f && limit >= 1f) {
            memory.forEach { channel -> channel.forEach { it.fill(0.0) } }
            return
        }
        val release = 1f / (0.15f * rate)
        var start = 0
        while (start < count) {
            val end = min(start + BLOCK * channels, count)
            for (i in 0 until EQ_BANDS) {
                val step = (target[i] - bands[i]).coerceIn(-EQ_STEP_DB, EQ_STEP_DB)
                if (step != 0f) {
                    bands[i] += step
                    design(i)
                }
            }
            gainDb += (targetGainDb - gainDb).coerceIn(-GAIN_STEP_DB, GAIN_STEP_DB)
            val gain = 10.0.pow(gainDb / 20.0)
            var frame = start
            while (frame + channels <= end) {
                var peak = 0f
                for (channel in 0 until channels) {
                    var v = samples[frame + channel] * gain
                    for (band in 0 until EQ_BANDS) {
                        val c = coefficients[band]
                        val s = memory[channel][band]
                        val y = c[0] * v + s[0]
                        s[0] = c[1] * v - c[3] * y + s[1]
                        s[1] = c[2] * v - c[4] * y
                        v = y
                    }
                    samples[frame + channel] = v.toFloat()
                    peak = max(peak, abs(samples[frame + channel]))
                }
                // Reforço não pode estourar: segura na hora e solta devagar.
                limit = min(limit + (1f - limit) * release, 1f)
                if (1f - limit < 1e-4f) limit = 1f
                if (peak * limit > CEILING) limit = CEILING / peak
                for (channel in 0 until channels) samples[frame + channel] *= limit
                frame += channels
            }
            start = end
        }
    }

    /** Fórmulas do "Audio EQ Cookbook": prateleira nas pontas, sino no meio. */
    private fun design(index: Int) {
        val out = coefficients[index]
        val db = bands[index]
        if (db == 0f) {
            doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0).copyInto(out)
            return
        }
        val a = 10.0.pow(db / 40.0)
        val low = index == 0
        val high = index == EQ_BANDS - 1
        // Nas pontas o canto fica além do rótulo, para 60 Hz e 15 kHz receberem
        // quase todo o ganho. O limite cobre arquivos de taxa baixa.
        val frequency = if (low) 100.0 else if (high) 10_000.0 else EQ_FREQUENCIES[index].toDouble()
        val w = 2 * Math.PI * min(frequency, rate * 0.45) / rate
        val sin = sin(w)
        val cos = cos(w)
        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double
        if (low || high) {
            val s = if (low) 1.0 else -1.0
            val k = 2 * sqrt(a) * sin * sqrt(0.5)
            b0 = a * ((a + 1) - s * (a - 1) * cos + k)
            b1 = s * 2 * a * ((a - 1) - s * (a + 1) * cos)
            b2 = a * ((a + 1) - s * (a - 1) * cos - k)
            a0 = (a + 1) + s * (a - 1) * cos + k
            a1 = s * -2 * ((a - 1) + s * (a + 1) * cos)
            a2 = (a + 1) + s * (a - 1) * cos - k
        } else {
            val alpha = sin / (2 * 0.9)
            b0 = 1 + alpha * a
            b1 = -2 * cos
            b2 = 1 - alpha * a
            a0 = 1 + alpha / a
            a1 = -2 * cos
            a2 = 1 - alpha / a
        }
        out[0] = b0 / a0
        out[1] = b1 / a0
        out[2] = b2 / a0
        out[3] = a1 / a0
        out[4] = a2 / a0
    }
}
