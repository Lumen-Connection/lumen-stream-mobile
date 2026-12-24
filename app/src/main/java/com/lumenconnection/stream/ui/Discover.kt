package com.lumenconnection.stream.ui

import com.lumenconnection.stream.library.Mixer
import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SentimentVerySatisfied
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.History
import com.lumenconnection.stream.library.Mood
import com.lumenconnection.stream.library.MoodSet
import com.lumenconnection.stream.library.PlayEntity
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.util.TextUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Mood.label: Int
    get() = when (this) {
        Mood.Calm -> R.string.mood_calm
        Mood.Focus -> R.string.mood_focus
        Mood.Happy -> R.string.mood_happy
        Mood.Workout -> R.string.mood_workout
    }

private val Mood.icon: ImageVector
    get() = when (this) {
        Mood.Calm -> Icons.Rounded.SelfImprovement
        Mood.Focus -> Icons.Rounded.CenterFocusStrong
        Mood.Happy -> Icons.Rounded.SentimentVerySatisfied
        Mood.Workout -> Icons.AutoMirrored.Rounded.DirectionsRun
    }

/** Poucas músicas medidas dariam sempre a mesma fila. */
private const val ENOUGH = 5

/** O histórico inteiro, lido uma vez por visita à tela: tocar uma música não refaz as contas. */
@Composable
fun rememberPlays(): State<List<PlayEntity>?> = produceState<List<PlayEntity>?>(null) { value = Graph.db.knowledgeDao().playsSince(0) }

/** Tocar conforme o momento. Some enquanto não houver músicas medidas pelo computador. */
@Composable
fun MoodRow(modifier: Modifier = Modifier) {
    val facts by Graph.facts.collectAsStateWithLifecycle()
    if (facts.values.count { it.measured } < ENOUGH) return
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var adjusting by remember { mutableStateOf(false) }
    Column(modifier) {
        SectionTitle(stringResource(R.string.mood_title), Modifier.padding(horizontal = Lumen.dimens.margin))
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Lumen.dimens.margin),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Mood.entries.forEach { mood ->
                Choice(stringResource(mood.label), false, { scope.launch { startMood(resources, MoodSet(mood)) } }, icon = mood.icon)
            }
            Choice(stringResource(R.string.mood_adjust), false, { adjusting = true }, icon = Icons.Rounded.Tune)
        }
    }
    if (adjusting) MoodDialog { adjusting = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoodDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var set by remember { mutableStateOf(MoodSet(Mood.Calm)) }
    LumenDialog(
        title = stringResource(R.string.mood_title),
        confirm = stringResource(R.string.action_play),
        cancel = true,
        scroll = true,
        onConfirm = {
            scope.launch {
                startMood(resources, set)
                onDismiss()
            }
        },
        onDismiss = onDismiss,
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Mood.entries.forEach { mood -> Choice(stringResource(mood.label), set.mood == mood, { set = MoodSet(mood, discover = set.discover) }, icon = mood.icon) }
        }
        Dial(stringResource(R.string.mood_energy), "${set.energy}", set.energy, 0..100) { set = set.copy(energy = it) }
        Dial(stringResource(R.string.mood_rhythm), "${set.bpm} BPM", set.bpm, 60..180) { set = set.copy(bpm = it) }
        Dial(
            stringResource(R.string.mood_discover),
            stringResource(if (set.discover < 34) R.string.mood_known else if (set.discover < 67) R.string.mood_mixed else R.string.mood_new),
            set.discover, 0..100,
        ) { set = set.copy(discover = it) }
    }
}

