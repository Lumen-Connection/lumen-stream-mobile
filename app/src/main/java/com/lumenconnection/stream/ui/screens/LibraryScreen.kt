package com.lumenconnection.stream.ui.screens

import androidx.compose.foundation.layout.RowScope
import com.lumenconnection.stream.ui.CoverPage
import com.lumenconnection.stream.ui.trackArt
import kotlinx.coroutines.withContext
import com.lumenconnection.stream.util.TextUtils
import com.lumenconnection.stream.ui.Notices
import com.lumenconnection.stream.library.Mixer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import android.content.res.Resources
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.db.MediaItem
import com.lumenconnection.stream.library.Artists
import com.lumenconnection.stream.library.PlaylistEntity
import com.lumenconnection.stream.library.PlaylistTile
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.media.LocalImport
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.Choice
import com.lumenconnection.stream.ui.CleanTitlesDialog
import com.lumenconnection.stream.ui.ConfirmDialog
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.LinkDialog
import com.lumenconnection.stream.ui.LinkNewsDialog
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenDialog
import com.lumenconnection.stream.ui.LumenTextField
import com.lumenconnection.stream.ui.MenuItem
import com.lumenconnection.stream.ui.PlaylistCover
import com.lumenconnection.stream.ui.PlaylistDialog
import com.lumenconnection.stream.ui.Routes
import com.lumenconnection.stream.ui.ScreenHeading
import com.lumenconnection.stream.ui.Selection
import com.lumenconnection.stream.ui.SelectionBar
import com.lumenconnection.stream.ui.SubpageHeader
import com.lumenconnection.stream.ui.TrackRow
import com.lumenconnection.stream.ui.formatDuration
import com.lumenconnection.stream.ui.rememberM3uExport
import com.lumenconnection.stream.ui.rememberM3uImport
import com.lumenconnection.stream.ui.shareFile
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.viewFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private enum class Section(val label: Int) {
    Songs(R.string.library_songs),
    Playlists(R.string.library_playlists),
    Artists(R.string.library_artists),
    Liked(R.string.library_liked),
    Files(R.string.library_files),
}

/** As quatro capas do mosaico e a contagem de cada playlist, numa consulta só. */
@Composable
fun rememberTiles(): State<Map<Long, List<PlaylistTile>>> =
    remember { Graph.db.playlistDao().observeCoverTiles().map { rows -> rows.groupBy { it.playlistId } } }
        .collectAsStateWithLifecycle(emptyMap())

@Composable
fun LibraryScreen(open: (String) -> Unit) {
    var section by rememberSaveable { mutableStateOf(Section.Songs) }
    var adding by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val pickFiles = rememberFilePicker()
    val openM3u = rememberM3uImport { open(Routes.playlist(it)) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(start = Lumen.dimens.margin, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScreenHeading(stringResource(R.string.nav_library), Modifier.weight(1f))
            Box {
                IconAction(Icons.Rounded.Add, stringResource(R.string.library_add), tint = Lumen.colors.text) {
                    adding = true
                }
                DropdownMenu(adding, onDismissRequest = { adding = false }) {
                    MenuItem(Icons.AutoMirrored.Rounded.QueueMusic, R.string.playlist_new) {
                        adding = false
                        creating = true
                    }
                    MenuItem(Icons.Rounded.FilterAlt, R.string.rules_create) {
                        adding = false
                        open(Routes.editRules(0))
                    }
                    MenuItem(Icons.Rounded.AudioFile, R.string.library_add_files) {
                        adding = false
                        pickFiles()
                    }
                    MenuItem(Icons.Rounded.FileOpen, R.string.m3u_open) {
                        adding = false
                        openM3u()
                    }
                }
            }
        }
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Lumen.dimens.margin, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Section.entries.forEach { Choice(stringResource(it.label), it == section, { section = it }) }
        }
        when (section) {
            Section.Songs -> SongsSection(open, pickFiles)
            Section.Playlists -> PlaylistsSection(open) { creating = true }
            Section.Artists -> ArtistsSection(open)
            Section.Liked -> LikedSection()
            Section.Files -> FilesSection(open)
        }
    }

    if (creating) {
        PlaylistDialog(onDismiss = { creating = false }) { name, c1, c2, image ->
            Graph.library.createPlaylist(name, c1, c2, image)
            section = Section.Playlists
        }
    }
}

