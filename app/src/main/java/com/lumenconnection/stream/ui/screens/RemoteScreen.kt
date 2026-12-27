package com.lumenconnection.stream.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.lumenconnection.stream.R
import com.lumenconnection.stream.sync.RemoteControl
import com.lumenconnection.stream.sync.RemoteSongDto
import com.lumenconnection.stream.sync.RemoteStateDto
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.Routes
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.formatDuration
import com.lumenconnection.stream.ui.coverFill
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.theme.onColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

val RemoteControl.Problem.text: Int
    get() = when (this) {
        RemoteControl.Problem.Unpaired -> R.string.remote_unpaired
        RemoteControl.Problem.Unreachable -> R.string.remote_unreachable
        RemoteControl.Problem.Off -> R.string.remote_off
        RemoteControl.Problem.Old -> R.string.remote_old
    }

/** Controla o que toca no computador, sem trazer o som para cá. */
@Composable
fun RemoteScreen(onBack: () -> Unit, open: (String) -> Unit) = SettingsPage(stringResource(R.string.remote_title), onBack) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<RemoteStateDto?>(null) }
    var problem by remember { mutableStateOf<RemoteControl.Problem?>(null) }
    var readAt by remember { mutableLongStateOf(0L) }

    suspend fun refresh() {
        val answer = RemoteControl.state()
        problem = answer.problem
        // Uma resposta que falhou não apaga a tela: pode ser só um tropeço da rede.
        answer.value?.let { state = it; readAt = System.currentTimeMillis() }
    }
    fun send(command: String, values: JsonObjectBuilder.() -> Unit = {}): Job = scope.launch {
        problem = RemoteControl.send(command, values)
        if (problem == null) {
            delay(120)
            refresh()
        }
    }
    // Só com a tela à vista: em segundo plano não há para quem perguntar.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                refresh()
                delay(if (problem == null) 1_000 else 4_000)
            }
        }
    }

    val p = problem
    val s = state
    if (p != null && (s == null || p != RemoteControl.Problem.Unreachable)) {
        EmptyState(Icons.Rounded.Computer, stringResource(p.text)) {
            if (p == RemoteControl.Problem.Unpaired) LumenButton(stringResource(R.string.sync_title), { open(Routes.SYNC) })
            else LumenButton(stringResource(R.string.action_retry), { scope.launch { refresh() } }, kind = ButtonKind.Soft)
        }
        return@SettingsPage
    }
    if (s == null) {
        Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Lumen.colors.accent) }
        return@SettingsPage
    }
    RemotePlayer(s, readAt, ::send, p?.let { stringResource(it.text) })
}

@Composable
internal fun RemotePlayer(s: RemoteStateDto, readAt: Long, send: (String, JsonObjectBuilder.() -> Unit) -> Any, problem: String? = null) {
    val c = Lumen.colors
    val song = s.current
    if (song == null) {
        EmptyState(Icons.Rounded.MusicNote, stringResource(R.string.remote_nothing), stringResource(R.string.remote_nothing_hint))
        return
    }
    val go: (String) -> Unit = { send(it) {} }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        RemoteCover(song, Modifier.widthIn(max = 280.dp).fillMaxWidth(0.72f).aspectRatio(1f))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(song.title, style = LumenText.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(song.artist, style = LumenText.body.copy(color = c.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconAction(
            if (song.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            stringResource(if (song.liked) R.string.action_unlike else R.string.action_like),
            tint = if (song.liked) c.accentText else c.muted,
        ) { send("like") { put("trackId", song.trackId) } }
    }
    // Entre uma resposta e outra, a barra anda sozinha.
    val position by produceState(s.positionMs, s, readAt) {
        while (true) {
            val passed = if (s.playing) System.currentTimeMillis() - readAt + s.ageMs else 0
            value = (s.positionMs + passed).coerceIn(0, s.durationMs.coerceAtLeast(0))
            delay(500)
        }
    }
    val length = s.durationMs.coerceAtLeast(1).toFloat()
    Dragged(position / length, stringResource(R.string.player_position)) { send("seek") { put("positionMs", (it * length).toLong()) } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(if (position <= 0) "0:00" else formatDuration(position), style = LumenText.label)
        Text(formatDuration(s.durationMs), style = LumenText.label)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconAction(Icons.Rounded.Shuffle, stringResource(R.string.player_shuffle), tint = if (s.shuffle) c.accentText else c.muted) {
            send("shuffle") { put("on", !s.shuffle) }
        }
        IconAction(Icons.Rounded.SkipPrevious, stringResource(R.string.player_previous), tint = c.text, iconSize = 36.dp) { go("previous") }
        Box(
            Modifier.size(68.dp).clip(CircleShape).background(c.accent).clickable(role = Role.Button) { go("toggle") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                stringResource(if (s.playing) R.string.player_pause else R.string.action_play),
                tint = c.onAccent,
                modifier = Modifier.size(38.dp),
            )
        }
        IconAction(Icons.Rounded.SkipNext, stringResource(R.string.player_next), tint = c.text, iconSize = 36.dp) { go("next") }
        IconAction(
            if (s.repeat == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            stringResource(listOf(R.string.player_repeat, R.string.player_repeat_all, R.string.player_repeat_one)[s.repeat.coerceIn(0, 2)]),
            tint = if (s.repeat > 0) c.accentText else c.muted,
        ) { send("repeat") { put("mode", (s.repeat + 1) % 3) } }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = c.muted)
        Box(Modifier.weight(1f)) { Dragged(s.volume, stringResource(R.string.remote_volume)) { send("volume") { put("volume", it) } } }
    }
    // Abaixo dos botões: um tropeço da rede não pode tirá-los de baixo do dedo.
    if (problem != null) Text(problem, style = LumenText.small.copy(color = c.danger))
    if (s.next.isNotEmpty()) {
        SectionTitle(stringResource(R.string.queue_up_next))
        LumenCard {
            s.next.forEachIndexed { i, t ->
                Column(
                    Modifier.fillMaxWidth().clickable { send("jump") { put("index", i) } }.heightIn(min = 48.dp).padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(t.title, style = LumenText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, style = LumenText.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Uma barra que segue o dedo e só manda o valor quando ele solta. */
@Composable
private fun Dragged(value: Float, label: String, onDone: (Float) -> Unit) {
    val c = Lumen.colors
    var held by remember { mutableStateOf<Float?>(null) }
    // Solta, a barra espera a resposta em vez de saltar para trás.
    LaunchedEffect(value) { if (held != null) { delay(400); held = null } }
    var sending by remember { mutableStateOf(false) }
    Slider(
        value = (held ?: value).coerceIn(0f, 1f),
        onValueChange = { held = it; sending = true },
        onValueChangeFinished = { if (sending) held?.let(onDone); sending = false },
        colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.border),
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@Composable
private fun RemoteCover(song: RemoteSongDto, modifier: Modifier) {
    val art by produceState<ImageBitmap?>(null, song.trackId) {
        value = null
        val bytes = RemoteControl.cover(song.trackId) ?: return@produceState
        value = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    }
    Box(
        modifier.clip(RoundedCornerShape(Lumen.dimens.radius)).background(coverFill(song.coverColor1, song.coverColor2)),
        contentAlignment = Alignment.Center,
    ) {
        val image = art
        if (image == null) Icon(Icons.Rounded.MusicNote, null, tint = onColor(coverFill(song.coverColor1, song.coverColor2)), modifier = Modifier.size(56.dp))
        else Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
