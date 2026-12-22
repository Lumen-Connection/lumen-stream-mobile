package com.lumenconnection.stream.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import com.lumenconnection.stream.R
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Temas com cenário, os mesmos do desktop (`src/ui/skins.rs`): um viajante que
 * leva a música até o fim da linha, um rastro, a chegada e um fundo.
 *
 * O que vem no app é desenhado aqui. A pessoa pode trocar o viajante e o fundo
 * por imagens dela, que ficam só no aparelho.
 */
enum class Skin(val id: String) {
    BlueHour("blue-hour"),
    YellowFog("yellow-fog"),
    RedHeist("red-heist"),
    Reactor("reactor"),
    NightCity("night-city"),
    SandPlague("sand-plague");

    companion object {
        fun of(paletteId: String): Skin? = entries.firstOrNull { it.id == paletteId }
    }
}

/** O cenário em uso e se o fundo pode ser desenhado (em alto contraste, não). */
data class Scene(val skin: Skin, val backdrop: Boolean)

val LocalScene = staticCompositionLocalOf<Scene?> { null }

/** Fonte dos títulos, entre as que todo Android tem. */
fun Skin.titleFont(): FontFamily = when (this) {
    Skin.RedHeist -> FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))
    Skin.Reactor, Skin.SandPlague -> FontFamily.Serif
    // A fonte da interface do jogo (OFL, em assets/licenses).
    Skin.NightCity -> FontFamily(
        Font(R.font.rajdhani_medium, FontWeight.Normal),
        Font(R.font.rajdhani_bold, FontWeight.Bold),
    )
    Skin.BlueHour -> FontFamily.SansSerif
    Skin.YellowFog -> FontFamily(Typeface.create("sans-serif-black", Typeface.NORMAL))
}

// ----------------------------------------------------------- imagens da pessoa

/** Uma imagem escolhida pela pessoa. [dim] é quanto a cor do tema a cobre no fundo. */
class SkinImage(val bitmap: ImageBitmap, val dim: Float)

/** Uma imagem clara precisa de muita cobertura para o texto se ler; uma escura sumiria. */
fun dimFor(mean: Float): Float = (0.2f + mean * 1.6f).coerceIn(0.4f, 0.76f)

object SkinImages {
    /** Muda a cada troca: quem desenha relê. */
    var version by mutableIntStateOf(0)
        private set

    private fun file(context: Context, skin: Skin, background: Boolean) =
        File(context.filesDir, "skins/${skin.id}${if (background) "-bg" else ""}.img")

    fun has(context: Context, skin: Skin): Boolean =
        file(context, skin, false).exists() || file(context, skin, true).exists()

    private fun decode(file: File, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    fun load(context: Context, skin: Skin, background: Boolean): SkinImage? {
        val bitmap = decode(file(context, skin, background), if (background) 2048 else 384) ?: return null
        val small = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
        val pixels = IntArray(32 * 32).also { small.getPixels(it, 0, 32, 0, 0, 32, 32) }
        val mean = pixels.map { px ->
            ((px shr 16 and 0xFF) * 3 + (px shr 8 and 0xFF) * 6 + (px and 0xFF)) / 10f
        }.average().toFloat() / 255f
        return SkinImage(bitmap.asImageBitmap(), dimFor(mean))
    }

    /** Copia a imagem escolhida para o app. `false` se não for uma imagem. */
    fun save(context: Context, skin: Skin, background: Boolean, uri: Uri): Boolean = runCatching {
        val target = file(context, skin, background)
        target.parentFile?.mkdirs()
        val temp = File(target.path + ".tmp")
        context.contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use(input::copyTo) }
        val ok = decode(temp, 64) != null && temp.renameTo(target)
        if (!ok) temp.delete() else version++
        ok
    }.getOrDefault(false)

    fun clear(context: Context, skin: Skin) {
        file(context, skin, false).delete()
        file(context, skin, true).delete()
        version++
    }
}

