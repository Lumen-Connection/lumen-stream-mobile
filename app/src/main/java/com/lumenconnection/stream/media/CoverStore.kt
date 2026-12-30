package com.lumenconnection.stream.media

import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import androidx.compose.ui.graphics.Color
import com.lumenconnection.stream.extractor.NewPipeDownloaderImpl
import com.lumenconnection.stream.ui.theme.vibrant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Capas das músicas, guardadas pelo app. Ficam aqui, e não só na internet, para a
 * biblioteca continuar com cara de biblioteca quando o aparelho está sem rede.
 */
object CoverStore {

    /** Suficiente para a tela cheia e pequeno o bastante para milhares de faixas. */
    private const val SIZE = 600

    private fun dir(context: Context) = File(context.filesDir, "covers").apply { mkdirs() }

    /** Grava a capa quadrada e devolve o caminho, ou nulo se os bytes não são imagem. */
    fun save(context: Context, bytes: ByteArray): String? {
        val jpeg = squareJpeg(bytes) ?: return null
        val file = File(dir(context), "${UUID.randomUUID()}.jpg")
        return runCatching { file.writeBytes(jpeg); file.absolutePath }.getOrNull()
    }

    fun download(context: Context, url: String): String? = runCatching {
        val request = Request.Builder().url(url).build()
        NewPipeDownloaderImpl.instance.client.newCall(request).execute().use { response ->
            if (response.isSuccessful) save(context, response.body.bytes()) else null
        }
    }.getOrNull()

    /** Apaga só o que é daqui: capa escolhida pelo usuário na galeria não é nossa. */
    fun delete(context: Context, path: String) {
        val file = File(path)
        if (path.isNotBlank() && file.parentFile == dir(context)) file.delete()
    }

    /** Cor viva da capa, para o destaque que acompanha a música. Nula se não houver. */
    suspend fun accentOf(path: String): Color? = withContext(Dispatchers.IO) {
        if (!File(path).isAbsolute) return@withContext null
        // Um punhado de pixels já diz a cor dominante.
        val options = BitmapFactory.Options().apply { inSampleSize = 16 }
        val small = BitmapFactory.decodeFile(path, options) ?: return@withContext null
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        vibrant(pixels)
    }

    /** O menor lado da imagem guardada; zero se não der para ler. */
    suspend fun sideOf(path: String): Int = withContext(Dispatchers.IO) {
        if (!File(path).isAbsolute) return@withContext 0
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        minOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(0)
    }

    /** A imagem escolhida, em pé e reduzida, para a pessoa enquadrar. */
    fun decodeForFraming(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val long = maxOf(bounds.outWidth, bounds.outHeight)
        if (minOf(bounds.outWidth, bounds.outHeight) <= 0) return null
        var sample = 1
        while (long / sample > SIZE * 3) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        // Foto de celular vem deitada, com a rotação numa etiqueta.
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val turn = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return source
        }
        val matrix = Matrix().apply { postRotate(turn) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /** O quadrado escolhido, pronto para [save]. */
    fun framed(source: Bitmap, frame: CoverFrame): ByteArray {
        val (left, top, side) = frame.crop(source.width, source.height)
        val part = Bitmap.createBitmap(source, left, top, side, side)
        return ByteArrayOutputStream().use {
            part.compress(Bitmap.CompressFormat.JPEG, 92, it)
            it.toByteArray()
        }
    }

    /** Miniatura de vídeo é 16:9; o centro é o que sobra numa capa. */
    fun squareJpeg(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val short = minOf(bounds.outWidth, bounds.outHeight)
        if (short <= 0) return null
        // Lê já reduzida: uma capa de 3000 px custaria 36 MB de memória à toa.
        val options = BitmapFactory.Options().apply {
            inSampleSize = generateSequence(1) { it * 2 }.takeWhile { short / it >= SIZE }.lastOrNull() ?: 1
        }
        val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val side = minOf(source.width, source.height)
        val out = minOf(side, SIZE)
        val square = Bitmap.createBitmap(out, out, Bitmap.Config.ARGB_8888)
        val left = (source.width - side) / 2
        val top = (source.height - side) / 2
        android.graphics.Canvas(square).drawBitmap(
            source,
            Rect(left, top, left + side, top + side),
            Rect(0, 0, out, out),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
        )
        return ByteArrayOutputStream().use {
            square.compress(Bitmap.CompressFormat.JPEG, 88, it)
            it.toByteArray()
        }
    }
}
