package com.lumenconnection.stream.ui

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.RepeatMode
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.Bathed
import com.lumenconnection.stream.ui.theme.LocalScene
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.theme.Skin
import com.lumenconnection.stream.ui.theme.rememberSkinImage
import com.lumenconnection.stream.ui.theme.skinBackdrop
import com.lumenconnection.stream.ui.theme.skinGoal
import com.lumenconnection.stream.ui.theme.skinTrail
import com.lumenconnection.stream.ui.theme.skinTraveler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Barra de reprodução acima das abas; some quando não há faixa carregada. */
@Composable
fun MiniPlayer(sheet: PlayerSheet, onSettle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = Lumen.colors
    val track = PlayerController.currentTrack.collectAsStateWithLifecycle().value ?: return
    val playing by PlayerController.isPlaying.collectAsStateWithLifecycle()
    val position by PlayerController.positionMs.collectAsStateWithLifecycle()
    val duration by PlayerController.durationMs.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }

    Column(
        modifier
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .fillMaxWidth()
            .onGloballyPositioned { sheet.bar = it.place() }
            .clip(RoundedCornerShape(Lumen.dimens.radius))
            .background(c.accentSoft)
            .combinedClickable(
                onClickLabel = stringResource(R.string.player_open),
                onLongClickLabel = stringResource(R.string.action_more),
                onLongClick = { menuOpen = true },
                onClick = { onSettle(true) },
            )
            // Puxar para cima abre, e a tela acompanha o dedo.
            .dragsPlayer(sheet, onSettle),
    ) {
        Row(
            Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TrackCover(track, Modifier.size(44.dp).onGloballyPositioned { sheet.cover = it.place() })
            Column(Modifier.weight(1f)) {
                Text(track.title, style = LumenText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    track.artist.ifBlank { stringResource(R.string.unknown_artist) },
                    style = LumenText.small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box { TrackMenu(track, menuOpen) { menuOpen = false } }
            Row {
                PlayPause(playing, tint = c.text)
                IconAction(Icons.Rounded.SkipNext, stringResource(R.string.player_next), tint = c.text) {
                    PlayerController.next()
                }
            }
        }
        val skin = LocalScene.current?.skin
        if (skin != null) {
            SceneLine(skin, fraction(position, duration))
        } else {
            Box(Modifier.fillMaxWidth().height(2.dp).background(c.border)) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction(position, duration))
                        .fillMaxHeight()
                        .background(c.accent),
                )
            }
        }
    }
}

/** A linha do mini player nos temas com cenário. */
@Composable
private fun SceneLine(skin: Skin, at: Float) {
    val c = Lumen.colors
    val art = rememberSkinImage(skin, background = false)?.bitmap
    Canvas(Modifier.fillMaxWidth().height(26.dp)) {
        val inset = 30.dp.toPx()
        val end = size.width - inset
        val x = inset + (end - inset) * at
        val y = size.height / 2
        drawLine(c.border, Offset(inset, y), Offset(end, y), 3.dp.toPx())
        skinTrail(skin, inset, x, y, c)
        skinGoal(skin, Offset(end, y), c)
        skinTraveler(skin, Offset(x, y), 0.85f, c, art)
    }
}

private fun fraction(position: Long, duration: Long) =
    if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

@Composable
private fun PlayPause(playing: Boolean, tint: Color) = IconAction(
    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
    stringResource(if (playing) R.string.player_pause else R.string.action_play),
    tint = tint,
    iconSize = 28.dp,
) { PlayerController.togglePlay() }

/** "Tocando agora" em tela cheia, com a fila a um toque. */
@Composable
fun NowPlaying(sheet: PlayerSheet, onSettle: (Boolean) -> Unit, onSound: () -> Unit) {
    val track = PlayerController.currentTrack.collectAsStateWithLifecycle().value ?: return
    Bathed(rememberTone(track.coverPath, track.coverColor1).takeIf { Lumen.appearance.coverPages }) {
        PlayerScreen(track, sheet, onSettle, onSound)
    }
}