/** As curtidas sozinhas, para o atalho do início. */
@Composable
fun LikedScreen(onBack: () -> Unit) {
    val tracks = remember { Graph.db.trackDao().observeLiked() }.collectAsStateWithLifecycle(null).value ?: return
    val title = stringResource(R.string.library_liked)
    if (tracks.isNotEmpty()) return SongPage(tracks, title, onBack)
    Column(Modifier.fillMaxSize()) {
        SubpageHeader(title, onBack)
        LikedSection()
    }
}

/** Uma lista de músicas com página própria, aberta pela capa da primeira. */
@Composable
fun SongPage(
    tracks: List<TrackEntity>,
    name: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val selection = remember { Selection() }
    // A capa fica a de quando a página abriu: curtir outra música não troca as cores da tela.
    val first = remember(name) { tracks.firstOrNull { it.coverPath.isNotBlank() } ?: tracks.first() }
    CoverPage(name, trackArt(first), tracks, onBack, selection, actions) {
        items(tracks, key = { it.id }) {
            TrackRow(it, tracks, name, selection = selection, modifier = Modifier.padding(horizontal = 8.dp))
        }
    }
}

/** Músicas que já estão no aparelho: o app guarda o endereço e nunca copia o arquivo. */
@Composable
fun rememberFilePicker(): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val unknown = stringResource(R.string.unknown_artist)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch(Dispatchers.IO) {
            uris.forEach { uri ->
                val track = LocalImport.buildTrack(context, uri, unknown) ?: return@forEach
                // Escolher de novo uma que tinha sumido traz a antiga de volta.
                runCatching { Graph.library.addOrRelink(track) }.onFailure { Log.w("Library", "could not add", it) }
            }
        }
    }
    return { launcher.launch(LocalImport.MIME_FILTER) }
}

// --- Músicas e curtidas ---------------------------------------------------------

private enum class SongSort(val label: Int) {
    Recent(R.string.sort_recent),
    Title(R.string.sort_title),
    Artist(R.string.sort_artist),
    Plays(R.string.sort_plays);

    fun apply(tracks: List<TrackEntity>): List<TrackEntity> = when (this) {
        Recent -> tracks
        Title -> tracks.sortedBy { it.title.lowercase() }
        Artist -> tracks.sortedBy { it.artist.lowercase() }
        Plays -> tracks.sortedByDescending { it.playCount }
    }
}

@Composable
private fun SongsSection(open: (String) -> Unit, pickFiles: () -> Unit) {
    val loaded by remember { Graph.db.trackDao().observeAll() }.collectAsStateWithLifecycle(null)
    val tracks = loaded ?: return
    var sort by rememberSaveable { mutableStateOf(SongSort.Recent) }
    var sorting by remember { mutableStateOf(false) }
    if (tracks.isEmpty()) {
        EmptyState(
            Icons.Rounded.LibraryMusic,
            stringResource(R.string.home_empty_title),
            stringResource(R.string.home_empty_subtitle),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LumenButton(stringResource(R.string.home_download_first), { open(Routes.DOWNLOADS) })
                LumenButton(stringResource(R.string.library_add_files), pickFiles, kind = ButtonKind.Soft)
            }
        }
        return
    }
    val shown = remember(tracks, sort) { sort.apply(tracks) }
    val selection = remember { Selection() }
    var more by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    if (cleaning) CleanTitlesDialog(tracks) { cleaning = false }
    TrackList(shown, stringResource(R.string.library_songs), selection) {
        Box {
            IconAction(
                Icons.AutoMirrored.Rounded.Sort,
                stringResource(R.string.sort_by, stringResource(sort.label)),
            ) { sorting = true }
            SortMenu(sorting, SongSort.entries, sort, { it.label }, { sorting = false }) { sort = it }
        }
        Box {
            IconAction(Icons.Rounded.MoreVert, stringResource(R.string.action_more)) { more = true }
            DropdownMenu(more, onDismissRequest = { more = false }) {
                MenuItem(Icons.Rounded.CheckCircle, R.string.select_start) { more = false; selection.start() }
                MenuItem(Icons.Rounded.CleaningServices, R.string.titles_clean) { more = false; cleaning = true }
                MenuItem(Icons.Rounded.Build, R.string.repair_title) { more = false; open(Routes.REPAIR) }
            }
        }
    }
}

