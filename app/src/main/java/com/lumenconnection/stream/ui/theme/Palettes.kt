package com.lumenconnection.stream.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Temas do app: os mesmos do desktop (`src/ui/palettes.rs`), com os mesmos ids e a
 * mesma derivação de cores. Mudou lá, muda aqui.
 *
 * Cada tema são só seis cores; tudo o mais sai delas em [lumenColors], que
 * também garante que o texto seja legível em qualquer combinação.
 */
@Immutable
data class Palette(
    val id: String,
    val name: String,
    val nameEn: String,
    val bg: Color,
    val card: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val danger: Color,
) {
    val isDark: Boolean get() = luminance(bg) < 0.5f
}

const val DEFAULT_DARK = "lumen"
const val DEFAULT_LIGHT = "lumen-light"

private fun c(rgb: Long) = Color(0xFF000000L or rgb)

private fun p(
    id: String, name: String, nameEn: String,
    bg: Long, card: Long, text: Long, muted: Long, accent: Long, danger: Long,
) = Palette(id, name, nameEn, c(bg), c(card), c(text), c(muted), c(accent), c(danger))

val Palettes: List<Palette> = listOf(
    // Cores na ordem: fundo, cartão, texto, texto suave, destaque, perigo.
    p("lumen", "Volumen", "Volumen", 0x0b0c0a, 0x161815, 0xf2f3ee, 0xa3a89c, 0x2fe6c8, 0xff5d5d),
    p("lumen-amoled", "Preto absoluto", "Pure black", 0x000000, 0x0e0e10, 0xf5f5f7, 0xa1a1aa, 0x2fe6c8, 0xff5d5d),
    p("blue-hour", "Persona 3 Reload", "Persona 3 Reload", 0x07132b, 0x0f2147, 0xeaf4ff, 0x93b4dd, 0x3fc8ff, 0xff6f7d),
    p("yellow-fog", "Persona 4 Revival", "Persona 4 Revival", 0x17140a, 0x262111, 0xfff8dc, 0xc9bd88, 0xffd91a, 0xff6a4d),
    p("red-heist", "Persona 5 Royal", "Persona 5 Royal", 0x100809, 0x1f0d10, 0xfff7f5, 0xd3a8a8, 0xe5132d, 0xffb020),
    p("reactor", "Final Fantasy VII", "Final Fantasy VII", 0x0b0f14, 0x161d26, 0xe6fff0, 0x96b3a6, 0x6dff8a, 0xff6b5a),
    p("night-city", "Cyberpunk 2077", "Cyberpunk 2077", 0x0b0a12, 0x171424, 0xf2f6ff, 0xa7a3c2, 0xfcee0a, 0xff5470),
    p("sand-plague", "Pathologic 3", "Pathologic 3", 0x15110d, 0x241d17, 0xeee4d0, 0xb3a48c, 0xd8694a, 0xff8a7a),
    p("warm", "Vinil Quente", "Warm Vinyl", 0x1a1712, 0x2a2620, 0xf0ece4, 0xb8b0a2, 0xe8a44a, 0xe07070),
    p("ocean", "Oceano", "Ocean", 0x0d1520, 0x162338, 0xe4f0f8, 0xa0c0d8, 0x4aa8e8, 0xf07070),
    p("forest", "Floresta", "Forest", 0x121a12, 0x1f281f, 0xe8f0e8, 0xa8c0a8, 0x6bcf7f, 0xe57373),
    p("purple", "Roxo Noturno", "Night Purple", 0x15101a, 0x261c30, 0xf0e8f8, 0xc0a8d8, 0xc084fc, 0xf4718a),
    p("gray", "Cinza Moderno", "Modern Gray", 0x141414, 0x242424, 0xf5f5f5, 0xbdbdbd, 0xe0e0e0, 0xf26a67),
    p("sakura", "Sakura", "Sakura", 0x1a1216, 0x2a1d24, 0xfbeef3, 0xd0a9b9, 0xff8fb3, 0xff6b6b),
    p("cerrado", "Cerrado", "Cerrado", 0x17130f, 0x271f18, 0xf6ead9, 0xc4ab8c, 0xd98a3d, 0xe5694f),
    p("aurora", "Aurora", "Aurora", 0x0b1416, 0x142226, 0xe4f7f3, 0x93b9b3, 0x4fe0b5, 0xff7a85),
    p("catppuccin-mocha", "Catppuccin Mocha", "Catppuccin Mocha", 0x1e1e2e, 0x313244, 0xcdd6f4, 0xa6adc8, 0xcba6f7, 0xf38ba8),
    p("catppuccin-macchiato", "Catppuccin Macchiato", "Catppuccin Macchiato", 0x24273a, 0x363a4f, 0xcad3f5, 0xa5adcb, 0xf5a97f, 0xed8796),
    p("catppuccin-frappe", "Catppuccin Frappé", "Catppuccin Frappé", 0x303446, 0x414559, 0xc6d0f5, 0xa5adce, 0x8caaee, 0xe78284),
    p("dracula", "Dracula", "Dracula", 0x282a36, 0x343746, 0xf8f8f2, 0xa4adcb, 0xbd93f9, 0xff6e6e),
    p("nord", "Nord", "Nord", 0x2e3440, 0x3b4252, 0xeceff4, 0xb4bfd1, 0x88c0d0, 0xd0848c),
    p("gruvbox", "Gruvbox", "Gruvbox", 0x282828, 0x3c3836, 0xebdbb2, 0xbdae93, 0xfabd2f, 0xfb6a58),
    p("tokyo-night", "Tokyo Night", "Tokyo Night", 0x1a1b26, 0x24283b, 0xc0caf5, 0x9aa5ce, 0x7aa2f7, 0xf7768e),
    p("tokyo-storm", "Tokyo Storm", "Tokyo Storm", 0x24283b, 0x2f3549, 0xc0caf5, 0xa1abd1, 0xbb9af7, 0xf7768e),
    p("rose-pine", "Rosé Pine", "Rosé Pine", 0x191724, 0x26233a, 0xe0def4, 0x908caa, 0xebbcba, 0xeb6f92),
    p("rose-pine-moon", "Rosé Pine Moon", "Rosé Pine Moon", 0x232136, 0x393552, 0xe0def4, 0xa09cbc, 0xc4a7e7, 0xeb6f92),
    p("everforest", "Everforest", "Everforest", 0x2d353b, 0x3d484d, 0xd3c6aa, 0xa7b0a0, 0xa7c080, 0xe67e80),
    p("kanagawa", "Kanagawa", "Kanagawa", 0x1f1f28, 0x2a2a37, 0xdcd7ba, 0xa6a69c, 0x7e9cd8, 0xe46876),
    p("solarized-dark", "Solarized", "Solarized", 0x002b36, 0x073642, 0xeee8d5, 0x93a1a1, 0x2aa198, 0xe8635f),
    p("one-dark", "One Dark", "One Dark", 0x21252b, 0x2c313a, 0xd7dae0, 0x9da5b4, 0x61afef, 0xe06c75),
    p("monokai", "Monokai", "Monokai", 0x272822, 0x35362e, 0xf8f8f2, 0xb5b3a1, 0xa6e22e, 0xff5c8d),
    p("ayu-dark", "Ayu", "Ayu", 0x0d1017, 0x161b24, 0xdcdad3, 0x8b929d, 0xe6b450, 0xf07178),
    p("ayu-mirage", "Ayu Mirage", "Ayu Mirage", 0x1f2430, 0x2a3040, 0xdedcd6, 0x9ca4b0, 0xffcc66, 0xf28779),
    p("night-owl", "Night Owl", "Night Owl", 0x011627, 0x0d2a42, 0xd6deeb, 0x8fa7bb, 0x7fdbca, 0xff6b6b),
    p("synthwave", "Synthwave", "Synthwave", 0x1f1a2e, 0x2f2746, 0xfdf4ff, 0xb9a6d9, 0xff7edb, 0xfe6a75),
    p("github-dark", "GitHub", "GitHub", 0x0d1117, 0x161b22, 0xe6edf3, 0x8d96a0, 0x58a6ff, 0xf85149),
    p("flexoki", "Flexoki", "Flexoki", 0x100f0f, 0x1c1b1a, 0xe6e4d9, 0x9f9d96, 0xda702c, 0xd14d41),
    p("lumen-light", "Volumen", "Volumen", 0xf2f3ee, 0xffffff, 0x0b0c0a, 0x4a4d44, 0x0a7f6d, 0xc62828),
    p("warm-light", "Vinil Quente", "Warm Vinyl", 0xfaf6ef, 0xffffff, 0x1f1810, 0x5c4f3e, 0xb86e12, 0xb71c1c),
    p("ocean-light", "Oceano", "Ocean", 0xeef5fb, 0xffffff, 0x0c1824, 0x35566c, 0x0277bd, 0xc62828),
    p("forest-light", "Floresta", "Forest", 0xeef6ee, 0xffffff, 0x101a10, 0x3a5a3a, 0x2e7d32, 0xc62828),
    p("purple-light", "Roxo", "Purple", 0xf6f0fa, 0xffffff, 0x16101f, 0x4a3a62, 0x7b2cbf, 0xc2185b),
    p("gray-light", "Cinza Moderno", "Modern Gray", 0xf4f5f7, 0xffffff, 0x12141a, 0x3d4450, 0x2563eb, 0xc62828),
    p("sakura-light", "Sakura", "Sakura", 0xfdf2f6, 0xffffff, 0x2a141d, 0x6d4555, 0xc93a6e, 0xb3261e),
    p("catppuccin-latte", "Catppuccin Latte", "Catppuccin Latte", 0xeff1f5, 0xffffff, 0x4c4f69, 0x5c5f77, 0x8839ef, 0xd20f39),
    p("nord-light", "Nord", "Nord", 0xeceff4, 0xffffff, 0x2e3440, 0x4c566a, 0x4c6f99, 0xb23b47),
    p("gruvbox-light", "Gruvbox", "Gruvbox", 0xfbf1c7, 0xfff9e0, 0x3c3836, 0x665c54, 0xaf3a03, 0x9d0006),
    p("rose-pine-dawn", "Rosé Pine Dawn", "Rosé Pine Dawn", 0xfaf4ed, 0xfffaf3, 0x464261, 0x6a6783, 0xa8566b, 0xb4637a),
    p("everforest-light", "Everforest", "Everforest", 0xfdf6e3, 0xfffbef, 0x4a565e, 0x67736d, 0x6b7d00, 0xc9413e),
    p("solarized-light", "Solarized", "Solarized", 0xeee8d5, 0xfdf6e3, 0x073642, 0x586e75, 0x1a7f78, 0xc72b28),
    p("one-light", "One Light", "One Light", 0xf3f3f4, 0xffffff, 0x383a42, 0x5c5f68, 0x4078f2, 0xc9362b),
    p("ayu-light", "Ayu", "Ayu", 0xf4f5f6, 0xffffff, 0x45494f, 0x646a72, 0xb86a00, 0xd14343),
    p("github-light", "GitHub", "GitHub", 0xf6f8fa, 0xffffff, 0x1f2328, 0x59636e, 0x0969da, 0xcf222e),
    p("flexoki-light", "Flexoki", "Flexoki", 0xf2f0e5, 0xfffcf0, 0x100f0f, 0x575653, 0xbc5215, 0xaf3029),
)

