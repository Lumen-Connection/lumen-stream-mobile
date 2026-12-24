package com.lumenconnection.stream.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.Duplicates
import com.lumenconnection.stream.library.Lyrics
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.online.Finder
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.CleanTitlesDialog
import com.lumenconnection.stream.ui.ConsentDialog
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.LumenDialog
import com.lumenconnection.stream.ui.Notices
import com.lumenconnection.stream.ui.ProgressLine
import com.lumenconnection.stream.ui.Routes
import com.lumenconnection.stream.ui.SubpageHeader
import com.lumenconnection.stream.ui.SwitchRow
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.titleFixes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** O que falta numa música. */
enum class Gap(val title: Int, val hint: Int, val icon: ImageVector) {
    Cover(R.string.care_cover, R.string.care_cover_hint, Icons.Rounded.Image),
    Info(R.string.care_info, R.string.care_info_hint, Icons.Rounded.Album),
    Lyrics(R.string.care_lyrics, R.string.care_lyrics_hint, Icons.Rounded.Lyrics);

    fun of(tracks: List<TrackEntity>, lyrics: Lyrics.Index): List<TrackEntity> = tracks.filter { t ->
        !t.missing && when (this) {
            // Só no computador, a capa vem junto quando a música descer.
            Cover -> t.coverPath.isBlank() && !t.isRemoteOnly
            Info -> Finder.needsInfo(t)
            Lyrics -> t.id !in lyrics.ids
        }
    }
}

/** Tudo o que falta na biblioteca, num lugar só, com o que fazer em cada caso. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CareScreen(onBack: () -> Unit, open: (String) -> Unit) = SettingsPage(stringResource(R.string.care_title), onBack) {
    val scope = rememberCoroutineScope()
    val tracks = remember { Graph.db.trackDao().observeAll() }.collectAsStateWithLifecycle(null).value ?: return@SettingsPage
    val lyrics = Graph.lyrics.collectAsStateWithLifecycle().value ?: return@SettingsPage
    val facts by Graph.facts.collectAsStateWithLifecycle()
    val onlineLyrics by Graph.settings.onlineLyrics.collectAsStateWithLifecycle(false)
    val onlineInfo by Graph.settings.onlineInfo.collectAsStateWithLifecycle(false)
    val progress by Finder.progress.collectAsStateWithLifecycle()
    val suggestions by Finder.suggestions.collectAsStateWithLifecycle()
    // Nulo enquanto calcula: comparar a biblioteca inteira leva um instante.
    val broken by produceState<Pair<Int, Int>?>(null, tracks) {
        value = withContext(Dispatchers.Default) { tracks.count { it.missing } + Duplicates.find(tracks).size to titleFixes(tracks).size }
    }
    var asking by remember { mutableStateOf<Finder.What?>(null) }
    var cleaning by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf(false) }
    val gaps = remember(tracks, lyrics) { Gap.entries.associateWith { it.of(tracks, lyrics) } }
    val running = progress?.over == false

    fun start(what: Finder.What) = when (what) {
        Finder.What.Lyrics -> Finder.lyrics(gaps.getValue(Gap.Lyrics))
        Finder.What.Info -> Finder.info(gaps.getValue(Gap.Info))
    }

    Text(stringResource(R.string.care_hint), style = LumenText.small)
    progress?.let { ProgressCard(it) { reviewing = true } }
    if (progress == null && suggestions.isNotEmpty()) {
        LumenButton(stringResource(R.string.care_review), { reviewing = true }, kind = ButtonKind.Soft)
    }

    broken?.let { (repair, titles) ->
        CareCard(Icons.Rounded.Build, R.string.repair_title, repair, R.string.care_repair_hint) {
            LumenButton(stringResource(R.string.care_view), { open(Routes.REPAIR) }, kind = ButtonKind.Soft)
        }
        CareCard(Icons.Rounded.CleaningServices, R.string.titles_clean, titles, R.string.titles_clean_hint) {
            LumenButton(stringResource(R.string.care_view), { cleaning = true }, kind = ButtonKind.Soft)
        }
    }
    gaps.forEach { (gap, list) ->
        CareCard(gap.icon, gap.title, list.size, gap.hint) {
            val what = when (gap) { Gap.Cover -> null; Gap.Info -> Finder.What.Info; Gap.Lyrics -> Finder.What.Lyrics }
            if (what != null) LumenButton(
                stringResource(if (what == Finder.What.Info) R.string.care_fill else R.string.lyrics_find),
                { if (if (what == Finder.What.Info) onlineInfo else onlineLyrics) start(what) else asking = what },
                enabled = !running,
            )
            LumenButton(stringResource(R.string.care_view), { open(Routes.care(gap)) }, kind = ButtonKind.Soft)
        }
    }
    LumenCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.Rounded.GraphicEq, null, tint = Lumen.colors.accentText)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.care_sound), style = LumenText.body)
                Text(stringResource(R.string.care_sound_hint, facts.values.count { it.measured }, tracks.size), style = LumenText.small)
            }
        }
    }

    asking?.let { what ->
        ConsentDialog(what, { asking = null }) {
            scope.launch {
                if (what == Finder.What.Lyrics) Graph.settings.setOnlineLyrics(true) else Graph.settings.setOnlineInfo(true)
                start(what)
            }
        }
    }
    if (cleaning) CleanTitlesDialog(tracks) { cleaning = false }
    if (reviewing) ReviewDialog(suggestions) { reviewing = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CareCard(icon: ImageVector, title: Int, count: Int, hint: Int, actions: @Composable () -> Unit) = LumenCard {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(if (count == 0) Icons.Rounded.CheckCircle else icon, null, tint = Lumen.colors.accentText)
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = LumenText.body)
            Text(if (count == 0) stringResource(R.string.care_done) else stringResource(hint), style = LumenText.small)
        }
        if (count > 0) Text("$count", style = LumenText.section)
    }
    if (count > 0) FlowRow(
        Modifier.padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { actions() }
}

@Composable
private fun ProgressCard(p: Finder.Progress, onReview: () -> Unit) = LumenCard {
    val lyrics = p.what == Finder.What.Lyrics
    Text(stringResource(if (lyrics) R.string.consent_lyrics else R.string.consent_info), style = LumenText.body)
    Text(
        stringResource(R.string.care_progress, p.done, p.total, p.hits),
        style = LumenText.small,
        modifier = Modifier.padding(vertical = 6.dp),
    )
    p.busy?.let { Text(stringResource(if (it) R.string.online_busy else R.string.online_offline), style = LumenText.small.copy(color = Lumen.colors.danger)) }
    ProgressLine(p.done.toFloat() / p.total.coerceAtLeast(1), Modifier.padding(vertical = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!p.over) LumenButton(stringResource(R.string.care_stop), Finder::stop, kind = ButtonKind.Soft)
        else {
            if (!lyrics && p.hits > 0) LumenButton(stringResource(R.string.care_review), onReview)
            LumenButton(stringResource(R.string.action_done), Finder::dismiss, kind = ButtonKind.Soft)
        }
    }
}

/** As músicas de uma pendência, para resolver à mão ou em lote. */
@Composable
fun GapScreen(gap: Gap, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    SubpageHeader(stringResource(gap.title), onBack)
    val tracks = remember { Graph.db.trackDao().observeAll() }.collectAsStateWithLifecycle(null).value ?: return@Column
    val lyrics = Graph.lyrics.collectAsStateWithLifecycle().value ?: return@Column
    val list = remember(tracks, lyrics) { gap.of(tracks, lyrics) }
    if (list.isEmpty()) EmptyState(Icons.Rounded.CheckCircle, stringResource(R.string.care_done))
    else TrackList(list, stringResource(gap.title))
}

