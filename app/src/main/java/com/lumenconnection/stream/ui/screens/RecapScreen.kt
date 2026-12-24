package com.lumenconnection.stream.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.History
import com.lumenconnection.stream.library.Memory
import com.lumenconnection.stream.library.Period
import com.lumenconnection.stream.library.Top
import com.lumenconnection.stream.ui.Cards
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.Notices
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.playMemory
import com.lumenconnection.stream.ui.rememberPlays
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

fun Period.name(locale: Locale): String =
    month?.let { YearMonth.of(year, it).format(DateTimeFormatter.ofPattern(if (locale.language == "pt") "MMMM 'de' yyyy" else "MMMM yyyy", locale)) }
        ?.replaceFirstChar { it.uppercase(locale) } ?: "$year"

@Composable
fun listened(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes < 60) stringResource(R.string.listened_minutes, minutes) else stringResource(R.string.listened_hours, minutes / 60, minutes % 60)
}

/** O que se ouviu em cada mês e ano, e a máquina do tempo. */
@Composable
fun RecapScreen(onBack: () -> Unit) = SettingsPage(stringResource(R.string.recap_title), onBack) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    val colors = Lumen.colors
    val rows = rememberPlays().value ?: return@SettingsPage
    val now = remember { System.currentTimeMillis() }
    if (rows.isEmpty()) {
        EmptyState(Icons.Rounded.History, stringResource(R.string.recap_empty), stringResource(R.string.recap_empty_hint))
        return@SettingsPage
    }
    val today = remember { Period.monthOf(now) }
    var period by remember { mutableStateOf(today) }
    val recap = remember(rows, period) { History.recap(rows.filter { period.contains(it.at) }) }
    val months by produceState(emptyList<Memory>(), rows) { value = withContext(Dispatchers.Default) { History.months(rows, now) } }
    val first = remember(rows) { Period.monthOf(rows.first().at) }

    Choices(listOf(false to R.string.recap_month, true to R.string.recap_year), period.month == null) { year ->
        period = if (year) Period(period.year, null) else if (period.year == today.year) today else Period(period.year, 12)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val from = period.month?.let { period.year * 12 + it > first.year * 12 + (first.month ?: 1) } ?: (period.year > first.year)
        val to = period.month?.let { period != today } ?: (period.year < today.year)
        IconAction(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.recap_before), enabled = from) { period = period.step(-1) }
        Text(period.name(locale), style = LumenText.section, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        IconAction(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.recap_after), enabled = to) { period = period.step(1) }
    }
    if (recap.plays == 0) Text(stringResource(R.string.recap_nothing), style = LumenText.small)
    else {
        val summary = listOf(
            listened(recap.ms),
            pluralStringResource(R.plurals.track_count, recap.songs, recap.songs),
            pluralStringResource(R.plurals.artist_count, recap.artistCount, recap.artistCount),
        ).joinToString(" · ")
        val poster = Cards.Poster(stringResource(R.string.poster_presents), period.name(locale), summary, stringResource(R.string.poster_anthem))
        LumenCard { Text(summary, style = LumenText.body) }
        LumenButton(
            stringResource(R.string.poster_share),
            { scope.launch { Cards.share(context, Cards.festival(recap, poster, colors), "festival") } },
            icon = Icons.Rounded.Share,
        )
        TopList(stringResource(R.string.recap_songs), recap.tracks, artist = true)
        TopList(stringResource(R.string.library_artists), recap.artists, artist = false)
    }

    if (months.isNotEmpty()) {
        SectionTitle(stringResource(R.string.time_machine))
        Text(stringResource(R.string.time_machine_hint), style = LumenText.small)
        LumenCard {
            months.forEach { m ->
                val name = m.period.name(locale)
                fun play() = scope.launch {
                    if (!playMemory(m.trackIds, name)) Notices.show(resources.getString(R.string.time_machine_gone))
                }
                Row(Modifier.fillMaxWidth().clickable { play() }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, style = LumenText.body)
                        Text(listened(m.ms), style = LumenText.small)
                    }
                    IconAction(Icons.Rounded.PlayArrow, stringResource(R.string.action_play) + " " + name, tint = Lumen.colors.accentText) { play() }
                }
            }
        }
    }
}

@Composable
private fun TopList(title: String, list: List<Top>, artist: Boolean) = LumenCard {
    Text(title, style = LumenText.section)
    list.forEachIndexed { i, t ->
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${i + 1}", style = LumenText.body.copy(color = Lumen.colors.accentText), modifier = Modifier.widthIn(min = 24.dp))
            Column(Modifier.weight(1f)) {
                Text(t.name, style = LumenText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (artist && t.artist.isNotBlank()) Text(t.artist, style = LumenText.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(pluralStringResource(R.plurals.plays_count, t.plays, t.plays), style = LumenText.label)
        }
    }
}
