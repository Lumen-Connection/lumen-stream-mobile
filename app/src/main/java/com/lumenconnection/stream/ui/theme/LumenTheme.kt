package com.lumenconnection.stream.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.lumenconnection.stream.config.Appearance
import com.lumenconnection.stream.config.ThemeMode

/** Medidas da interface. O modo compacto aperta respiros, nunca o alvo de toque. */
@Immutable
data class LumenDimens(
    val gap: Dp,
    val gapSm: Dp,
    val gapLg: Dp,
    val margin: Dp,
    val row: Dp,
    val cover: Dp,
    val border: Dp,
    /** Temas de cantos quase retos. */
    val sharp: Boolean = false,
) {
    val radius: Dp get() = if (sharp) 2.dp else 14.dp
    val radiusSm: Dp get() = if (sharp) 1.dp else 10.dp

    /** Mínimo recomendado para o dedo, inclusive no modo compacto. */
    val touch: Dp get() = 48.dp
}

private fun dimens(compact: Boolean, highContrast: Boolean) = LumenDimens(
    gap = if (compact) 8.dp else 12.dp,
    gapSm = if (compact) 4.dp else 8.dp,
    gapLg = if (compact) 16.dp else 24.dp,
    margin = if (compact) 12.dp else 16.dp,
    row = if (compact) 52.dp else 62.dp,
    cover = if (compact) 40.dp else 48.dp,
    border = if (highContrast) 2.dp else 1.dp,
)

private val LocalColors = staticCompositionLocalOf { lumenColors(Palettes.first()) }
private val LocalDimens = staticCompositionLocalOf { dimens(compact = false, highContrast = false) }
private val LocalMotion = staticCompositionLocalOf { true }

object Lumen {
    val colors: LumenColors
        @Composable get() = LocalColors.current
    val dimens: LumenDimens
        @Composable get() = LocalDimens.current

    /** Falso quando a pessoa pediu menos movimento: nada gira nem desliza sozinho. */
    val motion: Boolean
        @Composable get() = LocalMotion.current
}

/** Escala tipográfica. Em sp: acompanha o tamanho de fonte do aparelho. */
object LumenText {
    @Composable
    private fun style(size: TextUnit, weight: FontWeight, color: Color, line: TextUnit) =
        TextStyle(fontSize = size, fontWeight = weight, color = color, lineHeight = line)

    /** Nos temas com cenário, títulos e nomes usam a fonte dele. */
    @Composable
    private fun TextStyle.themed(): TextStyle {
        val skin = LocalScene.current?.skin ?: return this
        val font = remember(skin) { skin.titleFont() }
        val styled = copy(fontFamily = font, fontStyle = if (skin == Skin.BlueHour) FontStyle.Italic else fontStyle)
        // A Rajdhani é miúda para o mesmo corpo da fonte do sistema.
        return if (skin == Skin.NightCity) styled.copy(fontSize = fontSize * 1.12f) else styled
    }

    /** Textos miúdos: só mudam de fonte onde o tema troca a tipografia inteira. */
    @Composable
    private fun TextStyle.themedSmall(): TextStyle =
        if (LocalScene.current?.skin in setOf(Skin.NightCity, Skin.SandPlague)) themed() else this

    val display: TextStyle
        @Composable get() = style(28.sp, FontWeight.ExtraBold, Lumen.colors.text, 34.sp).themed()
    val title: TextStyle
        @Composable get() = style(22.sp, FontWeight.Bold, Lumen.colors.text, 28.sp).themed()
    val section: TextStyle
        @Composable get() = style(17.sp, FontWeight.Bold, Lumen.colors.text, 22.sp).themed()
    val body: TextStyle
        @Composable get() = style(15.sp, FontWeight.Medium, Lumen.colors.text, 20.sp).themed()
    val small: TextStyle
        @Composable get() = style(13.sp, FontWeight.Normal, Lumen.colors.muted, 18.sp).themedSmall()
    val label: TextStyle
        @Composable get() = style(12.sp, FontWeight.SemiBold, Lumen.colors.muted, 16.sp).themedSmall()
}

/**
 * @param coverAccent cor tirada da capa que está tocando; só vale quando a opção
 *   correspondente está ligada.
 */
@Composable
fun LumenTheme(
    appearance: Appearance = Appearance(),
    coverAccent: Color? = null,
    content: @Composable () -> Unit,
) {
    val dark = when (appearance.mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = paletteOrDefault(if (dark) appearance.darkPalette else appearance.lightPalette, dark)
    val target = coverAccent?.takeIf { appearance.accentFromCover }
        ?: colorFromHex(appearance.accent)
        ?: palette.accent
    // De uma capa para a outra a cor passa, em vez de saltar.
    val accent by animateColorAsState(
        target, tween(if (appearance.reduceMotion) 0 else 450), label = "accent",
    )
    val colors = remember(palette, accent, appearance.highContrast) {
        lumenColors(palette, accent, appearance.highContrast)
    }

    // Os ícones das barras de sistema seguem o tema escolhido no app, não o do
    // aparelho: com tema claro sobre sistema escuro eles sumiriam no fundo.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(
        LocalColors provides colors,
        // A interface do Cyberpunk é feita de cantos quase retos.
        LocalDimens provides dimens(appearance.compact, appearance.highContrast).let {
            if (Skin.of(palette.id) in setOf(Skin.NightCity, Skin.SandPlague)) it.copy(sharp = true) else it
        },
        LocalMotion provides !appearance.reduceMotion,
        LocalScene provides Skin.of(palette.id)?.let { Scene(it, backdrop = !appearance.highContrast) },
    ) {
        MaterialTheme(colorScheme = materialScheme(colors), content = content)
    }
}

/** Para os componentes prontos do Material (diálogos, menus, chaves) herdarem o tema. */
private fun materialScheme(c: LumenColors) =
    (if (c.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = c.accent,
        onPrimary = c.onAccent,
        primaryContainer = c.accentSoft,
        onPrimaryContainer = c.accentText,
        secondary = c.accent,
        onSecondary = c.onAccent,
        secondaryContainer = c.accentSoft,
        onSecondaryContainer = c.accentText,
        background = c.bg,
        onBackground = c.text,
        surface = c.card,
        onSurface = c.text,
        surfaceVariant = c.hover,
        onSurfaceVariant = c.muted,
        surfaceContainerLowest = c.bg,
        surfaceContainerLow = c.card,
        surfaceContainer = c.card,
        surfaceContainerHigh = c.card,
        surfaceContainerHighest = c.hover,
        outline = c.muted,
        outlineVariant = c.border,
        error = c.danger,
        onError = onColor(c.danger),
    )
