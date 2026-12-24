package com.lumenconnection.stream.ui.screens

import com.lumenconnection.stream.ui.Routes
import android.os.Build
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.config.PairedServer
import com.lumenconnection.stream.sync.DiscoveredServer
import com.lumenconnection.stream.sync.DiscoveryClient
import com.lumenconnection.stream.sync.SYNC_DEFAULT_PORT
import com.lumenconnection.stream.sync.SyncApi
import com.lumenconnection.stream.sync.SyncEngine
import com.lumenconnection.stream.sync.SyncProtocolMismatchException
import com.lumenconnection.stream.sync.SyncService
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.CheckRow
import com.lumenconnection.stream.ui.Choice
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.LumenTextField
import com.lumenconnection.stream.ui.ProgressLine
import com.lumenconnection.stream.ui.SwitchRow
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private const val PIN_LENGTH = 6

/**
 * Sincronização com o computador: descobrir na rede (ou digitar o IP), parear com
 * o PIN mostrado no PC e daí em diante sincronizar.
 */
@Composable
fun SyncScreen(onBack: () -> Unit, open: (String) -> Unit) {
    val paired by Graph.settings.pairedServer.collectAsStateWithLifecycle(null)
    SettingsPage(stringResource(R.string.sync_title), onBack) {
        val server = paired
        if (server == null) {
            Pairing()
        } else {
            PairedCard(server)
            LinkCard(Icons.Rounded.Computer, R.string.remote_title, stringResource(R.string.remote_summary)) { open(Routes.REMOTE) }
            ContinueFromDesktop()
            AudioSelection()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PairedCard(server: PairedServer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lastAt by Graph.settings.lastSyncAt.collectAsStateWithLifecycle(0L)
    val state by SyncEngine.state.collectAsStateWithLifecycle()
    val busy = state is SyncEngine.State.Pushing || state is SyncEngine.State.Pulling ||
        state is SyncEngine.State.Downloading

    LumenCard {
        Text(stringResource(R.string.sync_paired_with, server.name), style = LumenText.section)
        Text("${server.host}:${server.port}", style = LumenText.small)
        val failed = state as? SyncEngine.State.Failed
        val status = when (val s = state) {
            SyncEngine.State.Pushing, SyncEngine.State.Pulling -> stringResource(R.string.sync_in_progress)
            is SyncEngine.State.Downloading -> stringResource(R.string.sync_downloading_files, s.done, s.total)
            is SyncEngine.State.Failed -> stringResource(
                when (s.reason) {
                    SyncEngine.Reason.UNAUTHORIZED -> R.string.sync_revoked
                    SyncEngine.Reason.PROTOCOL -> R.string.sync_proto_mismatch
                    else -> R.string.sync_unreachable
                }
            )
            else -> if (lastAt > 0) {
                stringResource(
                    R.string.sync_last_at,
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lastAt)),
                )
            } else {
                stringResource(R.string.sync_never)
            }
        }
        Text(
            status,
            style = LumenText.small.copy(color = if (failed != null) Lumen.colors.danger else Lumen.colors.muted),
            modifier = Modifier.padding(vertical = 8.dp),
        )
        (state as? SyncEngine.State.Downloading)?.let {
            ProgressLine(it.done.toFloat() / it.total.coerceAtLeast(1), Modifier.padding(bottom = 12.dp))
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LumenButton(
                stringResource(R.string.sync_now),
                onClick = { SyncService.start(context) },
                icon = Icons.Rounded.Sync,
                enabled = !busy,
            )
            LumenButton(
                stringResource(R.string.sync_unpair),
                onClick = { scope.launch { Graph.settings.clearPairedServer() } },
                kind = ButtonKind.Soft,
                enabled = !busy,
            )
        }
    }
}

@Composable
private fun AudioSelection() {
    val scope = rememberCoroutineScope()
    val all by Graph.settings.syncAllPlaylists.collectAsStateWithLifecycle(false)
    val playlists by remember { Graph.db.playlistDao().observeAllByName() }
        .collectAsStateWithLifecycle(emptyList())
    LumenCard {
        Text(stringResource(R.string.sync_audio_selection), style = LumenText.section)
        Text(stringResource(R.string.sync_metadata_note), style = LumenText.small)
        SwitchRow(stringResource(R.string.sync_all_playlists), all) {
            scope.launch { Graph.settings.setSyncAllPlaylists(it) }
        }
        if (!all) {
            // Só as que vieram do PC: uma playlist criada aqui já tem o áudio aqui.
            playlists.filter { it.remoteId != null }.forEach { playlist ->
                CheckRow(playlist.name, playlist.syncFiles) {
                    scope.launch { Graph.db.playlistDao().setSyncFiles(playlist.id, it) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Pairing() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(true) }
    var servers by remember { mutableStateOf<List<DiscoveredServer>>(emptyList()) }
    var selected by remember { mutableStateOf<DiscoveredServer?>(null) }
    var address by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Int?>(null) }
    var pairing by remember { mutableStateOf(false) }

    LaunchedEffect(attempt) {
        searching = true
        servers = DiscoveryClient.discover()
        selected = servers.firstOrNull()
        searching = false
    }

    fun pair() {
        val typed = address.trim()
        val host = typed.substringBefore(':').ifBlank { selected?.host.orEmpty() }
        val port = if (typed.isBlank()) selected?.port ?: SYNC_DEFAULT_PORT
        else typed.substringAfter(':', "").toIntOrNull() ?: SYNC_DEFAULT_PORT
        if (host.isBlank()) {
            error = R.string.sync_need_address
            return
        }
        pairing = true
        error = null
        scope.launch {
            try {
                val response = SyncApi(host, port, null)
                    .pair(pin, Graph.settings.deviceId(), Build.MODEL ?: "Android")
                Graph.settings.savePairedServer(
                    PairedServer(
                        serverId = response.serverId,
                        name = response.serverName.ifBlank { host },
                        host = host,
                        port = port,
                        token = response.token,
                    )
                )
                SyncService.start(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("SyncScreen", "pairing failed", e)
                // "PIN errado" manda conferir o número; a causa pode ser que o
                // celular nem alcançou o PC (firewall, outra rede).
                error = when {
                    e is SyncProtocolMismatchException -> R.string.sync_proto_mismatch
                    e.message == "bad_pin" -> R.string.sync_pair_failed
                    else -> R.string.sync_unreachable
                }
            } finally {
                pairing = false
            }
        }
    }

    // O pareamento some quando o PC o desfaz; sem isto a tela voltava calada ao começo.
    val sync by SyncEngine.state.collectAsStateWithLifecycle()
    if (sync == SyncEngine.State.Failed(SyncEngine.Reason.UNAUTHORIZED)) {
        LumenCard {
            Text(stringResource(R.string.sync_revoked), style = LumenText.body.copy(color = Lumen.colors.danger))
        }
    }
    LumenCard {
        Text(stringResource(R.string.sync_step_pc), style = LumenText.section)
        Text(stringResource(R.string.sync_step_pc_body), style = LumenText.small)
    }
    LumenCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.sync_step_choose), style = LumenText.section, modifier = Modifier.weight(1f))
            if (searching) {
                CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), color = Lumen.colors.accent)
            } else {
                IconAction(Icons.Rounded.Refresh, stringResource(R.string.sync_search_again)) { attempt++ }
            }
        }
        when {
            searching -> Text(stringResource(R.string.sync_searching), style = LumenText.small)
            servers.isEmpty() -> Text(stringResource(R.string.sync_no_servers), style = LumenText.small)
            else -> FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                servers.forEach { server ->
                    Choice(
                        "${server.name} · ${server.host}",
                        selected = address.isBlank() && server == selected,
                        onClick = { selected = server; address = "" },
                        icon = Icons.Rounded.Computer,
                    )
                }
            }
        }
        // Redes com isolamento de aparelhos bloqueiam a descoberta: digitar o
        // endereço é um caminho normal, não um recurso escondido.
        LumenTextField(
            address,
            { address = it; error = null },
            stringResource(R.string.sync_host_hint),
            modifier = Modifier.padding(top = 12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
    }
    LumenCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.sync_step_pin), style = LumenText.section)
            LumenTextField(
                pin,
                { pin = it.filter(Char::isDigit).take(PIN_LENGTH); error = null },
                stringResource(R.string.sync_pin_hint),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
            error?.let { Text(stringResource(it), style = LumenText.small.copy(color = Lumen.colors.danger)) }
            LumenButton(
                stringResource(if (pairing) R.string.sync_pairing else R.string.sync_pair),
                onClick = ::pair,
                enabled = pin.length == PIN_LENGTH && !pairing,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