@Composable
fun rememberSkinImage(skin: Skin, background: Boolean): SkinImage? {
    val context = LocalContext.current
    val version = SkinImages.version
    var image by remember(skin, background, version) { mutableStateOf<SkinImage?>(null) }
    LaunchedEffect(skin, background, version) {
        image = withContext(Dispatchers.IO) { SkinImages.load(context, skin, background) }
    }
    return image
}

// ----------------------------------------------------------------- desenhos

private fun polygon(points: List<Offset>) = Path().apply {
    moveTo(points[0].x, points[0].y)
    for (p in points.drop(1)) lineTo(p.x, p.y)
    close()
}

private fun diamond(c: Offset, halfW: Float, halfH: Float) = polygon(listOf(
    c + Offset(0f, -halfH), c + Offset(halfW, 0f), c + Offset(0f, halfH), c + Offset(-halfW, 0f),
))

private fun hexagon(c: Offset, r: Float) = polygon(
    List(6) { c + Offset(cos(it * PI / 3).toFloat() * r, sin(it * PI / 3).toFloat() * r) },
)

/** As duas cores de neon que acompanham o amarelo da cidade. */
internal val NeonCyan = Color(0xFF00E5FF)
internal val NeonRed = Color(0xFFFF2A6D)

/** Prédios do fundo: começo e largura em fração da largura, altura em fração da altura. */
private val SKYLINE = listOf(
    Triple(0.10f, 0.10f, 0.13f), Triple(0.22f, 0.13f, 0.22f), Triple(0.37f, 0.08f, 0.17f),
    Triple(0.47f, 0.11f, 0.30f), Triple(0.60f, 0.10f, 0.19f), Triple(0.72f, 0.12f, 0.26f),
    Triple(0.85f, 0.07f, 0.35f), Triple(0.93f, 0.08f, 0.15f),
)

private val ROMAN = listOf("XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI")

private fun glyphWidth(letter: Char) = if (letter == 'I') 1.0f else 1.8f

/** Traços (x0, y0, x1, y1) de uma letra romana no anel do relógio. */
private fun glyph(letter: Char): List<List<Float>> = when (letter) {
    'I' -> listOf(listOf(0.5f, -12.9f, 0.5f, -10.5f))
    'V' -> listOf(listOf(0.2f, -12.9f, 0.9f, -10.5f), listOf(0.9f, -10.5f, 1.6f, -12.9f))
    else -> listOf(listOf(0.2f, -12.9f, 1.6f, -10.5f), listOf(1.6f, -12.9f, 0.2f, -10.5f))
}