@Composable
private fun PlayerScreen(track: TrackEntity, sheet: PlayerSheet, onSettle: (Boolean) -> Unit, onSound: () -> Unit) {
    val c = Lumen.colors
    val onClose = { onSettle(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val contextName by PlayerController.contextName.collectAsStateWithLifecycle()
    BackHandler { if (showQueue) showQueue = false else if (showLyrics) showLyrics = false else onClose() }

    if (editing) EditTrackDialog(track) { editing = false }

    // O lugar da capa na tela aberta, medido pelo próprio layout.
    var slot by remember { mutableStateOf(Rect.Zero) }
    var beside by remember { mutableStateOf(false) }
    var upright by remember { mutableStateOf(true) }
    val corner = with(LocalDensity.current) { Lumen.dimens.radius.toPx() }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val t = sheet.at.value
                // No começo a barra ainda aparece por baixo: o texto dela some, não pula.
                alpha = smooth(0f, 0.12f, t)
                shape = SheetShape(sheet.bar, corner, t)
                clip = t < 1f
            }
            .background(c.bg)
            .skinBackdrop()
            // Segura os toques: embaixo continua a tela que estava aberta.
            .pointerInput(Unit) { detectTapGestures { } }
            .dragsPlayer(sheet, onSettle),
        contentAlignment = Alignment.TopCenter,
    ) {
        PlayerArt(track, sheet, slot, upright, shown = !showQueue && (!showLyrics || beside))
        Column(
            Modifier
                .graphicsLayer { alpha = smooth(0.1f, 0.55f, sheet.at.value) }
                .safeDrawingPadding()
                .widthIn(max = 900.dp)
                .fillMaxSize()
                .padding(horizontal = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_close), tint = c.text, iconSize = 30.dp, onClick = onClose)
                Column(Modifier.weight(1f).padding(start = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.player_now_playing), style = LumenText.label)
                    if (contextName.isNotBlank()) {
                        Text(contextName, style = LumenText.small.copy(color = c.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconAction(Icons.Rounded.Edit, stringResource(R.string.song_edit), tint = c.text) { editing = true }
                Box {
                    IconAction(Icons.Rounded.MoreVert, stringResource(R.string.action_more), tint = c.text) { menuOpen = true }
                    TrackMenu(track, menuOpen) { menuOpen = false }
                }
            }
            BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                val wide = maxWidth > maxHeight
                // Com espaço sobrando, a letra fica ao lado da capa em vez de no lugar dela.
                val aside = wide && maxWidth >= 720.dp && maxHeight >= 560.dp && showLyrics && !showQueue
                SideEffect { beside = aside; upright = !wide }
                val art: @Composable (Modifier) -> Unit = { m ->
                    Box(m.onGloballyPositioned { slot = it.place() }) {
                        val whole = Modifier.fillMaxSize()
                        // A capa é desenhada atrás, por [PlayerArt]: aqui fica só o toque dela.
                        if (showQueue) QueueList(whole) else if (showLyrics && !aside) LyricsPane(track, whole)
                        else Box(whole.holdForMenu { menuOpen = true })
                    }
                }
                val controls: @Composable (Modifier) -> Unit = { m ->
                    Controls(track, showQueue, { showQueue = !showQueue }, showLyrics && !showQueue, { showLyrics = !showLyrics || showQueue; showQueue = false }, onSound, { menuOpen = true }, m)
                }
                // Deitado, disco e controles lado a lado: empilhados não caberiam.
                if (aside) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        art(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp))
                        controls(Modifier.fillMaxWidth().padding(bottom = 16.dp))
                    }
                    LyricsPane(track, Modifier.weight(1f).fillMaxHeight())
                } else if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    art(Modifier.weight(1f).fillMaxHeight())
                    controls(Modifier.weight(1f))
                } else Column(Modifier.fillMaxSize()) {
                    art(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp))
                    controls(Modifier.fillMaxWidth().padding(bottom = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun Controls(
    track: TrackEntity,
    queueOpen: Boolean,
    onQueue: () -> Unit,
    lyricsOpen: Boolean,
    onLyrics: () -> Unit,
    onSound: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier,
) {
    val c = Lumen.colors
    val scope = rememberCoroutineScope()
    val playing by PlayerController.isPlaying.collectAsStateWithLifecycle()
    val shuffle by PlayerController.shuffle.collectAsStateWithLifecycle()
    val repeat by PlayerController.repeatMode.collectAsStateWithLifecycle()
    // A faixa em memória é de quando começou a tocar; a curtida vem do banco.
    val saved by remember(track.id) { Graph.db.trackDao().observeById(track.id) }
        .collectAsStateWithLifecycle(track)
    val liked = saved?.liked ?: track.liked

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).holdForMenu(onMenu)) {
                Text(saved?.title ?: track.title, style = LumenText.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    (saved?.artist ?: track.artist).ifBlank { stringResource(R.string.unknown_artist) },
                    style = LumenText.body.copy(color = c.muted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconAction(
                if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                stringResource(if (liked) R.string.action_unlike else R.string.action_like),
                tint = if (liked) c.accentText else c.muted,
            ) { scope.launch { Graph.library.toggleLike(track.id) } }
        }
        SeekBar()
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Toggle(Icons.Rounded.Shuffle, R.string.player_shuffle, shuffle) { PlayerController.setShuffle(!shuffle) }
            IconAction(Icons.Rounded.SkipPrevious, stringResource(R.string.player_previous), tint = c.text, iconSize = 36.dp) {
                PlayerController.prev()
            }
            Box(
                Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(c.accent)
                    .clickable(role = Role.Button) { PlayerController.togglePlay() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    stringResource(if (playing) R.string.player_pause else R.string.action_play),
                    tint = c.onAccent,
                    modifier = Modifier.size(38.dp),
                )
            }
            IconAction(Icons.Rounded.SkipNext, stringResource(R.string.player_next), tint = c.text, iconSize = 36.dp) {
                PlayerController.next()
            }
            Toggle(
                if (repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                when (repeat) {
                    RepeatMode.OFF -> R.string.player_repeat
                    RepeatMode.ALL -> R.string.player_repeat_all
                    RepeatMode.ONE -> R.string.player_repeat_one
                },
                repeat != RepeatMode.OFF,
            ) { PlayerController.cycleRepeatMode() }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Choice(stringResource(R.string.queue_up_next), queueOpen, onQueue)
            Choice(stringResource(R.string.player_lyrics), lyricsOpen, onLyrics)
            Choice(stringResource(R.string.sound_eq), false, onSound)
            SleepTimer()
        }
    }
}

/** Segurar abre o menu da música; o toque simples não faz nada aqui. */
@Composable
private fun Modifier.holdForMenu(onHold: () -> Unit): Modifier {
    val label = stringResource(R.string.action_more)
    val haptics = LocalHapticFeedback.current
    val hold by rememberUpdatedState(onHold)
    return pointerInput(Unit) {
        detectTapGestures(onLongPress = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            hold()
        })
    }.semantics { onLongClick(label) { hold(); true } }
}