@Composable
private fun LikedSection() {
    val loaded by remember { Graph.db.trackDao().observeLiked() }.collectAsStateWithLifecycle(null)
    val tracks = loaded ?: return
    if (tracks.isEmpty()) {
        EmptyState(
            Icons.Rounded.Favorite,
            stringResource(R.string.liked_empty),
            stringResource(R.string.liked_empty_hint),
        )
    } else {
        TrackList(tracks, stringResource(R.string.library_liked))
    }
}

@Composable
fun TrackList(
    tracks: List<TrackEntity>,
    name: String,
    selection: Selection = remember { Selection() },
    trailing: @Composable () -> Unit = {},
) = Column {
    SelectionBar(selection, tracks)
    LazyColumn(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        if (!selection.active) item { PlayAllRow(tracks, name, trailing = trailing) }
        items(tracks, key = { it.id }) { TrackRow(it, tracks, name, selection = selection) }
    }
}

/** Tocar tudo e aleatório, com a contagem: o topo de qualquer lista de músicas. */
@Composable
fun PlayAllRow(tracks: List<TrackEntity>, name: String, detail: String? = null, trailing: @Composable () -> Unit = {}) {
    val playable = remember(tracks) { tracks.filterNot { it.isRemoteOnly } }
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            listOfNotNull(pluralStringResource(R.plurals.track_count, tracks.size, tracks.size), detail).joinToString(", "),
            style = LumenText.small,
            modifier = Modifier.weight(1f),
        )
        trailing()
        IconAction(Icons.Rounded.Shuffle, stringResource(R.string.player_shuffle), enabled = playable.isNotEmpty()) {
            PlayerController.playAll(playable, name, shuffled = true)
        }
        LumenButton(
            stringResource(R.string.action_play),
            onClick = { PlayerController.playAll(playable, name, shuffled = false) },
            icon = Icons.Rounded.PlayArrow,
            enabled = playable.isNotEmpty(),
        )
    }
}

@Composable
fun <T> SortMenu(
    expanded: Boolean,
    options: List<T>,
    selected: T,
    label: (T) -> Int,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) = DropdownMenu(expanded, onDismissRequest = onDismiss) {
    options.forEach { option ->
        MenuItem(
            if (option == selected) Icons.Rounded.PlayArrow else Icons.AutoMirrored.Rounded.Sort,
            label(option),
        ) {
            onSelect(option)
            onDismiss()
        }
    }
}

// --- Playlists -------------------------------------------------------------------

