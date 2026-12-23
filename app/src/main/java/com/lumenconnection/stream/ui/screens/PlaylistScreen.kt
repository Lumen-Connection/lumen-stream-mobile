package com.lumenconnection.stream.ui.screens

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.SortMode
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.LumenTextField
import com.lumenconnection.stream.ui.PlaylistCover
import com.lumenconnection.stream.ui.Selection
import com.lumenconnection.stream.ui.SelectionBar
import com.lumenconnection.stream.ui.SubpageHeader
import com.lumenconnection.stream.ui.TrackRow
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.util.TextUtils
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val SortMode.label: Int
    get() = when (this) {
        SortMode.CUSTOM -> R.string.sort_custom
        SortMode.TITLE -> R.string.sort_title
        SortMode.ARTIST -> R.string.sort_artist
        SortMode.RECENT -> R.string.sort_recent
        SortMode.OLDEST -> R.string.sort_oldest
        SortMode.DURATION -> R.string.sort_duration
    }

@Composable
fun PlaylistScreen(id: Long, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val dao = Graph.db.playlistDao()
    val links = Graph.db.playlistTrackDao()
    val playlist by remember(id) { dao.observeById(id) }.collectAsStateWithLifecycle(null)
    val tiles by rememberTiles()
    val sort = playlist?.sortMode ?: SortMode.CUSTOM
    val loaded by remember(id, sort) {
        when (sort) {
            SortMode.CUSTOM -> links.observeCustom(id)
            SortMode.TITLE -> links.observeByTitle(id)
            SortMode.ARTIST -> links.observeByArtist(id)
            SortMode.RECENT -> links.observeByRecent(id)
            SortMode.OLDEST -> links.observeByOldest(id)
            SortMode.DURATION -> links.observeByDuration(id)
        }
    }.collectAsStateWithLifecycle(null)

    var filter by remember { mutableStateOf("") }
    var filtering by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val selection = remember(id) { Selection() }

    val current = playlist ?: return
    val all = loaded.orEmpty()
    val tracks = remember(all, filter) {
        val needle = TextUtils.normalized(filter.trim())
        if (needle.isEmpty()) all else all.filter { needle in it.searchKey }
    }
    // Reordenar uma lista filtrada ou ordenada por título não teria destino definido.
    val reorderable = sort == SortMode.CUSTOM && filter.isBlank() && !selection.active

    val rowPx = with(LocalDensity.current) { Lumen.dimens.row.toPx() }
    val haptics = LocalHapticFeedback.current
    val latest by rememberUpdatedState(tracks)
    var dragging by remember { mutableStateOf<Long?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val moveUp = stringResource(R.string.action_move_up)
    val moveDown = stringResource(R.string.action_move_down)

    fun move(trackId: Long, by: Int) {
        val from = latest.indexOfFirst { it.id == trackId }
        val to = (from + by).coerceIn(0, latest.lastIndex)
        if (from >= 0 && to != from) scope.launch { Graph.library.moveTrack(id, trackId, to) }
    }

    Column(Modifier.fillMaxSize()) {
        SelectionBar(selection, tracks)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                SubpageHeader("", onBack) {
                    IconAction(Icons.Rounded.Search, stringResource(R.string.search_in_playlist)) {
                        filtering = !filtering
                        filter = ""
                    }
                    Box {
                        IconAction(
                            Icons.AutoMirrored.Rounded.Sort,
                            stringResource(R.string.sort_by, stringResource(sort.label)),
                        ) { sorting = true }
                        SortMenu(sorting, SortMode.entries, sort, { it.label }, { sorting = false }) {
                            scope.launch { dao.setSortMode(id, it) }
                        }
                    }
                    Box {
                        IconAction(Icons.Rounded.MoreVert, stringResource(R.string.action_more)) { menu = true }
                        PlaylistMenu(current, menu, onDismiss = { menu = false }, onDeleted = onBack)
                    }
                }
            }
            item {
                Row(
                    Modifier.padding(horizontal = Lumen.dimens.margin, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    PlaylistCover(current, tiles[id].orEmpty(), Modifier.size(124.dp), radius = Lumen.dimens.radius)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(current.name, style = LumenText.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        val minutes = (all.sumOf { it.durationMs } / 60_000).toInt()
                        if (minutes > 0) {
                            Text(pluralStringResource(R.plurals.minutes, minutes, minutes), style = LumenText.small)
                        }
                    }
                }
            }
            if (filtering) {
                item {
                    LumenTextField(
                        filter,
                        { filter = it },
                        stringResource(R.string.search_in_playlist),
                        modifier = Modifier.padding(horizontal = Lumen.dimens.margin, vertical = 6.dp),
                        icon = Icons.Rounded.Search,
                    )
                }
            }
            when {
                loaded == null -> Unit
                all.isEmpty() -> item {
                    EmptyState(
                        Icons.AutoMirrored.Rounded.QueueMusic,
                        stringResource(R.string.playlist_empty),
                        stringResource(R.string.playlist_empty_hint),
                    )
                }
                tracks.isEmpty() -> item {
                    EmptyState(Icons.Rounded.Search, stringResource(R.string.search_no_results, filter))
                }
                else -> {
                    item { Box(Modifier.padding(horizontal = 8.dp)) { PlayAllRow(tracks, current.name) } }
                    itemsIndexed(tracks, key = { _, t -> t.id }) { _, track ->
                        val held = dragging == track.id
                        TrackRow(
                            track,
                            tracks,
                            current.name,
                            inPlaylistId = id,
                            longPressMenu = !reorderable,
                            selection = selection,
                            modifier = Modifier
                                .animateItem()
                                .padding(horizontal = 8.dp)
                                .zIndex(if (held) 1f else 0f)
                                .graphicsLayer {
                                    if (held) {
                                        translationY = offset
                                        alpha = 0.9f
                                    }
                                }
                                .then(
                                    if (!reorderable) Modifier else Modifier
                                        // Arrastar não existe para quem usa leitor de tela.
                                        .semantics {
                                            customActions = listOf(
                                                CustomAccessibilityAction(moveUp) { move(track.id, -1); true },
                                                CustomAccessibilityAction(moveDown) { move(track.id, 1); true },
                                            )
                                        }
                                        .pointerInput(track.id) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    dragging = track.id
                                                    offset = 0f
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    offset += amount.y
                                                },
                                                onDragEnd = {
                                                    move(track.id, (offset / rowPx).roundToInt())
                                                    dragging = null
                                                },
                                                onDragCancel = { dragging = null },
                                            )
                                        }
                                ),
                        )
                    }
                }
            }
        }
    }
}