/** A parte já tocada da linha, de [from] até [to]. */
fun DrawScope.skinTrail(skin: Skin, from: Float, to: Float, y: Float, c: LumenColors) {
    if (to - from < 1f) return
    val u = 1.dp.toPx()
    fun bar(half: Float, color: Color) =
        drawRect(color, Offset(from, y - half * u), Size(to - from, half * 2 * u))
    when (skin) {
        Skin.BlueHour -> {
            val wave = Path().apply {
                moveTo(from, y)
                var x = from
                while (x < to) {
                    x = min(x + 2 * u, to)
                    lineTo(x, y + sin((x - from) / (16 * u) * 2 * PI).toFloat() * 2.5f * u)
                }
            }
            drawPath(wave, c.accent, style = Stroke(2 * u, cap = StrokeCap.Round))
        }
        Skin.YellowFog -> {
            var x = from
            while (x < to) {
                drawRect(c.accent, Offset(x, y - 2.5f * u), Size(min(5 * u, to - x), 5 * u))
                x += 7 * u
            }
        }
        Skin.RedHeist -> {
            var x = from
            while (x < to) {
                val end = min(x + 7 * u, to)
                drawPath(
                    polygon(listOf(
                        Offset(x + 3 * u, y - 3.5f * u), Offset(end + 3 * u, y - 3.5f * u),
                        Offset(end, y + 3.5f * u), Offset(x, y + 3.5f * u),
                    )),
                    c.accent,
                )
                x += 10 * u
            }
        }
        Skin.Reactor -> {
            bar(5f, c.accent.copy(alpha = 0.18f))
            bar(2.5f, c.accent)
            bar(0.75f, mix(c.accent, Color.White, 0.7f))
        }
        Skin.NightCity -> {
            // Blocos cortados em diagonal, como as barras da interface do jogo.
            bar(0.5f, NeonRed.copy(alpha = 0.6f))
            var x = from
            while (x < to) {
                val end = min(x + 8 * u, to)
                drawPath(
                    polygon(listOf(
                        Offset(x + 3 * u, y - 4 * u), Offset(end + 3 * u, y - 4 * u),
                        Offset(end, y + 2 * u), Offset(x, y + 2 * u),
                    )),
                    c.accent,
                )
                drawRect(NeonCyan, Offset(x, y + 4 * u), Size(min(5 * u, to - x), u))
                x += 11 * u
            }
            drawRect(NeonCyan, Offset(to - 2 * u, y - 7 * u), Size(2 * u, 14 * u))
        }
        Skin.SandPlague -> {
            // Pincelada de tinta, de espessura irregular, com as horas riscadas.
            var x = from
            while (x < to) {
                val half = (1.6f + abs(sin(x / u * 0.21f)) * 1.6f) * u
                drawRect(c.accent, Offset(x, y - half), Size(min(3.2f * u, to - x), half * 1.8f))
                x += 3 * u
            }
            var tick = from + 14 * u
            while (tick < to) {
                drawLine(
                    c.text.copy(alpha = 0.75f), Offset(tick + 1.5f * u, y - 6.5f * u),
                    Offset(tick - 1.5f * u, y + 6.5f * u), 1.4f * u,
                )
                tick += 22 * u
            }
        }
    }
}

/** O fim da linha, onde o viajante chega. */
fun DrawScope.skinGoal(skin: Skin, at: Offset, c: LumenColors) {
    val u = 1.dp.toPx()
    val line = Stroke(1.5f * u)
    when (skin) {
        Skin.BlueHour -> drawCircle(c.muted, 5.5f * u, at, style = line)
        Skin.YellowFog -> {
            drawCircle(c.muted, 2 * u, at)
            drawCircle(c.muted, 6 * u, at, style = line)
        }
        Skin.RedHeist -> {
            drawPath(diamond(at, 6 * u, 6 * u), c.muted, style = line)
            drawCircle(c.accent, 1.8f * u, at)
        }
        Skin.Reactor -> {
            drawPath(hexagon(at, 7 * u), c.muted, style = line)
            drawCircle(c.accent, 2 * u, at)
        }
        Skin.NightCity -> {
            for (side in listOf(-1f, 1f)) {
                val x = at.x + side * 6 * u
                val corner = Path().apply {
                    moveTo(x - side * 3.5f * u, at.y - 6 * u)
                    lineTo(x, at.y - 6 * u)
                    lineTo(x, at.y + 6 * u)
                    lineTo(x - side * 3.5f * u, at.y + 6 * u)
                }
                drawPath(corner, c.muted, style = line)
            }
            drawCircle(NeonCyan, 1.8f * u, at)
        }
        Skin.SandPlague -> {
            drawCircle(c.muted, 7 * u, at, style = line)
            drawLine(c.muted, at, at + Offset(0f, -5.5f * u), 1.5f * u)
            drawLine(c.accent, at, at + Offset(3.5f * u, 2 * u), 1.5f * u)
        }
    }
}

/** A imagem da pessoa cabe numa caixa deitada, com contorno branco que a separa do fundo. */
private fun DrawScope.userTraveler(art: ImageBitmap, at: Offset, s: Float) {
    val fit = min(70.dp.toPx() / art.width, 36.dp.toPx() / art.height) * s / 1.25f
    val size = IntSize((art.width * fit).roundToInt(), (art.height * fit).roundToInt())
    fun draw(off: Offset, filter: ColorFilter?) = drawImage(
        art,
        dstOffset = IntOffset(
            (at.x + off.x - size.width / 2f).roundToInt(),
            (at.y + off.y - size.height / 2f).roundToInt(),
        ),
        dstSize = size,
        colorFilter = filter,
        filterQuality = FilterQuality.Medium,
    )
    val rim = 1.4f * s * 1.dp.toPx()
    for (i in 0 until 8) {
        val angle = i * PI / 4
        draw(Offset(cos(angle).toFloat() * rim, sin(angle).toFloat() * rim), ColorFilter.tint(Color.White))
    }
    draw(Offset.Zero, null)
}