@Composable
private fun PlaylistsSection(open: (String) -> Unit, onCreate: () -> Unit) {
    val loaded by remember { Graph.db.playlistDao().observeAllByName() }.collectAsStateWithLifecycle(null)
    val tiles by rememberTiles()
    val playlists = loaded ?: return
    val folders = remember(playlists) { playlists.groupBy { it.folder }.toSortedMap(compareBy({ it.isEmpty() }, { TextUtils.normalized(it) }, { it })) }
    var closed by rememberSaveable { mutableStateOf(listOf<String>()) }
    if (playlists.isEmpty()) Column(Modifier.verticalScroll(rememberScrollState())) {
        AutoRow(open, create = true)
        EmptyState(
            Icons.AutoMirrored.Rounded.QueueMusic,
            stringResource(R.string.playlist_none_yet),
            stringResource(R.string.playlist_none_hint),
        ) { LumenButton(stringResource(R.string.playlist_new), onCreate, icon = Icons.Rounded.Add) }
    } else LazyVerticalGrid(
        GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(Lumen.dimens.margin),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { AutoRow(open, margin = 0.dp, create = true) }
        folders.forEach { (folder, inside) ->
            // Sem nenhuma pasta criada, a tela continua como sempre foi.
            if (folders.size > 1 || folder.isNotEmpty()) item(key = "f$folder", span = { GridItemSpan(maxLineSpan) }) {
                FolderHeader(folder, inside.size, folder !in closed) { closed = if (folder in closed) closed - folder else closed + folder }
            }
            if (folder !in closed) items(inside, key = { it.id }) { playlist ->
                PlaylistCard(playlist, tiles[playlist.id].orEmpty()) { open(Routes.playlist(playlist.id)) }
            }
        }
    }
}

@Composable
private fun FolderHeader(folder: String, count: Int, open: Boolean, onToggle: () -> Unit) {
    val name = folder.ifEmpty { stringResource(R.string.folder_other) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
            .clickable(onClickLabel = stringResource(if (open) R.string.folder_close else R.string.folder_open, name), onClick = onToggle)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.Folder, null, tint = Lumen.colors.muted)
        Text(name, style = LumenText.section, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("$count", style = LumenText.small)
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Lumen.colors.muted)
    }
}

/** Escolher uma pasta que já existe ou escrever o nome de uma nova. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FolderDialog(playlist: PlaylistEntity, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val all by remember { Graph.db.playlistDao().observeAllByName() }.collectAsStateWithLifecycle(emptyList())
    var name by remember { mutableStateOf(playlist.folder) }
    LumenDialog(
        title = stringResource(R.string.folder_move),
        confirm = stringResource(R.string.action_save),
        cancel = true,
        scroll = true,
        onConfirm = {
            scope.launch {
                Graph.db.playlistDao().setFolder(playlist.id, name.trim())
                onDismiss()
            }
        },
        onDismiss = onDismiss,
    ) {
        LumenTextField(name, { name = it }, stringResource(R.string.folder_name))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice(stringResource(R.string.action_folder_none), name.isBlank(), { name = "" })
            all.map { it.folder }.filter { it.isNotEmpty() }.distinct().forEach { f -> Choice(f, name.trim() == f, { name = f }) }
        }
    }
}

/** Troca a ordem da playlist para que cada música combine com a seguinte. */
private suspend fun sortByRhythm(resources: Resources, playlist: PlaylistEntity) {
    val ids = Graph.db.playlistTrackDao().orderedTrackIds(playlist.id)
    val facts = Graph.db.knowledgeDao().facts().associateBy { it.trackId }
    if (ids.count { (facts[it]?.bpm ?: 0) > 0 } < 2) return Notices.show(resources.getString(R.string.rhythm_none))
    val undo = Graph.library.reorder(playlist.id, withContext(Dispatchers.Default) { Mixer.order(ids, facts) })
    Notices.show(resources.getString(if (playlist.remoteId != null) R.string.rhythm_done_sync else R.string.rhythm_done)) { undo() }
}

@Composable
private fun PlaylistCard(playlist: PlaylistEntity, tiles: List<PlaylistTile>, onOpen: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier
                .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
                .combinedClickable(onLongClick = { menu = true }, onClick = onOpen),
        ) {
            PlaylistCover(playlist, tiles, Modifier.fillMaxWidth().aspectRatio(1f))
            Text(
                playlist.name,
                style = LumenText.body.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(pluralStringResource(R.plurals.track_count, tiles.size, tiles.size), style = LumenText.small)
        }
        PlaylistMenu(playlist, menu, onDismiss = { menu = false })
    }
}

