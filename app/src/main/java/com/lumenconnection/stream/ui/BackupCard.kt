package com.lumenconnection.stream.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.media.Backup
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Guardar tudo num arquivo e trazer de volta, em Ajustes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Um download no meio da troca gravaria num banco que não existe mais.
    val downloading by remember { Graph.downloads.downloadDao().observeActiveCount() }.collectAsStateWithLifecycle(0)
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    var chosen by remember { mutableStateOf<Pair<Uri, Backup.Manifest>?>(null) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            problem = null
            val saved = runCatching { Backup.write(context, context.contentResolver.openOutputStream(uri, "wt")!!) }
            busy = false
            saved.onSuccess { Notices.show(context.getString(R.string.backup_saved)) }
                .onFailure { problem = R.string.file_not_written }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            problem = null
            withContext(Dispatchers.IO) { runCatching { Backup.input(context, uri).use(Backup::peek) } }
                .onSuccess { chosen = uri to it }
                .onFailure { problem = it.reason }
        }
    }

    LumenCard {
        Text(stringResource(R.string.backup_title), style = LumenText.body)
        Text(stringResource(R.string.backup_body), style = LumenText.small, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LumenButton(
                stringResource(R.string.backup_make),
                { save.launch("volumen-${LocalDate.now()}.zip") },
                enabled = !busy,
                kind = ButtonKind.Soft,
                icon = Icons.Rounded.Archive,
            )
            LumenButton(
                stringResource(R.string.backup_restore),
                { pick.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) },
                enabled = !busy && downloading == 0,
                kind = ButtonKind.Soft,
                icon = Icons.Rounded.Restore,
            )
        }
        if (downloading > 0) Text(stringResource(R.string.backup_wait), style = LumenText.small, modifier = Modifier.padding(top = 8.dp))
        problem?.let {
            Text(stringResource(it), style = LumenText.small.copy(color = Lumen.colors.danger), modifier = Modifier.padding(top = 8.dp))
        }
    }

    chosen?.let { (uri, info) ->
        val day = DateFormat.getDateInstance(DateFormat.LONG).format(Date(info.createdAt))
        val songs = pluralStringResource(R.plurals.track_count, info.tracks, info.tracks)
        val lists = pluralStringResource(R.plurals.playlist_count, info.playlists, info.playlists)
        ConfirmDialog(
            title = stringResource(R.string.backup_confirm),
            message = stringResource(R.string.backup_confirm_body, day, songs, lists),
            confirm = stringResource(R.string.backup_restore),
            onConfirm = {
                busy = true
                // Sobrevive à tela: parar no meio deixaria os dados pela metade.
                CoroutineScope(Dispatchers.Main).launch {
                    PlayerController.freeze(true)
                    try {
                        Backup.restore(context.applicationContext) { Backup.input(context, uri) }
                        Backup.restart(context.applicationContext)
                    } catch (e: Backup.BackupException) {
                        // Recusado antes de trocar qualquer coisa: o app continua como estava.
                        PlayerController.freeze(false)
                        problem = e.reason
                        busy = false
                    }
                }
            },
            onDismiss = { chosen = null },
        )
    }
}

private val Throwable.reason: Int
    get() = when ((this as? Backup.BackupException)?.problem) {
        Backup.Problem.Newer -> R.string.backup_newer
        Backup.Problem.Damaged -> R.string.backup_damaged
        else -> R.string.backup_not_one
    }
