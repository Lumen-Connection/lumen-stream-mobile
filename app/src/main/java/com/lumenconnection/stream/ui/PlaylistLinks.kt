package com.lumenconnection.stream.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.db.DownloadTask
import com.lumenconnection.stream.download.DownloadService
import com.lumenconnection.stream.extractor.DownloadFormat
import com.lumenconnection.stream.importer.FollowedLink
import com.lumenconnection.stream.importer.PlaylistImporter
import com.lumenconnection.stream.library.M3u
import com.lumenconnection.stream.library.PlaylistEntity
import com.lumenconnection.stream.media.LibraryCare
import com.lumenconnection.stream.media.LocalImport
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Baixa as músicas aprovadas para dentro de uma playlist. */
suspend fun downloadInto(context: Context, playlistId: Long, songs: List<PlaylistImporter.Candidate>) {
    // Playlist é de música: um formato de vídeo escolhido antes não vale aqui.
    val format = DownloadFormat.entries
        .firstOrNull { it.name == Graph.settings.lastFormat.first() && it.isAudio }
        ?: DownloadFormat.AUDIO_BEST
    DownloadService.enqueue(
        context,
        songs.map { DownloadTask(url = it.target, title = it.label, format = format.name, playlistId = playlistId) },
    )
}

/** Pede o endereço que a playlist vai acompanhar. */
@Composable
fun LinkDialog(onDismiss: () -> Unit, onLink: (String) -> Unit) {
    var url by remember { mutableStateOf("") }
    val fine = PlaylistImporter.isSupported(url.trim())
    LumenDialog(
        title = stringResource(R.string.link_follow),
        confirm = stringResource(R.string.link_check),
        enabled = fine,
        cancel = true,
        onConfirm = { onLink(url.trim()) },
        onDismiss = onDismiss,
    ) {
        Text(stringResource(R.string.link_follow_hint), style = LumenText.small)
        LumenTextField(url, { url = it }, stringResource(R.string.home_paste_hint), icon = Icons.Rounded.Link)
        if (url.isNotBlank() && !fine) {
            Text(stringResource(R.string.link_unsupported), style = LumenText.small.copy(color = Lumen.colors.danger))
        }
    }
}

/** O que há de novo no link e ainda não está na playlist. Nada desce sem ser conferido. */
@Composable
fun LinkNewsDialog(playlist: PlaylistEntity, url: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var seen by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<PlaylistImporter.Candidate>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(url) {
        try {
            val all = PlaylistImporter.resolve(url).candidates
            val ids = Graph.db.playlistTrackDao().orderedTrackIds(playlist.id).toSet()
            val here = Graph.db.trackDao().all().filter { it.id in ids }
            // Link novo: o que foi visto era de outro.
            val known = if (url == playlist.sourceUrl) playlist else playlist.copy(sourceSeen = "")
            seen = FollowedLink.seen(all)
            failed = all.isEmpty()
            found = FollowedLink.news(known, all, here)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    val list = found.orEmpty()
    val approved = list.filter { it.approved }
    LumenDialog(
        title = stringResource(R.string.link_news),
        confirm = if (approved.isEmpty()) stringResource(R.string.action_done)
        else pluralStringResource(R.plurals.import_n_songs, approved.size, approved.size),
        enabled = failed || found != null,
        cancel = list.isNotEmpty(),
        onConfirm = {
            scope.launch {
                if (!failed) {
                    Graph.db.playlistDao().setSource(playlist.id, url, seen)
                    if (approved.isNotEmpty()) downloadInto(context, playlist.id, approved)
                }
                onDismiss()
            }
        },
        onDismiss = onDismiss,
    ) {
        when {
            failed -> Text(stringResource(R.string.import_error), style = LumenText.body.copy(color = Lumen.colors.danger))
            found == null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(Modifier.size(26.dp), color = Lumen.colors.accent)
                Text(stringResource(R.string.import_fetching), style = LumenText.body)
            }
            list.isEmpty() -> Text(stringResource(R.string.link_no_news), style = LumenText.body)
            else -> {
                Text(stringResource(R.string.link_news_hint), style = LumenText.small)
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    itemsIndexed(list, key = { i, _ -> i }) { i, song ->
                        CheckRow(if (song.confident) song.label else "⚠ ${song.label}", song.approved, highlighted = !song.confident) { on ->
                            found = list.toMutableList().also { it[i] = song.copy(approved = on) }
                        }
                    }
                }
            }
        }
    }
}

// --- .m3u8 ---------------------------------------------------------------------------

/** Salva uma playlist como `.m3u8`, no lugar que a pessoa escolher. */
@Composable
fun rememberM3uExport(playlist: PlaylistEntity): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val songs = Graph.db.playlistTrackDao().observeCustom(playlist.id).first().filterNot { it.isRemoteOnly }
                    val text = M3u.write(songs) { LibraryCare.fileName(context, it) }
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }.isSuccess
            }
            Notices.show(context.getString(if (ok) R.string.m3u_saved else R.string.file_not_written))
        }
    }
    return { launcher.launch("${playlist.name.replace(Regex("""[\\/:*?"<>|]"""), "_")}.m3u8") }
}

/** Abre um `.m3u8` e monta a playlist com as músicas que já estão na biblioteca. */
@Composable
fun rememberM3uImport(onDone: (Long) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fallback = stringResource(R.string.import_imported_playlist)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    val entries = M3u.parse(context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
                    M3u.match(entries, Graph.db.trackDao().all()) { LibraryCare.fileName(context, it) }
                }.getOrDefault(emptyList())
            }
            val songs = found.filterNotNull().distinctBy { it.id }
            if (songs.isEmpty()) {
                Notices.show(context.getString(R.string.m3u_none))
                return@launch
            }
            val name = LocalImport.displayName(context, uri)?.substringBeforeLast('.')?.ifBlank { null } ?: fallback
            val library = Graph.library
            val id = library.createPlaylist(library.freeName(name))
            songs.forEach { library.addTrackToPlaylist(id, it.id) }
            Notices.show(context.getString(R.string.m3u_found, songs.size, found.size))
            onDone(id)
        }
    }
    // Os gerenciadores não concordam sobre o tipo de um .m3u8.
    return { launcher.launch(arrayOf("*/*")) }
}