/** O que anda na linha, centrado em [at]. [s] é a escala (1,25 no player). */
fun DrawScope.skinTraveler(skin: Skin, at: Offset, s: Float, c: LumenColors, art: ImageBitmap?) {
    if (art != null) {
        userTraveler(art, at, s)
        return
    }
    val u = s * 1.dp.toPx()
    fun v(x: Float, y: Float) = at + Offset(x * u, y * u)
    fun line(a: Offset, b: Offset, width: Float, color: Color) = drawLine(color, a, b, width * u)
    fun box(left: Float, top: Float, right: Float, bottom: Float, radius: Float, color: Color) =
        drawRoundRect(
            color, v(left, top), Size((right - left) * u, (bottom - top) * u), CornerRadius(radius * u),
        )
    when (skin) {
        Skin.BlueHour -> {
            val blue = mix(c.accent, Color.White, 0.12f)
            // [turn] é a fração de volta a partir das doze; [y] negativo aponta para fora.
            fun polar(turn: Float, x: Float, y: Float): Offset {
                val angle = turn * 2 * PI
                val cos = cos(angle).toFloat()
                val sin = sin(angle).toFloat()
                return v(x * cos - y * sin, x * sin + y * cos)
            }
            drawCircle(mix(c.bg, Color.Black, 0.5f), 14 * u, at)
            drawCircle(blue, 14 * u, at, style = Stroke(1.3f * u))
            drawCircle(blue, 9.6f * u, at, style = Stroke(0.9f * u))
            ROMAN.forEachIndexed { hour, numeral ->
                val turn = hour / 12f
                // Mais compridas em 12, 3, 6 e 9.
                val tip = if (hour % 3 == 0) -17.4f else -16.2f
                drawPath(
                    polygon(listOf(polar(turn, -1.1f, -14.3f), polar(turn, 0f, tip), polar(turn, 1.1f, -14.3f))),
                    blue,
                )
                // Numerais no anel, com o pé virado para o centro.
                var x = -numeral.sumOf { glyphWidth(it).toDouble() }.toFloat() / 2
                for (letter in numeral) {
                    for ((x0, y0, x1, y1) in glyph(letter)) {
                        line(polar(turn, x + x0, y0), polar(turn, x + x1, y1), 0.55f, blue)
                    }
                    x += glyphWidth(letter)
                }
            }
            // Ponteiro quase na meia-noite e o dos segundos no onze.
            val midnight = -7f / 360f
            drawPath(
                polygon(listOf(
                    polar(midnight, -0.5f, 0f), polar(midnight, -1.5f, -6.4f), polar(midnight, 0f, -9.6f),
                    polar(midnight, 1.5f, -6.4f), polar(midnight, 0.5f, 0f),
                )),
                blue,
            )
            line(polar(-1f / 12f, 0f, 3f), polar(-1f / 12f, 0f, -9.3f), 0.7f, blue)
            drawCircle(blue, 1.4f * u, at)
        }
        Skin.YellowFog -> {
            line(v(0f, -7f), v(-7f, -13f), 1.5f, c.text)
            line(v(0f, -7f), v(7f, -13f), 1.5f, c.text)
            line(v(-8f, 8f), v(-8f, 11f), 2f, c.accent)
            line(v(8f, 8f), v(8f, 11f), 2f, c.accent)
            box(-13f, -7f, 13f, 9f, 4f, c.accent)
            box(-10f, -4.5f, 5f, 6.5f, 3f, c.bg)
            line(v(-8f, -0.5f), v(3f, -0.5f), 1f, c.muted)
            line(v(-6f, 3f), v(1f, 3f), 1f, c.accent)
            drawCircle(c.bg, 1.6f * u, v(9f, -2f))
            drawCircle(c.bg, 1.6f * u, v(9f, 3f))
        }
        Skin.RedHeist -> {
            listOf(-5f to 11f, 0f to 16f, 5f to 9f).forEach { (y, len) ->
                line(v(-13f - len, y + 2f), v(-13f, y), 1.5f, c.accent)
            }
            val card = polygon(listOf(v(-12f, -6f), v(10f, -10f), v(13f, 6f), v(-9f, 10f)))
            drawPath(card, Color(0xFFFFF7F5))
            drawPath(card, c.accent, style = Stroke(1.5f * u))
            drawPath(diamond(v(0.5f, 0f), 4.5f * u, 6 * u), c.accent)
        }
        Skin.Reactor -> {
            // No traço do logo do Volumen: formas grossas e chapadas, o olho
            // quadrado da cobra e o cabo que termina num elo, como o corpo enrolado.
            val body = mix(c.accent, Color.White, 0.7f)
            val edge = Stroke(1.4f * u)
            box(-15f, -2.2f, -7f, 2.2f, 0f, body)
            drawRoundRect(
                body, v(-21f, -3.6f), Size(6 * u, 7.2f * u), CornerRadius(3 * u), style = Stroke(2.6f * u),
            )
            val blade = polygon(listOf(v(-5f, -5f), v(21f, -5f), v(28f, 0f), v(21f, 5f), v(-5f, 5f)))
            drawPath(blade, c.bg, style = edge)
            drawPath(blade, body)
            drawRoundRect(c.bg, v(-8.7f, -10.7f), Size(6.4f * u, 21.4f * u), CornerRadius(2.5f * u))
            box(-8f, -10f, -3f, 10f, 2f, c.accent)
            box(1f, -1.8f, 4.6f, 1.8f, 0f, c.bg)
            line(v(8f, 0f), v(19f, 0f), 1.8f, c.accent)
        }
        Skin.NightCity -> {
            line(v(-24f, -3f), v(-15f, -3f), 1.3f, NeonRed)
            line(v(-29f, 1f), v(-15f, 1f), 1.3f, NeonRed)
            for (x in listOf(-10f, 11f)) {
                drawCircle(c.bg, 5.5f * u, v(x, 5f))
                drawCircle(c.text, 5.5f * u, v(x, 5f), style = Stroke(2 * u))
                drawCircle(NeonCyan, 1.5f * u, v(x, 5f))
            }
            line(v(11f, 5f), v(7f, -4f), 1.8f, c.text)
            val body = polygon(listOf(v(-13f, -2f), v(3f, -7f), v(10f, -5f), v(13f, 1f), v(4f, 3f), v(-7f, 3f)))
            drawPath(body, c.bg, style = Stroke(2.4f * u))
            drawPath(body, c.accent)
            line(v(3f, -5f), v(10f, -2.5f), 1.8f, NeonCyan)
            line(v(-9f, 0f), v(1f, 0f), 1f, c.bg)
        }
        Skin.SandPlague -> {
            val leather = mix(c.bg, c.text, 0.3f)
            val bone = mix(c.text, c.bg, 0.08f)
            drawCircle(leather, 9 * u, v(-4f, 0f))
            box(-10f, -14f, 2f, -7f, 2f, leather)
            line(v(-16f, -7f), v(8f, -7f), 2.6f, leather)
            line(v(-10f, -8.8f), v(2f, -8.8f), 1.4f, c.accent)
            val beak = polygon(listOf(v(0f, -4.5f), v(8f, -3.5f), v(20f, 7.5f), v(0f, 4.5f)))
            drawPath(beak, c.bg, style = Stroke(2 * u))
            drawPath(beak, bone)
            line(v(6f, 0f), v(14f, 4.5f), 0.8f, leather)
            drawCircle(c.bg, 3.2f * u, v(-1f, -2f))
            drawCircle(c.accent, 3.2f * u, v(-1f, -2f), style = Stroke(1.4f * u))
        }
    }
}