/** Antes e depois de cada música. Nada muda sem passar por aqui. */
@Composable
internal fun ReviewDialog(list: List<Finder.Suggestion>, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var replace by remember { mutableStateOf(false) }
    var picked by remember(list) { mutableStateOf(list.filter { it.found.sure }.map { it.track.id }.toSet()) }
    val chosen = list.filter { it.track.id in picked }
    LumenDialog(
        title = stringResource(R.string.care_review),
        confirm = stringResource(R.string.action_save),
        enabled = chosen.isNotEmpty(),
        cancel = true,
        onConfirm = {
            scope.launch {
                val (n, undo) = Finder.apply(chosen, replace)
                Finder.clearSuggestions()
                Finder.dismiss()
                PlayerController.refresh()
                Notices.show(resources.getQuantityString(R.plurals.songs_changed, n, n)) {
                    undo()
                    PlayerController.refresh()
                }
                onDismiss()
            }
        },
        onDismiss = onDismiss,
    ) {
        SwitchRow(stringResource(R.string.review_replace), replace) { replace = it }
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            items(list, key = { it.track.id }) { s ->
                val on = s.track.id in picked
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(on, role = Role.Checkbox) { picked = if (on) picked - s.track.id else picked + s.track.id }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(on, onCheckedChange = null)
                    Column {
                        Text("${s.track.title} · ${s.track.artist}", style = LumenText.body)
                        val c = Finder.change(s, replace)
                        val parts = listOfNotNull(c.title, c.artist, c.album, c.year?.toString(), c.genre) +
                            listOfNotNull(s.found.credits.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.credit_count, it, it) })
                        Text(
                            if (parts.isEmpty()) stringResource(R.string.review_nothing) else "→ " + parts.joinToString(" · "),
                            style = LumenText.small.copy(color = Lumen.colors.accentText),
                        )
                        if (!s.found.sure) Text(stringResource(R.string.review_unsure), style = LumenText.label.copy(color = Lumen.colors.danger))
                    }
                }
            }
        }
    }
}
