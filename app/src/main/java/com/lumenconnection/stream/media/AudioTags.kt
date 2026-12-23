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
    val album: String = "",
    val genre: String = "",
    val year: Int = 0,
) {
    companion object {
        fun read(context: Context, uri: Uri, picture: Boolean = true): AudioTags = runCatching {
            MediaMetadataRetriever().use { r ->
                r.setDataSource(context, uri)
                fun text(key: Int) = r.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
                AudioTags(
                    title = text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                    artist = text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                    durationMs = text(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                    picture = if (picture) r.embeddedPicture else null,
                    album = text(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty(),
                    genre = text(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty(),
                    year = year(
                        text(MediaMetadataRetriever.METADATA_KEY_YEAR)
                            ?: text(MediaMetadataRetriever.METADATA_KEY_DATE)
                    ),
                )
            }
        }.getOrDefault(AudioTags())

        /** "2019", "2019-05-03" e "20190503T000000.000Z" são o mesmo ano. Sem data, alguns aparelhos dizem 1904. */
        fun year(text: String?): Int =
            text?.let { Regex("^\\d{4}").find(it) }?.value?.toInt()?.takeIf { it in 1905..2100 } ?: 0
    }
}