/** Editar e apagar, usados no cartão e dentro da playlist. */
@Composable
fun PlaylistMenu(playlist: PlaylistEntity, expanded: Boolean, onDismiss: () -> Unit, onDeleted: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var moving by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf<String?>(null) }
    val export = rememberM3uExport(playlist)
    DropdownMenu(expanded, onDismissRequest = onDismiss) {
        MenuItem(Icons.Rounded.Edit, R.string.playlist_edit) { onDismiss(); editing = true }
        if (playlist.sourceUrl.isBlank()) {
            MenuItem(Icons.Rounded.Link, R.string.link_follow) { onDismiss(); linking = true }
        } else {
            MenuItem(Icons.Rounded.Refresh, R.string.link_news) { onDismiss(); checking = playlist.sourceUrl }
            MenuItem(Icons.Rounded.LinkOff, R.string.link_stop) {
                onDismiss()
                scope.launch { Graph.db.playlistDao().setSource(playlist.id, "", "") }
            }
        }
        MenuItem(Icons.Rounded.GraphicEq, R.string.rhythm_order) { onDismiss(); scope.launch { sortByRhythm(resources, playlist) } }
        MenuItem(Icons.Rounded.Folder, R.string.folder_move) { onDismiss(); moving = true }
        MenuItem(Icons.Rounded.SaveAlt, R.string.m3u_export) { onDismiss(); export() }
        MenuItem(Icons.Rounded.Delete, R.string.playlist_delete, danger = true) { onDismiss(); deleting = true }
    }
    if (moving) FolderDialog(playlist) { moving = false }
    if (linking) LinkDialog({ linking = false }) { linking = false; checking = it }
    checking?.let { LinkNewsDialog(playlist, it) { checking = null } }
    if (editing) {
        PlaylistDialog(playlist, onDismiss = { editing = false }) { name, c1, c2, image ->
            Graph.library.renamePlaylist(playlist.id, name)
            Graph.library.setPlaylistCover(playlist.id, c1, c2, image)
        }
    }
    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.playlist_delete_confirm, playlist.name),
            message = stringResource(R.string.playlist_delete_note),
            onConfirm = {
                onDeleted()
                scope.launch { Graph.library.deletePlaylist(playlist.id) }
            },
            onDismiss = { deleting = false },
        )
    }
}

// --- Vídeos e arquivos -------------------------------------------------------------

private enum class FileFilter(val label: Int) {
    Videos(R.string.files_videos),
    Audios(R.string.files_audios),
    Images(R.string.files_images),
    Favorites(R.string.files_favorites),
}

/** O histórico do que foi baixado, com as tags e os favoritos de sempre. */
@Composable
private fun FilesSection(open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = Graph.downloads.mediaDao()
    val loaded by remember { dao.observeAll() }.collectAsStateWithLifecycle(null)
    val all = loaded ?: return
    var filter by rememberSaveable { mutableStateOf(FileFilter.Videos) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }

    val tags = remember(all) { all.flatMap { it.tagList() }.distinct().sorted() }
    val shown = remember(all, filter, tag) {
        all.filter {
            when (filter) {
                FileFilter.Videos -> !it.isAudio && !it.isImage
                FileFilter.Audios -> it.isAudio
                FileFilter.Images -> it.isImage
                FileFilter.Favorites -> it.favorite
            } && (tag == null || tag in it.tagList())
        }
    }

    Column {
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Lumen.dimens.margin),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FileFilter.entries.forEach { Choice(stringResource(it.label), it == filter, { filter = it }) }
            tags.forEach { Choice("#$it", it == tag, { tag = if (tag == it) null else it }) }
        }
        if (shown.isEmpty()) {
            EmptyState(
                Icons.Rounded.VideoLibrary,
                stringResource(R.string.files_empty),
                stringResource(R.string.files_empty_hint),
            )
            return@Column
        }
        LazyVerticalGrid(
            GridCells.Adaptive(minSize = 160.dp),
            contentPadding = PaddingValues(Lumen.dimens.margin),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shown, key = { it.id }) { item ->
                FileCard(item, { open(Routes.convert(item.contentUri)) }) {
                    when {
                        item.isImage -> viewFile(context, item.contentUri, item.mime)
                        item.isAudio -> scope.launch { playFile(item) }
                        else -> open(Routes.video(item.id))
                    }
                }
            }
        }
    }
}

