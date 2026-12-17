package com.lumenconnection.stream.download

import android.net.Uri
import java.io.File

/** Link que já é o arquivo de uma imagem: baixa o original, sem passar pelo yt-dlp. */
object DirectImage {

    private val EXTENSIONS = setOf(
        "gif", "jpg", "jpeg", "png", "webp", "avif", "bmp", "tif", "tiff", "ico", "heic", "heif", "svg",
    )
    private val GIPHY_ID = Regex("[A-Za-z0-9]{6,}")

    /** Só pelo nome; quem confirma é o conteúdo (há páginas terminadas em ".jpg"). */
    fun looksLike(url: String): Boolean {
        val uri = Uri.parse(url.trim())
        return uri.scheme?.lowercase() in setOf("http", "https") &&
            uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase() in EXTENSIONS
    }

    /** O GIF original por trás de uma página do Giphy ("…/gifs/nome-do-gif-ID"). */
    fun giphyOriginal(url: String): String? {
        val uri = Uri.parse(url.trim())
        if (uri.host !in setOf("giphy.com", "www.giphy.com")) return null
        val (section, slug) = uri.pathSegments.takeIf { it.size >= 2 } ?: return null
        if (section !in setOf("gifs", "stickers", "embed")) return null
        val id = slug.substringAfterLast('-')
        return if (GIPHY_ID.matches(id)) "https://i.giphy.com/$id.gif" else null
    }

    fun title(url: String): String =
        Uri.parse(url.trim()).lastPathSegment.orEmpty().substringBeforeLast('.').trim().ifEmpty { "imagem" }

    /** Tipo pelos primeiros bytes: sites servem WebP com nome .jpg. */
    fun sniff(file: File): String? {
        val bytes = ByteArray(1024)
        val n = file.inputStream().use { it.read(bytes) }
        return if (n <= 0) null else sniff(bytes.copyOf(n))
    }

    internal fun sniff(bytes: ByteArray): String? {
        val head = String(bytes, Charsets.ISO_8859_1)
        fun brand(vararg names: String) = head.startsWith("ftyp", 4) && names.any { head.startsWith(it, 8) }
        return when {
            head.startsWith("GIF8") -> "gif"
            head.startsWith("\u00FF\u00D8\u00FF") -> "jpg"
            head.startsWith("\u0089PNG") -> "png"
            head.startsWith("RIFF") && head.startsWith("WEBP", 8) -> "webp"
            brand("avif", "avis") -> "avif"
            brand("heic", "heix", "mif1", "hevc") -> "heic"
            head.startsWith("BM") -> "bmp"
            head.startsWith("II*\u0000") || head.startsWith("MM\u0000*") -> "tiff"
            head.startsWith("\u0000\u0000\u0001\u0000") -> "ico"
            head.contains("<svg", true) && !head.contains("<html", true) -> "svg"
            else -> null
        }
    }
}
