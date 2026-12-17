package com.lumenconnection.stream.ui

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
import java.util.Locale

// --- Capas -------------------------------------------------------------------

/** Gradiente diagonal das capas sem imagem, com as duas cores guardadas no banco. */
fun gradientBrush(c1: String, c2: String): Brush = Brush.linearGradient(
    listOf(colorFromHex(c1) ?: Color.Gray, colorFromHex(c2) ?: Color.DarkGray)
)

/** Capa da faixa; preenche o espaço dado pelo [modifier]. */
@Composable
fun TrackCover(track: TrackEntity, modifier: Modifier = Modifier, radius: Dp = 8.dp) {
    Box(
        modifier
            .clip(RoundedCornerShape(radius))
            .background(gradientBrush(track.coverColor1, track.coverColor2)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxSize(0.42f),
        )
        // Por cima do gradiente: enquanto carrega, ou se o arquivo sumiu, ele aparece.
        if (track.coverPath.isNotBlank()) CoverImage(track.coverPath)
    }
}

/** Capa de playlist: imagem própria, mosaico das quatro primeiras faixas ou gradiente. */
@Composable
fun PlaylistCover(
    playlist: PlaylistEntity,
    tiles: List<PlaylistTile>,
    modifier: Modifier = Modifier,
    radius: Dp = 10.dp,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(radius))
            .background(gradientBrush(playlist.coverColor1, playlist.coverColor2)),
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
                                    .background(gradientBrush(tile.coverColor1, tile.coverColor2)),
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

/** Título de uma tela aberta por cima das abas, com o botão de voltar. */
@Composable
fun SubpageHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back), onClick = onBack)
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
                .background(Lumen.colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Lumen.colors.accentText, modifier = Modifier.size(34.dp))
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
            .border(Lumen.dimens.border, Lumen.colors.border, shape)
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
            .padding(horizontal = 18.dp, vertical = 10.dp),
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

/** Opção de uma escolha entre várias. A selecionada se distingue também pelo peso. */
@Composable
fun Choice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val c = Lumen.colors
    val ink = if (selected) c.accentText else c.text
    Row(
        modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (selected) c.accentSoft else c.card)
            .border(Lumen.dimens.border, if (selected) c.accentText else c.border, CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(18.dp))
        Text(
            label,
            style = LumenText.small.copy(
                color = ink,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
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
            .padding(vertical = 6.dp),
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
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (icon != null) Icon(icon, null, tint = c.muted, modifier = Modifier.size(22.dp))
                Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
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