/**
 * Onde olhar quando a tela em pé corta uma imagem deitada: 0 é a esquerda,
 * 1 a direita.
 */
private fun Skin.focus(): Float = when (this) {
    Skin.BlueHour -> 0.18f
    Skin.RedHeist -> 0.55f
    Skin.Reactor -> 0.67f
    Skin.YellowFog -> 0.2f
    Skin.NightCity -> 0.75f
    Skin.SandPlague -> 0.5f
}

private fun DrawScope.userBackdrop(skin: Skin, image: SkinImage, c: LumenColors) {
    val art = image.bitmap
    val scale = max(size.width / art.width, size.height / art.height)
    val w = (size.width / scale).roundToInt().coerceIn(1, art.width)
    val h = (size.height / scale).roundToInt().coerceIn(1, art.height)
    val x = (art.width * skin.focus() - w / 2f).roundToInt().coerceIn(0, art.width - w)
    drawImage(
        art,
        srcOffset = IntOffset(x, (art.height - h) / 2),
        srcSize = IntSize(w, h),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
    )
    when (skin) {
        // Pouca cobertura: o amarelo é o que se quer ver.
        Skin.NightCity -> drawRect(
            Brush.horizontalGradient(listOf(c.bg.copy(alpha = 0.40f), c.bg.copy(alpha = 0.10f))),
        )
        // A arte já é escura; coberta como as outras, o vermelho sumiria.
        Skin.SandPlague -> drawRect(c.bg.copy(alpha = 0.25f))
        else -> drawRect(c.bg.copy(alpha = image.dim))
    }
}

