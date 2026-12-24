package com.lumenconnection.stream.ui.screens

import com.lumenconnection.stream.ui.rememberPlays
import com.lumenconnection.stream.ui.ThisTimeBanner
import com.lumenconnection.stream.ui.MoodRow
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.History
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.BrandSymbol
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.PlaylistCover
import com.lumenconnection.stream.ui.Routes
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.TrackCover
import com.lumenconnection.stream.ui.TrackMenu
import com.lumenconnection.stream.ui.playableWith
import com.lumenconnection.stream.ui.UpdateBanner
import com.lumenconnection.stream.ui.formatDuration
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.util.Greeting
import java.util.Calendar
import kotlin.random.Random
import kotlinx.coroutines.flow.map

private const val SHELF = 12

/** Atalhos no alto: curtidas e as playlists, em duas colunas. */
private const val TILES = 6

@Composable
fun HomeScreen(open: (String) -> Unit) {
    val db = Graph.db
    val playlists by remember { db.playlistDao().observeAllByName() }.collectAsStateWithLifecycle(emptyList())
    val tiles by rememberTiles()
    val played by remember { db.trackDao().observeRecentlyPlayed(SHELF) }.collectAsStateWithLifecycle(emptyList())
    val added by remember { db.trackDao().observeRecentlyAdded(SHELF) }.collectAsStateWithLifecycle(emptyList())
    // Nulo até o banco responder: sem isso o aviso de vazio pisca ao abrir o app.
    val total by remember { db.trackDao().observeCount() }.collectAsStateWithLifecycle(null)
    val playedTitle = stringResource(R.string.home_recently_played)
    val addedTitle = stringResource(R.string.home_recently_added)
    val plays by rememberPlays()
    val margin = Lumen.dimens.margin

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(Lumen.dimens.gap),
    ) {
        item { Header { open(Routes.SETTINGS) } }
        item { Box(Modifier.padding(horizontal = margin)) { UpdateBanner() } }

        if (total == 0) {
            item {
                EmptyState(
                    Icons.Rounded.LibraryMusic,
                    stringResource(R.string.home_empty_title),
                    stringResource(R.string.home_empty_subtitle),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LumenButton(
                            stringResource(R.string.home_download_first),
                            onClick = { open(Routes.DOWNLOADS) },
                            icon = Icons.Rounded.Download,
                        )
                        LumenButton(
                            stringResource(R.string.home_sync_pc),
                            onClick = { open(Routes.SYNC) },
                            kind = ButtonKind.Soft,
                            icon = Icons.Rounded.Computer,
                        )
                    }
                }
            }
            return@LazyColumn
        }

        item {
            Column(
                Modifier.padding(horizontal = margin),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val shortcuts: List<@Composable (Modifier) -> Unit> = buildList {
                    add { m ->
                        Shortcut(stringResource(R.string.library_liked), { open(Routes.LIKED) }, m) {
                            Box(
                                Modifier.size(52.dp).background(Lumen.colors.accent),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Rounded.Favorite, null, tint = Lumen.colors.onAccent) }
                        }
                    }
                    playlists.take(TILES - 1).forEach { playlist ->
                        add { m ->
                            Shortcut(playlist.name, { open(Routes.playlist(playlist.id)) }, m) {
                                PlaylistCover(playlist, tiles[playlist.id].orEmpty(), Modifier.size(52.dp), radius = 0.dp)
                            }
                        }
                    }
                }
                shortcuts.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { it(Modifier.weight(1f)) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        item { ContinueFromDesktop(Modifier.padding(horizontal = margin)) }
        item { ThisTimeBanner(plays, Modifier.padding(horizontal = margin)) }
        item { AutoRow(open) }
        item { MoodRow() }
        if (played.isNotEmpty()) item { Shelf(playedTitle, played) }
        if (added.isNotEmpty()) item { Shelf(addedTitle, added) }
        item {
            Column(Modifier.padding(horizontal = margin), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinkCard(Icons.Rounded.History, R.string.recap_title, stringResource(R.string.recap_summary)) { open(Routes.RECAP) }
                LinkCard(Icons.Rounded.Checklist, R.string.care_title, stringResource(R.string.care_summary)) { open(Routes.CARE) }
            }
        }
    }
}