@Composable
private fun Dial(label: String, shown: String, value: Int, range: IntRange, onChange: (Int) -> Unit) = Column {
    val c = Lumen.colors
    Row {
        Text(label, style = LumenText.body, modifier = Modifier.weight(1f))
        Text(shown, style = LumenText.small)
    }
    Slider(
        value.toFloat(),
        { onChange(it.toInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.border),
        modifier = Modifier.semantics { contentDescription = label },
    )
}

private val STEPS = listOf(4, 8, 14)

/** Uma fila que vai de [from] até outra música, mudando aos poucos. */
@Composable
fun PathDialog(from: TrackEntity, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val facts by Graph.facts.collectAsStateWithLifecycle()
    val tracks by remember { Graph.db.trackDao().observeAll() }.collectAsStateWithLifecycle(emptyList())
    var query by remember { mutableStateOf("") }
    var steps by remember { mutableIntStateOf(STEPS[1]) }
    var to by remember { mutableStateOf<TrackEntity?>(null) }
    val found = remember(tracks, facts, query) {
        val needle = TextUtils.normalized(query.trim())
        tracks.filter { it.id != from.id && !it.missing && !it.isRemoteOnly && needle in it.searchKey }
            .filter { facts[it.id]?.let { f -> f.measured && f.bpm > 0 } == true }.take(60)
    }
    LumenDialog(
        title = stringResource(R.string.path_title),
        confirm = stringResource(R.string.action_play),
        enabled = to != null,
        cancel = true,
        onConfirm = {
            scope.launch {
                to?.let { startPath(resources, from, it, steps) }
                onDismiss()
            }
        },
        onDismiss = onDismiss,
    ) {
        Text(stringResource(R.string.path_hint, from.title), style = LumenText.small)
        LumenTextField(query, { query = it }, stringResource(R.string.path_search), icon = Icons.Rounded.Search)
        LazyColumn(Modifier.heightIn(max = 220.dp)) {
            items(found, key = { it.id }) { t ->
                Row(
                    Modifier.fillMaxWidth().clickable { to = t }.heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TrackCover(t, Modifier.size(38.dp))
                    Column {
                        val ink = if (t.id == to?.id) Lumen.colors.accentText else Lumen.colors.text
                        Text(t.title, style = LumenText.body.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, style = LumenText.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Text(stringResource(R.string.path_steps), style = LumenText.small)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            STEPS.forEach { n -> Choice("$n", steps == n, { steps = n }) }
        }
    }
}

/** O que se ouvia nesta época, em outro ano. */
@Composable
fun ThisTimeBanner(plays: List<PlayEntity>?, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val memory by produceState<Pair<Int, List<Long>>?>(null, plays) {
        value = plays?.let { withContext(Dispatchers.Default) { History.thisTime(it, System.currentTimeMillis()) } }
    }
    val (year, ids) = memory ?: return
    val name = stringResource(R.string.this_time_name, year)
    LumenCard(modifier, onClick = { scope.launch { playMemory(ids, name) } }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.Rounded.History, null, tint = Lumen.colors.accentText)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.this_time_title, year), style = LumenText.body)
                Text(stringResource(R.string.this_time_hint), style = LumenText.small)
            }
        }
    }
}

/** Toca as que ainda estão no aparelho. Devolve se havia alguma. */
suspend fun playMemory(ids: List<Long>, name: String): Boolean {
    val byId = Graph.db.trackDao().byIds(ids).associateBy { it.id }
    val songs = ids.mapNotNull { byId[it] }.filter { !it.missing && !it.isRemoteOnly }
    withContext(Dispatchers.Main) { PlayerController.playAll(songs, name, shuffled = false) }
    return songs.isNotEmpty()
}

private suspend fun startMood(resources: Resources, set: MoodSet) {
    val facts = Graph.db.knowledgeDao().facts().associateBy { it.trackId }
    val songs = withContext(Dispatchers.Default) { Mixer.mood(set, Graph.db.trackDao().all(), facts, System.nanoTime()) }
    if (songs.isEmpty()) return Notices.show(resources.getString(R.string.mood_none))
    PlayerController.playAll(songs, resources.getString(set.mood.label), shuffled = false)
}

internal suspend fun startPath(resources: Resources, from: TrackEntity, to: TrackEntity, steps: Int) {
    val facts = Graph.db.knowledgeDao().facts().associateBy { it.trackId }
    val songs = withContext(Dispatchers.Default) { Mixer.path(from, to, steps, Graph.db.trackDao().all(), facts) }
        ?: return Notices.show(resources.getString(R.string.path_none))
    PlayerController.playAll(songs, resources.getString(R.string.path_name, to.title), shuffled = false)
}
