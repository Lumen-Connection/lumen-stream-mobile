package com.lumenconnection.stream.download

import com.lumenconnection.stream.media.MediaSaver
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File

/**
 * O que o yt-dlp deixou na pasta, agrupado: cada mídia com a capa, os metadados
 * e as legendas que pertencem a ela.
 */
data class DownloadOutput(
    val media: File,
    val thumbnail: File?,
    val subtitles: List<File>,
    val info: Info,
) {
    data class Info(
        val title: String? = null,
        val uploader: String? = null,
        val track: String? = null,
        val artist: String? = null,
        val durationSec: Long? = null,
        val thumbnailUrl: String? = null,
    )

    companion object {
        private const val INFO_SUFFIX = ".info.json"
        private val IMAGES = setOf("jpg", "jpeg", "png", "webp")

        fun group(files: List<File>): List<DownloadOutput> {
            val byName = files.associateBy { it.name }
            return files
                .filter { MediaSaver.isAudioExt(it.extension) || MediaSaver.isVideoExt(it.extension) }
                .map { media ->
                    val base = media.nameWithoutExtension
                    DownloadOutput(
                        media = media,
                        thumbnail = IMAGES.firstNotNullOfOrNull { byName["$base.$it"] },
                        // A legenda leva o idioma no meio: "Título.pt-BR.srt".
                        subtitles = files.filter {
                            MediaSaver.isSubtitleExt(it.extension) &&
                                (it.nameWithoutExtension == base ||
                                    it.nameWithoutExtension.substringBeforeLast('.') == base)
                        },
                        info = byName[base + INFO_SUFFIX]
                            ?.let { runCatching { parseInfo(it.readText()) }.getOrNull() }
                            ?: Info(),
                    )
                }
        }

        fun parseInfo(json: String): Info {
            val root = Json.parseToJsonElement(json).jsonObject
            fun JsonObject.text(key: String) =
                (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            return Info(
                title = root.text("title"),
                uploader = root.text("uploader") ?: root.text("channel"),
                track = root.text("track"),
                artist = root.text("artist"),
                durationSec = (root["duration"] as? JsonPrimitive)?.doubleOrNull?.toLong(),
                thumbnailUrl = root.text("thumbnail"),
            )
        }
    }
}
