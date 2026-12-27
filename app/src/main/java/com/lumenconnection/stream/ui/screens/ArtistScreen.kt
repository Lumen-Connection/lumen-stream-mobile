package com.lumenconnection.stream.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.ArtistImageEntity
import com.lumenconnection.stream.library.ArtistRuleEntity
import com.lumenconnection.stream.library.Artists
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.media.CoverStore
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.LumenDialog
import com.lumenconnection.stream.ui.LumenTextField
import com.lumenconnection.stream.ui.MenuItem
import com.lumenconnection.stream.ui.Notices
import com.lumenconnection.stream.ui.Routes
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.Selection
import com.lumenconnection.stream.ui.SelectionBar
import com.lumenconnection.stream.ui.SubpageHeader
import com.lumenconnection.stream.ui.TrackRow
import com.lumenconnection.stream.ui.coverFill
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.theme.onColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val TOP = 5

/** Foto escolhida pela pessoa ou a capa de uma música. Nada é buscado na internet. */
@Composable
fun ArtistPhoto(artist: Artists.Artist, modifier: Modifier = Modifier) {
    val cover = artist.cover
    val fill = coverFill(cover?.coverColor1 ?: "#4aa8e8", cover?.coverColor2 ?: "#5d7fd4")
    Box(
        modifier
            .clip(CircleShape)
            .background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Person, null, tint = onColor(fill).copy(alpha = 0.85f), modifier = Modifier.fillMaxSize(0.5f))
        val image = artist.image.ifBlank { cover?.coverPath.orEmpty() }
        if (image.isNotBlank()) {
            AsyncImage(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Todos os artistas da biblioteca. */
@Composable
fun ArtistsSection(open: (String) -> Unit) {
    val index = Graph.artists.collectAsStateWithLifecycle().value ?: return
    if (index.list.isEmpty()) {
        EmptyState(Icons.Rounded.Person, stringResource(R.string.artists_empty), stringResource(R.string.home_empty_subtitle))
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(minSize = 100.dp),
        contentPadding = PaddingValues(Lumen.dimens.margin),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(index.list, key = { it.key }) { artist ->
            Column(
                Modifier
                    .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
                    .clickable { open(Routes.artist(artist.name)) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ArtistPhoto(artist, Modifier.fillMaxWidth().aspectRatio(1f))
                Text(
                    artist.name,
                    style = LumenText.small.copy(color = Lumen.colors.text, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(pluralStringResource(R.plurals.track_count, artist.all.size, artist.all.size), style = LumenText.label)
            }
        }
    }
}

private enum class Fix { None, Whole, Split, Join, Hide }

/** Tudo de um artista: o que ele canta, onde participa e as correções do nome. */
@Composable
fun ArtistScreen(name: String, onBack: () -> Unit) {
    val index = Graph.artists.collectAsStateWithLifecycle().value ?: return
    // Juntar com outro muda o nome sem sair da tela.
    var shown by rememberSaveable(name) { mutableStateOf(name) }
    val artist = index.get(shown)
    val selection = remember { Selection() }
    var menu by remember { mutableStateOf(false) }
    var fix by remember { mutableStateOf(Fix.None) }
    if (artist == null) {
        Column(Modifier.fillMaxSize()) {
            SubpageHeader("", onBack)
            EmptyState(Icons.Rounded.Person, stringResource(R.string.artist_gone, shown), stringResource(R.string.artist_gone_hint))
        }
        return
    }
    val all = artist.all
    val best = remember(all) {
        all.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(TOP).takeIf { all.size > TOP }.orEmpty()
    }
    val bestTitle = stringResource(R.string.sort_plays)
    val songsTitle = stringResource(R.string.library_songs)
    val featuredTitle = stringResource(R.string.artist_featured)

    Column(Modifier.fillMaxSize()) {
        if (selection.active) SelectionBar(selection, all)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
            item {
                SubpageHeader("", onBack) {
                    Box {
                        IconAction(Icons.Rounded.MoreVert, stringResource(R.string.action_more)) { menu = true }
                        ArtistMenu(artist, menu, { menu = false }) { fix = it }
                    }
                }
            }
            item {
                Row(
                    Modifier.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ArtistPhoto(artist, Modifier.size(116.dp))
                    Text(
                        artist.name,
                        style = LumenText.title,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                }
            }
            item { PlayAllRow(all, artist.name) }
            fun section(prefix: String, title: String, tracks: List<TrackEntity>) {
                if (tracks.isEmpty()) return
                item(key = prefix) { SectionTitle(title, Modifier.padding(horizontal = 8.dp)) }
                items(tracks, key = { "$prefix${it.id}" }) { TrackRow(it, tracks, artist.name, selection = selection) }
            }
            section("best", bestTitle, best)
            section("own", songsTitle, artist.tracks)
            section("guest", featuredTitle, artist.featured)
        }
    }
    ArtistFixes(artist, index, fix, onDismiss = { fix = Fix.None }, onRenamed = { shown = it }, onHidden = onBack)
}

@Composable
private fun ArtistMenu(artist: Artists.Artist, expanded: Boolean, onDismiss: () -> Unit, onFix: (Fix) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = Graph.db.extrasDao()
    suspend fun photo(path: String?) {
        if (path == null) dao.dropArtistImage(artist.key) else dao.setArtistImage(ArtistImageEntity(artist.key, path))
        if (artist.image.isNotBlank()) withContext(Dispatchers.IO) { CoverStore.delete(context, artist.image) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                    ?.let { CoverStore.save(context, it) }
            }
            if (saved != null) photo(saved) else Notices.show(context.getString(R.string.song_cover_failed))
        }
    }
    fun act(block: () -> Unit) { onDismiss(); block() }
    DropdownMenu(expanded, onDismissRequest = onDismiss) {
        MenuItem(Icons.Rounded.Image, R.string.artist_photo) {
            act { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (artist.image.isNotBlank()) {
            MenuItem(Icons.Rounded.HideImage, R.string.artist_photo_remove) { act { scope.launch { photo(null) } } }
        }
        MenuItem(Icons.Rounded.Person, R.string.artist_whole) { act { onFix(Fix.Whole) } }
        MenuItem(Icons.AutoMirrored.Rounded.CallSplit, R.string.artist_split) { act { onFix(Fix.Split) } }
        MenuItem(Icons.AutoMirrored.Rounded.MergeType, R.string.artist_join) { act { onFix(Fix.Join) } }
        MenuItem(Icons.Rounded.PersonOff, R.string.artist_hide) { act { onFix(Fix.Hide) } }
    }
}

/** Correções dos nomes. Valem para a biblioteca toda, se desfazem e não mexem no texto das músicas. */
@Composable
private fun ArtistFixes(
    artist: Artists.Artist,
    index: Artists.Index,
    fix: Fix,
    onDismiss: () -> Unit,
    onRenamed: (String) -> Unit,
    onHidden: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    fun save(name: String, kind: String, value: String, after: () -> Unit = {}) {
        scope.launch {
            val undo = Graph.library.fixArtist(name, kind, value)
            Notices.show(resources.getString(R.string.artist_fixed), undo)
            after()
        }
        onDismiss()
    }
    // Os textos das músicas dele que hoje viram mais de um artista.
    val credits = remember(artist, index) {
        artist.all.filter { index.of(it.id).size > 1 && Artists.key(it.artist) != artist.key }.map { it.artist }
            .filter { it.isNotBlank() }.distinct().sorted()
    }
    when (fix) {
        Fix.None -> Unit
        Fix.Whole -> LumenDialog(
            title = stringResource(R.string.artist_whole),
            confirm = stringResource(R.string.action_cancel),
            onConfirm = onDismiss,
            onDismiss = onDismiss,
        ) {
            if (credits.isEmpty()) Text(stringResource(R.string.artist_whole_none, artist.name), style = LumenText.body)
            else {
                Text(stringResource(R.string.artist_whole_hint), style = LumenText.small)
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(credits) { credit ->
                        PickRow(credit) {
                            save(credit, ArtistRuleEntity.WHOLE, Json.encodeToString(listOf(credit))) { onRenamed(credit) }
                        }
                    }
                }
            }
        }
        Fix.Split -> {
            var text by remember { mutableStateOf(artist.name) }
            val names = text.split(';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy(Artists::key)
            LumenDialog(
                title = stringResource(R.string.artist_split),
                confirm = stringResource(R.string.action_save),
                enabled = names.size > 1,
                cancel = true,
                onConfirm = {
                    save(artist.name, ArtistRuleEntity.WHOLE, Json.encodeToString(names)) { onRenamed(names.first()) }
                },
                onDismiss = onDismiss,
            ) {
                Text(stringResource(R.string.artist_split_hint), style = LumenText.small)
                LumenTextField(text, { text = it }, stringResource(R.string.song_artist_hint))
                if (names.size > 1) Text(names.joinToString("  +  "), style = LumenText.body)
            }
        }
        Fix.Join -> {
            var query by remember { mutableStateOf("") }
            val others = remember(query, index) {
                (if (query.isBlank()) index.list else index.search(query)).filter { it.key != artist.key }
            }
            LumenDialog(
                title = stringResource(R.string.artist_join),
                confirm = stringResource(R.string.action_cancel),
                onConfirm = onDismiss,
                onDismiss = onDismiss,
            ) {
                Text(stringResource(R.string.artist_join_hint, artist.name), style = LumenText.small)
                LumenTextField(query, { query = it }, stringResource(R.string.artist_search), icon = Icons.Rounded.Search)
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(others, key = { it.key }) { other ->
                        PickRow(other.name) {
                            save(artist.name, ArtistRuleEntity.ALIAS, other.name) { onRenamed(other.name) }
                        }
                    }
                }
            }
        }
        Fix.Hide -> LumenDialog(
            title = stringResource(R.string.artist_hide_confirm, artist.name),
            confirm = stringResource(R.string.artist_hide),
            cancel = true,
            onConfirm = { save(artist.name, ArtistRuleEntity.HIDDEN, artist.name, onHidden) },
            onDismiss = onDismiss,
        ) { Text(stringResource(R.string.artist_hide_hint), style = LumenText.small) }
    }
}

@Composable
private fun PickRow(text: String, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp),
    contentAlignment = Alignment.CenterStart,
) { Text(text, style = LumenText.body) }
