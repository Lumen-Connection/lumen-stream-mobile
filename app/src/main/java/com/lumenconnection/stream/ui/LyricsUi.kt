package com.lumenconnection.stream.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.LyricLine
import com.lumenconnection.stream.library.Lyrics
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.online.Finder
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.theme.colorFromHex
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Quem rolou a letra quer ler: ela só volta a seguir a música depois disto. */
private const val READING_MS = 4_000L

/** A letra da música que toca, acompanhando o verso. Tocar num verso leva a ele. */
@Composable
fun LyricsPane(track: TrackEntity, modifier: Modifier = Modifier) {
    val stored by remember(track.id) { Graph.db.knowledgeDao().observeLyrics(track.id) }.collectAsStateWithLifecycle(null)
    val body = stored?.body.orEmpty()
    val lines = remember(body) { Lyrics.parse(body) }
    val other = remember(body, stored?.translation) { Lyrics.align(lines, stored?.translation.orEmpty()) }
    if (lines.isEmpty()) return NoLyrics(track, modifier)

    var translating by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    val position by PlayerController.positionMs.collectAsStateWithLifecycle()
    val now = Lyrics.at(lines, position)
    val timed = lines.first().atMs != null
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            IconAction(Icons.Rounded.Translate, stringResource(R.string.lyrics_translation)) { translating = true }
            IconAction(Icons.Rounded.Image, stringResource(R.string.lyrics_card)) { sharing = true }
        }
        LyricLines(lines, other, if (timed) now else null, Modifier.weight(1f))
    }
    if (translating) TranslationDialog(track, stored?.translation.orEmpty()) { translating = false }
    if (sharing) LyricCardDialog(track, lines, now) { sharing = false }
}

@Composable
private fun LyricLines(lines: List<LyricLine>, other: List<String>, now: Int?, modifier: Modifier) {
    val c = Lumen.colors
    val list = rememberLazyListState()
    val motion = Lumen.motion
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var touched by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dragged) { if (dragged || touched > 0) touched = System.currentTimeMillis() }
    LaunchedEffect(now) {
        if (now == null || now < 0 || System.currentTimeMillis() - touched < READING_MS) return@LaunchedEffect
        // O verso fica a um terço do alto: dá para ler o que vem.
        val third = -list.layoutInfo.viewportSize.height / 3
        if (motion) list.animateScrollToItem(now, third) else list.scrollToItem(now, third)
    }
    LazyColumn(modifier.fillMaxWidth(), list, contentPadding = PaddingValues(vertical = 12.dp)) {
        itemsIndexed(lines) { i, line ->
            val at = line.atMs
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (at != null) Modifier.clickable { PlayerController.seek(at) } else Modifier)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                val current = now == null || i == now
                // O verso de agora acende; os outros esperam apagados.
                val ink by animateColorAsState(if (current) c.text else c.faint, tween(if (motion) 260 else 0), label = "verso")
                Text(
                    line.text.ifEmpty { "♪" },
                    style = LumenText.section.copy(
                        fontSize = 22.sp,
                        lineHeight = 29.sp,
                        fontWeight = FontWeight.Bold,
                        color = ink,
                    ),
                )
                if (other[i].isNotEmpty()) {
                    Text(other[i], style = LumenText.body.copy(color = if (current) c.accentText else c.faint))
                }
            }
        }
    }
}

