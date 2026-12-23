package com.lumenconnection.stream.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.room.Delete
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.LibraryRepository
import com.lumenconnection.stream.library.TitleCleaner
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** As músicas marcadas numa lista. Vazia e [active] é o modo recém-aberto. */
@Stable
class Selection {
    var active by mutableStateOf(false)
        private set
    var ids by mutableStateOf(emptySet<Long>())
        private set

    fun start(first: Long? = null) {
        active = true
        ids = setOfNotNull(first)
    }

    fun toggle(id: Long) {
        ids = if (id in ids) ids - id else ids + id
    }

    fun set(all: List<TrackEntity>) {
        ids = all.map { it.id }.toSet()
    }

    fun stop() {
        active = false
        ids = emptySet()
    }
}

private enum class BatchDialog { None, Edit, Playlists, Titles, Delete }

/** Barra no alto da lista enquanto se escolhe: o que fazer com as marcadas. */
@Composable
fun SelectionBar(selection: Selection, tracks: List<TrackEntity>) {
    if (!selection.active) return
    val scope = rememberCoroutineScope()
    val chosen = tracks.filter { it.id in selection.ids }
    val some = chosen.isNotEmpty()
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf(BatchDialog.None) }
    val c = Lumen.colors
    BackHandler { selection.stop() }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
            .background(c.accentSoft),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.Rounded.Close, stringResource(R.string.select_stop), tint = c.text) { selection.stop() }
        Text(
            pluralStringResource(R.plurals.selected_count, chosen.size, chosen.size),
            style = LumenText.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconAction(Icons.Rounded.Edit, stringResource(R.string.songs_edit), tint = c.text, enabled = some) {
            dialog = BatchDialog.Edit
        }
        IconAction(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.playlist_add_to), tint = c.text, enabled = some) {
            dialog = BatchDialog.Playlists
        }
        Box {
            IconAction(Icons.Rounded.MoreVert, stringResource(R.string.action_more), tint = c.text) { menu = true }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                MenuItem(Icons.Rounded.SelectAll, R.string.select_all) { menu = false; selection.set(tracks) }
                if (some) {
                    MenuItem(Icons.AutoMirrored.Rounded.QueueMusic, R.string.queue_add_to) {
                        menu = false
                        chosen.filterNot { it.isRemoteOnly }.forEach(PlayerController::enqueue)
                        selection.stop()
                    }
                    MenuItem(Icons.Rounded.CleaningServices, R.string.titles_clean) { menu = false; dialog = BatchDialog.Titles }
                    MenuItem(Icons.Rounded.Delete, R.string.song_delete, danger = true) { menu = false; dialog = BatchDialog.Delete }
                }
            }
        }
    }

    val close = { dialog = BatchDialog.None }
    val finish = { dialog = BatchDialog.None; selection.stop() }
    when (dialog) {
        BatchDialog.None -> Unit
        BatchDialog.Edit -> BatchEditDialog(chosen, close, finish)
        BatchDialog.Playlists -> PlaylistPicker(chosen, finish)
        BatchDialog.Titles -> CleanTitlesDialog(chosen, finish)
        BatchDialog.Delete -> ConfirmDialog(
            title = pluralStringResource(R.plurals.songs_delete_confirm, chosen.size, chosen.size),
            message = stringResource(R.string.song_delete_note),
            onConfirm = {
                scope.launch {
                    chosen.forEach { Graph.library.deleteTrack(it.id) }
                    selection.stop()
                }
            },
            onDismiss = close,
        )
    }
}

/** Os campos que valem para várias músicas. Em branco, cada uma fica como está. */
data class BatchDraft(val artist: String = "", val album: String = "", val genre: String = "", val year: String = "") {
    val empty: Boolean get() = listOf(artist, album, genre, year).all { it.isBlank() }

    fun change() = LibraryRepository.Change(
        artist = artist.ifBlank { null },
        album = album.ifBlank { null },
        genre = genre.ifBlank { null },
        year = year.toIntOrNull(),
    )
}

