package com.lumenconnection.stream.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.lumenconnection.stream.convert.Ffmpeg
import com.lumenconnection.stream.library.TrackEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
class SoundTest {
    private val rate = 48_000

    private fun tone(frequency: Float, amplitude: Float, frames: Int = rate) = FloatArray(frames * 2) {
        amplitude * sin(2 * PI * frequency * (it / 2) / rate).toFloat()
    }

    /** Ganho em dB aplicado num tom puro. */
    private fun response(frequency: Float, eq: FloatArray?): Double {
        val samples = tone(frequency, 0.02f)
        Equalizing(rate, 2).process(samples, samples.size, eq, 0f)
        var sum = 0.0
        for (i in rate until samples.size) sum += samples[i] * samples[i]
        return 20 * log10(sqrt(sum / (samples.size - rate)) / (0.02 / sqrt(2.0)))
    }

    private fun only(band: Int, db: Float) = FloatArray(EQ_BANDS).also { it[band] = db }

    @Test
    fun `cada faixa reforca e reduz a sua frequencia`() {
        EQ_FREQUENCIES.forEachIndexed { i, frequency ->
            val up = response(frequency, only(i, 12f))
            val down = response(frequency, only(i, -12f))
            assertTrue("$frequency Hz: +$up", up > 9 && up < 13)
            assertTrue("$frequency Hz: $down", down < -9 && down > -13)
            assertTrue(abs(response(if (i < 3) 8000f else 100f, only(i, 12f))) < 1.5)
        }
    }

    @Test
    fun `desligado nao toca no audio e no maximo nao estoura`() {
        val original = tone(440f, 0.95f, 4096)
        val same = original.copyOf()
        Equalizing(rate, 2).process(same, same.size, null, 0f)
        assertArrayEquals(original, same, 0f)

        val loud = tone(90f, 0.95f)
        Equalizing(rate, 2).process(loud, loud.size, FloatArray(EQ_BANDS) { EQ_RANGE_DB }, 6f)
        val peak = loud.fold(0f) { m, v -> max(m, abs(v)) }
        assertTrue("$peak", peak <= CEILING + 1e-4f && peak > 0.9f)
    }

    @Test
    fun `o processador do player devolve o que recebe quando desligado e abaixa quando pedido`() {
        val processor = SoundProcessor()
        val format = AudioFormat(rate, 2, C.ENCODING_PCM_16BIT)
        assertEquals(format, processor.configure(format))
        processor.flush()

        fun run(values: ShortArray): ShortArray {
            val input = ByteBuffer.allocateDirect(values.size * 2).order(ByteOrder.nativeOrder())
            values.forEach { input.putShort(it) }
            input.flip()
            processor.queueInput(input)
            val output = processor.output
            return ShortArray(output.remaining() / 2) { output.short }
        }

        val values = shortArrayOf(Short.MIN_VALUE, Short.MAX_VALUE, 0, -1, 1, 12345, -12345, 100)
        assertArrayEquals(values, run(values))
        processor.gainDb = -20f
        processor.flush()
        val quieter = run(ShortArray(8) { 10_000 })
        assertTrue(quieter.all { abs(it - 1000) <= 1 })
    }

    @Test
    fun `o ganho respeita o pico menos no volume alto`() {
        val quiet = Loudness(-24f, -4f)
        assertEquals(3f, VolumeLevel.Normal.gainDb(quiet), 0.001f)
        assertEquals(13f, VolumeLevel.Loud.gainDb(quiet), 0.001f)
        assertEquals(-6f, VolumeLevel.Normal.gainDb(Loudness(-8f, 0f)), 0.001f)
    }

    @Test
    fun `predefinicoes e o resumo do ffmpeg`() {
        var s = SoundSettings().withBand(5, 99f)
        assertNull(s.activeEq)
        assertNull(s.activeLevel)
        s = s.copy(eqOn = true).savePreset("  ").savePreset("Carro").withBand(0, 3f).savePreset("carro")
        assertEquals(EQ_RANGE_DB, s.activeEq!![5], 0f)
        assertEquals(listOf("Carro"), s.presets.map { it.name })
        assertEquals(3f, s.presets[0].gains[0], 0f)

        val log = "t: 1 I: -40.0 LUFS\nSummary:\n  Integrated loudness:\n    I:         -29.2 LUFS\n  Sample peak:\n    Peak:      -16.0 dBFS\n"
        assertEquals(Loudness(-29.2f, -16f), parseLoudness(log))
        assertNull(parseLoudness("Summary:\n I: -70.0 LUFS\n"))
        assertNull(parseLoudness("nada"))
    }

    /** Com o ffmpeg do computador: `LUMEN_FFMPEG=C:/…/ffmpeg.exe`. */
    @Test
    fun `mede uma musica uma vez e lembra`() = runBlocking {
        val binary = System.getenv("LUMEN_FFMPEG")?.let(::File)
        assumeTrue(binary != null)
        val context = RuntimeEnvironment.getApplication()
        val wav = File(context.cacheDir, "tom é.wav")
        val made = ProcessBuilder(binary!!.path, "-y", "-loglevel", "error", "-f", "lavfi", "-i", "sine=duration=3", wav.path)
            .inheritIO().start().waitFor()
        assertEquals(0, made)
        val track = TrackEntity(title = "Tom", artist = "", filePath = wav.path, searchKey = "tom")
        try {
            Ffmpeg.override = Ffmpeg(binary)
            val store = LoudnessStore(context)
            assertNull(store.peek(track))
            val found = store.of(track)
            assertNotNull(found)
            assertTrue("$found", found!!.lufs < -18 && found.lufs > -25)
            // Um ffmpeg que não existe: a resposta só pode vir do arquivo guardado.
            Ffmpeg.override = Ffmpeg(File("nao-existe"))
            assertEquals(found, LoudnessStore(context).of(track))
        } finally {
            Ffmpeg.override = null
        }
    }
}
