package com.lumenconnection.stream.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Gif
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.LumenApp
import com.lumenconnection.stream.R
import com.lumenconnection.stream.convert.Conversion
import com.lumenconnection.stream.convert.Ffmpeg
import com.lumenconnection.stream.db.DownloadStatus
import com.lumenconnection.stream.db.DownloadTask
import com.lumenconnection.stream.download.DownloadService
import com.lumenconnection.stream.download.friendlyErrorText
import com.lumenconnection.stream.extractor.DownloadFormat
import com.lumenconnection.stream.importer.PlaylistImporter
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.CheckRow
import com.lumenconnection.stream.ui.Choice
import com.lumenconnection.stream.ui.EmptyState
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.LumenDialog
import com.lumenconnection.stream.ui.LumenTextField
import com.lumenconnection.stream.ui.ProgressLine
import com.lumenconnection.stream.ui.Routes
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val FORMATS = listOf(
    DownloadFormat.AUDIO_BEST to R.string.format_audio_best,
    DownloadFormat.AUDIO_MP3 to R.string.format_audio_mp3,
    DownloadFormat.AUDIO_OPUS to R.string.format_audio_opus,
    DownloadFormat.VIDEO_BEST to R.string.format_video,
    DownloadFormat.VIDEO_720 to R.string.format_video_720,
    DownloadFormat.GIF to R.string.format_gif,
)

private val LINK = Regex("""https?://\S+""")

private val FINISHED = setOf(DownloadStatus.DONE, DownloadStatus.FAILED, DownloadStatus.CANCELLED)

