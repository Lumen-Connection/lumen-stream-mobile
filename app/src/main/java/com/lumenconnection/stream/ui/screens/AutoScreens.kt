package com.lumenconnection.stream.ui.screens

import com.lumenconnection.stream.library.TrackEntity
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.Rule
import com.lumenconnection.stream.library.RuleField
import com.lumenconnection.stream.library.RuleOp
import com.lumenconnection.stream.library.RuleOrder
import com.lumenconnection.stream.library.RulePlaylistEntity
import com.lumenconnection.stream.library.RuleSet
import com.lumenconnection.stream.library.Smart
import com.lumenconnection.stream.media.LocalImport
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.Choice
import com.lumenconnection.stream.ui.ConfirmDialog
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.LumenTextField
import com.lumenconnection.stream.ui.Routes
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.SubpageHeader
import com.lumenconnection.stream.ui.gradientBrush
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

val Smart.title: Int
    get() = when (this) {
        Smart.Week -> R.string.auto_week
        Smart.MostPlayed -> R.string.auto_most_played
        Smart.Recent -> R.string.home_recently_added
        Smart.Forgotten -> R.string.auto_forgotten
        Smart.Unheard -> R.string.auto_unheard
    }

private val Smart.hint: Int
    get() = when (this) {
        Smart.Week -> R.string.auto_week_hint
        Smart.MostPlayed -> R.string.auto_most_played_hint
        Smart.Recent -> R.string.home_empty_subtitle
        Smart.Forgotten -> R.string.auto_forgotten_hint
        Smart.Unheard -> R.string.auto_unheard_hint
    }

private val Smart.icon: ImageVector
    get() = when (this) {
        Smart.Week -> Icons.Rounded.AutoAwesome
        Smart.MostPlayed -> Icons.AutoMirrored.Rounded.TrendingUp
        Smart.Recent -> Icons.Rounded.Schedule
        Smart.Forgotten -> Icons.Rounded.Favorite
        Smart.Unheard -> Icons.Rounded.MusicNote
    }

private val Smart.colors: Pair<String, String> get() = LocalImport.GRADIENTS[ordinal]

fun RulePlaylistEntity.set(): RuleSet = runCatching { RULES.decodeFromString<RuleSet>(rules) }.getOrDefault(RuleSet())

private val RULES = Json { ignoreUnknownKeys = true }

@Composable
private fun rememberSongs() = remember { Graph.db.trackDao().observeAll() }.collectAsStateWithLifecycle(null)

/** As músicas da semana, nulo até o banco responder. */
@Composable
private fun rememberWeek(ready: Boolean) = produceState<List<Long>?>(null, ready) {
    if (ready) value = Graph.library.week(Graph.settings, System.currentTimeMillis())
}

private fun Smart.pick(tracks: List<TrackEntity>, now: Long, week: List<Long>): List<TrackEntity> {
    if (this != Smart.Week) return of(tracks, now)
    val byId = tracks.associateBy { it.id }
    return week.mapNotNull { byId[it] }.filter { !it.missing }
}

/** As listas que o app monta sozinho e as que seguem regras da pessoa. */
@Composable
fun AutoRow(open: (String) -> Unit, margin: Dp = Lumen.dimens.margin, create: Boolean = false) {
    val tracks = rememberSongs().value ?: return
    val index = Graph.artists.collectAsStateWithLifecycle().value ?: return
    val own by remember { Graph.db.extrasDao().observeRulePlaylists() }.collectAsStateWithLifecycle(emptyList())
    val week = rememberWeek(true).value.orEmpty()
    val now = remember(tracks) { System.currentTimeMillis() }
    val smart = remember(tracks, week) { Smart.entries.map { it to it.pick(tracks, now, week).size } }
    val ruled = remember(tracks, index, own) { own.map { it to it.set().of(tracks, index, now).size } }
    Column {
        SectionTitle(stringResource(R.string.auto_title), Modifier.padding(horizontal = margin))
        LazyRow(
            contentPadding = PaddingValues(horizontal = margin),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(smart, key = { it.first.name }) { (list, count) ->
                AutoCard(stringResource(list.title), count, list.icon, list.colors) { open(Routes.auto(list)) }
            }
            items(ruled, key = { "r${it.first.id}" }) { (list, count) ->
                AutoCard(list.name, count, Icons.Rounded.FilterAlt, LocalImport.GRADIENTS[(list.id % 4).toInt() + 4]) {
                    open(Routes.rules(list.id))
                }
            }
            if (create) item {
                AutoCard(stringResource(R.string.rules_create), null, Icons.Rounded.Add, null) { open(Routes.editRules(0)) }
            }
        }
    }
}

