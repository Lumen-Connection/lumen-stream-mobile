package com.lumenconnection.stream.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import coil3.compose.AsyncImage
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.LibraryRepository
import com.lumenconnection.stream.library.PlaylistEntity
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.media.CoverFrame
import com.lumenconnection.stream.media.CoverStore
import com.lumenconnection.stream.media.LocalImport
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.theme.onColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LumenDialog(
    title: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
    danger: Boolean = false,
    cancel: Boolean = false,
    /** Para formulários altos; quem tem lista própria rola sozinho. */
    scroll: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Lumen.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(Lumen.dimens.radiusLg),
        title = { Text(title, style = LumenText.section) },
        text = {
            Column(
                if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        },
        confirmButton = {
            TextButton(enabled = enabled, onClick = onConfirm) {
                val ink = if (!enabled) c.faint else if (danger) c.danger else c.accentText
                Text(confirm, style = LumenText.body.copy(color = ink))
            }
        },
        dismissButton = if (!cancel) null else ({
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), style = LumenText.body.copy(color = c.muted))
            }
        }),
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirm: String = stringResource(R.string.action_delete),
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = LumenDialog(
    title = title,
    confirm = confirm,
    danger = true,
    cancel = true,
    onConfirm = { onConfirm(); onDismiss() },
    onDismiss = onDismiss,
) { Text(message, style = LumenText.small) }

/** O que se escreve sobre uma música. */
data class SongDraft(
    val title: String,
    val artist: String,
    val album: String = "",
    val genre: String = "",
    val year: String = "",
) {
    constructor(t: TrackEntity) : this(t.title, t.artist, t.album, t.genre, if (t.year > 0) "${t.year}" else "")
}

/** Editar título e artista: muda só na biblioteca, nunca no arquivo. */
@Composable
fun EditTrackDialog(track: TrackEntity, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(SongDraft(track)) }
    var cover by remember { mutableStateOf(track.coverPath) }
    var failed by remember { mutableStateOf(false) }
    // Capas escolhidas e depois trocadas, ou abandonadas no Cancelar: não ficam no disco.
    val picked = remember { mutableListOf<String>() }
    // Imagem escolhida e o último enquadramento, para ajustar de novo.
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var frame by remember { mutableStateOf(CoverFrame()) }
    var framing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                    .getOrNull()?.let(CoverStore::decodeForFraming)
            }
            failed = bitmap == null
            bitmap?.let { source = it; frame = CoverFrame(); framing = true }
        }
    }
    // Enquanto enquadra, o editor dá lugar; o que foi digitado continua aqui.
    val chosen = source
    if (framing && chosen != null) {
        val image = remember(chosen) { chosen.asImageBitmap() }
        var placing by remember(chosen) { mutableStateOf(frame) }
        LumenDialog(
            title = stringResource(R.string.cover_frame_title),
            confirm = stringResource(R.string.cover_frame_use),
            cancel = true,
            onConfirm = {
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { CoverStore.save(context, CoverStore.framed(chosen, placing)) }
                    failed = saved == null
                    saved?.let { picked += it; cover = it; frame = placing }
                    framing = false
                }
            },
            onDismiss = { framing = false },
        ) { CoverFramer(image, placing) { placing = it } }
        return
    }
    val forget = { keep: String -> picked.filter { it != keep }.forEach { CoverStore.delete(context, it) } }
    LumenDialog(
        title = stringResource(R.string.song_edit),
        confirm = stringResource(R.string.action_save),
        enabled = draft.title.isNotBlank(),
        cancel = true,
        scroll = true,
        onConfirm = {
            scope.launch {
                val old = Graph.library.editTrack(track.id, draft.title.trim(), draft.artist.trim(), cover)
                val rest = LibraryRepository.Change(album = draft.album, genre = draft.genre, year = draft.year.toIntOrNull() ?: 0)
                Graph.library.edit(mapOf(track.id to rest))
                PlayerController.refresh()
                old?.let { CoverStore.delete(context, it) }
                forget(cover)
                onDismiss()
            }
        },
        onDismiss = { forget(""); onDismiss() },
    ) {
        val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        EditTrackFields(
            track, draft, { draft = it }, cover, pick,
            { cover = ""; source = null }, failed,
            onAdjust = if (source != null) ({ framing = true }) else null,
        )
    }
}

