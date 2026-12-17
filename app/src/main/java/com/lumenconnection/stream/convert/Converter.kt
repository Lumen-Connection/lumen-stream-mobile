package com.lumenconnection.stream.convert

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap
import com.lumenconnection.stream.media.LocalImport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** Leva os arquivos da pessoa até o ffmpeg e deixa o resultado em [dir], uma pasta só deste trabalho. */
class Converter(
    private val context: Context,
    private val dir: File,
    private val isCancelled: () -> Boolean,
    private val onProgress: (Float) -> Unit,
) {

    suspend fun convert(sources: List<Uri>, spec: Conversion.Spec): File = withContext(Dispatchers.IO) {
        val name = name(context, sources.first()).substringBeforeLast('.').ifBlank { "arquivo" }
        val out = File(dir, "saida/$name.${spec.format}")
        out.parentFile?.mkdirs()
        if (spec.format == "pdf") {
            pdf(sources, out)
        } else {
            val input = copyIn(sources.first(), 0)
            Ffmpeg.get(context).run(input, Conversion.args(input.extension, spec), out, isCancelled, onProgress)
        }
        out
    }

    /** O ffmpeg é outro processo e não enxerga `content://`: trabalha numa cópia. */
    private fun copyIn(uri: Uri, index: Int): File {
        val ext = extension(context, uri)
        val file = File(dir, "entrada$index.$ext")
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("cannot open $uri")
        input.use { from ->
            file.outputStream().use { to ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    if (isCancelled()) throw Ffmpeg.Cancelled()
                    val n = from.read(buffer)
                    if (n < 0) break
                    to.write(buffer, 0, n)
                }
            }
        }
        if (ext != "heic" && ext != "heif") return file
        // Foto HEIC vem em ladrilhos, que o ffmpeg não monta. O Android sim.
        val png = File(dir, "entrada$index.png")
        val bitmap = decode(file, MAX_PIXELS)
        png.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        file.delete()
        return png
    }

    private suspend fun pdf(sources: List<Uri>, out: File) = out.outputStream().buffered().use { stream ->
        val pdf = ImagePdf(stream)
        sources.forEachIndexed { index, uri ->
            if (isCancelled()) throw Ffmpeg.Cancelled()
            val file = copyIn(uri, index)
            val source = runCatching { decode(file, PAGE_PIXELS) }.getOrElse {
                // PSD, TIFF e afins: o ffmpeg abre, o Android não.
                val png = File(dir, "pagina$index.png")
                Ffmpeg.get(context)
                    .run(file, Conversion.args(file.extension, Conversion.Spec("png")), png, isCancelled)
                decode(png, PAGE_PIXELS)
            }
            // JPEG não tem transparência: sem o fundo branco, ela vira preto.
            val page = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            Canvas(page).apply {
                drawColor(Color.WHITE)
                drawBitmap(source, 0f, 0f, null)
            }
            source.recycle()
            val jpeg = ByteArrayOutputStream().also { page.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            pdf.page(jpeg.toByteArray(), page.width, page.height)
            page.recycle()
            file.delete()
            onProgress((index + 1f) / sources.size)
        }
        pdf.finish()
    }

    companion object {
        private const val MAX_PIXELS = 24_000_000L

        /** A4 a cerca de 200 pontos por polegada. */
        private const val PAGE_PIXELS = 4_000_000L

        private fun decode(file: File, maxPixels: Long): Bitmap {
            if (Build.VERSION.SDK_INT >= 28) {
                return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetSampleSize(sample(info.size.width, info.size.height, maxPixels))
                }
            }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            options.inSampleSize = sample(options.outWidth, options.outHeight, maxPixels)
            options.inJustDecodeBounds = false
            return BitmapFactory.decodeFile(file.path, options) ?: throw IOException("cannot decode ${file.name}")
        }

        internal fun sample(width: Int, height: Int, maxPixels: Long): Int {
            var s = 1
            while (width.toLong() / s * (height / s) > maxPixels) s *= 2
            return s
        }

        fun name(context: Context, uri: Uri): String =
            (runCatching { LocalImport.displayName(context, uri) }.getOrNull()
                ?: uri.lastPathSegment ?: "arquivo").substringAfterLast('/')

        /** Pelo nome; arquivos sem extensão, pelo tipo que o dono deles informa. */
        fun extension(context: Context, uri: Uri): String {
            val byName = name(context, uri).substringAfterLast('.', "").lowercase()
            if (Conversion.kindOf(byName) != null) return byName
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            return MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase() ?: byName
        }
    }
}
