package com.lumenconnection.stream.ui

import kotlinx.serialization.json.put
import com.lumenconnection.stream.ui.screens.text
import com.lumenconnection.stream.sync.RemoteControl
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Info
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tempo de ler a confirmação no item do menu. */
private const val CONFIRM_MS = 700L

private enum class TrackDialog { None, Playlists, Edit, Delete, Path, Sheet }

/** Tudo que se faz com uma faixa, com os diálogos que cada ação abre. */
@Composable
fun TrackMenu(
    track: TrackEntity,
    expanded: Boolean,
    inPlaylistId: Long? = null,
    /** Numa lista onde se pode marcar várias. */
    onSelect: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val library = Graph.library
    var dialog by remember { mutableStateOf(TrackDialog.None) }
    val open = LocalOpen.current

    // O item que acabou de agir mostra que deu certo antes de o menu fechar.
    var done by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(done) {
        if (done == null) return@LaunchedEffect
        delay(CONFIRM_MS)
        onDismiss()
        done = null
    }

    fun act(block: () -> Unit) {
        onDismiss()
        block()
    }

    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        // Aqui dentro só existe com o menu aberto: uma lista longa não calcula à toa.
        val paired by Graph.settings.pairedServer.collectAsStateWithLifecycle(null)
        val facts by Graph.facts.collectAsStateWithLifecycle()
        val artists by Graph.artists.collectAsStateWithLifecycle()
        if (done == R.string.queue_added) MenuItem(Icons.Rounded.Check, R.string.queue_added) {}
        else MenuItem(Icons.AutoMirrored.Rounded.QueueMusic, R.string.queue_add_to) {
            if (done == null) PlayerController.enqueue(track)
            done = R.string.queue_added
        }
        if (!track.isRemoteOnly) {
            MenuItem(Icons.Rounded.Radio, R.string.radio_start) { act { scope.launch { startRadio(context.resources, track) } } }
            if (facts[track.id]?.let { it.measured && it.bpm > 0 } == true) {
                MenuItem(Icons.Rounded.Route, R.string.path_title) { act { dialog = TrackDialog.Path } }
            }
        }
        MenuItem(
            if (track.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (track.liked) R.string.action_unlike else R.string.action_like,
        ) { act { scope.launch { library.toggleLike(track.id) } } }
        MenuItem(Icons.AutoMirrored.Rounded.PlaylistAdd, R.string.playlist_add_to) {
            act { dialog = TrackDialog.Playlists }
        }
        if (inPlaylistId != null) {
            MenuItem(Icons.Rounded.PlaylistRemove, R.string.playlist_remove_from) {
                act { scope.launch { library.removeTrackFromPlaylist(inPlaylistId, track.id) } }
            }
        }
        artists?.of(track.id).orEmpty().forEach { name ->
            MenuItem(Icons.Rounded.Person, stringResource(R.string.artist_go, name)) { act { open(Routes.artist(name)) } }
        }
        MenuItem(Icons.Rounded.Info, R.string.sheet_title) { act { dialog = TrackDialog.Sheet } }
        val remoteId = track.remoteId
        if (remoteId != null && paired != null) {
            if (done == R.string.remote_playing) MenuItem(Icons.Rounded.Check, R.string.remote_playing) {}
            else MenuItem(Icons.Rounded.Computer, R.string.remote_play) {
                scope.launch {
                    val problem = RemoteControl.send("play") { put("trackId", remoteId) }
                    if (problem == null) done = R.string.remote_playing
                    else act { Notices.show(context.resources.getString(problem.text)) }
                }
            }
        }
        // Só endereços content:// podem ser entregues a outro app.
        val shareable = track.filePath?.takeIf { it.startsWith("content://") }
        if (shareable != null) {
            MenuItem(Icons.Rounded.Share, R.string.action_share) { act { shareFile(context, shareable, "audio/*") } }
        }
        MenuItem(Icons.Rounded.Edit, R.string.song_edit) { act { dialog = TrackDialog.Edit } }
        if (onSelect != null) MenuItem(Icons.Rounded.CheckCircle, R.string.select_start) { act(onSelect) }
        MenuItem(Icons.Rounded.Delete, R.string.song_delete, danger = true) {
            act { dialog = TrackDialog.Delete }
        }
    }

    when (dialog) {
        TrackDialog.None -> Unit
        TrackDialog.Playlists -> PlaylistPicker(listOf(track)) { dialog = TrackDialog.None }
        TrackDialog.Path -> PathDialog(track) { dialog = TrackDialog.None }
        TrackDialog.Sheet -> SongSheetDialog(track) { dialog = TrackDialog.None }
        TrackDialog.Edit -> EditTrackDialog(track) { dialog = TrackDialog.None }
        TrackDialog.Delete -> ConfirmDialog(
            title = stringResource(R.string.song_delete_confirm, track.title),
            message = stringResource(R.string.song_delete_note),
            onConfirm = { scope.launch { library.deleteTrack(track.id) } },
            onDismiss = { dialog = TrackDialog.None },
        )
    }
}

