package com.lumenconnection.stream.media

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Onde o quadrado da capa está na imagem, como no desktop (`ui/tag_editor.rs`).
 *
 * [zoom] 1 é o maior quadrado que cabe; [x] e [y] são o centro, em fração da
 * largura e da altura.
 */
data class CoverFrame(val zoom: Float = 1f, val x: Float = 0.5f, val y: Float = 0.5f) {

    private fun side(width: Int, height: Int): Float = min(width, height) / zoom

    /** Mantém o quadrado dentro da imagem. */
    fun clamped(width: Int, height: Int): CoverFrame {
        val z = zoom.coerceIn(1f, MAX_ZOOM)
        val half = min(width, height) / z / 2f
        return CoverFrame(
            z,
            x.coerceIn(half / width, 1f - half / width),
            y.coerceIn(half / height, 1f - half / height),
        )
    }

    /** Arrasta a imagem [dx], [dy] pixels de tela num quadro de [shown] de lado. */
    fun panned(dx: Float, dy: Float, shown: Float, width: Int, height: Int): CoverFrame {
        val scale = side(width, height) / shown
        return copy(x = x - dx * scale / width, y = y - dy * scale / height).clamped(width, height)
    }

    /** Canto esquerdo, topo e lado do recorte, em pixels. */
    fun crop(width: Int, height: Int): Triple<Int, Int, Int> {
        val side = side(width, height).roundToInt().coerceIn(1, min(width, height))
        val left = (x * width - side / 2f).roundToInt().coerceIn(0, width - side)
        val top = (y * height - side / 2f).roundToInt().coerceIn(0, height - side)
        return Triple(left, top, side)
    }

    companion object {
        const val MAX_ZOOM = 4f
    }
}
