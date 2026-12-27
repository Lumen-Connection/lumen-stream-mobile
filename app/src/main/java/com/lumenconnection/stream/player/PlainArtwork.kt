package com.lumenconnection.stream.player

import android.graphics.Bitmap
import androidx.collection.LruCache
import androidx.core.graphics.ColorUtils
import java.io.ByteArrayOutputStream

/**
 * Gera a capa da notificação e da tela de bloqueio para a faixa sem imagem.
 *
 * É a mesma cor chapada que a interface mostra; sem isso, a faixa apareceria
 * sem capa nenhuma.
 */
object PlainArtwork {

    private const val SIZE = 512
    private val cache = LruCache<String, ByteArray>(16)

    fun forColors(hex1: String, hex2: String): ByteArray? {
        val key = "$hex1|$hex2"
        cache.get(key)?.let { return it }

        val c1 = parseColor(hex1) ?: return null
        val c2 = parseColor(hex2) ?: return null

        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(ColorUtils.blendARGB(c1, c2, 0.5f))

        val bytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        bitmap.recycle()
        cache.put(key, bytes)
        return bytes
    }

    private fun parseColor(hex: String): Int? = runCatching {
        val clean = hex.removePrefix("#")
        when (clean.length) {
            6 -> (0xFF000000L or clean.toLong(16)).toInt()
            8 -> clean.toLong(16).toInt()
            else -> null
        }
    }.getOrNull()
}
