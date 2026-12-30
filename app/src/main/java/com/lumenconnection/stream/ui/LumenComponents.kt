package com.lumenconnection.stream.ui

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import com.lumenconnection.stream.ui.theme.NeonCyan
import com.lumenconnection.stream.ui.theme.NeonRed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.lumenconnection.stream.ui.theme.LocalScene
import com.lumenconnection.stream.ui.theme.Skin
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.PlaylistEntity
import com.lumenconnection.stream.library.PlaylistTile
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.theme.colorFromHex
import com.lumenconnection.stream.ui.theme.mix
import com.lumenconnection.stream.ui.theme.onColor
import java.util.Locale

// --- Capas -------------------------------------------------------------------

/** Cor chapada das capas sem imagem: o meio-termo das duas cores guardadas no banco. */
fun coverFill(c1: String, c2: String): Color = mix(colorFromHex(c1) ?: Color.Gray, colorFromHex(c2) ?: Color.DarkGray, 0.5f)

/** Capa da faixa; preenche o espaço dado pelo [modifier]. */
@Composable
fun TrackCover(track: TrackEntity, modifier: Modifier = Modifier, radius: Dp = 8.dp) {
    val fill = coverFill(track.coverColor1, track.coverColor2)
    Box(
        modifier
            .clip(RoundedCornerShape(radius))
            .background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = onColor(fill).copy(alpha = 0.7f),
            modifier = Modifier.fillMaxSize(0.42f),
        )
        // Por cima da cor: enquanto carrega, ou se o arquivo sumiu, ele aparece.
        if (track.coverPath.isNotBlank()) CoverImage(track.coverPath)
    }
}

/** Capa de playlist: imagem própria, mosaico das quatro primeiras faixas ou cor. */
@Composable
fun PlaylistCover(
    playlist: PlaylistEntity,
    tiles: List<PlaylistTile>,
    modifier: Modifier = Modifier,
    radius: Dp = 8.dp,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(radius))
            .background(coverFill(playlist.coverColor1, playlist.coverColor2)),
    ) {
        when {
            playlist.coverImagePath.isNotBlank() -> CoverImage(playlist.coverImagePath)
            tiles.size >= 4 -> Column {
                tiles.take(4).chunked(2).forEach { pair ->
                    Row(Modifier.weight(1f)) {
                        pair.forEach { tile ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(coverFill(tile.coverColor1, tile.coverColor2)),
                            ) { if (tile.coverPath.isNotBlank()) CoverImage(tile.coverPath) }
                        }
                    }
                }
            }
            tiles.firstOrNull()?.coverPath?.isNotBlank() == true -> CoverImage(tiles.first().coverPath)
        }
    }
}

@Composable
private fun CoverImage(path: String) = AsyncImage(
    model = path,
    contentDescription = null,
    contentScale = ContentScale.Crop,
    modifier = Modifier.fillMaxSize(),
)

// --- Estrutura de página -------------------------------------------------------

/** Título de tela. Nos temas com cenário ganha a tipografia dele. */
@Composable
fun ScreenHeading(text: String, modifier: Modifier = Modifier, style: TextStyle = LumenText.display) {
    val c = Lumen.colors
    val skin = LocalScene.current?.skin
    // A sombra acompanha o tamanho: fixa, ela duplicava as letras pequenas.
    val drop = with(LocalDensity.current) { style.fontSize.toPx() } * 0.09f
    // O leitor de tela ouve a palavra inteira, não letra por letra.
    val spoken = modifier.clearAndSetSemantics {
        this.text = AnnotatedString(text)
        heading()
    }
    when (skin) {
        // Recortes: cada letra no seu pedaço de papel torto.
        Skin.RedHeist -> Row(spoken, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val ink = Color(0xFF100809)
            text.forEachIndexed { i, letter ->
                if (letter == ' ') {
                    Spacer(Modifier.width(8.dp))
                } else {
                    val (paper, type) = listOf(Color.White to ink, ink to Color.White, c.accent to Color.White, ink to Color.White)[i % 4]
                    Text(
                        letter.toString(),
                        style = style.copy(color = type),
                        softWrap = false,
                        modifier = Modifier
                            .rotate(listOf(-5f, 4f, -2f, 5f, -3f)[i % 5])
                            .background(paper)
                            .border(1.dp, if (paper == ink) Color.White else ink)
                            .padding(horizontal = 4.dp),
                    )
                }
            }
        }
        // Cores separadas, como num sinal com defeito.
        Skin.NightCity -> Column(spoken) {
            Box {
                val upper = text.uppercase()
                listOf(-drop to NeonCyan, drop to NeonRed, 0f to c.text).forEach { (shift, color) ->
                    Text(
                        upper,
                        modifier = Modifier.graphicsLayer { translationX = shift },
                        style = style.copy(color = color),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.width(84.dp).height(4.dp).background(c.accent))
                Box(Modifier.width(8.dp).height(4.dp).background(NeonCyan))
                Box(Modifier.width(24.dp).height(4.dp).background(NeonRed))
            }
        }
        // Mostrador ao lado, maiúsculas e uma pincelada vermelha.
        Skin.SandPlague -> Row(spoken, verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.padding(end = 8.dp).size(22.dp)) {
                val r = size.minDimension / 2 - 2.dp.toPx()
                val w = 2.5.dp.toPx()
                drawCircle(c.accent, r, style = Stroke(w))
                drawLine(c.accent, center, center + Offset(0f, -r * 0.75f), w)
                drawLine(c.accent, center, center + Offset(r * 1.2f, r * 1.2f), w)
            }
            Text(
                text.uppercase(),
                modifier = Modifier.drawBehind {
                    drawRect(c.accent, Offset(0f, size.height), Size(size.width, 4.dp.toPx()))
                },
                style = style.copy(letterSpacing = 2.sp, shadow = Shadow(Color.Black, Offset(drop, drop))),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Skin.Reactor -> Column(spoken) {
            Text(
                text.uppercase(),
                style = style.copy(letterSpacing = 3.sp, shadow = Shadow(Color.Black, Offset(drop, drop))),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier
                    .width(160.dp)
                    .height(2.dp)
                    .background(Brush.horizontalGradient(listOf(c.accent, Color.Transparent))),
            )
        }
        // Faixa na cor de destaque, com outra deslocada por trás.
        Skin.YellowFog -> Box(spoken.rotate(-2f)) {
            Box(Modifier.matchParentSize().offset(5.dp, 4.dp).background(c.text.copy(alpha = 0.85f)))
            Text(
                text.uppercase(),
                modifier = Modifier.background(c.accent).padding(horizontal = 12.dp, vertical = 2.dp),
                style = style.copy(color = c.onAccent),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Skin.BlueHour -> Text(
            text.uppercase(),
            modifier = spoken,
            style = style.copy(color = Color.White, shadow = Shadow(c.accent, Offset(drop, drop * 0.75f))),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        else -> Text(
            text,
            modifier = modifier.semantics { heading() },
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Título de uma tela aberta por cima das abas, com o botão de voltar. */
@Composable
fun SubpageHeader(
    title: String,
    onBack: () -> Unit,
    tint: Color = Lumen.colors.muted,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back), tint = tint, onClick = onBack)
        // Título comprido (nome de playlist) não vira recorte: cortaria letras.
        if (title.length <= 14) {
            ScreenHeading(title, Modifier.weight(1f).padding(start = 4.dp), LumenText.section)
        } else {
            Text(
                title,
                style = LumenText.section,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp)
                    .semantics { heading() },
            )
        }
        actions()
    }
}

@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = LumenText.section,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        trailing?.invoke()
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(Lumen.colors.hover),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Lumen.colors.muted, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = LumenText.section, textAlign = TextAlign.Center)
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                style = LumenText.small,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (action != null) {
            Spacer(Modifier.height(18.dp))
            action()
        }
    }
}

@Composable
fun LumenCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(Lumen.dimens.radius)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Lumen.colors.card)
            .border(Lumen.dimens.border, Lumen.colors.cardLine, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(Lumen.dimens.margin),
        content = content,
    )
}