private val SLEEP_MINUTES = listOf(15, 30, 45, 60)

/** Parar sozinho, depois de um tempo ou quando a música acabar. */
@Composable
private fun SleepTimer() {
    val sleep by PlayerController.sleep.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val left by produceState(0, sleep) {
        val end = sleep?.endsAt ?: return@produceState
        while (true) {
            // Arredonda para cima: "0 min" pareceria que já acabou.
            value = ((end - System.currentTimeMillis() + 59_999) / 60_000).toInt().coerceAtLeast(1)
            delay(5_000)
        }
    }
    Box {
        val label = when {
            sleep == null -> stringResource(R.string.sleep_title)
            sleep?.endsAt == null -> stringResource(R.string.sleep_at_end)
            else -> stringResource(R.string.sleep_left, left)
        }
        Choice(label, sleep != null, { open = true })
        DropdownMenu(open, onDismissRequest = { open = false }) {
            SLEEP_MINUTES.forEach { minutes ->
                MenuItem(Icons.Rounded.Bedtime, pluralStringResource(R.plurals.minutes, minutes, minutes)) {
                    open = false
                    PlayerController.sleepIn(minutes)
                }
            }
            MenuItem(Icons.Rounded.MusicNote, R.string.sleep_track) { open = false; PlayerController.sleepAfterTrack() }
            if (sleep != null) {
                MenuItem(Icons.Rounded.Close, R.string.sleep_cancel) { open = false; PlayerController.cancelSleep() }
            }
        }
    }
}

