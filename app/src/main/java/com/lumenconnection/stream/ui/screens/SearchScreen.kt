package com.lumenconnection.stream.ui.screens

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.lumenconnection.stream.ui.TrackCover
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.library.LyricLine
import com.lumenconnection.stream.library.TrackEntity
import androidx.compose.runtime.produceState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.db.MediaItem
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.LumenTextField
import com.lumenconnection.stream.ui.PlaylistCover
import com.lumenconnection.stream.ui.Routes
import com.lumenconnection.stream.ui.ScreenHeading
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.TrackRow
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.util.TextUtils
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Procura em músicas, playlists e vídeos. Ignora acentos e maiúsculas. */
@Composable
fun SearchScreen(open: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val needle = remember(query) { TextUtils.normalized(query.trim()) }
    val tracks by remember(needle) {
        if (needle.isEmpty()) flowOf(emptyList()) else Graph.db.trackDao().search(needle)
    }.collectAsStateWithLifecycle(emptyList())
    val playlists by remember(needle) {
        if (needle.isEmpty()) flowOf(emptyList()) else Graph.db.playlistDao().search(needle)
    }.collectAsStateWithLifecycle(emptyList())
    val videos by remember(needle) {
        // O histórico não guarda o título sem acento, então a comparação é aqui.
        if (needle.isEmpty()) flowOf(emptyList()) else Graph.downloads.mediaDao().observeAll().map { all ->
            all.filter { !it.isAudio && !it.isImage && needle in TextUtils.normalized("${it.title} ${it.uploader.orEmpty()} ${it.tags}") }
        }
    }.collectAsStateWithLifecycle(emptyList())
    val index by Graph.artists.collectAsStateWithLifecycle()
    val artists = remember(needle, index) { if (needle.isEmpty()) emptyList() else index?.search(needle).orEmpty().take(8) }
    val letters by Graph.lyrics.collectAsStateWithLifecycle()
    // As que têm o trecho na letra, com o verso em que ele começa.
    val verses by produceState(emptyList<Pair<TrackEntity, LyricLine>>(), query, letters) {
        value = withContext(Dispatchers.Default) {
            val hits = letters?.find(query, 20).orEmpty()
            val byId = Graph.db.trackDao().byIds(hits.map { it.trackId }).associateBy { it.id }
            hits.mapNotNull { hit -> byId[hit.trackId]?.takeIf { !it.missing }?.let { it to hit.line } }
        }
    }
    val tiles by rememberTiles()
    val margin = Lumen.dimens.margin

    val artistsTitle = stringResource(R.string.library_artists)
    val playlistsTitle = stringResource(R.string.library_playlists)
    val songsTitle = stringResource(R.string.library_songs)
    val lyricsTitle = stringResource(R.string.lyrics_title)
    val videosTitle = stringResource(R.string.files_videos)
    val context = stringResource(R.string.search_results_for, query.trim())

    Column(Modifier.fillMaxSize()) {
        ScreenHeading(stringResource(R.string.nav_search), Modifier.padding(start = margin, top = 10.dp).heightIn(min = 48.dp).wrapContentHeight())
        LumenTextField(
            query,
            { query = it },
            stringResource(R.string.search_hint),
            modifier = Modifier.padding(horizontal = margin, vertical = 10.dp),
            icon = Icons.Rounded.Search,
        )
        when {
            needle.isEmpty() -> EmptyState(Icons.Rounded.Search, stringResource(R.string.search_empty_prompt))
            tracks.isEmpty() && playlists.isEmpty() && videos.isEmpty() && artists.isEmpty() && verses.isEmpty() ->
                EmptyState(Icons.Rounded.Search, stringResource(R.string.search_no_results, query.trim()))
            else -> LazyColumn(contentPadding = PaddingValues(horizontal = 8.dp)) {
                if (artists.isNotEmpty()) {
                    item { SectionTitle(artistsTitle, Modifier.padding(horizontal = 8.dp)) }
                    items(artists, key = { "a${it.key}" }) { artist ->
                        val count = pluralStringResource(R.plurals.track_count, artist.all.size, artist.all.size)
                        ResultRow(artist.name, count, { open(Routes.artist(artist.name)) }) {
                            ArtistPhoto(artist, Modifier.size(Lumen.dimens.cover))
                        }
                    }
                }
                if (playlists.isNotEmpty()) {
                    item { SectionTitle(playlistsTitle, Modifier.padding(horizontal = 8.dp)) }
                    items(playlists, key = { "p${it.id}" }) { playlist ->
                        ResultRow(playlist.name, null, { open(Routes.playlist(playlist.id)) }) {
                            PlaylistCover(playlist, tiles[playlist.id].orEmpty(), Modifier.size(Lumen.dimens.cover))
                        }
                    }
                }
                if (tracks.isNotEmpty()) {
                    item { SectionTitle(songsTitle, Modifier.padding(horizontal = 8.dp)) }
                    items(tracks, key = { "t${it.id}" }) { TrackRow(it, tracks, context) }
                }
                if (verses.isNotEmpty()) {
                    item { SectionTitle(lyricsTitle, Modifier.padding(horizontal = 8.dp)) }
                    items(verses, key = { "l${it.first.id}" }) { (track, line) ->
                        ResultRow(track.title, "“${line.text}”", {
                            PlayerController.playTrackAt(track, listOf(track.id), context, line.atMs ?: 0)
                        }) { TrackCover(track, Modifier.size(Lumen.dimens.cover)) }
                    }
                }
                if (videos.isNotEmpty()) {
                    item { SectionTitle(videosTitle, Modifier.padding(horizontal = 8.dp)) }
                    items(videos, key = { "v${it.id}" }) { video ->
                        ResultRow(video.title, video.uploader, { open(Routes.video(video.id)) }) {
                            VideoCover(video)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoCover(video: MediaItem) = Box(
    Modifier.size(Lumen.dimens.cover).clip(RoundedCornerShape(8.dp)).background(Lumen.colors.hover),
    contentAlignment = Alignment.Center,
) {
    Icon(Icons.Rounded.VideoLibrary, null, tint = Lumen.colors.accentText)
    AsyncImage(
        video.thumbnailUrl ?: video.contentUri,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun ResultRow(title: String, subtitle: String?, onClick: () -> Unit, leading: @Composable () -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .heightIn(min = Lumen.dimens.row)
        .padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    leading()
    Column {
        Text(title, style = LumenText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) Text(subtitle, style = LumenText.small, maxLines = 1)
    }
}
