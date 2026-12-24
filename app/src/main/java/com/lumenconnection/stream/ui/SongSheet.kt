package com.lumenconnection.stream.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.Credit
import com.lumenconnection.stream.library.Mixer
import com.lumenconnection.stream.library.SongFactsEntity
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.media.AudioQuality
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText

private val ROLES = mapOf(
    "composer" to "Composição", "lyricist" to "Letra", "writer" to "Autoria", "arranger" to "Arranjo", "producer" to "Produção",
    "mix" to "Mixagem", "mastering" to "Masterização", "engineer" to "Engenharia de som", "recording" to "Engenharia de som",
    "sound" to "Engenharia de som", "vocal" to "Voz", "lead vocals" to "Voz", "background vocals" to "Voz",
    "guitar" to "Guitarra e violão", "electric guitar" to "Guitarra e violão", "acoustic guitar" to "Guitarra e violão",
    "bass" to "Baixo", "bass guitar" to "Baixo", "electric bass guitar" to "Baixo", "drums (drum set)" to "Bateria",
    "drums" to "Bateria", "drum machine" to "Bateria eletrônica", "percussion" to "Percussão", "piano" to "Piano",
    "keyboard" to "Teclado", "synthesizer" to "Sintetizador", "programming" to "Programação", "performer" to "Interpretação",
    "performing orchestra" to "Interpretação", "remixer" to "Remix",
)

/** Cada função com as pessoas dela, na ordem em que apareceram. */
fun groupedCredits(list: List<Credit>, pt: Boolean): List<Pair<String, String>> =
    list.groupBy({ ((if (pt) ROLES[it.role] else null) ?: it.role).replaceFirstChar(Char::uppercase) }, { it.name })
        .map { (role, names) -> role to names.distinct().joinToString(", ") }

/** O que o som mostra e o formato pode esconder: agudo perdido não volta. */
fun realQuality(facts: SongFactsEntity?): Int? = when {
    facts == null || !facts.measured || facts.cutoffHz <= 0 -> null
    facts.cutoffHz >= 19_000 -> R.string.sheet_full
    facts.cutoffHz >= 16_500 -> R.string.sheet_good
    facts.kbps >= 256 || facts.codec in setOf("FLAC", "ALAC", "WAV", "AIFF", "APE") -> R.string.sheet_worse_source
    else -> R.string.sheet_cut
}

/** Quem fez, como soa e a qualidade real do arquivo. */
@Composable
fun SongSheetDialog(track: TrackEntity, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val pt = locale.language == "pt"
    val all by Graph.facts.collectAsStateWithLifecycle()
    val facts = all[track.id]
    val credits by produceState(emptyList<Credit>(), track.id) { value = Graph.db.knowledgeDao().credits(track.id)?.list().orEmpty() }
    val file by produceState(AudioQuality.of(facts), facts) { value = AudioQuality.of(facts) ?: AudioQuality.read(context, track) }
    fun k(hz: Int) = String.format(locale, "%.1f kHz", hz / 1000.0)

    LumenDialog(
        title = track.title,
        confirm = stringResource(R.string.action_done),
        scroll = true,
        onConfirm = onDismiss,
        onDismiss = onDismiss,
    ) {
        val line = listOf(track.artist, track.album, if (track.year > 0) "${track.year}" else "", track.genre)
        Text(line.filter { it.isNotBlank() }.joinToString(" · "), style = LumenText.small)

        Part(stringResource(R.string.sheet_sound)) {
            if (facts == null || !facts.measured) {
                Text(stringResource(if (track.remoteId != null) R.string.sheet_not_measured else R.string.sheet_phone_only), style = LumenText.small)
            } else {
                Fact(stringResource(R.string.mood_rhythm), if (facts.bpm > 0) "${facts.bpm} BPM" else "–")
                Fact(stringResource(R.string.sheet_key), Mixer.keyName(facts.songKey, pt).ifEmpty { "–" })
                Fact(stringResource(R.string.mood_energy), "${facts.energy}%")
            }
        }
        Part(stringResource(R.string.sheet_file)) {
            val f = file
            if (f == null) Text(stringResource(R.string.sheet_no_file), style = LumenText.small)
            else Text(
                listOfNotNull(
                    f.codec,
                    if (f.kbps > 0) "${f.kbps} kbps" else null,
                    if (f.sampleRate > 0) k(f.sampleRate) else null,
                    if (f.bits > 0) "${f.bits} bits" else null,
                ).joinToString(", "),
                style = LumenText.body,
            )
            realQuality(facts)?.let {
                Text(stringResource(it) + " (" + stringResource(R.string.sheet_up_to, k(facts!!.cutoffHz)) + ")", style = LumenText.small)
            }
        }
        Part(stringResource(R.string.sheet_credits)) {
            if (credits.isEmpty()) Text(stringResource(R.string.sheet_no_credits), style = LumenText.small)
            groupedCredits(credits, pt).forEach { (role, names) -> Fact(role, names) }
        }
    }
}

@Composable
private fun Part(title: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Text(title, style = LumenText.label.copy(color = Lumen.colors.accentText))
    content()
}

@Composable
private fun Fact(name: String, value: String) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(name, style = LumenText.small, modifier = Modifier.weight(0.42f))
    Text(value, style = LumenText.small.copy(color = Lumen.colors.text), modifier = Modifier.weight(0.58f))
}