private val ById = Palettes.associateBy { it.id }

/** Um id desconhecido (tema removido numa versão futura) cai no padrão, sem tela em branco. */
fun paletteOrDefault(id: String, dark: Boolean): Palette =
    ById[id]?.takeIf { it.isDark == dark } ?: ById.getValue(if (dark) DEFAULT_DARK else DEFAULT_LIGHT)

class AccentOption(val name: String, val nameEn: String, val color: Color)

val Accents: List<AccentOption> = listOf(
    AccentOption("Volumen", "Volumen", c(0x2fe6c8)),
    AccentOption("Laranja", "Orange", c(0xff5722)),
    AccentOption("Vermelho", "Red", c(0xef4444)),
    AccentOption("Coral", "Coral", c(0xfb7185)),
    AccentOption("Rosa", "Pink", c(0xec4899)),
    AccentOption("Fúcsia", "Fuchsia", c(0xd946ef)),
    AccentOption("Roxo", "Purple", c(0xa855f7)),
    AccentOption("Violeta", "Violet", c(0x8b5cf6)),
    AccentOption("Índigo", "Indigo", c(0x6366f1)),
    AccentOption("Azul", "Blue", c(0x3b82f6)),
    AccentOption("Céu", "Sky", c(0x0ea5e9)),
    AccentOption("Ciano", "Cyan", c(0x06b6d4)),
    AccentOption("Turquesa", "Teal", c(0x14b8a6)),
    AccentOption("Esmeralda", "Emerald", c(0x10b981)),
    AccentOption("Verde", "Green", c(0x22c55e)),
    AccentOption("Lima", "Lime", c(0x84cc16)),
    AccentOption("Amarelo", "Yellow", c(0xeab308)),
    AccentOption("Âmbar", "Amber", c(0xf59e0b)),
    AccentOption("Grafite", "Graphite", c(0x94a3b8)),
)

