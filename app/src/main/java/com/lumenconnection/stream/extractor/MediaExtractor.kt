package com.lumenconnection.stream.extractor

enum class DownloadFormat {
    VIDEO_BEST,
    VIDEO_720,
    AUDIO_BEST,
    AUDIO_MP3,
    AUDIO_OPUS;

    val isAudio: Boolean
        get() = this == AUDIO_BEST || this == AUDIO_MP3 || this == AUDIO_OPUS

    /**
     * Formatos que exigem ffmpeg (conversão/merge) só funcionam via yt-dlp.
     * VIDEO_720 também: o NewPipe só entrega streams muxados, e o YouTube só
     * oferece muxado até 360p — o "720p" saía em 360p. 720p real exige juntar
     * vídeo + áudio separados, o que o yt-dlp faz com o ffmpeg embarcado.
     */
    val needsYtDlp: Boolean
        get() = this == AUDIO_MP3 || this == AUDIO_OPUS || this == VIDEO_BEST || this == VIDEO_720
}

/** Resultado da extração via NewPipe: URLs diretas para download HTTP. */
data class ExtractedStreams(
    val title: String,
    val uploader: String?,
    val thumbnailUrl: String?,
    val durationSec: Long?,
    /** Melhor stream muxado (vídeo+áudio) e sua extensão. */
    val muxedVideoUrl: String?,
    val muxedVideoExt: String?,
    /** Stream muxado limitado a 720p. */
    val muxedVideo720Url: String?,
    val muxedVideo720Ext: String?,
    /** Melhor stream só de áudio. */
    val audioUrl: String?,
    val audioExt: String?,
)

class ExtractionUnsupportedException(message: String) : Exception(message)
