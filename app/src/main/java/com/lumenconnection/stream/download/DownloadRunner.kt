package com.lumenconnection.stream.download

import android.content.Context
import android.net.Uri
import android.util.Log
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.LumenApp
import com.lumenconnection.stream.config.Engine
import com.lumenconnection.stream.convert.Conversion
import com.lumenconnection.stream.convert.Converter
import com.lumenconnection.stream.convert.Ffmpeg
import com.lumenconnection.stream.db.DownloadStatus
import com.lumenconnection.stream.db.DownloadTask
import com.lumenconnection.stream.db.MediaItem
import com.lumenconnection.stream.extractor.DownloadFormat
import com.lumenconnection.stream.extractor.ExtractionUnsupportedException
import com.lumenconnection.stream.extractor.NewPipeEngine
import com.lumenconnection.stream.extractor.YtDlpEngine
import com.lumenconnection.stream.importer.YouTubeSearch
import com.lumenconnection.stream.media.AudioTags
import com.lumenconnection.stream.media.CoverStore
import com.lumenconnection.stream.media.MediaSaver
import com.lumenconnection.stream.metadata.SpotifyMetadata
import com.lumenconnection.stream.util.TrackNaming
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException

/**
 * Executa um download do começo ao fim: escolhe o motor, baixa, grava no
 * armazenamento do usuário e registra o resultado. Não sabe nada de [android.app.Service];
 * quem mantém o processo vivo é o [DownloadService].
 */