@Composable
private fun BatchEditDialog(tracks: List<TrackEntity>, onDismiss: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var draft by remember { mutableStateOf(BatchDraft()) }
    LumenDialog(
        title = pluralStringResource(R.plurals.songs_edit_title, tracks.size, tracks.size),
        confirm = stringResource(R.string.action_save),
        enabled = !draft.empty,
        cancel = true,
        scroll = true,
        onConfirm = {
            scope.launch {
                editSongs(resources, tracks.associate { it.id to draft.change() })
                onDone()
            }
        },
        onDismiss = onDismiss,
    ) { BatchFields(draft) { draft = it } }
}

@Composable
internal fun ColumnScope.BatchFields(draft: BatchDraft, onChange: (BatchDraft) -> Unit) {
    Text(stringResource(R.string.songs_edit_hint), style = LumenText.small)
    Field(R.string.song_artist, draft.artist) { onChange(draft.copy(artist = it)) }
    Field(R.string.song_album, draft.album) { onChange(draft.copy(album = it)) }
    Field(R.string.song_genre, draft.genre) { onChange(draft.copy(genre = it)) }
    Field(R.string.song_year, draft.year, number = true) { onChange(draft.copy(year = it)) }
}

/** Campo com o nome em cima: preenchido, a dica de dentro some e não se sabe mais o que ele é. */
@Composable
internal fun Field(label: Int, value: String, number: Boolean = false, onChange: (String) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(label), style = LumenText.label)
        LumenTextField(
            value,
            { onChange(if (number) it.filter(Char::isDigit).take(4) else it) },
            stringResource(label),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        )
    }

// --- Limpar títulos ---------------------------------------------------------------

/** Uma limpeza proposta: o que a música é e o que passaria a ser. */
data class TitleFix(val track: TrackEntity, val title: String, val artist: String)

fun titleFixes(tracks: List<TrackEntity>): List<TitleFix> = tracks.mapNotNull { t ->
    val (title, artist) = TitleCleaner.clean(t.title, t.artist)
    TitleFix(t, title, artist).takeIf { title != t.title || artist != t.artist }
}

/** Antes e depois de cada título; só muda o que ficar marcado. */
@Composable
fun CleanTitlesDialog(tracks: List<TrackEntity>, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    // Nulo enquanto calcula: a biblioteca inteira leva um instante.
    val fixes by produceState<List<TitleFix>?>(null) { value = withContext(Dispatchers.Default) { titleFixes(tracks) } }
    var skipped by remember { mutableStateOf(emptySet<Long>()) }
    val list = fixes.orEmpty()
    val wanted = list.filter { it.track.id !in skipped }
    val none = fixes?.isEmpty() == true
    LumenDialog(
        title = stringResource(R.string.titles_clean),
        confirm = if (none || wanted.isEmpty()) stringResource(R.string.action_done)
        else pluralStringResource(R.plurals.titles_clean_go, wanted.size, wanted.size),
        enabled = fixes != null,
        cancel = !none,
        onConfirm = {
            scope.launch {
                editSongs(resources, wanted.associate { it.track.id to LibraryRepository.Change(title = it.title, artist = it.artist) })
                onDismiss()
            }
        },
        onDismiss = onDismiss,
    ) {
        if (none) Text(stringResource(R.string.titles_clean_none), style = LumenText.body)
        else TitleFixes(list, skipped) { id -> skipped = if (id in skipped) skipped - id else skipped + id }
    }
}

@Composable
internal fun ColumnScope.TitleFixes(list: List<TitleFix>, skipped: Set<Long>, onToggle: (Long) -> Unit) {
    Text(stringResource(R.string.titles_clean_hint), style = LumenText.small)
    LazyColumn(Modifier.heightIn(max = 360.dp)) {
        items(list, key = { it.track.id }) { fix ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(fix.track.id !in skipped, role = Role.Checkbox) { onToggle(fix.track.id) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(fix.track.id !in skipped, onCheckedChange = null)
                Column {
                    Text(
                        fix.track.title,
                        style = LumenText.small.copy(textDecoration = TextDecoration.LineThrough),
                    )
                    Text(fix.title, style = LumenText.body)
                    if (fix.artist != fix.track.artist) Text(fix.artist, style = LumenText.small)
                }
            }
        }
    }
}