/** Ligado se distingue pelo fundo, não só pela cor do ícone. */
@Composable
private fun Toggle(icon: ImageVector, label: Int, on: Boolean, onClick: () -> Unit) {
    val c = Lumen.colors
    IconAction(
        icon,
        stringResource(label),
        modifier = Modifier.clip(CircleShape).background(if (on) c.accentSoft else Color.Transparent),
        tint = if (on) c.accentText else c.muted,
        onClick = onClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar() {
    val c = Lumen.colors
    val position by PlayerController.positionMs.collectAsStateWithLifecycle()
    val duration by PlayerController.durationMs.collectAsStateWithLifecycle()
    // Enquanto o dedo arrasta, a barra segue o dedo em vez do player.
    var scrub by remember { mutableStateOf<Float?>(null) }
    val shown = scrub?.let { (it * duration).toLong() } ?: position
    val label = stringResource(R.string.player_position)
    BoxWithConstraints(Modifier.padding(top = 8.dp)) {
        val track = maxWidth
        scrub?.let { at ->
            // O tempo acompanha o dedo, acima dele para não ficar tapado.
            Text(
                if (shown <= 0) "0:00" else formatDuration(shown),
                style = LumenText.body.copy(color = c.onAccent, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                modifier = Modifier
                    .offset(x = ((track - 20.dp) * at + 10.dp - 32.dp).coerceIn(0.dp, track - 64.dp), y = (-28).dp)
                    .width(64.dp)
                    .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
                    .background(c.accent)
                    .padding(vertical = 4.dp),
            )
        }
        Column {
        val value = scrub ?: fraction(position, duration)
        val onChange: (Float) -> Unit = { scrub = it }
        val onDone = {
            scrub?.let { if (duration > 0) PlayerController.seek((it * duration).toLong()) }
            scrub = null
        }
        val described = Modifier.semantics { contentDescription = label }
        val skin = LocalScene.current?.skin
        if (skin == null) {
            Slider(
                value = value,
                onValueChange = onChange,
                onValueChangeFinished = onDone,
                enabled = duration > 0,
                colors = SliderDefaults.colors(
                    thumbColor = c.accent,
                    activeTrackColor = c.accent,
                    inactiveTrackColor = c.border,
                ),
                modifier = described,
            )
        } else {
            // O viajante é o próprio polegar: arraste e leitor de tela seguem iguais.
            val art = rememberSkinImage(skin, background = false)?.bitmap
            Slider(
                value = value,
                onValueChange = onChange,
                onValueChangeFinished = onDone,
                enabled = duration > 0,
                modifier = described,
                thumb = {
                    Canvas(Modifier.size(if (art != null) 72.dp else 52.dp, 44.dp)) {
                        skinTraveler(skin, center, 1.25f, c, art)
                    }
                },
                track = { state ->
                    Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                        val y = size.height / 2
                        drawLine(c.border, Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), StrokeCap.Round)
                        skinTrail(skin, 0f, size.width * state.value, y, c)
                        skinGoal(skin, Offset(size.width, y), c)
                    }
                },
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (shown <= 0) "0:00" else formatDuration(shown), style = LumenText.label)
            Text(formatDuration(duration), style = LumenText.label)
        }
        }
    }
}

/**
 * A capa do player. É a mesma da barra: viaja de lá até o lugar dela. De borda a
 * borda quando a imagem aguenta, dissolvendo no fundo; senão, um cartão.
 */
@Composable
private fun PlayerArt(track: TrackEntity, sheet: PlayerSheet, slot: Rect, upright: Boolean, shown: Boolean) {
    val look = Lumen.appearance
    val motion = Lumen.motion
    val playing by PlayerController.isPlaying.collectAsStateWithLifecycle()
    val sharp = rememberSharp(track.coverPath)
    val visible by animateFloatAsState(if (shown) 1f else 0f, tween(if (motion) 200 else 0), label = "capa")
    // Na pausa a capa recolhe um pouco: dá para ver de longe que parou.
    val rest by animateFloatAsState(if (playing) 0f else 1f, tween(if (motion) 320 else 0), label = "pausa")
    if (slot.isEmpty) return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val across = constraints.maxWidth.toFloat()
        val melts = upright && sharp && !look.vinyl && !look.highContrast && maxWidth < 600.dp
        val full = if (melts) {
            Rect(Offset(0f, ((slot.bottom - across) / 2f).coerceAtLeast(0f)), Size(across, across))
        } else {
            val most = with(density) { (if (sharp || look.vinyl) 380.dp else 300.dp).toPx() }
            val side = minOf(slot.width, slot.height, most)
            Rect(Offset(slot.center.x - side / 2, slot.center.y - side / 2), Size(side, side))
        }
        if (track.coverPath.isNotBlank() && !look.highContrast && LocalScene.current == null) {
            BlurredArt(
                track.coverPath,
                Modifier
                    .fillMaxWidth()
                    .height(with(density) { slot.bottom.toDp() } + 48.dp)
                    .graphicsLayer { alpha = (0.2f + 0.3f * visible) * smooth(0.1f, 0.6f, sheet.at.value) }
                    .dissolve(Brush.verticalGradient(0.4f to Color.Black, 1f to Color.Transparent)),
            )
        }
        val small = with(density) { 8.dp.toPx() }
        val round = with(density) { if (look.vinyl) full.width / 2 else if (melts) 0f else Lumen.dimens.radiusLg.toPx() }
        Box(
            Modifier
                .size(with(density) { full.width.toDp() }, with(density) { full.height.toDp() })
                .graphicsLayer {
                    val t = sheet.at.value
                    val now = if (sheet.cover.isEmpty) full else lerp(sheet.cover, full, t)
                    val calm = if (melts || look.vinyl) 1f else 1f - 0.07f * rest * t
                    val scale = now.width / full.width * calm
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = now.left + now.width * (1f - calm) / 2
                    translationY = now.top + now.height * (1f - calm) / 2
                    alpha = maxOf(visible, 1f - t)
                    shape = RoundedCornerShape((small + (round - small) * t) / scale)
                    clip = round > 0f || t < 1f
                },
        ) {
            if (look.vinyl) Vinyl(track, Modifier.fillMaxSize())
            else if (melts) Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // As bordas só se apagam quando a capa chega: na barra ela é um quadrado inteiro.
                        val edge = Color.Black.copy(alpha = 1f - sheet.at.value)
                        drawRect(
                            Brush.verticalGradient(0f to edge, 0.16f to Color.Black, 0.68f to Color.Black, 1f to edge),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .clipToBounds(),
            ) {
                TrackCover(
                    track,
                    Modifier.fillMaxSize().graphicsLayer {
                        val near = 1f + 0.06f * (1f - rest) * sheet.at.value
                        scaleX = near
                        scaleY = near
                    },
                    radius = 0.dp,
                )
            } else TrackCover(track, Modifier.fillMaxSize(), radius = 0.dp)
        }
    }
}

