package com.lumenconnection.stream.convert

/**
 * O que vira o quê, e com quais argumentos do ffmpeg. Mesma tabela do computador
 * (`src/download/engine/models.rs` e `images.rs`), menos documentos, que ficam lá.
 */
object Conversion {

    enum class Kind { AUDIO, VIDEO, IMAGE }

    /**
     * Um pedido de conversão. Viaja no campo `format` da fila de downloads, e por
     * isso ganha de graça progresso, cancelamento e nova tentativa.
     */
    data class Spec(val format: String, val options: List<String> = emptyList()) {
        fun encode() = PREFIX + (listOf(format) + options).joinToString(":")

        companion object {
            private const val PREFIX = "CONVERT:"

            fun isTask(format: String) = format.startsWith(PREFIX)

            fun parse(format: String): Spec? {
                if (!isTask(format)) return null
                val parts = format.removePrefix(PREFIX).split(':')
                return Spec(parts.first(), parts.drop(1))
            }
        }
    }

    const val SMALL = "small"
    const val GIF_WIDTH = 480
    const val GIF_FPS = 12

    private val AUDIO_IN = setOf(
        "mp3", "m4a", "aac", "opus", "ogg", "oga", "wav", "flac", "wma", "aiff", "aif", "alac", "caf",
        "ac3", "eac3", "dts", "ape", "wv", "tta", "mka", "amr",
    )
    private val VIDEO_IN = setOf(
        "mp4", "mkv", "webm", "avi", "mov", "flv", "wmv", "m4v", "mpeg", "mpg", "3gp", "3g2", "ts", "mts",
        "m2ts", "vob", "ogv", "asf",
    )
    private val IMAGE_IN = setOf(
        "jpg", "jpeg", "png", "webp", "bmp", "tiff", "tif", "gif", "heic", "heif", "ico", "avif", "psd", "tga", "jp2",
    )

    val AUDIO_OUT = listOf("mp3", "m4a", "aac", "opus", "ogg", "wav", "flac", "aiff")
    val VIDEO_OUT = listOf("mp4", "mkv", "webm", "avi", "mov")
    private val IMAGE_OUT = listOf("jpg", "png", "webp", "avif", "gif", "bmp", "tiff", "ico", "pdf")

    /** As que podem trazer transparência. */
    private val ALPHA = setOf("png", "webp", "gif", "psd", "tif", "tiff", "avif", "ico", "tga")

    fun kindOf(ext: String): Kind? = when (ext.lowercase()) {
        in AUDIO_IN -> Kind.AUDIO
        in VIDEO_IN -> Kind.VIDEO
        in IMAGE_IN -> Kind.IMAGE
        else -> null
    }

    /** Saídas que servem a todos os arquivos escolhidos. GIF é imagem, mas se mexe: também vira vídeo. */
    fun formatsFor(extensions: List<String>): List<String> {
        val each = extensions.map { ext ->
            when (kindOf(ext)) {
                Kind.AUDIO -> AUDIO_OUT
                Kind.VIDEO -> VIDEO_OUT + listOf("gif", "mp3", "m4a", "wav")
                Kind.IMAGE -> if (ext.equals("gif", true)) listOf("mp4", "webm") + IMAGE_OUT else IMAGE_OUT
                null -> emptyList()
            }
        }
        return each.reduceOrNull { all, next -> all.filter { it in next } }.orEmpty()
    }

    /** Tudo que vai entre a entrada e o arquivo de saída. */
    fun args(inputExt: String, spec: Spec): List<String> {
        val ext = inputExt.lowercase()
        return when (val out = spec.format) {
            in AUDIO_OUT -> audio(out)
            in VIDEO_OUT -> video(out, spec.options.firstOrNull().orEmpty(), fromGif = ext == "gif")
            "gif" -> gif(spec.options, fromImage = kindOf(ext) == Kind.IMAGE)
            else -> image(ext, out)
        }
    }

    private fun audio(out: String): List<String> = buildList {
        addAll(listOf("-vn", "-map_metadata", "0"))
        // AAC e Opus recusam disposições como "5.1(side)", comum em AC-3.
        if (out in setOf("m4a", "aac", "opus")) {
            addAll(listOf("-af", "aformat=channel_layouts=mono|stereo|2.1|quad|5.0|5.1|6.1|7.1"))
        }
        addAll(
            when (out) {
                "mp3" -> listOf("-c:a", "libmp3lame", "-q:a", "2")
                "m4a", "aac" -> listOf("-c:a", "aac", "-b:a", "192k")
                "opus" -> listOf("-c:a", "libopus", "-b:a", "160k")
                "ogg" -> listOf("-c:a", "libvorbis", "-q:a", "5")
                "wav" -> listOf("-c:a", "pcm_s16le")
                "flac" -> listOf("-c:a", "flac")
                else -> emptyList()
            }
        )
    }

