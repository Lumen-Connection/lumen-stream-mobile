package com.lumenconnection.stream.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.player.BUILTIN_PRESETS
import com.lumenconnection.stream.player.EQ_BANDS
import com.lumenconnection.stream.player.EQ_FLAT
import com.lumenconnection.stream.player.EQ_LABELS
import com.lumenconnection.stream.player.EQ_RANGE_DB
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.player.SoundSettings
import com.lumenconnection.stream.player.VolumeLevel
import com.lumenconnection.stream.player.sameGains
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.LumenDialog
import com.lumenconnection.stream.ui.LumenTextField
import com.lumenconnection.stream.ui.SwitchRow
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** "Controles de volume": normalização, nível e o equalizador de seis faixas. */
@Composable
fun SoundScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val stored by Graph.settings.sound.collectAsStateWithLifecycle(null)
    val saved = stored ?: return
    // Enquanto o dedo arrasta vale o rascunho; grava quando solta.
    var draft by remember(saved) { mutableStateOf(saved) }
    fun preview(next: SoundSettings) {
        draft = next
        if (PlayerController.isReady) PlayerController.applySound(next)
    }
    fun commit(next: SoundSettings) {
        preview(next)
        scope.launch { Graph.settings.setSound(next) }
    }

    val trim by Graph.settings.trimSilence.collectAsStateWithLifecycle(false)
    val fresh by Graph.settings.freshShuffle.collectAsStateWithLifecycle(true)
    SettingsPage(stringResource(R.string.sound_title), onBack) {
        LumenCard {
            SwitchRow(
                stringResource(R.string.sound_normalize),
                draft.normalize,
                stringResource(R.string.sound_normalize_hint),
            ) { commit(draft.copy(normalize = it)) }
            if (draft.normalize) {
                Text(stringResource(R.string.sound_level), style = LumenText.body, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
                Choices(
                    listOf(
                        VolumeLevel.Quiet to R.string.sound_level_quiet,
                        VolumeLevel.Normal to R.string.sound_level_normal,
                        VolumeLevel.Loud to R.string.sound_level_loud,
                    ),
                    draft.level,
                ) { commit(draft.copy(level = it)) }
                Text(stringResource(R.string.sound_level_hint), style = LumenText.small, modifier = Modifier.padding(top = 8.dp))
            }
        }
        LumenCard {
            SwitchRow(
                stringResource(R.string.sound_eq),
                draft.eqOn,
                stringResource(R.string.sound_eq_hint),
            ) { commit(draft.copy(eqOn = it)) }
            if (draft.eqOn) {
                Presets(draft, ::commit)
                EqGraph(draft.gains, { i, db -> preview(draft.withBand(i, db)) }, { commit(draft) })
            }
        }
        LumenCard {
            SwitchRow(stringResource(R.string.sound_trim), trim, stringResource(R.string.sound_trim_hint)) {
                scope.launch { Graph.settings.setTrimSilence(it) }
            }
            SwitchRow(stringResource(R.string.sound_fresh), fresh, stringResource(R.string.sound_fresh_hint)) {
                scope.launch { Graph.settings.setFreshShuffle(it) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Presets(settings: SoundSettings, onChange: (SoundSettings) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    val builtin = BUILTIN_PRESETS.firstOrNull { sameGains(it.gains, settings.gains) }
    val mine = if (builtin != null) null else settings.presets.firstOrNull { sameGains(it.gains, settings.gains) }
    val current = builtin?.let { stringResource(it.name) } ?: mine?.name ?: stringResource(R.string.eq_manual)

    Text(stringResource(R.string.sound_presets), style = LumenText.small, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            LumenButton("$current ▾", { open = true }, kind = ButtonKind.Soft)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                @Composable
                fun item(name: String, gains: List<Float>) = DropdownMenuItem(
                    text = { Text(name, style = LumenText.body) },
                    onClick = {
                        open = false
                        onChange(settings.copy(gains = gains))
                    },
                )
                BUILTIN_PRESETS.forEach { item(stringResource(it.name), it.gains) }
                settings.presets.forEach { item(it.name, it.gains) }
            }
        }
        LumenButton(stringResource(R.string.sound_save_preset), { naming = true }, kind = ButtonKind.Soft)
        LumenButton(stringResource(R.string.sound_reset), { onChange(settings.copy(gains = EQ_FLAT)) }, kind = ButtonKind.Soft)
        if (mine != null) {
            LumenButton(
                stringResource(R.string.sound_delete_preset),
                { onChange(settings.copy(presets = settings.presets - mine)) },
                kind = ButtonKind.Danger,
            )
        }
    }
    if (naming) {
        PresetNameDialog(onDismiss = { naming = false }) {
            naming = false
            onChange(settings.savePreset(it))
        }
    }
}

@Composable
internal fun PresetNameDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var typed by remember { mutableStateOf("") }
    LumenDialog(
        title = stringResource(R.string.sound_save_preset),
        confirm = stringResource(R.string.action_save),
        enabled = typed.isNotBlank(),
        cancel = true,
        onConfirm = { onSave(typed) },
        onDismiss = onDismiss,
    ) {
        LumenTextField(typed, { typed = it.take(40) }, stringResource(R.string.sound_preset_name))
    }
}

/** Seis colunas: arrastar em qualquer altura de uma delas ajusta a faixa. */
@Composable
private fun EqGraph(gains: List<Float>, onDrag: (Int, Float) -> Unit, onDone: () -> Unit) {
    val c = Lumen.colors
    val drag by rememberUpdatedState(onDrag)
    val done by rememberUpdatedState(onDone)
    val db = List(EQ_BANDS) { gains.getOrElse(it) { 0f } }
    val inset = 14.dp

    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text("+12dB", style = LumenText.label)
        Box(Modifier.fillMaxWidth().height(200.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val pad = inset.toPx()
                val step = size.width / EQ_BANDS
                val half = size.height / 2 - pad
                val points = List(EQ_BANDS) { Offset(step * (it + 0.5f), size.height / 2 - db[it] / EQ_RANGE_DB * half) }
                val bottom = size.height - pad
                points.forEach { drawLine(c.border, Offset(it.x, pad), Offset(it.x, bottom), 1.dp.toPx()) }
                drawLine(c.border, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
                val fill = Path().apply {
                    moveTo(points.first().x, bottom)
                    points.forEach { lineTo(it.x, it.y) }
                    lineTo(points.last().x, bottom)
                    close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.55f), Color.Transparent), endY = bottom))
                val line = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    points.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(line, c.accent, style = Stroke(2.5.dp.toPx()))
                points.forEach {
                    drawCircle(c.text, 8.dp.toPx(), it)
                    drawCircle(c.accent, 8.dp.toPx(), it, style = Stroke(2.dp.toPx()))
                }
            }
            Row(Modifier.fillMaxSize()) {
                repeat(EQ_BANDS) { i ->
                    val name = stringResource(R.string.sound_band, EQ_LABELS[i])
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                contentDescription = name
                                progressBarRangeInfo = ProgressBarRangeInfo(db[i], -EQ_RANGE_DB..EQ_RANGE_DB)
                                setProgress {
                                    drag(i, snap(it))
                                    done()
                                    true
                                }
                            }
                            .pointerInput(i) {
                                val pad = inset.toPx()
                                fun at(y: Float) = snap((size.height / 2f - y) / (size.height / 2f - pad) * EQ_RANGE_DB)
                                awaitEachGesture {
                                    // Consumir já no toque impede a página de rolar junto.
                                    val down = awaitFirstDown().also { it.consume() }
                                    drag(i, at(down.position.y))
                                    drag(down.id) { change ->
                                        drag(i, at(change.position.y))
                                        change.consume()
                                    }
                                    done()
                                }
                            },
                    )
                }
            }
        }
        Text("-12dB", style = LumenText.label)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            repeat(EQ_BANDS) { i ->
                Column(Modifier.weight(1f)) {
                    Text(EQ_LABELS[i], style = LumenText.label, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Text(format(db[i]), style = LumenText.label.copy(color = c.text), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Meio decibel de passo, dentro do alcance. */
private fun snap(db: Float) = ((db * 2).roundToInt() / 2f).coerceIn(-EQ_RANGE_DB, EQ_RANGE_DB)

private fun format(db: Float): String {
    val value = if (db == db.roundToInt().toFloat()) db.roundToInt().toString() else db.toString()
    return if (db > 0) "+$value" else value
}