/** O disco do Lumen Music, com a capa no selo. Gira enquanto toca. */
@Composable
private fun Vinyl(track: TrackEntity, modifier: Modifier) {
    val playing by PlayerController.isPlaying.collectAsStateWithLifecycle()
    var resting by remember { mutableFloatStateOf(0f) }
    val angle = if (playing && Lumen.motion) {
        val turn by rememberInfiniteTransition(label = "vinyl").animateFloat(
            initialValue = resting,
            targetValue = resting + 360f,
            // 33⅓ rpm de verdade daria tontura numa tela: uma volta a cada 8 s.
            animationSpec = infiniteRepeatable(tween(8000, easing = LinearEasing)),
            label = "turn",
        )
        turn
    } else {
        resting
    }
    Box(modifier.graphicsLayer { rotationZ = angle }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color(0xFF121214))
            for (i in 0..13) {
                drawCircle(
                    Color.White.copy(alpha = if (i % 4 == 0) 0.09f else 0.04f),
                    radius = size.minDimension / 2 * (0.62f + i * 0.027f),
                    style = Stroke(1.dp.toPx()),
                )
            }
            // Reflexos opostos: sem eles não se percebe que o disco gira.
            drawCircle(
                Brush.sweepGradient(
                    0f to Color.Transparent, 0.12f to Color.White.copy(alpha = 0.13f), 0.24f to Color.Transparent,
                    0.5f to Color.Transparent, 0.62f to Color.White.copy(alpha = 0.13f), 0.74f to Color.Transparent,
                    1f to Color.Transparent,
                )
            )
        }
        TrackCover(track, Modifier.fillMaxSize(0.58f), radius = 999.dp)
        Box(Modifier.fillMaxSize(0.045f).clip(CircleShape).background(Lumen.colors.bg))
    }
    LaunchedEffect(playing) { if (!playing) resting = angle % 360f }
}

