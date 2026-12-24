package com.lumenconnection.stream.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import com.lumenconnection.stream.library.Recap
import com.lumenconnection.stream.ui.theme.LumenColors
import com.lumenconnection.stream.ui.theme.mix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Imagens para compartilhar, desenhadas aqui: nada passa pela internet. */
object Cards {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    private const val MARGIN = 96f

    private fun canvas(draw: Canvas.() -> Unit): Bitmap =
        Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).also { Canvas(it).draw() }

    private fun Canvas.sky(top: Color, bottom: Color) = drawRect(
        0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
        Paint().apply { shader = LinearGradient(0f, 0f, 0f, HEIGHT.toFloat(), top.toArgb(), bottom.toArgb(), Shader.TileMode.CLAMP) },
    )

    private fun ink(size: Float, color: Color, bold: Boolean = true) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color.toArgb()
        typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
    }

    private fun block(text: String, paint: TextPaint, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL) =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, WIDTH - 2 * MARGIN.toInt())
            .setAlignment(align).setLineSpacing(0f, 1.15f).build()

    private fun Canvas.put(layout: StaticLayout, y: Float) {
        save()
        translate(MARGIN, y)
        layout.draw(this)
        restore()
    }

    /** O trecho escolhido, com o nome da música embaixo. */
    fun lyric(lines: List<String>, title: String, artist: String, from: Color, to: Color): Bitmap = canvas {
        // A cor da capa pode ser clara: escurecida, o branco sempre se lê.
        sky(mix(from, Color.Black, 0.35f), mix(to, Color.Black, 0.6f))
        val text = lines.joinToString("\n")
        var size = 84f
        var body = block(text, ink(size, Color.White))
        while (body.height > HEIGHT - 460 && size > 30) {
            size -= 4
            body = block(text, ink(size, Color.White))
        }
        put(body, (HEIGHT - 260 - body.height) / 2f)
        drawRect(MARGIN, HEIGHT - 236f, MARGIN + 72, HEIGHT - 230f, Paint().apply { color = 0xCCFFFFFF.toInt() })
        fun line(s: String, paint: TextPaint, y: Float) = drawText(fit(s, paint), MARGIN, y, paint)
        line(title, ink(42f, Color.White), HEIGHT - 160f)
        line(artist, ink(34f, Color.White.copy(alpha = 0.8f), bold = false), HEIGHT - 108f)
        val brand = ink(28f, Color.White.copy(alpha = 0.7f))
        drawText("Volumen", WIDTH - MARGIN - brand.measureText("Volumen"), HEIGHT - 108f, brand)
    }

    private fun fit(s: String, paint: TextPaint): String {
        val room = WIDTH - 2 * MARGIN - 180
        if (paint.measureText(s) <= room) return s
        return s.take(paint.breakText(s, true, room, null)) + "…"
    }

    class Poster(val presents: String, val name: String, val summary: String, val anthem: String)

    /** A retrospectiva como cartaz de festival: os mais ouvidos em letras maiores. */
    fun festival(recap: Recap, text: Poster, c: LumenColors): Bitmap = canvas {
        val high = mix(c.card, c.accent, 0.10f)
        val dusk = mix(c.card, c.accent, 0.55f)
        sky(high, dusk)
        drawCircle(WIDTH / 2f, 300f, 250f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mix(high, c.accent, 0.30f).toArgb() })

        fun center(y: Float, s: String, size: Float, color: Color): Float {
            // Encolhe até caber; um nome enorme não vira reticências.
            val paint = ink(size, color)
            while (paint.measureText(s) > WIDTH - 110 && paint.textSize > 18) paint.textSize -= 2
            drawText(s, (WIDTH - paint.measureText(s)) / 2, y + paint.textSize, paint)
            return y + paint.textSize * 1.32f
        }
        center(70f, text.presents, 30f, c.muted)
        center(120f, "FESTIVAL", 46f, c.accentText)
        center(178f, text.name.uppercase(), 122f, c.text)
        center(336f, text.summary, 31f, c.text)

        var y = 440f
        var left = recap.artists.map { it.name.uppercase() }
        for ((n, size) in listOf(1 to 108f, 2 to 62f, 3 to 46f, 4 to 36f)) {
            if (left.isEmpty()) break
            y = center(y, left.take(n).joinToString("  •  "), size, if (n == 1) c.accentText else c.text) + 14
            left = left.drop(n)
        }
        recap.tracks.firstOrNull()?.let {
            val at = maxOf(y + 20, 900f)
            center(at, text.anthem, 30f, c.muted)
            center(at + 44, "“${it.name}”", 48f, c.text)
        }
        // O palco: os mais ouvidos como equalizador no chão.
        val bars = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mix(dusk, c.accent, 0.6f).toArgb() }
        val most = recap.tracks.maxOfOrNull { it.plays } ?: 0
        val step = WIDTH / 30f
        for (i in 0 until 30) {
            val plays = recap.tracks.getOrNull((i * 7 + 3) % 10)?.plays ?: 0
            val h = 24 + if (most > 0) 170f * plays / most else 0f
            drawRoundRect(RectF(i * step + 5, HEIGHT - h, (i + 1) * step - 5, HEIGHT + 20f), 10f, 10f, bars)
        }
    }

    /** Grava a imagem e devolve o endereço que outro app pode abrir. */
    suspend fun save(context: Context, bitmap: Bitmap, name: String): String = withContext(Dispatchers.IO) {
        val file = File(File(context.cacheDir, "cards").apply { mkdirs() }, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.cards", file).toString()
    }

    suspend fun share(context: Context, bitmap: Bitmap, name: String) {
        val uri = save(context, bitmap, name)
        withContext(Dispatchers.Main) { shareFile(context, uri, "image/png") }
    }
}