/** Bordas escurecidas, filete duplo, poeira e os doze dias marcados no pé. */
private fun DrawScope.plagueFrame(c: LumenColors) {
    val u = 1.dp.toPx()
    val edge = Color.Black.copy(alpha = 0.75f)
    val deep = min(size.width, size.height) * 0.2f
    val fade = listOf(edge, Color.Transparent)
    val back = listOf(Color.Transparent, edge)
    drawRect(Brush.verticalGradient(fade, 0f, deep), size = Size(size.width, deep))
    drawRect(
        Brush.verticalGradient(back, size.height - deep, size.height),
        Offset(0f, size.height - deep), Size(size.width, deep),
    )
    drawRect(Brush.horizontalGradient(fade, 0f, deep), size = Size(deep, size.height))
    drawRect(
        Brush.horizontalGradient(back, size.width - deep, size.width),
        Offset(size.width - deep, 0f), Size(deep, size.height),
    )
    for ((inset, alpha) in listOf(4 * u to 0.75f, 8 * u to 0.35f)) {
        drawRect(
            c.accent.copy(alpha = alpha), Offset(inset, inset),
            Size(size.width - inset * 2, size.height - inset * 2), style = Stroke(u),
        )
    }
    for (day in 0 until 12) {
        val x = size.width / 2 - 66 * u + day * 12 * u
        val base = size.height - 9 * u
        drawLine(c.text.copy(alpha = 0.45f), Offset(x, base), Offset(x + 2 * u, base - 8 * u), 2 * u)
    }
    for (n in 0 until 50) {
        val at = Offset(size.width * (n * 0.618f % 1f), size.height * (n * 0.414f % 1f))
        drawCircle(c.text.copy(alpha = 0.14f), (0.8f + (n % 3) * 0.5f) * u, at)
    }
}