/** Todas as cores que a interface usa, já resolvidas. */
@Immutable
data class LumenColors(
    val dark: Boolean,
    val bg: Color,
    val bar: Color,
    val card: Color,
    val hover: Color,
    val input: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    /** Destaque como preenchimento (botões, barras). */
    val accent: Color,
    /** Destaque como texto/ícone: ajustado para ser lido sobre fundo e cartão. */
    val accentText: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val danger: Color,
) {
    /** Fundo do que está escolhido. Neutro: o destaque fica para a ação principal. */
    val selected: Color = mix(card, text, 0.20f)

    /** Capa das listas do app, que não têm imagem: um tom discreto do destaque. */
    val tile: Color = mix(card, accent, 0.30f)

    /**
     * Contorno do cartão só onde a cor dele não basta para separá-lo do fundo:
     * alto contraste e temas quase planos.
     */
    val cardLine: Color = if (contrast(bg, card) < 1.08f) border else Color.Transparent
}

private const val AA = 4.5f
private const val AA_LARGE = 3f

fun lumenColors(seed: Palette, accentOverride: Color? = null, highContrast: Boolean = false): LumenColors {
    val dark = seed.isDark
    // Em alto contraste o fundo vai ao extremo e o texto também; o destaque
    // do tema continua, que é o que dá identidade.
    val bg = if (!highContrast) seed.bg else if (dark) Color.Black else Color.White
    val card = if (!highContrast) seed.card else if (dark) Color(0xFF0A0A0A) else Color.White
    val textSeed = if (!highContrast) seed.text else if (dark) Color.White else Color.Black

    val bar = mix(bg, if (dark) Color.Black else seed.text, if (dark) 0.28f else 0.045f)
    val hover = mix(card, textSeed, if (dark) 0.08f else 0.07f)
    val input = mix(bg, card, if (dark) 0.65f else 1f)
    val border = mix(card, textSeed, if (highContrast) 0.75f else if (dark) 0.11f else 0.15f)
    val accent = accentOverride ?: seed.accent
    val accentSoft = mix(card, accent, if (dark) 0.20f else 0.14f)

    // O texto precisa ser lido no pior fundo em que aparece.
    val grounds = listOf(bg, card, bar, hover)
    val text = readable(textSeed, grounds, if (highContrast) 12f else 7f)
    val muted = readable(if (highContrast) mix(text, bg, 0.12f) else seed.muted, grounds, AA)
    return LumenColors(
        dark = dark,
        bg = bg,
        bar = bar,
        card = card,
        hover = hover,
        input = input,
        border = border,
        text = text,
        muted = muted,
        faint = readable(mix(muted, bg, 0.30f), grounds, if (highContrast) AA else AA_LARGE),
        accent = accent,
        accentText = readable(accent, grounds + accentSoft, AA),
        accentSoft = accentSoft,
        onAccent = onColor(accent),
        danger = readable(seed.danger, grounds, AA),
    )
}

