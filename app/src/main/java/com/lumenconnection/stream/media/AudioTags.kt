package com.lumenconnection.stream.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri

/** O que o próprio arquivo diz sobre si. Tudo opcional: muito arquivo não traz nada. */
class AudioTags(
    val title: String? = null,
    val artist: String? = null,
    val durationMs: Long = 0,
    val picture: ByteArray? = null,
) {
    companion object {
        fun read(context: Context, uri: Uri): AudioTags = runCatching {
            MediaMetadataRetriever().use { r ->
                r.setDataSource(context, uri)
                fun text(key: Int) = r.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
                AudioTags(
                    title = text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                    artist = text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                    durationMs = text(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                    picture = r.embeddedPicture,
                )
            }
        }.getOrDefault(AudioTags())
    }
}
