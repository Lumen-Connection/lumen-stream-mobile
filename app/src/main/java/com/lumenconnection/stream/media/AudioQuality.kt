package com.lumenconnection.stream.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import com.lumenconnection.stream.library.SongFactsEntity
import com.lumenconnection.stream.library.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Formato, taxa e amostragem de um arquivo de áudio. */
data class AudioQuality(val codec: String, val kbps: Int, val sampleRate: Int, val bits: Int = 0) {
    companion object {
        fun of(facts: SongFactsEntity?): AudioQuality? =
            facts?.takeIf { it.codec.isNotEmpty() }?.let { AudioQuality(it.codec, it.kbps, it.sampleRate, it.bits) }

        /** Lido do próprio arquivo, para as músicas que não vieram do computador. */
        suspend fun read(context: Context, track: TrackEntity): AudioQuality? = withContext(Dispatchers.IO) {
            val uri = track.mediaUri() ?: return@withContext null
            runCatching {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(context, uri, null)
                    val format = (0 until extractor.trackCount).map(extractor::getTrackFormat)
                        .firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: return@runCatching null
                    fun int(key: String) = if (format.containsKey(key)) format.getInteger(key) else 0
                    val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0
                    val average = if (track.durationMs > 0 && size > 0) (size * 8 / track.durationMs).toInt() else 0
                    AudioQuality(
                        codec = name(format.getString(MediaFormat.KEY_MIME).orEmpty()),
                        kbps = (int(MediaFormat.KEY_BIT_RATE) / 1000).takeIf { it > 0 } ?: average,
                        sampleRate = int(MediaFormat.KEY_SAMPLE_RATE),
                    )
                } finally {
                    extractor.release()
                }
            }.getOrNull()
        }

        fun name(mime: String): String = when (mime.substringAfter('/')) {
            "mpeg" -> "MP3"
            "mp4a-latm" -> "AAC"
            "opus" -> "Opus"
            "vorbis" -> "Vorbis"
            "raw" -> "WAV"
            else -> mime.substringAfter('/').uppercase()
        }
    }
}