/**
 * O tema banhado na cor de uma capa: continua claro ou escuro, e o contraste segue
 * garantido por [lumenColors]. Os números são os do desktop.
 */
fun Palette.bathed(cover: Color): Palette {
    val pole = if (isDark) Color.Black else Color.White
    val ground = mix(bg, mix(pole, cover, if (isDark) 0.28f else 0.16f), 0.88f)
    return copy(
        bg = ground,
        card = mix(card, mix(pole, cover, if (isDark) 0.42f else 0.07f), 0.88f),
        muted = mix(text, ground, 0.32f),
        accent = mix(cover, if (isDark) Color.White else Color.Black, 0.35f),
    )
}

/** Entre dois conjuntos de cores, para a troca de capa passar em vez de saltar. */
fun between(a: LumenColors, b: LumenColors, t: Float) = LumenColors(
    dark = b.dark,
    bg = mix(a.bg, b.bg, t),
    bar = mix(a.bar, b.bar, t),
    card = mix(a.card, b.card, t),
    hover = mix(a.hover, b.hover, t),
    input = mix(a.input, b.input, t),
    border = mix(a.border, b.border, t),
    text = mix(a.text, b.text, t),
    muted = mix(a.muted, b.muted, t),
    faint = mix(a.faint, b.faint, t),
    accent = mix(a.accent, b.accent, t),
    accentText = mix(a.accentText, b.accentText, t),
    accentSoft = mix(a.accentSoft, b.accentSoft, t),
    onAccent = mix(a.onAccent, b.onAccent, t),
    danger = mix(a.danger, b.danger, t),
)

