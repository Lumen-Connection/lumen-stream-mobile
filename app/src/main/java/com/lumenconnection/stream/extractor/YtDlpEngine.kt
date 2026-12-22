package com.lumenconnection.stream.extractor

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File

/**
 * Motor de fallback: yt-dlp com Python embutido (cobertura máxima de sites)
 * e ffmpeg embarcado (merge DASH, conversão mp3/opus, legendas).
 */
object YtDlpEngine {

    data class Options(
        val format: DownloadFormat,
        val rateLimitKbps: Int,
        val subtitles: Boolean,
        val playlist: Boolean,
    )

    /**
     * Baixa [url] para [destDir] e retorna os arquivos produzidos.
     * [processId] permite cancelamento via [cancel].
     */
    suspend fun download(
        url: String,
        destDir: File,
        options: Options,
        processId: String,
        onProgress: (progress: Float, converting: Boolean) -> Unit,
    ): List<File> = withContext(Dispatchers.IO) {
        destDir.mkdirs()
        val request = YoutubeDLRequest(url).apply {
            // Cortado em bytes: o limite do sistema de arquivos é 255 bytes, e um
            // título em japonês passa disso bem antes de 200 caracteres.
            addOption("-o", "${destDir.absolutePath}/%(title).180B.%(ext)s")
            addOption("--no-mtime")
            // Capa, artista e duração vêm em arquivos ao lado da mídia.
            addOption("--write-thumbnail")
            addOption("--write-info-json")

            when (options.format) {
                DownloadFormat.VIDEO_BEST -> {
                    addOption("-f", "bv*+ba/b")
                    addOption("--merge-output-format", "mp4")
                }
                DownloadFormat.VIDEO_720 -> {
                    addOption("-f", "bv*[height<=720]+ba/b[height<=720]")
                    addOption("--merge-output-format", "mp4")
                }
                DownloadFormat.AUDIO_BEST -> {
                    addOption("-f", "ba/b")
                    addOption("-x")
                }
                DownloadFormat.AUDIO_MP3 -> {
                    addOption("-x")
                    addOption("--audio-format", "mp3")
                }
                DownloadFormat.AUDIO_OPUS -> {
                    addOption("-x")
                    addOption("--audio-format", "opus")
                }
                // Só a imagem: GIF não tem som, e quem o monta é o nosso ffmpeg.
                DownloadFormat.GIF -> addOption("-f", "bv*[height<=720]/b[height<=720]/bv*/b")
            }

            if (options.rateLimitKbps > 0) {
                addOption("--limit-rate", "${options.rateLimitKbps}K")
            }
            if (options.subtitles) {
                addOption("--write-subs")
                addOption("--sub-langs", "pt.*,en.*")
                addOption("--convert-subs", "srt")
            }
            if (options.playlist) addOption("--yes-playlist") else addOption("--no-playlist")
        }

        YoutubeDL.getInstance().execute(request, processId) { progress, _, line ->
            if (progress >= 0f) onProgress(progress / 100f, isConverting(line))
        }

        destDir.listFiles()?.sortedBy { it.name }.orEmpty()
    }

    /** O download acabou e o ffmpeg do yt-dlp está juntando ou convertendo. */
    fun isConverting(line: String): Boolean =
        CONVERTING_STEPS.any { line.startsWith(it) }

    private val CONVERTING_STEPS = listOf("[Merger]", "[ExtractAudio]", "[VideoConvertor]")

    data class FlatEntry(val title: String, val url: String)

    data class FlatPlaylist(val title: String?, val entries: List<FlatEntry>)

    /** Lista uma playlist sem baixar nada, para o usuário revisar antes. */
    suspend fun listPlaylist(url: String): FlatPlaylist = withContext(Dispatchers.IO) {
        val request = YoutubeDLRequest(url).apply {
            addOption("-J")
            addOption("--flat-playlist")
            addOption("--yes-playlist")
        }
        parsePlaylist(YoutubeDL.getInstance().execute(request).out)
    }

    /** Separado do processo para permitir teste unitário. */
    fun parsePlaylist(output: String): FlatPlaylist {
        val root = Json.parseToJsonElement(output).jsonObject
        fun JsonObject.text(key: String) =
            (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val entries = (root["entries"] as? JsonArray).orEmpty().mapNotNull { element ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            val title = entry.text("title") ?: return@mapNotNull null
            // Vídeos removidos continuam na playlist só com estes marcadores.
            if (title == "[Deleted video]" || title == "[Private video]") return@mapNotNull null
            val link = entry.text("url")
                ?: entry.text("id")?.let { "https://www.youtube.com/watch?v=$it" }
                ?: return@mapNotNull null
            FlatEntry(title, link)
        }
        return FlatPlaylist(root.text("title"), entries)
    }

    fun cancel(processId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    }

    suspend fun update(context: Context): Boolean = withContext(Dispatchers.IO) {
        runCatching { YoutubeDL.getInstance().updateYoutubeDL(context) }.isSuccess
    }
}