internal class DownloadRunner(
    private val context: Context,
    private val isCancelled: (Long) -> Boolean,
    private val onProgress: (title: String, progress: Float, converting: Boolean) -> Unit,
) {
    private val queue get() = Graph.downloads.downloadDao()

    private class Options(
        val format: DownloadFormat,
        val engine: Engine,
        val rateLimitKbps: Int,
        val subtitles: Boolean,
        val playlist: Boolean,
        val customTree: String?,
    )

    suspend fun run(task: DownloadTask) {
        queue.setProgress(task.id, 0f, DownloadStatus.RUNNING, null, task.title)
        onProgress(task.title ?: task.url, 0f, false)
        try {
            download(task)
            // Uma tarefa cancelada no último instante não vira "concluída".
            if (isCancelled(task.id)) queue.setStatus(task.id, DownloadStatus.CANCELLED)
            else queue.setStatus(task.id, DownloadStatus.DONE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (isCancelled(task.id) || e is HttpDownloader.CancelledException || e is Ffmpeg.Cancelled) {
                queue.setStatus(task.id, DownloadStatus.CANCELLED)
            } else {
                Log.w(TAG, "download failed: ${task.url}", e)
                queue.setStatus(task.id, DownloadStatus.FAILED, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private suspend fun download(original: DownloadTask) {
        val settings = Graph.settings
        val options = Options(
            format = runCatching { DownloadFormat.valueOf(original.format) }.getOrDefault(DownloadFormat.VIDEO_BEST),
            engine = settings.engine.first(),
            rateLimitKbps = settings.rateLimitKbps.first(),
            subtitles = settings.subtitles.first() && original.format != DownloadFormat.GIF.name,
            playlist = settings.playlist.first(),
            customTree = settings.customTreeUri.first(),
        )

        Conversion.Spec.parse(original.format)?.let { return convert(original, it, options) }
        val giphy = if (options.format == DownloadFormat.GIF) DirectImage.giphyOriginal(original.url) else null
        val image = giphy ?: original.url.takeIf(DirectImage::looksLike)
        if (image != null && directImage(original, image, options)) return

        val task = resolveTarget(original, options)

        // Playlist inteira e legendas são trabalho do yt-dlp; legenda não existe em áudio.
        val wantsPlaylist = options.playlist && "list=" in task.url
        val wantsSubtitles = options.subtitles && !options.format.isAudio
        val newPipeAllowed = options.engine != Engine.YTDLP && !options.format.needsYtDlp &&
            !wantsSubtitles && !wantsPlaylist && !task.url.startsWith("ytsearch")

        if (newPipeAllowed) {
            try {
                return viaNewPipe(task, options)
            } catch (e: HttpDownloader.CancelledException) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (options.engine == Engine.NEWPIPE) throw e
                // AUTO: cai para o yt-dlp. Logar aqui é o que torna a queda
                // diagnosticável — sem isso a falha do NewPipe fica invisível.
                Log.w(TAG, "NewPipe failed for ${task.url}, falling back to yt-dlp", e)
            }
        }
        if (options.engine == Engine.NEWPIPE) {
            throw ExtractionUnsupportedException("Format/options require yt-dlp but engine is NewPipe-only")
        }
        viaYtDlp(task, options)
    }

    /**
     * Spotify é DRM: os metadados públicos viram uma busca no YouTube. E uma
     * busca vira um vídeo de verdade, escolhido por semelhança.
     */
    private suspend fun resolveTarget(original: DownloadTask, options: Options): DownloadTask {
        var task = original
        if (SpotifyMetadata.isSpotifyUrl(task.url)) {
            val tracks = SpotifyMetadata.resolve(task.url)
            queue.insertAll(
                tracks.drop(1).map {
                    DownloadTask(
                        url = it.searchTarget, title = it.label,
                        format = task.format, playlistId = task.playlistId,
                    )
                }
            )
            task = task.copy(url = tracks.first().searchTarget, title = tracks.first().label)
            queue.setProgress(task.id, 0f, DownloadStatus.RUNNING, null, task.title)
        }
        if (task.url.startsWith(SEARCH_PREFIX) && options.engine != Engine.YTDLP) {
            val label = task.url.removePrefix(SEARCH_PREFIX)
            val wanted = TrackNaming.split(label)
            val found = runCatching { YouTubeSearch.best(wanted.artist, wanted.title) }
                .onFailure { Log.w(TAG, "YouTube search failed for $label", it) }
                .getOrNull()
            // Sem resultado segue com o ytsearch: o yt-dlp ainda pode achar.
            if (found != null) task = task.copy(url = found, title = task.title ?: label)
        }
        return task
    }

    private suspend fun viaNewPipe(task: DownloadTask, options: Options) {
        val info = NewPipeEngine.extract(task.url)
        val title = task.title ?: info.title
        queue.setProgress(task.id, 0f, DownloadStatus.RUNNING, NEWPIPE, title)

        val (streamUrl, ext) = when (options.format) {
            DownloadFormat.AUDIO_BEST -> info.audioUrl to (info.audioExt ?: "m4a")
            DownloadFormat.VIDEO_720 ->
                (info.muxedVideo720Url ?: info.muxedVideoUrl) to (info.muxedVideo720Ext ?: "mp4")
            else -> info.muxedVideoUrl to (info.muxedVideoExt ?: "mp4")
        }
        if (streamUrl == null) throw ExtractionUnsupportedException("No suitable stream")

        // Uma pasta por tarefa: dois downloads de mesmo título não se atropelam.
        val dir = File(context.cacheDir, "np/${task.id}").apply { mkdirs() }
        try {
            val file = File(dir, "${sanitizeFileName(title)}.$ext")
            val throttle = ProgressThrottle()
            HttpDownloader.download(
                url = streamUrl,
                dest = file,
                rateLimitKbps = options.rateLimitKbps,
                isCancelled = { isCancelled(task.id) },
            ) { progress -> report(throttle, task.id, NEWPIPE, title, progress) }

            finish(
                task = task,
                options = options,
                file = file,
                title = title,
                info = DownloadOutput.Info(
                    title = title,
                    uploader = info.uploader,
                    durationSec = info.durationSec,
                    thumbnailUrl = info.thumbnailUrl,
                ),
                thumbnail = null,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    private suspend fun viaYtDlp(task: DownloadTask, options: Options) {
        (context.applicationContext as LumenApp).awaitYtDlp()
        queue.setProgress(task.id, 0f, DownloadStatus.RUNNING, YTDLP, task.title)

        val dir = File(context.cacheDir, "ytdlp/${task.id}")
        try {
            val throttle = ProgressThrottle()
            val request = YtDlpEngine.Options(
                options.format, options.rateLimitKbps, options.subtitles, options.playlist,
            )
            suspend fun attempt() = YtDlpEngine.download(
                task.url, dir, request, task.id.toString(),
            ) { progress, converting ->
                val status = if (converting) DownloadStatus.PROCESSING else DownloadStatus.RUNNING
                report(throttle, task.id, YTDLP, task.title, progress, status)
            }

            val files = try {
                attempt()
            } catch (e: Exception) {
                // 403 do YouTube costuma ser yt-dlp desatualizado: atualiza e
                // tenta uma vez de novo, como o desktop faz.
                val retry = !isCancelled(task.id) && FriendlyError.isHttp403(e.message.orEmpty()) &&
                    YtDlpEngine.update(context)
                if (!retry) throw e
                dir.deleteRecursively()
                attempt()
            }
            if (isCancelled(task.id)) throw HttpDownloader.CancelledException()

            val outputs = DownloadOutput.group(files)
            if (outputs.isEmpty()) throw IllegalStateException("yt-dlp produced no files")

            // Com um arquivo só, a fila passa a mostrar o nome de verdade.
            val shown = task.title ?: outputs.singleOrNull()?.info?.title
            queue.setProgress(task.id, 1f, DownloadStatus.PROCESSING, YTDLP, shown)
            for (output in outputs) {
                output.subtitles.forEach { MediaSaver.persist(context, it, options.customTree) }
                val title = output.info.title ?: output.media.nameWithoutExtension
                val media = if (options.format == DownloadFormat.GIF) toGif(task, output.media, shown) else output.media
                finish(task, options, media, title, output.info, output.thumbnail)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private suspend fun toGif(task: DownloadTask, media: File, title: String?): File {
        // Há sites que já entregam o GIF pronto.
        if (media.extension.equals("gif", true)) return media
        val gif = File(media.parentFile, "${media.nameWithoutExtension}.gif")
        val throttle = ProgressThrottle()
        Ffmpeg.get(context).run(
            media, Conversion.args(media.extension, Conversion.Spec("gif")), gif, { isCancelled(task.id) },
        ) { report(throttle, task.id, FFMPEG, title, it, DownloadStatus.PROCESSING) }
        return gif
    }

    /** Falso quando o link não era de imagem: aí quem resolve é o yt-dlp. */
    private suspend fun directImage(task: DownloadTask, url: String, options: Options): Boolean {
        val dir = File(context.cacheDir, "img/${task.id}").apply { deleteRecursively(); mkdirs() }
        try {
            val title = task.title ?: DirectImage.title(url)
            val raw = File(dir, "imagem")
            val throttle = ProgressThrottle()
            try {
                HttpDownloader.download(
                    url, raw, options.rateLimitKbps,
                    isCancelled = { isCancelled(task.id) },
                    // Sem isto o Giphy responde com uma página no lugar do GIF.
                    accept = "image/*",
                ) { report(throttle, task.id, HTTP, title, it) }
            } catch (e: HttpDownloader.CancelledException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "direct image failed for $url", e)
                return false
            }
            val ext = DirectImage.sniff(raw) ?: return false
            val file = File(dir, "${sanitizeFileName(title)}.$ext")
            if (!raw.renameTo(file)) throw IOException("rename failed")
            queue.setProgress(task.id, 1f, DownloadStatus.PROCESSING, HTTP, title)
            finish(task, options, file, title, DownloadOutput.Info(title = title), null, replace = false)
            return true
        } finally {
            dir.deleteRecursively()
        }
    }

    private suspend fun convert(task: DownloadTask, spec: Conversion.Spec, options: Options) {
        val dir = File(context.cacheDir, "convert/${task.id}").apply { deleteRecursively() }
        try {
            // Várias imagens num PDF chegam como uma tarefa só, um endereço por linha.
            val sources = task.url.lines().map(Uri::parse)
            val title = task.title ?: Converter.name(context, sources.first())
            queue.setProgress(task.id, 0f, DownloadStatus.RUNNING, FFMPEG, title)
            val throttle = ProgressThrottle()
            val file = Converter(context, dir, { isCancelled(task.id) }) {
                report(throttle, task.id, FFMPEG, title, it)
            }.convert(sources, spec)
            queue.setProgress(task.id, 1f, DownloadStatus.PROCESSING, FFMPEG, title)
            finish(
                task, options, file, file.nameWithoutExtension, DownloadOutput.Info(), null,
                replace = false, toLibrary = false,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Grava no destino, registra no histórico e, se for áudio, põe na biblioteca. */
    private suspend fun finish(
        task: DownloadTask,
        options: Options,
        file: File,
        title: String,
        info: DownloadOutput.Info,
        thumbnail: File?,
        replace: Boolean = true,
        toLibrary: Boolean = true,
    ) {
        val ext = file.extension
        val isImage = MediaSaver.isImageExt(ext) || ext == "pdf"
        val isAudio = !isImage && (options.format.isAudio || MediaSaver.isAudioExt(ext))
        // Lido antes de gravar: o persist move o arquivo para fora do cache.
        val durationMs = if (isImage) 0 else info.durationSec?.times(1000)
            ?: AudioTags.read(context, Uri.fromFile(file)).durationMs
        val uri = MediaSaver.persist(context, file, options.customTree, replace)

        Graph.downloads.mediaDao().insert(
            MediaItem(
                title = title,
                uploader = info.uploader,
                sourceUrl = task.url,
                contentUri = uri.toString(),
                kind = if (isImage) "image" else if (isAudio) "audio" else "video",
                mimeType = MediaSaver.mimeTypeFor(ext),
                thumbnailUrl = info.thumbnailUrl,
                durationSec = (durationMs / 1000).takeIf { it > 0 },
            )
        )
        // Convertida não entra sozinha: costuma ser outra versão de uma que já está lá.
        if (!isAudio || !toLibrary) return

        val cover = thumbnail?.let { CoverStore.save(context, it.readBytes()) }
            ?: info.thumbnailUrl?.let { CoverStore.download(context, it) ?: it }
        Graph.library.addDownloaded(
            // O rótulo da playlist importada é mais limpo que o título do vídeo.
            name = task.title?.let { TrackNaming.resolve(it, info.uploader) }
                ?: TrackNaming.resolve(title, info.uploader, info.track, info.artist),
            path = uri.toString(),
            durationMs = durationMs,
            cover = cover.orEmpty(),
            playlistId = task.playlistId,
        )
    }

    private fun report(
        throttle: ProgressThrottle,
        id: Long,
        engine: String,
        title: String?,
        progress: Float,
        status: String = DownloadStatus.RUNNING,
    ) {
        if (!throttle.shouldEmit(progress)) return
        // Os dois motores avisam por callback comum, em thread de trabalho.
        runBlocking { queue.setProgress(id, progress, status, engine, title) }
        onProgress(title.orEmpty(), progress, status == DownloadStatus.PROCESSING)
    }

    companion object {
        private const val TAG = "DownloadRunner"
        private const val NEWPIPE = "newpipe"
        private const val YTDLP = "yt-dlp"
        private const val HTTP = "http"
        private const val FFMPEG = "ffmpeg"
        const val SEARCH_PREFIX = "ytsearch1:"

        fun sanitizeFileName(name: String): String {
            val clean = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim()
            // Mesmo limite em bytes do yt-dlp, sem partir um caractere ao meio.
            var out = clean.take(180)
            while (out.toByteArray().size > 180) out = out.dropLast(1)
            if (out.lastOrNull()?.isHighSurrogate() == true) out = out.dropLast(1)
            return out.trim().ifBlank { "media" }
        }
    }
}