@Composable
private fun AutoCard(name: String, count: Int?, icon: ImageVector, colors: Pair<String, String>?, onClick: () -> Unit) {
    val c = Lumen.colors
    Column(
        Modifier
            .width(120.dp)
            .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(76.dp)
                .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
                .then(if (colors == null) Modifier.background(c.hover) else Modifier.background(gradientBrush(colors.first, colors.second))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (colors == null) c.accentText else Color.White, modifier = Modifier.size(32.dp))
        }
        Text(
            name,
            style = LumenText.small.copy(color = c.text, fontWeight = FontWeight.SemiBold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (count != null) Text(pluralStringResource(R.plurals.track_count, count, count), style = LumenText.label)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
fun AutoScreen(list: Smart, onBack: () -> Unit) {
    val tracks = rememberSongs().value
    // A hora fica a de quando a tela abriu: tocar uma música não a tira da frente da pessoa.
    val now = remember { System.currentTimeMillis() }
    Column(Modifier.fillMaxSize()) {
        SubpageHeader(stringResource(list.title), onBack)
        val week = rememberWeek(list == Smart.Week).value
        if (list == Smart.Week && week == null) return@Column
        val shown = remember(tracks, week) { tracks?.let { list.pick(it, now, week.orEmpty()) } } ?: return@Column
        if (shown.isEmpty()) EmptyState(list.icon, stringResource(R.string.auto_empty), stringResource(list.hint))
        else TrackList(shown, stringResource(list.title))
    }
}

@Composable
fun RulePlaylistScreen(id: Long, onBack: () -> Unit, open: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val own by remember { Graph.db.extrasDao().observeRulePlaylists() }.collectAsStateWithLifecycle(null)
    val tracks = rememberSongs().value ?: return
    val index = Graph.artists.collectAsStateWithLifecycle().value ?: return
    val list = own?.firstOrNull { it.id == id } ?: return
    val now = remember { System.currentTimeMillis() }
    val shown = remember(tracks, index, list) { list.set().of(tracks, index, now) }
    var deleting by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        SubpageHeader(list.name, onBack) {
            IconAction(Icons.Rounded.Edit, stringResource(R.string.rules_edit)) { open(Routes.editRules(id)) }
            IconAction(Icons.Rounded.Delete, stringResource(R.string.playlist_delete)) { deleting = true }
        }
        if (shown.isEmpty()) {
            EmptyState(Icons.Rounded.FilterAlt, stringResource(R.string.auto_empty), stringResource(R.string.rules_empty_hint)) {
                LumenButton(stringResource(R.string.rules_edit), { open(Routes.editRules(id)) }, kind = ButtonKind.Soft)
            }
        } else TrackList(shown, list.name)
    }
    if (deleting) ConfirmDialog(
        title = stringResource(R.string.playlist_delete_confirm, list.name),
        message = stringResource(R.string.playlist_delete_note),
        onConfirm = {
            onBack()
            scope.launch { Graph.db.extrasDao().deleteRulePlaylist(id) }
        },
        onDismiss = { deleting = false },
    )
}

// --- Editor de regras -----------------------------------------------------------------

private val RuleField.label: Int
    get() = when (this) {
        RuleField.Genre -> R.string.song_genre
        RuleField.Artist -> R.string.song_artist
        RuleField.Album -> R.string.song_album
        RuleField.Title -> R.string.sort_title
        RuleField.Year -> R.string.song_year
        RuleField.Minutes -> R.string.rule_minutes
        RuleField.Plays -> R.string.rule_plays
        RuleField.Played -> R.string.rule_played
        RuleField.Added -> R.string.rule_added
        RuleField.Liked -> R.string.library_liked
    }

private fun opLabel(field: RuleField, op: RuleOp): Int = when (op) {
    RuleOp.Contains -> R.string.op_contains
    RuleOp.Lacks -> R.string.op_lacks
    RuleOp.AtLeast -> R.string.op_at_least
    RuleOp.AtMost -> R.string.op_at_most
    RuleOp.Within -> R.string.op_within
    RuleOp.Before -> if (field == RuleField.Played) R.string.op_before_or_never else R.string.op_before
    RuleOp.Yes -> R.string.op_yes
    RuleOp.No -> R.string.op_no
}

private val RuleOrder.label: Int
    get() = when (this) {
        RuleOrder.Newest -> R.string.sort_recent
        RuleOrder.MostPlayed -> R.string.sort_plays
        RuleOrder.Oldest -> R.string.order_oldest_played
        RuleOrder.Title -> R.string.sort_title
        RuleOrder.Shuffled -> R.string.order_shuffled
    }

/** Montar uma playlist por regras; [id] zero cria uma nova. */
@Composable
fun RuleEditorScreen(id: Long, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val scope = rememberCoroutineScope()
    val tracks = rememberSongs().value ?: return
    val index = Graph.artists.collectAsStateWithLifecycle().value ?: return
    val saved by produceState<RulePlaylistEntity?>(if (id == 0L) RulePlaylistEntity(name = "", rules = "") else null) {
        if (id != 0L) value = Graph.db.extrasDao().rulePlaylist(id)
    }
    val start = saved ?: return
    var name by rememberSaveable { mutableStateOf(start.name) }
    var json by rememberSaveable { mutableStateOf(if (id == 0L) Json.encodeToString(RuleSet()) else start.rules) }
    val set = remember(json) { start.copy(rules = json).set() }
    fun change(new: RuleSet) { json = Json.encodeToString(new) }
    val count = remember(set, tracks, index) { set.of(tracks, index, System.currentTimeMillis()).size }

    SettingsPage(stringResource(if (id == 0L) R.string.rules_create else R.string.rules_edit), onBack) {
        LumenTextField(name, { name = it }, stringResource(R.string.playlist_name))
        Choices(listOf(true to R.string.rules_all, false to R.string.rules_any), set.all) { change(set.copy(all = it)) }
        set.rules.forEachIndexed { i, rule ->
            RuleCard(
                rule,
                onChange = { new -> change(set.copy(rules = set.rules.toMutableList().also { it[i] = new })) },
                onRemove = if (set.rules.size > 1) ({ change(set.copy(rules = set.rules.filterIndexed { n, _ -> n != i })) }) else null,
            )
        }
        LumenButton(
            stringResource(R.string.rules_add),
            { change(set.copy(rules = set.rules + Rule(RuleField.Genre, RuleOp.Contains))) },
            kind = ButtonKind.Soft,
            icon = Icons.Rounded.Add,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.rules_order), style = LumenText.body)
            Pick(set.order, RuleOrder.entries, { it.label }) { change(set.copy(order = it)) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.rules_limit), style = LumenText.body)
            LumenTextField(
                if (set.limit > 0) "${set.limit}" else "",
                { text -> change(set.copy(limit = text.filter(Char::isDigit).take(4).toIntOrNull() ?: 0)) },
                stringResource(R.string.rules_no_limit),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
        Text(pluralStringResource(R.plurals.rules_match, count, count), style = LumenText.body.copy(color = Lumen.colors.accentText))
        LumenButton(
            stringResource(R.string.action_save),
            enabled = name.isNotBlank() && set.rules.any { !it.blank },
            onClick = {
                scope.launch {
                    val row = start.copy(
                        name = name.trim(), rules = json,
                        createdAt = start.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                    )
                    val key = Graph.db.extrasDao().saveRulePlaylist(row)
                    // Navegar só na thread principal, seja qual for a que o banco devolveu.
                    withContext(Dispatchers.Main) { onSaved(if (id == 0L) key else id) }
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(rule: Rule, onChange: (Rule) -> Unit, onRemove: (() -> Unit)?) = LumenCard {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pick(rule.field, RuleField.entries, { it.label }) { field ->
                // Trocar o campo só guarda o valor quando ele ainda faz sentido.
                val same = field.ops.contentEquals(rule.field.ops)
                onChange(Rule(field, if (same) rule.op else field.ops.first(), if (same) rule.value else ""))
            }
            Pick(rule.op, rule.field.ops.toList(), { opLabel(rule.field, it) }) { onChange(rule.copy(op = it)) }
        }
        if (onRemove != null) IconAction(Icons.Rounded.Close, stringResource(R.string.rules_remove), onClick = onRemove)
    }
    if (rule.field != RuleField.Liked) {
        val number = rule.op !in setOf(RuleOp.Contains, RuleOp.Lacks)
        val days = rule.op == RuleOp.Within || rule.op == RuleOp.Before
        LumenTextField(
            rule.value,
            { text -> onChange(rule.copy(value = if (number) text.filter { it.isDigit() || it in ".," }.take(6) else text)) },
            stringResource(if (days) R.string.rule_days else if (number) R.string.rule_number else rule.field.label),
            modifier = Modifier.padding(top = 10.dp),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        )
    }
}

/** Botão que abre a lista de opções. */
@Composable
private fun <T> Pick(selected: T, options: List<T>, label: (T) -> Int, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Choice(stringResource(label(selected)), false, { open = true }, icon = Icons.Rounded.ArrowDropDown)
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        val ink = if (option == selected) Lumen.colors.accentText else Lumen.colors.text
                        Text(stringResource(label(option)), style = LumenText.body.copy(color = ink))
                    },
                    onClick = { open = false; onPick(option) },
                )
            }
        }
    }
}