/** O miolo do diálogo, à parte para o teste de tela conseguir desenhá-lo. */
@Composable
internal fun ColumnScope.EditTrackFields(
    track: TrackEntity,
    draft: SongDraft,
    onDraft: (SongDraft) -> Unit,
    cover: String,
    onPick: () -> Unit,
    onRemove: () -> Unit,
    failed: Boolean,
    onAdjust: (() -> Unit)? = null,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val choose = stringResource(R.string.song_cover_choose)
        Box(
            Modifier.size(96.dp)
                .clip(RoundedCornerShape(Lumen.dimens.radius))
                .background(coverFill(track.coverColor1, track.coverColor2))
                .selectable(selected = false, role = Role.Button, onClick = onPick)
                .semantics { contentDescription = choose },
            contentAlignment = Alignment.Center,
        ) {
            if (cover.isBlank()) {
                Icon(Icons.Rounded.Image, null, tint = onColor(coverFill(track.coverColor1, track.coverColor2)))
            } else {
                AsyncImage(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Column {
            TextButton(onPick) { Text(choose) }
            if (onAdjust != null) {
                TextButton(onAdjust) { Text(stringResource(R.string.cover_frame_adjust)) }
            }
            if (cover.isNotBlank()) {
                TextButton(onRemove) { Text(stringResource(R.string.song_cover_remove)) }
            }
        }
    }
    if (failed) {
        Text(stringResource(R.string.song_cover_failed), style = LumenText.small.copy(color = Lumen.colors.danger))
    }
    Field(R.string.sort_title, draft.title) { onDraft(draft.copy(title = it)) }
    Field(R.string.song_artist, draft.artist) { onDraft(draft.copy(artist = it)) }
    Field(R.string.song_album, draft.album) { onDraft(draft.copy(album = it)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1.6f)) { Field(R.string.song_genre, draft.genre) { onDraft(draft.copy(genre = it)) } }
        Box(Modifier.weight(1f)) { Field(R.string.song_year, draft.year, number = true) { onDraft(draft.copy(year = it)) } }
    }
    Text(stringResource(R.string.song_edit_note), style = LumenText.small.copy(color = Lumen.colors.muted))
}

/** Criar ou editar uma playlist: nome e capa (imagem da galeria ou cor). */
@Composable
fun PlaylistDialog(
    playlist: PlaylistEntity? = null,
    onDismiss: () -> Unit,
    onSave: suspend (name: String, color1: String, color2: String, image: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(playlist?.name.orEmpty()) }
    var gradient by remember {
        mutableStateOf(playlist?.let { it.coverColor1 to it.coverColor2 } ?: LocalImport.randomGradient())
    }
    var image by remember { mutableStateOf(playlist?.coverImagePath.orEmpty()) }
    var taken by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { copyCover(context, uri)?.let { image = it } }
    }

    LumenDialog(
        title = stringResource(if (playlist == null) R.string.playlist_new else R.string.playlist_edit),
        confirm = stringResource(if (playlist == null) R.string.action_create else R.string.action_save),
        enabled = name.isNotBlank(),
        cancel = true,
        onConfirm = {
            scope.launch {
                val wanted = name.trim()
                val other = Graph.db.playlistDao().byName(wanted)
                // O nome é único no banco: melhor avisar aqui do que falhar lá.
                if (other != null && other.id != playlist?.id) {
                    taken = true
                } else {
                    onSave(wanted, gradient.first, gradient.second, image)
                    onDismiss()
                }
            }
        },
        onDismiss = onDismiss,
    ) {
        LumenTextField(name, { name = it; taken = false }, stringResource(R.string.playlist_name))
        if (taken) {
            Text(
                stringResource(R.string.playlist_name_taken),
                style = LumenText.small.copy(color = Lumen.colors.danger),
            )
        }
        Text(stringResource(R.string.playlist_cover), style = LumenText.label)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Swatch(
                selected = image.isNotBlank(),
                label = stringResource(R.string.playlist_choose_image),
                onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            ) {
                if (image.isBlank()) {
                    Icon(Icons.Rounded.Image, null, tint = Lumen.colors.muted)
                } else {
                    AsyncImage(
                        model = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            LocalImport.GRADIENTS.forEachIndexed { i, pair ->
                Swatch(
                    selected = image.isBlank() && pair == gradient,
                    label = stringResource(R.string.playlist_color_n, i + 1),
                    onClick = { gradient = pair; image = "" },
                ) {
                    Box(Modifier.fillMaxSize().background(coverFill(pair.first, pair.second)))
                }
            }
        }
    }
}

/** Cópia própria: a permissão de leitura da galeria acaba quando o app fecha. */
private suspend fun copyCover(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        ?.let { CoverStore.save(context, it) }
}

/** Bolinha de cor (ou imagem); a escolhida ganha um tique, não só uma borda. */
@Composable
fun Swatch(selected: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val c = Lumen.colors
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .border(if (selected) 3.dp else 1.dp, if (selected) c.text else c.border, CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        content()
        if (selected) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
        }
    }
}