@Composable
fun DownloadsScreen(sharedUrl: String?, onSharedUrlConsumed: () -> Unit, open: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val tasks by remember { Graph.downloads.downloadDao().observeAll() }.collectAsStateWithLifecycle(null)
    var url by rememberSaveable { mutableStateOf("") }
    var importing by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(sharedUrl) {
        if (sharedUrl != null) {
            url = sharedUrl
            onSharedUrlConsumed()
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Lumen.dimens.margin, 10.dp, Lumen.dimens.margin, 20.dp),
        verticalArrangement = Arrangement.spacedBy(Lumen.dimens.gap),
    ) {
        item {
            Text(
                stringResource(R.string.nav_downloads),
                style = LumenText.display,
                modifier = Modifier.heightIn(min = 48.dp).wrapContentHeight().semantics { heading() },
            )
        }
        item { EngineWarning() }
        item { NewDownload(url, { url = it }, onImport = { importing = it }) }
        item {
            LinkCard(Icons.Rounded.SwapHoriz, R.string.convert_title, stringResource(R.string.convert_summary)) {
                open(Routes.convert())
            }
        }

        val all = tasks ?: return@LazyColumn
        if (all.isEmpty()) {
            item {
                EmptyState(
                    Icons.Rounded.Download,
                    stringResource(R.string.queue_empty),
                    stringResource(R.string.queue_empty_hint),
                )
            }
            return@LazyColumn
        }
        item {
            SectionTitle(stringResource(R.string.downloads_queue)) {
                if (all.any { it.status in FINISHED }) {
                    LumenButton(
                        stringResource(R.string.queue_clear_finished),
                        onClick = { scope.launch { Graph.downloads.downloadDao().clearFinished() } },
                        kind = ButtonKind.Soft,
                    )
                }
            }
        }
        items(all, key = { it.id }) { DownloadRow(it) }
    }

    importing?.let { target ->
        ImportDialog(
            url = target,
            onDismiss = { importing = null },
            onImported = { playlistId ->
                importing = null
                url = ""
                open(Routes.playlist(playlistId))
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewDownload(url: String, onUrl: (String) -> Unit, onImport: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val saved by Graph.settings.lastFormat.collectAsStateWithLifecycle(null)
    val format = DownloadFormat.entries.firstOrNull { it.name == saved } ?: DownloadFormat.AUDIO_BEST
    var invalid by remember { mutableStateOf(false) }

    val link = LINK.find(url)?.value
    val isPlaylist = link != null && PlaylistImporter.isSupported(link)
    // Uma playlist do Spotify não tem download direto: só passando pela revisão.
    val mustImport = link != null && PlaylistImporter.isSpotifyCollection(link)

    fun download() {
        if (link == null) {
            invalid = true
            return
        }
        focus.clearFocus()
        if (mustImport) {
            onImport(link)
            return
        }
        scope.launch {
            DownloadService.enqueue(context, link, format)
            onUrl("")
        }
    }

    LumenCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LumenTextField(
                url,
                { onUrl(it); invalid = false },
                stringResource(R.string.home_paste_hint),
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Link,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { download() }),
            )
            // Só lê a área de transferência quando a pessoa pede.
            IconAction(
                Icons.Rounded.ContentPaste,
                stringResource(R.string.action_paste),
                tint = Lumen.colors.accentText,
            ) {
                clipboardText(context)?.let { onUrl(LINK.find(it)?.value ?: it.trim()); invalid = false }
            }
        }
        if (invalid) {
            Text(
                stringResource(R.string.error_invalid_url),
                style = LumenText.small.copy(color = Lumen.colors.danger),
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        FlowRow(
            Modifier.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FORMATS.forEach { (value, label) ->
                Choice(
                    stringResource(label),
                    selected = value == format,
                    onClick = { scope.launch { Graph.settings.setLastFormat(value.name) } },
                    icon = when {
                        value.isAudio -> Icons.Rounded.MusicNote
                        value == DownloadFormat.GIF -> Icons.Rounded.Gif
                        else -> Icons.Rounded.Videocam
                    },
                )
            }
        }
        LumenButton(
            stringResource(if (mustImport) R.string.import_review_action else R.string.home_download),
            onClick = ::download,
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.Download,
        )
        if (isPlaylist && !mustImport) {
            LumenButton(
                stringResource(R.string.import_playlist),
                onClick = { onImport(link) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                kind = ButtonKind.Soft,
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
            )
        }
    }
}

private fun clipboardText(context: Context): String? =
    context.getSystemService(ClipboardManager::class.java)
        ?.primaryClip?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)?.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }

/** Sem o yt-dlp metade dos formatos falha: melhor dizer antes do que a cada download. */
@Composable
private fun EngineWarning() {
    val app = LocalContext.current.applicationContext as? LumenApp ?: return
    val state by app.ytDlp.collectAsStateWithLifecycle()
    if (state !is LumenApp.YtDlpState.Failed) return
    LumenCard {
        Text(
            stringResource(R.string.ytdlp_init_failed_title),
            style = LumenText.body.copy(color = Lumen.colors.danger),
        )
        Text(
            stringResource(R.string.ytdlp_init_failed_body),
            style = LumenText.small,
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
        )
        LumenButton(stringResource(R.string.action_retry), { app.initYtDlp() }, kind = ButtonKind.Soft)
    }
}

@Composable
private fun conversionErrorText(error: String?): String =
    if (error != null && Ffmpeg.NO_STREAM in error) stringResource(R.string.convert_no_sound)
    else stringResource(R.string.convert_failed, error.orEmpty().take(180))

@Composable
internal fun DownloadRow(task: DownloadTask) {
    val c = Lumen.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val running = task.status == DownloadStatus.RUNNING || task.status == DownloadStatus.PROCESSING
    val failed = task.status == DownloadStatus.FAILED
    val conversion = Conversion.Spec.isTask(task.format)
    val audio = DownloadFormat.entries.firstOrNull { it.name == task.format }?.isAudio ?: false

    LumenCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                when {
                    failed -> Icons.Rounded.ErrorOutline
                    task.status == DownloadStatus.DONE -> Icons.Rounded.CheckCircle
                    conversion -> Icons.Rounded.SwapHoriz
                    audio -> Icons.Rounded.MusicNote
                    else -> Icons.Rounded.Videocam
                },
                null,
                tint = when {
                    failed -> c.danger
                    task.status == DownloadStatus.DONE || running -> c.accentText
                    else -> c.muted
                },
                modifier = Modifier.size(24.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(task.title ?: task.url, style = LumenText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val status = stringResource(
                    when (task.status) {
                        DownloadStatus.QUEUED -> R.string.status_queued
                        DownloadStatus.RUNNING -> if (conversion) R.string.convert_running else R.string.status_running
                        DownloadStatus.PROCESSING -> R.string.status_processing
                        DownloadStatus.DONE -> R.string.status_done
                        DownloadStatus.CANCELLED -> R.string.status_cancelled
                        else -> R.string.status_failed
                    }
                )
                Text(
                    if (task.status == DownloadStatus.RUNNING && task.progress > 0f) {
                        "$status ${(task.progress * 100).toInt()}%"
                    } else {
                        status
                    },
                    style = LumenText.small,
                )
            }
            when {
                task.status !in FINISHED -> IconAction(Icons.Rounded.Close, stringResource(R.string.action_cancel)) {
                    DownloadService.cancel(context, task.id)
                }
                task.status != DownloadStatus.DONE -> IconAction(
                    Icons.Rounded.Refresh, stringResource(R.string.action_retry), tint = c.accentText,
                ) { scope.launch { DownloadService.retry(context, task) } }
            }
        }
        if (running) ProgressLine(task.progress, Modifier.padding(top = 10.dp))
        if (failed) {
            Text(
                if (conversion) conversionErrorText(task.error) else friendlyErrorText(task.error),
                style = LumenText.small.copy(color = c.danger),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** Revisão antes do download: uma playlist inteira nunca desce sem ser conferida. */
@Composable
private fun ImportDialog(url: String, onDismiss: () -> Unit, onImported: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var candidates by remember { mutableStateOf<List<PlaylistImporter.Candidate>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val fallbackName = stringResource(R.string.import_imported_playlist)
    val unreadable = stringResource(R.string.import_error)
    val nothing = stringResource(R.string.import_no_songs)

    LaunchedEffect(url) {
        try {
            val result = PlaylistImporter.resolve(url)
            name = result.name?.takeIf { it.isNotBlank() } ?: fallbackName
            candidates = result.candidates
            if (result.candidates.isEmpty()) error = nothing
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = unreadable
        }
    }

    val list = candidates.orEmpty()
    val approved = list.count { it.approved }
    LumenDialog(
        title = stringResource(R.string.import_playlist),
        confirm = if (approved == 0) stringResource(R.string.home_download)
        else pluralStringResource(R.plurals.import_n_songs, approved, approved),
        enabled = approved > 0 && name.isNotBlank() && !saving,
        cancel = true,
        onConfirm = {
            saving = true
            scope.launch {
                val library = Graph.library
                val id = library.createPlaylist(library.freeName(name.trim()))
                // Playlist é de música: um formato de vídeo escolhido antes não vale aqui.
                val format = DownloadFormat.entries
                    .firstOrNull { it.name == Graph.settings.lastFormat.first() && it.isAudio }
                    ?: DownloadFormat.AUDIO_BEST
                DownloadService.enqueue(
                    context,
                    list.filter { it.approved }.map {
                        DownloadTask(url = it.target, title = it.label, format = format.name, playlistId = id)
                    },
                )
                onImported(id)
            }
        },
        onDismiss = onDismiss,
    ) {
        when {
            error != null -> Text(error.orEmpty(), style = LumenText.body.copy(color = Lumen.colors.danger))
            candidates == null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(Modifier.size(26.dp), color = Lumen.colors.accent)
                Text(stringResource(R.string.import_fetching), style = LumenText.body)
            }
            else -> {
                LumenTextField(name, { name = it }, stringResource(R.string.playlist_name))
                val doubtful = list.count { !it.confident }
                Text(
                    if (doubtful > 0) pluralStringResource(R.plurals.import_review, doubtful, doubtful)
                    else stringResource(R.string.import_all_set),
                    style = LumenText.small,
                )
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    itemsIndexed(list, key = { i, _ -> i }) { index, candidate ->
                        val label = if (candidate.confident) candidate.label else "⚠ ${candidate.label}"
                        CheckRow(label, candidate.approved, highlighted = !candidate.confident) { on ->
                            candidates = list.toMutableList().also { it[index] = candidate.copy(approved = on) }
                        }
                    }
                }
            }
        }
    }
}
