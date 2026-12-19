package com.lumenconnection.stream.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Põe o equalizador e a normalização no caminho do áudio do ExoPlayer. */
@OptIn(UnstableApi::class)
class SoundProcessor : BaseAudioProcessor() {
    /** Escritos pela tela, lidos pela thread do player. */
    @Volatile var eq: FloatArray? = null
    @Volatile var gainDb: Float = 0f

    private var chain: Equalizing? = null
    private var samples = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        // O ExoPlayer entrega 16 bits aqui; outro formato passa direto.
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioFormat.NOT_SET

    override fun onFlush() {
        val format = inputAudioFormat
        chain = if (format == AudioFormat.NOT_SET || format.sampleRate <= 0) null
        else Equalizing(format.sampleRate, format.channelCount)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val count = bytes / 2
        if (samples.size < count) samples = FloatArray(count)
        for (i in 0 until count) samples[i] = inputBuffer.short / 32768f
        chain?.process(samples, count, eq, gainDb)
        val output = replaceOutputBuffer(bytes)
        for (i in 0 until count) {
            output.putShort((samples[i] * 32768f).roundToInt().coerceIn(-32768, 32767).toShort())
        }
        output.flip()
    }
}