private val MediaItem.mime: String
    get() = when {
        isImage -> mimeType ?: "image/*"
        isAudio -> "audio/*"
        else -> "video/*"
    }

fun MediaItem.tagList(): List<String> = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }

/** Áudio do histórico toca no player de música; se saiu da biblioteca, volta para ela. */
private suspend fun playFile(item: MediaItem) {
    val dao = Graph.db.trackDao()
    val track = dao.byPath(item.contentUri) ?: run {
        Graph.library.importHistory(listOf(item))
        dao.byPath(item.contentUri)
    }
    track?.let { PlayerController.playTrack(it, listOf(it.id), "") }
}

@Composable
private fun FileCard(item: MediaItem, onConvert: () -> Unit, onOpen: () -> Unit) {
    val c = Lumen.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    Column(
        Modifier
            .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
            .clickable(onClick = onOpen),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
                .background(c.card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when {
                    item.isImage -> Icons.Rounded.Image
                    item.isAudio -> Icons.Rounded.MusicNote
                    else -> Icons.Rounded.VideoLibrary
                },
                null,
                tint = c.faint,
                modifier = Modifier.size(34.dp),
            )
            AsyncImage(
                model = item.thumbnailUrl ?: item.contentUri.takeIf { !item.isAudio },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            item.durationSec?.let {
                Text(
                    formatDuration(it * 1000),
                    style = LumenText.label.copy(color = androidx.compose.ui.graphics.Color.White),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.7f))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.title, style = LumenText.small.copy(color = c.text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val detail = item.tagList().joinToString(" ") { "#$it" }.ifEmpty { item.uploader.orEmpty() }
                if (detail.isNotEmpty()) {
                    Text(detail, style = LumenText.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (item.favorite) {
                Icon(Icons.Rounded.Star, stringResource(R.string.files_favorites), tint = c.accentText, modifier = Modifier.size(16.dp))
            }
            Box {
                IconAction(Icons.Rounded.MoreVert, stringResource(R.string.action_more_for, item.title)) { menu = true }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    MenuItem(
                        if (item.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        if (item.favorite) R.string.files_unfavorite else R.string.files_favorite,
                    ) {
                        menu = false
                        scope.launch { Graph.downloads.mediaDao().update(item.copy(favorite = !item.favorite)) }
                    }
                    MenuItem(Icons.Rounded.Sell, R.string.tags_edit) { menu = false; tagging = true }
                    if (item.mime != "application/pdf") {
                        MenuItem(Icons.Rounded.SwapHoriz, R.string.convert_action) { menu = false; onConvert() }
                    }
                    if (item.contentUri.startsWith("content://")) {
                        MenuItem(Icons.Rounded.Share, R.string.action_share) {
                            menu = false
                            shareFile(context, item.contentUri, item.mime)
                        }
                    }
                    MenuItem(Icons.Rounded.Delete, R.string.files_remove, danger = true) { menu = false; deleting = true }
                }
            }
        }
    }

    if (tagging) {
        var text by remember { mutableStateOf(item.tags) }
        LumenDialog(
            title = stringResource(R.string.tags_edit),
            confirm = stringResource(R.string.action_save),
            cancel = true,
            onConfirm = {
                val clean = item.copy(tags = text).tagList().distinct().joinToString(", ")
                scope.launch { Graph.downloads.mediaDao().update(item.copy(tags = clean)) }
                tagging = false
            },
            onDismiss = { tagging = false },
        ) { LumenTextField(text, { text = it }, stringResource(R.string.tags_hint)) }
    }
    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.files_remove_title),
            message = stringResource(R.string.files_remove_note),
            confirm = stringResource(R.string.files_remove),
            onConfirm = { scope.launch { Graph.downloads.mediaDao().delete(item) } },
            onDismiss = { deleting = false },
        )
    }
}