@Composable
private fun Header(onSettings: () -> Unit) {
    // Sorteada uma vez por entrada na tela, para não trocar a cada redesenho.
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val variant = remember { Random.nextInt(1000) }
    Row(
        Modifier.padding(start = Lumen.dimens.margin, end = 4.dp, top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandSymbol(Modifier.height(26.dp).padding(end = 12.dp))
        Text(
            stringResource(Greeting.resFor(hour, variant)),
            style = LumenText.title,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        IconAction(Icons.Rounded.Settings, stringResource(R.string.nav_settings), onClick = onSettings)
    }
}

@Composable
private fun Shortcut(label: String, onClick: () -> Unit, modifier: Modifier, cover: @Composable () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
            .background(Lumen.colors.card)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover()
        Text(
            label,
            style = LumenText.small.copy(color = Lumen.colors.text, fontWeight = FontWeight.SemiBold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
    }
}

@Composable
private fun Shelf(title: String, tracks: List<TrackEntity>) {
    val fetching by PlayerController.fetching.collectAsStateWithLifecycle()
    val margin = Lumen.dimens.margin
    Column {
        SectionTitle(title, Modifier.padding(horizontal = margin))
        LazyRow(
            contentPadding = PaddingValues(horizontal = margin),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(tracks, key = { it.id }) { track ->
                var menu by remember { mutableStateOf(false) }
                Column(
                    Modifier
                        .width(132.dp)
                        .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
                        .combinedClickable(onLongClick = { menu = true }) {
                            PlayerController.playTrack(track, playableWith(track, tracks), title)
                        },
                ) {
                    Box {
                        TrackCover(track, Modifier.size(132.dp), radius = Lumen.dimens.radiusSm)
                        if (fetching == track.id) {
                            val label = stringResource(R.string.track_fetching)
                            CircularProgressIndicator(
                                Modifier.align(Alignment.Center).semantics { contentDescription = label },
                                color = Color.White,
                            )
                        }
                        // Editar a música e a capa sem sair do Início.
                        Box(Modifier.align(Alignment.TopEnd)) {
                            IconAction(
                                Icons.Rounded.MoreVert,
                                stringResource(R.string.action_more_for, track.title),
                                modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                                tint = Color.White,
                                iconSize = 20.dp,
                            ) { menu = true }
                            TrackMenu(track, menu) { menu = false }
                        }
                    }
                    Text(
                        track.title,
                        style = LumenText.small.copy(color = Lumen.colors.text, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Text(track.artist, style = LumenText.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

/** A música que tocava no computador quando ele foi sincronizado pela última vez. */
@Composable
fun ContinueFromDesktop(modifier: Modifier = Modifier) {
    val remote by Graph.settings.desktopPlayback.collectAsStateWithLifecycle(null)
    val current by PlayerController.currentTrack.collectAsStateWithLifecycle()
    val track by produceState<TrackEntity?>(null, remote) {
        value = remote?.let { Graph.db.trackDao().byRemoteId(it.trackRemoteId) }
    }
    val here = track ?: return
    val state = remote ?: return
    // Sem o áudio no celular, oferecer seria convidar para um erro.
    if (here.isRemoteOnly || here.id == current?.id) return

    LumenCard(
        modifier,
        onClick = {
            PlayerController.playTrackAt(here, listOf(here.id), state.contextName, state.positionMs)
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TrackCover(here, Modifier.size(52.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.sync_continue_title),
                    style = LumenText.label.copy(color = Lumen.colors.accentText),
                )
                Text(here.title, style = LumenText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.sync_continue_at, formatDuration(state.positionMs)),
                    style = LumenText.small,
                )
            }
            Icon(Icons.Rounded.Computer, null, tint = Lumen.colors.muted)
        }
    }
}