@Composable
private fun QueueList(modifier: Modifier) {
    val manual by PlayerController.userQueue.collectAsStateWithLifecycle()
    val upcoming by PlayerController.upcoming.collectAsStateWithLifecycle()
    val contextName by PlayerController.contextName.collectAsStateWithLifecycle()
    val manualTitle = stringResource(R.string.queue_manual)
    val nextTitle = if (contextName.isBlank()) stringResource(R.string.queue_up_next)
    else stringResource(R.string.queue_up_next_from, contextName)

    if (manual.isEmpty() && upcoming.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.queue_end), style = LumenText.small, textAlign = TextAlign.Center)
        }
        return
    }
    LazyColumn(modifier) {
        if (manual.isNotEmpty()) {
            item {
                SectionTitle(manualTitle) {
                    LumenButton(
                        stringResource(R.string.action_clear),
                        onClick = { PlayerController.clearUserQueue() },
                        kind = ButtonKind.Soft,
                    )
                }
            }
            // A mesma faixa pode ser enfileirada duas vezes: a chave leva a posição.
            itemsIndexed(manual, key = { i, t -> "m$i-${t.id}" }) { index, track ->
                QueueRow(
                    track,
                    onClick = { PlayerController.jumpToQueued(index) },
                    onRemove = { PlayerController.removeFromQueue(index) },
                )
            }
        }
        if (upcoming.isNotEmpty()) {
            item { SectionTitle(nextTitle) }
            items(upcoming, key = { "u${it.id}" }) { QueueRow(it, { PlayerController.jumpTo(it) }, onRemove = null) }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun QueueRow(track: TrackEntity, onClick: () -> Unit, onRemove: (() -> Unit)?) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
            .combinedClickable(
                onLongClickLabel = stringResource(R.string.action_more),
                onLongClick = { menuOpen = true },
                onClick = onClick,
            )
            .heightIn(min = 54.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TrackCover(track, Modifier.size(42.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = LumenText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = LumenText.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box { TrackMenu(track, menuOpen) { menuOpen = false } }
        if (onRemove != null) {
            IconAction(Icons.Rounded.Close, stringResource(R.string.queue_remove_from), iconSize = 20.dp, onClick = onRemove)
        }
    }
}
