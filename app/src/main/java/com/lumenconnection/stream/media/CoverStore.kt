package com.lumenconnection.stream.media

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
        if (!path.startsWith('/')) return@withContext null
        // Um punhado de pixels já diz a cor dominante.
        val options = BitmapFactory.Options().apply { inSampleSize = 16 }
        val small = BitmapFactory.decodeFile(path, options) ?: return@withContext null
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        vibrant(pixels)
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
