package com.lumenconnection.stream.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.convert.Conversion
import com.lumenconnection.stream.convert.Converter
import com.lumenconnection.stream.db.DownloadTask
import com.lumenconnection.stream.download.DownloadService
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.Choice
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Formatos raros chegam do Android sem tipo nenhum, daí o octet-stream. */
private val PICKABLE = arrayOf("audio/*", "video/*", "image/*", "application/ogg", "application/octet-stream")

private val QUALITIES = listOf(
    "" to R.string.convert_quality_original,
    "1080" to R.string.convert_quality_1080,
    "720" to R.string.convert_quality_720,
    "480" to R.string.convert_quality_480,
    Conversion.SMALL to R.string.convert_quality_small,
)
private val GIF_WIDTHS = listOf(320, 480, 720, 0)
private val GIF_FPS = listOf(8, 12, 24)

@Composable
fun ConverterScreen(initial: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picked by rememberSaveable { mutableStateOf(listOfNotNull(initial)) }
    var refused by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var chosen by rememberSaveable { mutableStateOf("") }
    var quality by rememberSaveable { mutableStateOf("") }
    var gifWidth by rememberSaveable { mutableIntStateOf(Conversion.GIF_WIDTH) }
    var gifFps by rememberSaveable { mutableIntStateOf(Conversion.GIF_FPS) }
    val tasks by remember {
        Graph.downloads.downloadDao().observeAll().map { all -> all.filter { Conversion.Spec.isTask(it.format) } }
    }.collectAsStateWithLifecycle(emptyList())

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val (known, unknown) = uris.partition { Conversion.kindOf(Converter.extension(context, it)) != null }
        // Sem isto a permissão cai com o processo, e a fila sobrevive a ele.
        known.forEach {
            runCatching {
                context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        picked = (picked + known.map(Uri::toString)).distinct()
        refused = unknown.map { Converter.name(context, it) }
    }

    val extensions = remember(picked) { picked.map { Converter.extension(context, Uri.parse(it)) } }
    val formats = remember(extensions) { Conversion.formatsFor(extensions) }
    val format = chosen.takeIf { it in formats } ?: formats.firstOrNull { it !in extensions }
    val fromVideo = extensions.any { Conversion.kindOf(it) == Conversion.Kind.VIDEO }

    fun start() {
        val spec = when (format) {
            null -> return
            "gif" -> Conversion.Spec(format, if (fromVideo) listOf("$gifWidth", "$gifFps") else emptyList())
            in Conversion.VIDEO_OUT -> Conversion.Spec(format, listOfNotNull(quality.takeIf { fromVideo && it.isNotEmpty() }))
            else -> Conversion.Spec(format)
        }
        val groups = if (format == "pdf") listOf(picked) else picked.map(::listOf)
        val new = groups.map { uris ->
            val first = Converter.name(context, Uri.parse(uris.first()))
            val title = if (uris.size > 1) "$first +${uris.size - 1}" else first
            DownloadTask(url = uris.joinToString("\n"), title = "$title → ${format.uppercase()}", format = spec.encode())
        }
        picked = emptyList()
        refused = emptyList()
        scope.launch { DownloadService.enqueue(context, new) }
    }

    SettingsPage(stringResource(R.string.convert_title), onBack) {
        Text(stringResource(R.string.convert_intro), style = LumenText.small)
        LumenCard {
            picked.forEach { uri ->
                key(uri) { PickedRow(context, uri) { picked = picked - uri } }
            }
            LumenButton(
                stringResource(if (picked.isEmpty()) R.string.convert_pick else R.string.convert_pick_more),
                onClick = { launcher.launch(PICKABLE) },
                modifier = Modifier.fillMaxWidth().padding(top = if (picked.isEmpty()) 0.dp else 8.dp),
                kind = if (picked.isEmpty()) ButtonKind.Primary else ButtonKind.Soft,
                icon = Icons.Rounded.Add,
            )
            if (refused.isNotEmpty()) Warning(stringResource(R.string.convert_refused, refused.joinToString()))
        }

        if (picked.isNotEmpty() && formats.isEmpty()) {
            LumenCard { Text(stringResource(R.string.convert_nothing_in_common), style = LumenText.body) }
        }
        if (format != null) {
            LumenCard {
                Text(stringResource(R.string.convert_to), style = LumenText.body)
                Options(formats, format, { it.uppercase() }) { chosen = it }
                when {
                    format == "gif" && fromVideo -> {
                        val original = stringResource(R.string.convert_quality_original)
                        Text(stringResource(R.string.convert_gif_width), style = LumenText.small)
                        Options(GIF_WIDTHS, gifWidth, { if (it == 0) original else "$it px" }) { gifWidth = it }
                        Text(stringResource(R.string.convert_gif_fps), style = LumenText.small)
                        Options(GIF_FPS, gifFps, { "$it" }) { gifFps = it }
                        Text(stringResource(R.string.convert_gif_hint), style = LumenText.small)
                    }
                    format in Conversion.VIDEO_OUT && fromVideo -> {
                        Text(stringResource(R.string.convert_quality), style = LumenText.small)
                        val labels = QUALITIES.associate { (value, label) -> value to stringResource(label) }
                        Options(labels.keys.toList(), quality, { labels.getValue(it) }) { quality = it }
                    }
                    format == "pdf" && picked.size > 1 ->
                        Text(stringResource(R.string.convert_pdf_hint), style = LumenText.small)
                }
                LumenButton(
                    pluralStringResource(R.plurals.convert_go, picked.size, picked.size),
                    onClick = ::start,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    icon = Icons.Rounded.SwapHoriz,
                )
            }
        }

        if (tasks.isNotEmpty()) {
            SectionTitle(stringResource(R.string.convert_history))
            tasks.forEach { key(it.id) { DownloadRow(it) } }
        }
        Text(stringResource(R.string.convert_documents), style = LumenText.small)
    }
}

@Composable
private fun PickedRow(context: Context, uri: String, onRemove: () -> Unit) {
    val name = remember(uri) { Converter.name(context, Uri.parse(uri)) }
    val kind = remember(uri) { Conversion.kindOf(Converter.extension(context, Uri.parse(uri))) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(kindIcon(kind), null, tint = Lumen.colors.muted)
        Text(name, style = LumenText.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconAction(Icons.Rounded.Close, stringResource(R.string.convert_remove, name), iconSize = 20.dp, onClick = onRemove)
    }
}

private fun kindIcon(kind: Conversion.Kind?): ImageVector = when (kind) {
    Conversion.Kind.AUDIO -> Icons.Rounded.MusicNote
    Conversion.Kind.IMAGE -> Icons.Rounded.Image
    else -> Icons.Rounded.Videocam
}

@Composable
private fun Warning(text: String) =
    Text(text, style = LumenText.small.copy(color = Lumen.colors.danger), modifier = Modifier.padding(top = 8.dp))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Options(values: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) = Column {
    FlowRow(
        Modifier.padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { values.forEach { Choice(label(it), it == selected, { onSelect(it) }) } }
}
