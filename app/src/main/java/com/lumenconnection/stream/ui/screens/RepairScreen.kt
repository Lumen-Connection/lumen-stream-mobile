package com.lumenconnection.stream.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.Duplicates
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.media.LibraryCare
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.Notices
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.SubpageHeader
import com.lumenconnection.stream.ui.TrackCover
import com.lumenconnection.stream.ui.TrackRow
import com.lumenconnection.stream.ui.formatDuration
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Músicas cujo arquivo sumiu e músicas repetidas. Nenhum arquivo é apagado aqui. */
@Composable
fun RepairScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val pick = rememberFilePicker()
    var checked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        LibraryCare.findMissing(context)
        checked = true
    }
    val tracks by remember { Graph.db.trackDao().observeAll() }.collectAsStateWithLifecycle(null)
    val all = tracks
    val missing = remember(all) { all.orEmpty().filter { it.missing } }
    val copies by produceState<List<List<TrackEntity>>?>(null, all) {
        value = all?.let { withContext(Dispatchers.Default) { Duplicates.find(it) } }
    }
    val missingTitle = stringResource(R.string.repair_missing)
    Column(Modifier.fillMaxSize()) {
        SubpageHeader(stringResource(R.string.repair_title), onBack)
        val groups = copies
        if (!checked || groups == null) {
            EmptyState(Icons.Rounded.Search, stringResource(R.string.repair_checking))
            return@Column
        }
        if (missing.isEmpty() && groups.isEmpty()) {
            EmptyState(Icons.Rounded.CheckCircle, stringResource(R.string.repair_fine), stringResource(R.string.repair_fine_hint))
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(start = Lumen.dimens.margin, end = Lumen.dimens.margin, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (missing.isNotEmpty()) {
                item { SectionTitle(missingTitle) }
                item {
                    LumenCard {
                        Text(stringResource(R.string.repair_missing_hint), style = LumenText.small)
                        LumenButton(
                            stringResource(R.string.repair_find),
                            pick,
                            modifier = Modifier.padding(top = 10.dp),
                            icon = Icons.Rounded.AudioFile,
                        )
                    }
                }
                items(missing, key = { "m${it.id}" }) { TrackRow(it, missing, missingTitle) }
            }
            if (groups.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.repair_copies)) }
                item { Text(stringResource(R.string.repair_copies_hint), style = LumenText.small) }
                items(groups, key = { "g${it.first().id}" }) { group ->
                    LumenCard {
                        group.forEachIndexed { i, t ->
                            Row(
                                Modifier.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TrackCover(t, Modifier.size(40.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(t.title, style = LumenText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val plays = pluralStringResource(R.plurals.plays_count, t.playCount, t.playCount)
                                    Text("${t.artist} · ${formatDuration(t.durationMs)} · $plays", style = LumenText.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (i == 0) Text(stringResource(R.string.repair_keeps), style = LumenText.label.copy(color = Lumen.colors.accentText))
                            }
                        }
                        LumenButton(
                            stringResource(R.string.repair_merge),
                            {
                                scope.launch {
                                    Graph.library.merge(group.first().id, group.drop(1).map { it.id })
                                    PlayerController.refresh()
                                    Notices.show(resources.getString(R.string.repair_merged, group.first().title))
                                }
                            },
                            kind = ButtonKind.Soft,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