/** Moldura por cima do fundo, tanto do desenho quanto da imagem da pessoa. */
private fun DrawScope.skinOverlay(skin: Skin, c: LumenColors) {
    if (skin == Skin.SandPlague) plagueFrame(c)
    if (skin != Skin.NightCity) return
    val u = 1.dp.toPx()
    var y = 0f
    while (y < size.height) {
        drawRect(Color.Black.copy(alpha = 0.13f), Offset(0f, y), Size(size.width, u))
        y += 4 * u
    }
    val inset = 5 * u
    val arm = 24 * u
    for ((x, dx) in listOf(inset to 1f, size.width - inset to -1f)) {
        for ((cy, dy) in listOf(inset to 1f, size.height - inset to -1f)) {
            val corner = Offset(x, cy)
            drawLine(c.accent.copy(alpha = 0.8f), corner, corner + Offset(dx * arm, 0f), 2 * u)
            drawLine(c.accent.copy(alpha = 0.8f), corner, corner + Offset(0f, dy * arm), 2 * u)
        }
    }
    for (n in 0 until 24) {
        val x = size.width / 2 - 96 * u + n * 8 * u
        val tall = if (n % 6 == 0) 8 * u else 4 * u
        drawLine(NeonRed.copy(alpha = 0.7f), Offset(x, inset), Offset(x, inset + tall), u)
    }
}