// --- Controles -----------------------------------------------------------------

enum class ButtonKind { Primary, Soft, Danger }

@Composable
fun LumenButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = Lumen.colors
    val fill = if (enabled && kind == ButtonKind.Primary) c.accent else c.hover
    val ink = when {
        !enabled -> c.faint
        kind == ButtonKind.Primary -> c.onAccent
        kind == ButtonKind.Danger -> c.danger
        else -> c.text
    }
    Row(
        modifier
            .defaultMinSize(minHeight = Lumen.dimens.touch)
            .clip(CircleShape)
            .background(fill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp))
        Text(
            text,
            style = LumenText.body.copy(color = ink, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Botão só de ícone, sempre com 48 dp de toque e um nome para o leitor de tela. */
@Composable
fun IconAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = Lumen.colors.muted,
    iconSize: Dp = 24.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(Lumen.dimens.touch)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (enabled) tint else tint.copy(alpha = 0.4f), modifier = Modifier.size(iconSize))
    }
}

/** Opção de uma escolha entre várias. O peso não muda ao escolher: as vizinhas sairiam do lugar. */
@Composable
fun Choice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val c = Lumen.colors
    val ink = if (selected) c.text else c.muted
    Row(
        modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (selected) c.selected else c.card)
            .border(Lumen.dimens.border, if (!selected) c.border else if (c.cardLine == Color.Transparent) c.selected else c.text, CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(18.dp))
        Text(
            label,
            style = LumenText.small.copy(color = ink, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
}

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    onChange: (Boolean) -> Unit,
) {
    val c = Lumen.colors
    Row(
        Modifier
            .fillMaxWidth()
            // A linha inteira alterna; a chave sozinha é um alvo pequeno.
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = LumenText.body)
            if (subtitle != null) Text(subtitle, style = LumenText.small)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.onAccent,
                checkedTrackColor = c.accent,
                uncheckedThumbColor = c.muted,
                uncheckedTrackColor = c.input,
                uncheckedBorderColor = c.muted,
            ),
        )
    }
}

@Composable
fun LumenTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val c = Lumen.colors
    val shape = RoundedCornerShape(Lumen.dimens.radius)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = LumenText.body,
        cursorBrush = SolidColor(c.accentText),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = source,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = placeholder },
        decorationBox = { inner ->
            Row(
                Modifier
                    .heightIn(min = 52.dp)
                    .clip(shape)
                    .background(c.input)
                    .border(Lumen.dimens.border, if (focused) c.accentText else c.border, shape)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (icon != null) Icon(icon, null, tint = c.muted, modifier = Modifier.size(22.dp))
                Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            style = LumenText.body.copy(color = c.muted, fontWeight = FontWeight.Normal),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                if (value.isNotEmpty()) {
                    IconAction(Icons.Rounded.Close, stringResource(R.string.action_clear), iconSize = 20.dp) {
                        onValueChange("")
                    }
                }
            }
        },
    )
}

@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier, height: Dp = 4.dp) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), label = "progress")
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(Lumen.colors.hover),
    ) {
        Box(
            Modifier
                .fillMaxWidth(shown)
                .fillMaxHeight()
                .background(Lumen.colors.accent),
        )
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "--:--"
    val total = ms / 1000
    val (h, m, s) = Triple(total / 3600, total / 60 % 60, total % 60)
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%d:%02d", m, s)
}
