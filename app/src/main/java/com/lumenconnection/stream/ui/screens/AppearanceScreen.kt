package com.lumenconnection.stream.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.LumenButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.lumenconnection.stream.ui.theme.Skin
import com.lumenconnection.stream.ui.theme.SkinImages
import com.lumenconnection.stream.ui.theme.rememberSkinImage
import com.lumenconnection.stream.ui.theme.skinTrail
import com.lumenconnection.stream.ui.theme.skinTraveler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.config.Appearance
import com.lumenconnection.stream.config.ThemeMode
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.LumenTextField
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.SubpageHeader
import com.lumenconnection.stream.ui.Swatch
import com.lumenconnection.stream.ui.SwitchRow
import com.lumenconnection.stream.ui.theme.Accents
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.theme.Palette
import com.lumenconnection.stream.ui.theme.Palettes
import com.lumenconnection.stream.ui.theme.colorFromHex
import com.lumenconnection.stream.ui.theme.lumenColors
import com.lumenconnection.stream.ui.theme.paletteOrDefault
import com.lumenconnection.stream.ui.theme.toHex
import kotlinx.coroutines.launch

/** Os temas, as cores de destaque e o conforto de leitura. Tudo vale na hora. */
@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val settings = Graph.settings
    val scope = rememberCoroutineScope()
    val appearance by settings.appearance.collectAsStateWithLifecycle(Appearance())
    val dark = when (appearance.mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = paletteOrDefault(if (dark) appearance.darkPalette else appearance.lightPalette, dark)
    // A galeria mostra os temas do modo em uso: escolher um claro no escuro não mudaria nada.
    val shown = remember(dark) { Palettes.filter { it.isDark == dark } }
    val portuguese = LocalConfiguration.current.locales[0].language == "pt"

    Column(Modifier.fillMaxSize()) {
        SubpageHeader(stringResource(R.string.settings_appearance), onBack)
        LazyVerticalGrid(
            GridCells.Adaptive(minSize = 148.dp),
            contentPadding = PaddingValues(Lumen.dimens.margin, 0.dp, Lumen.dimens.margin, 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Choices(
                    listOf(
                        ThemeMode.SYSTEM to R.string.settings_theme_system,
                        ThemeMode.DARK to R.string.settings_theme_dark,
                        ThemeMode.LIGHT to R.string.settings_theme_light,
                    ),
                    appearance.mode,
                ) { scope.launch { settings.setThemeMode(it) } }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { AccentCard(appearance, palette, portuguese) }
            Skin.of(palette.id)?.let { skin ->
                item(span = { GridItemSpan(maxLineSpan) }) { SceneCard(skin) }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionTitle(
                    stringResource(
                        if (dark) R.string.appearance_dark_themes else R.string.appearance_light_themes, shown.size,
                    )
                )
            }
            items(shown, key = { it.id }) { option ->
                PaletteCard(option, if (portuguese) option.name else option.nameEn, option.id == palette.id) {
                    scope.launch { settings.setPalette(option.id, option.isDark) }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                LumenCard {
                    SwitchRow(
                        stringResource(R.string.settings_high_contrast),
                        appearance.highContrast,
                        stringResource(R.string.settings_high_contrast_hint),
                    ) { scope.launch { settings.setHighContrast(it) } }
                    SwitchRow(stringResource(R.string.settings_compact), appearance.compact) {
                        scope.launch { settings.setCompact(it) }
                    }
                    SwitchRow(
                        stringResource(R.string.settings_reduce_motion),
                        appearance.reduceMotion,
                        stringResource(R.string.settings_reduce_motion_hint),
                    ) { scope.launch { settings.setReduceMotion(it) } }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentCard(appearance: Appearance, palette: Palette, portuguese: Boolean) {
    val settings = Graph.settings
    val scope = rememberCoroutineScope()
    var custom by remember { mutableStateOf("") }
    LumenCard {
        Text(stringResource(R.string.appearance_accent), style = LumenText.body)
        Text(
            stringResource(R.string.appearance_accent_hint),
            style = LumenText.small,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Swatch(appearance.accent == null, stringResource(R.string.appearance_accent_theme), {
                scope.launch { settings.setAccent(null) }
            }) { Box(Modifier.fillMaxSize().background(palette.accent)) }
            Accents.forEach { option ->
                val hex = option.color.toHex()
                Swatch(
                    appearance.accent.equals(hex, ignoreCase = true),
                    if (portuguese) option.name else option.nameEn,
                    { scope.launch { settings.setAccent(hex) } },
                ) { Box(Modifier.fillMaxSize().background(option.color)) }
            }
        }
        Row(
            Modifier.padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LumenTextField(
                custom,
                { text ->
                    // Aceita com ou sem "#"; aplica assim que a cor fica completa.
                    val digits = text.filter { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }.take(6)
                    custom = if (digits.isEmpty()) "" else "#$digits"
                    if (digits.length == 6) scope.launch { settings.setAccent(custom.lowercase()) }
                },
                stringResource(R.string.appearance_accent_custom),
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colorFromHex(custom) ?: Lumen.colors.accent)
                    .border(1.dp, Lumen.colors.border, CircleShape),
            )
        }
        SwitchRow(
            stringResource(R.string.appearance_accent_cover),
            appearance.accentFromCover,
            stringResource(R.string.appearance_accent_cover_hint),
        ) { scope.launch { settings.setAccentFromCover(it) } }
        SwitchRow(
            stringResource(R.string.appearance_cover_pages),
            appearance.coverPages,
            stringResource(R.string.appearance_cover_pages_hint),
        ) { scope.launch { settings.setCoverPages(it) } }
        SwitchRow(
            stringResource(R.string.appearance_vinyl),
            appearance.vinyl,
            stringResource(R.string.appearance_vinyl_hint),
        ) { scope.launch { settings.setVinyl(it) } }
    }
}

/** Imagens da própria pessoa para o viajante e o fundo do tema em uso. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SceneCard(skin: Skin) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var background by remember { mutableStateOf(false) }
    var failed by remember(skin) { mutableStateOf(false) }
    val has = remember(skin, SkinImages.version) { SkinImages.has(context, skin) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val app = context.applicationContext
            failed = !withContext(Dispatchers.IO) { SkinImages.save(app, skin, background, uri) }
        }
    }
    fun choose(asBackground: Boolean) {
        background = asBackground
        pick.launch("image/*")
    }
    LumenCard {
        Text(stringResource(R.string.appearance_scene), style = LumenText.body)
        Text(
            stringResource(if (failed) R.string.appearance_scene_error else R.string.appearance_scene_hint),
            style = LumenText.small,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LumenButton(stringResource(R.string.appearance_scene_icon), { choose(false) }, kind = ButtonKind.Soft)
            LumenButton(stringResource(R.string.appearance_scene_background), { choose(true) }, kind = ButtonKind.Soft)
            if (has) {
                LumenButton(
                    stringResource(R.string.appearance_scene_remove),
                    { SkinImages.clear(context, skin) },
                    kind = ButtonKind.Soft,
                )
            }
        }
    }
}

/** Miniatura da interface pintada com o próprio tema: mostra a cor em uso, não uma amostra solta. */
@Composable
private fun PaletteCard(palette: Palette, name: String, selected: Boolean, onClick: () -> Unit) {
    val preview = remember(palette) { lumenColors(palette) }
    val shape = RoundedCornerShape(Lumen.dimens.radius)
    Column(
        Modifier
            .clip(shape)
            .background(preview.bg)
            .border(if (selected) 3.dp else 1.dp, if (selected) Lumen.colors.accentText else Lumen.colors.border, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(preview.card)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(preview.accent))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth(0.85f).height(5.dp).clip(CircleShape).background(preview.text))
                Box(Modifier.fillMaxWidth(0.55f).height(4.dp).clip(CircleShape).background(preview.muted))
            }
        }
        Skin.of(palette.id)?.let { skin ->
            val art = rememberSkinImage(skin, background = false)?.bitmap
            Canvas(Modifier.fillMaxWidth().height(22.dp)) {
                val y = size.height / 2
                val x = size.width * 0.55f
                drawLine(preview.border, Offset(0f, y), Offset(size.width, y), 3.dp.toPx())
                skinTrail(skin, 0f, x, y, preview)
                skinTraveler(skin, Offset(x, y), 0.7f, preview, art)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                style = LumenText.small.copy(color = preview.text),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(Icons.Rounded.CheckCircle, null, tint = preview.accentText, modifier = Modifier.size(18.dp))
            }
        }
    }
}