/** Mistura em sRGB: `t = 0` devolve [a], `t = 1` devolve [b]. */
fun mix(a: Color, b: Color, t: Float): Color {
    fun ch(x: Float, y: Float) = ((x + (y - x) * t) * 255f).roundToInt().coerceIn(0, 255)
    return Color(ch(a.red, b.red), ch(a.green, b.green), ch(a.blue, b.blue))
}

/** Luminância relativa da WCAG 2. */
fun luminance(color: Color): Float {
    fun lin(s: Float) = if (s <= 0.04045f) s / 12.92f else ((s + 0.055f) / 1.055f).pow(2.4f)
    return 0.2126f * lin(color.red) + 0.7152f * lin(color.green) + 0.0722f * lin(color.blue)
}

/** Razão de contraste entre duas cores, de 1 a 21. */
fun contrast(a: Color, b: Color): Float {
    val (la, lb) = luminance(a) to luminance(b)
    return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
}

/**
 * Cor do rótulo sobre um preenchimento. Prefere branco enquanto ele passa do
 * mínimo para texto grande: é o que se espera num botão colorido em negrito.
 */
fun onColor(fill: Color): Color =
    if (contrast(Color.White, fill) >= AA_LARGE) Color.White else Color(0xFF141414)

/**
 * Aproxima [color] do branco ou do preto, o mínimo necessário para atingir [min]
 * de contraste em todos os [grounds]. Mantém o matiz sempre que possível.
 */
fun readable(color: Color, grounds: List<Color>, min: Float): Color {
    fun worst(x: Color) = grounds.minOf { contrast(x, it) }
    if (worst(color) >= min) return color
    val pole = if (worst(Color.White) >= worst(Color.Black)) Color.White else Color.Black
    return (1..50).firstNotNullOfOrNull { i ->
        mix(color, pole, i / 50f).takeIf { worst(it) >= min }
    } ?: pole
}

/**
 * Cor viva predominante de uma imagem, para o destaque acompanhar a capa.
 * Agrupa os pixels por matiz, ponderando por saturação e brilho; capas em preto
 * e branco devolvem nulo e o destaque do tema permanece.
 */
fun vibrant(pixels: IntArray): Color? {
    val bins = 24
    val weight = FloatArray(bins)
    val sum = Array(bins) { FloatArray(3) }
    for (px in pixels) {
        val r = px shr 16 and 0xFF
        val g = px shr 8 and 0xFF
        val b = px and 0xFF
        if (px ushr 24 <= 200) continue
        val (h, s, v) = rgbToHsv(r / 255f, g / 255f, b / 255f)
        if (s < 0.25f || v < 0.2f) continue
        val w = s * s * v
        val bin = (h * bins).toInt().coerceAtMost(bins - 1)
        weight[bin] += w
        sum[bin][0] += r * w
        sum[bin][1] += g * w
        sum[bin][2] += b * w
    }
    val total = weight.sum()
    if (total == 0f || total < pixels.size * 0.015f) return null
    val best = weight.indices.maxBy { weight[it] }
    val (h, s, v) = rgbToHsv(
        sum[best][0] / weight[best] / 255f,
        sum[best][1] / weight[best] / 255f,
        sum[best][2] / weight[best] / 255f,
    )
    return Color.hsv(h * 360f, s.coerceIn(0.5f, 0.85f), v.coerceIn(0.7f, 0.95f))
}

/** Matiz, saturação e brilho, todos de 0 a 1. */
fun rgbToHsv(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
    val hi = max(r, max(g, b))
    val d = hi - min(r, min(g, b))
    val h = when {
        d == 0f -> 0f
        hi == r -> ((g - b) / d).mod(6f)
        hi == g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } / 6f
    return Triple(h.mod(1f), if (hi == 0f) 0f else d / hi, hi)
}

fun Color.toHex(): String = "#%06x".format(toArgb() and 0xFFFFFF)

fun colorFromHex(hex: String?): Color? {
    val digits = hex?.trim()?.removePrefix("#") ?: return null
    if (digits.length != 6) return null
    return digits.toLongOrNull(16)?.let { c(it) }
}