fun shareFile(context: Context, uri: String, mime: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(mime)
        .putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}

/** Imagem e PDF abrem no app que a pessoa já usa para isso. */
fun viewFile(context: Context, uri: String, mime: String) {
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(uri), mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Falha sem app que abra o formato ou, até o Android 9, com endereço file://.
    runCatching { context.startActivity(view) }
        .onFailure { Toast.makeText(context, R.string.files_no_viewer, Toast.LENGTH_LONG).show() }
}

@Composable
fun MenuItem(icon: ImageVector, label: Int, danger: Boolean = false, onClick: () -> Unit) =
    MenuItem(icon, stringResource(label), danger, onClick)

@Composable
fun MenuItem(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val c = Lumen.colors
    DropdownMenuItem(
        leadingIcon = { Icon(icon, null, tint = if (danger) c.danger else c.muted) },
        text = {
            Text(
                label,
                style = LumenText.body.copy(color = if (danger) c.danger else c.text),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        onClick = onClick,
    )
}

/** Marca e desmarca as faixas em várias playlists de uma vez, sem fechar. */
@Composable
fun PlaylistPicker(tracks: List<TrackEntity>, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val library = Graph.library
    val playlists by remember { Graph.db.playlistDao().observeAllByName() }
        .collectAsStateWithLifecycle(emptyList())
    var members by remember { mutableStateOf(emptySet<Long>()) }
    var creating by remember { mutableStateOf(false) }
    // Marcada é a playlist que tem todas.
    suspend fun shared() = tracks.map { library.playlistsOf(it.id) }.reduceOrNull { a, b -> a intersect b }.orEmpty()
    LaunchedEffect(tracks) { members = shared() }

    if (creating) {
        PlaylistDialog(onDismiss = onDismiss) { name, c1, c2, image ->
            val id = library.createPlaylist(name, c1, c2, image)
            tracks.forEach { library.addTrackToPlaylist(id, it.id) }
        }
        return
    }
    LumenDialog(
        title = stringResource(R.string.playlist_add_to),
        confirm = stringResource(R.string.action_done),
        onConfirm = onDismiss,
        onDismiss = onDismiss,
    ) {
        LumenButton(
            stringResource(R.string.playlist_new),
            onClick = { creating = true },
            kind = ButtonKind.Soft,
            icon = Icons.Rounded.Add,
        )
        LazyColumn(Modifier.heightIn(max = 320.dp)) {
            items(playlists, key = { it.id }) { playlist ->
                val member = playlist.id in members
                CheckRow(playlist.name, member) {
                    scope.launch {
                        tracks.forEach {
                            if (member) library.removeTrackFromPlaylist(playlist.id, it.id)
                            else library.addTrackToPlaylist(playlist.id, it.id)
                        }
                        members = shared()
                    }
                }
            }
        }
    }
}

/** Linha de marcar: o toque vale na linha inteira. */
@Composable
fun CheckRow(
    label: String,
    checked: Boolean,
    highlighted: Boolean = false,
    onChange: (Boolean) -> Unit,
) = Row(
    Modifier
        .fillMaxWidth()
        .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
        .heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Checkbox(checked = checked, onCheckedChange = null)
    Text(
        label,
        style = LumenText.body,
        modifier = Modifier.weight(1f),
    )
    if (highlighted) Icon(Icons.Rounded.WarningAmber, stringResource(R.string.import_doubtful), tint = Lumen.colors.danger, modifier = Modifier.size(20.dp))
}