    private fun video(out: String, quality: String, fromGif: Boolean): List<String> = buildList {
        val height = quality.toIntOrNull()
        // Lado par e 4:2:0: sem isso boa parte dos players não abre. Nunca amplia.
        val scale = if (height != null) "scale=-2:'trunc(min($height,ih)/2)*2'"
        else "scale=trunc(iw/2)*2:trunc(ih/2)*2"
        addAll(listOf("-map_metadata", "0", "-sn", "-dn", "-vf", "$scale,setsar=1,format=yuv420p"))
        val small = quality == SMALL
        when (out) {
            "webm" -> addAll(
                listOf(
                    "-c:v", "libvpx-vp9", "-crf", if (small) "40" else "33", "-b:v", "0",
                    "-deadline", "realtime", "-cpu-used", "6", "-row-mt", "1",
                )
            )
            "avi" -> addAll(listOf("-c:v", "mpeg4", "-q:v", if (small) "8" else "4"))
            else -> addAll(listOf("-c:v", "libx264", "-crf", if (small) "28" else "23", "-preset", "veryfast"))
        }
        if (fromGif) {
            add("-an")
        } else {
            val (codec, rate) = when (out) {
                "webm" -> "libopus" to "128k"
                "avi" -> "libmp3lame" to "160k"
                else -> "aac" to "160k"
            }
            addAll(listOf("-c:a", codec, "-b:a", rate, "-ac", "2"))
        }
        if (out == "mp4" || out == "mov") addAll(listOf("-movflags", "+faststart"))
    }

    private fun gif(options: List<String>, fromImage: Boolean): List<String> {
        // Imagem parada não aguenta o filtro de quadros: ele engole o único que há.
        val width = if (fromImage) 0 else options.getOrNull(0)?.toIntOrNull() ?: GIF_WIDTH
        val fps = if (fromImage) 0 else options.getOrNull(1)?.toIntOrNull() ?: GIF_FPS
        val filter = buildString {
            if (fps > 0) append("fps=$fps,")
            if (width > 0) append("scale='min($width,iw)':-1:flags=lanczos,")
            append("split[a][b];[a]palettegen[p];[b][p]paletteuse")
        }
        return listOf("-an", "-vf", filter)
    }

    private fun image(ext: String, out: String): List<String> = buildList {
        val alpha = ext in ALPHA
        when (out) {
            "jpg" -> {
                // JPG não tem transparência: sem o fundo branco, ela vira preto.
                if (alpha) {
                    add("-filter_complex")
                    add(
                        "[0:v]format=rgba,split[s][b];[b]drawbox=t=fill:c=white:replace=1[w];" +
                            "[w][s]overlay=format=auto,format=yuvj444p"
                    )
                }
                addAll(listOf("-q:v", "4"))
            }
            "webp" -> {
                // Sem pedir, o ffmpeg escolhe um formato de cor sem transparência.
                if (alpha) addAll(listOf("-vf", "format=yuva420p"))
                addAll(listOf("-quality", "92"))
            }
            "avif" -> {
                // A transparência do AVIF é um segundo fluxo, em cinza.
                if (alpha) {
                    add("-filter_complex")
                    add("[0:v]format=yuva444p,split[s][b];[s]format=yuv420p[c];[b]alphaextract,format=gray[m]")
                    addAll(listOf("-map", "[c]", "-map", "[m]"))
                } else {
                    addAll(listOf("-vf", "format=yuv420p"))
                }
                addAll(listOf("-c:v", "libaom-av1", "-still-picture", "1", "-cpu-used", "6", "-crf", "14"))
            }
            // O Windows só aceita ICO quadrado de até 256 px.
            "ico" -> addAll(
                listOf(
                    "-vf",
                    "scale='min(256,iw)':'min(256,ih)':force_original_aspect_ratio=decrease,format=rgba," +
                        "pad='max(iw,ih)':'max(iw,ih)':-1:-1:color=#00000000",
                    "-c:v", "png",
                )
            )
        }
        // GIF para WebP continua animado; nos outros fica o primeiro quadro.
        if (ext == "gif" && out == "webp") {
            addAll(listOf("-loop", "0"))
        } else {
            addAll(listOf("-frames:v", "1"))
            if (out in setOf("jpg", "png", "bmp", "tiff")) addAll(listOf("-update", "1"))
        }
    }
}