@Composable
private fun NoLyrics(track: TrackEntity, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val progress by Finder.progress.collectAsStateWithLifecycle()
    val on by Graph.settings.onlineLyrics.collectAsStateWithLifecycle(false)
    var asking by remember { mutableStateOf(false) }
    var asked by remember(track.id) { mutableStateOf(false) }
    val p = progress?.takeIf { asked && it.what == Finder.What.Lyrics && it.total == 1 }
    fun search() {
        asked = true
        Finder.lyrics(listOf(track), insist = true)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        EmptyState(
            Icons.Rounded.Lyrics,
            stringResource(if (p?.over == true && p.busy == null) R.string.lyrics_not_found else R.string.lyrics_none),
            when {
                p?.busy != null -> stringResource(if (p.busy) R.string.online_busy else R.string.online_offline)
                p != null && !p.over -> stringResource(R.string.lyrics_searching)
                else -> stringResource(R.string.lyrics_none_hint)
            },
        ) {
            LumenButton(
                stringResource(R.string.lyrics_find),
                { if (on) search() else asking = true },
                kind = ButtonKind.Soft,
                icon = Icons.Rounded.Search,
                enabled = p == null || p.over,
            )
        }
    }
    if (asking) ConsentDialog(Finder.What.Lyrics, { asking = false }) {
        scope.launch { Graph.settings.setOnlineLyrics(true) }
        search()
    }
}

/** O que sai do aparelho, dito antes da primeira vez. */
@Composable
fun ConsentDialog(what: Finder.What, onDismiss: () -> Unit, onYes: () -> Unit) {
    val lyrics = what == Finder.What.Lyrics
    LumenDialog(
        title = stringResource(if (lyrics) R.string.consent_lyrics else R.string.consent_info),
        confirm = stringResource(R.string.consent_yes),
        cancel = true,
        onConfirm = { onDismiss(); onYes() },
        onDismiss = onDismiss,
    ) {
        Text(stringResource(if (lyrics) R.string.consent_lyrics_sent else R.string.consent_info_sent), style = LumenText.body)
        Text(stringResource(if (lyrics) R.string.consent_lyrics_note else R.string.consent_info_note), style = LumenText.small)
    }
}

@Composable
internal fun TranslationDialog(track: TrackEntity, start: String, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val c = Lumen.colors
    var text by remember { mutableStateOf(start) }
    val hint = stringResource(R.string.lyrics_translation_hint)
    LumenDialog(
        title = stringResource(R.string.lyrics_translation),
        confirm = stringResource(R.string.action_save),
        cancel = true,
        scroll = true,
        onConfirm = {
            scope.launch {
                Graph.library.setTranslation(track.id, text)
                onDismiss()
            }
        },
        onDismiss = onDismiss,
    ) {
        Text(hint, style = LumenText.small)
        BasicTextField(
            text,
            { text = it },
            textStyle = LumenText.body,
            cursorBrush = SolidColor(c.accentText),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
            decorationBox = { inner ->
                LumenCard(Modifier.heightIn(min = 140.dp)) { inner() }
            },
        )
    }
}

private const val CARD_LINES = 6

/** Escolher os versos que vão para a imagem. */
@Composable
private fun LyricCardDialog(track: TrackEntity, lines: List<LyricLine>, now: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sung = remember(lines) { lines.withIndex().filter { it.value.text.isNotEmpty() } }
    var chosen by remember { mutableStateOf(setOf(sung.lastOrNull { it.index <= now }?.index ?: sung.firstOrNull()?.index ?: 0)) }
    val list = rememberLazyListState(sung.indexOfFirst { it.index in chosen }.coerceAtLeast(0))
    val c = Lumen.colors
    LumenDialog(
        title = stringResource(R.string.lyrics_card),
        confirm = stringResource(R.string.action_share),
        enabled = chosen.isNotEmpty(),
        cancel = true,
        onConfirm = {
            val from = colorFromHex(track.coverColor1) ?: c.accent
            val card = Cards.lyric(chosen.sorted().map { lines[it].text }, track.title, track.artist, from, colorFromHex(track.coverColor2) ?: from)
            scope.launch {
                Cards.share(context, card, "letra")
                onDismiss()
            }
        },
        onDismiss = onDismiss,
    ) {
        Text(stringResource(R.string.lyrics_card_hint, CARD_LINES), style = LumenText.small)
        LazyColumn(Modifier.heightIn(max = 340.dp), list) {
            itemsIndexed(sung) { _, (i, line) ->
                CheckRow(line.text, i in chosen) { on ->
                    chosen = if (!on) chosen - i else if (chosen.size < CARD_LINES) chosen + i else chosen
                }
            }
        }
    }
}