/** O desenho discreto do app, atrás do conteúdo. */
private fun DrawScope.drawnBackdrop(skin: Skin, c: LumenColors) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    fun tint(alpha: Float) = c.accent.copy(alpha = alpha)
    when (skin) {
        Skin.BlueHour -> {
            val moon = Offset(w * 0.85f, h * 0.14f)
            drawCircle(tint(0.09f), w * 0.36f, moon, style = Stroke(w * 0.05f))
            drawCircle(tint(0.14f), w * 0.52f, moon, style = Stroke(2 * u))
            for (n in 0 until 5) {
                val base = h - (24 + n * 26) * u
                val wave = Path().apply {
                    var x = 0f
                    moveTo(0f, base + sin(n * 1.3f) * 9 * u)
                    while (x < w) {
                        x += 8 * u
                        lineTo(x, base + sin(x / (180 * u) * 2 * PI + n * 1.3).toFloat() * 9 * u)
                    }
                }
                drawPath(wave, tint(0.14f - n * 0.022f), style = Stroke(1.5f * u))
            }
        }
        Skin.YellowFog -> {
            var y = 0f
            while (y < h) {
                drawRect(tint(0.045f), Offset(0f, y), Size(w, 1.5f * u))
                y += 6 * u
            }
            listOf(0.22f to 0.09f, 0.58f to 0.14f, 0.86f to 0.07f).forEach { (at, tall) ->
                drawRect(tint(0.03f), Offset(0f, h * at), Size(w, h * tall))
            }
        }
        Skin.RedHeist -> {
            val slant = h * 0.3f
            listOf(Triple(0.30f, 0.14f, 0.16f), Triple(0.12f, 0.05f, 0.26f), Triple(0.0f, 0.1f, 0.10f))
                .forEach { (fromRight, wide, alpha) ->
                    val x = w * (1 - fromRight)
                    drawPath(
                        polygon(listOf(
                            Offset(x, 0f), Offset(x + w * wide, 0f),
                            Offset(x + w * wide - slant, h), Offset(x - slant, h),
                        )),
                        tint(alpha),
                    )
                }
            // Retícula que some para longe do canto.
            for (row in 0 until 12) for (col in 0 until 12 - row) {
                drawCircle(
                    tint(0.22f),
                    4.5f * u * (1 - (row + col) / 13f),
                    Offset(w - (14 + col * 18) * u, h - (14 + row * 18) * u),
                )
            }
        }
        Skin.Reactor -> {
            listOf(
                listOf(0.52f, 0.012f, 0.55f, 0.14f), listOf(0.62f, 0.05f, 0.80f, 0.06f),
                listOf(0.72f, 0.008f, 0.95f, 0.18f), listOf(0.80f, 0.07f, 0.65f, 0.05f),
                listOf(0.90f, 0.02f, 0.88f, 0.10f), listOf(0.96f, 0.006f, 0.45f, 0.16f),
            ).forEach { (x, wide, tall, alpha) ->
                val top = h * (1 - tall)
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, tint(alpha)), startY = top, endY = h),
                    Offset(w * x, top),
                    Size(w * wide, h - top),
                )
            }
            val core = Offset(w * 0.8f, h * 0.86f)
            listOf(Triple(0.2f, 2f, 0.22f), Triple(0.32f, 10f, 0.06f), Triple(0.44f, 1f, 0.16f))
                .forEach { (r, width, alpha) ->
                    drawPath(hexagon(core, w * r), tint(alpha), style = Stroke(width * u))
                }
        }
        Skin.NightCity -> {
            // Sol cortado em fatias atrás dos prédios.
            val sun = Offset(w * 0.7f, h * 0.68f)
            val r = w * 0.26f
            drawCircle(NeonRed.copy(alpha = 0.10f), r, sun)
            for (n in 0 until 5) {
                drawRect(c.bg, Offset(sun.x - r, sun.y + r * 0.17f * n), Size(r * 2, (2 + n) * u))
            }
            SKYLINE.forEachIndexed { i, (x, wide, tall) ->
                val top = h * (1 - tall)
                drawRect(tint(0.05f), Offset(w * x, top), Size(w * wide, h - top))
                drawLine(tint(0.3f), Offset(w * x, top), Offset(w * (x + wide), top), 1.5f * u)
                val color = (if (i % 2 == 0) NeonCyan else NeonRed).copy(alpha = 0.3f)
                var y = top + 10 * u
                while (y < h - 6 * u) {
                    drawRect(color, Offset(w * (x + wide / 2) - 2 * u, y), Size(4 * u, 2 * u))
                    y += 16 * u
                }
            }
        }
        Skin.SandPlague -> {
            // O grande relógio.
            val center = Offset(w * 0.72f, h * 0.22f)
            val r = w * 0.42f
            drawCircle(tint(0.10f), r, center)
            drawCircle(c.bg.copy(alpha = 0.75f), r * 0.7f, center)
            drawCircle(tint(0.35f), r, center, style = Stroke(3 * u))
            drawCircle(tint(0.3f), r * 0.93f, center, style = Stroke(u))
            fun polar(turn: Float, x: Float, y: Float): Offset {
                val angle = turn * 2 * PI
                val cos = cos(angle).toFloat()
                val sin = sin(angle).toFloat()
                return center + Offset(x * cos - y * sin, x * sin + y * cos) * (r / 14f)
            }
            for (n in 0 until 60) {
                val turn = n / 60f
                val from = if (n % 5 == 0) -13f else -13.5f
                drawLine(tint(0.3f), polar(turn, 0f, from), polar(turn, 0f, -14f), u)
            }
            ROMAN.forEachIndexed { hour, numeral ->
                val turn = hour / 12f
                var x = -numeral.sumOf { glyphWidth(it).toDouble() }.toFloat() / 2
                for (letter in numeral) {
                    for ((x0, y0, x1, y1) in glyph(letter)) {
                        drawLine(tint(0.45f), polar(turn, x + x0, y0 + 1), polar(turn, x + x1, y1 + 1), 2 * u)
                    }
                    x += glyphWidth(letter)
                }
            }
            drawLine(tint(0.3f), center, polar(-0.09f, 0f, -9f), 3 * u)
            drawLine(tint(0.3f), center, polar(0.31f, 0f, -6.5f), 4 * u)
            // Capim da estepe, sempre igual: o desenho não pode tremer.
            for (n in 0 until (w / (9 * u)).toInt()) {
                val root = Offset(n * 9 * u, h)
                val tall = (16 + abs(sin(n * 2.3f)) * 26) * u
                val lean = sin(n * 1.7f) * 9 * u
                drawLine(tint(0.22f), root, root + Offset(lean, -tall), u)
            }
        }
    }
}

/** Fundo do tema em uso, quando ele tem um: a imagem da pessoa ou o desenho do app. */
@Composable
fun Modifier.skinBackdrop(): Modifier {
    val scene = LocalScene.current?.takeIf { it.backdrop } ?: return this
    val c = Lumen.colors
    val image = rememberSkinImage(scene.skin, background = true)
    return drawBehind {
        val area = Rect(Offset.Zero, size)
        clipRect(area.left, area.top, area.right, area.bottom) {
            if (image != null) userBackdrop(scene.skin, image, c) else drawnBackdrop(scene.skin, c)
            skinOverlay(scene.skin, c)
        }
    }
}
