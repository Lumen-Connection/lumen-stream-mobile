package com.lumenconnection.stream.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenconnection.stream.BuildConfig
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.update.AppUpdater
import kotlinx.coroutines.launch

/**
 * Inicia o download + instalação. Sem a permissão "instalar apps desconhecidos"
 * para este app, abre a tela do sistema onde o usuário a concede.
 */
private fun startUpdate(context: Context, launch: (suspend () -> Unit) -> Unit) {
    val pm = context.packageManager
    if (!pm.canRequestPackageInstalls()) {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return
    }
    launch { AppUpdater.downloadAndInstall(context.applicationContext) }
}

/** Aviso na Home quando há versão nova (par da faixa do desktop). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateBanner() {
    val c = Lumen.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by AppUpdater.state.collectAsState()
    val skipped by Graph.settings.skippedVersion.collectAsState(initial = "")
    var closed by remember { mutableStateOf(false) }

    when (val s = state) {
        is AppUpdater.State.Available -> {
            if (closed || s.info.version == skipped) return
            LumenCard {
                SectionLabel(stringResource(R.string.update_available_title, s.info.version))
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.update_available_body, BuildConfig.VERSION_NAME),
                    color = c.textMuted,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AccentButton(
                        text = stringResource(R.string.update_now),
                        onClick = { startUpdate(context) { block -> scope.launch { block() } } },
                    )
                    if (s.info.pageUrl.isNotEmpty()) {
                        GhostButton(
                            text = stringResource(R.string.update_whats_new),
                            onClick = {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.info.pageUrl)))
                            },
                        )
                    }
                    GhostButton(
                        text = stringResource(R.string.update_skip),
                        onClick = { scope.launch { Graph.settings.setSkippedVersion(s.info.version) } },
                    )
                    GhostButton(text = stringResource(R.string.update_later), onClick = { closed = true })
                }
            }
            Spacer(Modifier.height(14.dp))
        }
        is AppUpdater.State.Downloading -> {
            LumenCard {
                SectionLabel(stringResource(R.string.update_downloading, s.version))
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { s.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = c.accent,
                    trackColor = c.bgInput,
                )
            }
            Spacer(Modifier.height(14.dp))
        }
        is AppUpdater.State.Installing -> {
            LumenCard {
                SectionLabel(stringResource(R.string.update_installing, s.version))
            }
            Spacer(Modifier.height(14.dp))
        }
        else -> Unit
    }
}

/** Cartão "Atualizações do app" em Configurações. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateSettingsCard(switch: @Composable (String, Boolean, (Boolean) -> Unit) -> Unit) {
    val c = Lumen.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by AppUpdater.state.collectAsState()
    val auto by Graph.settings.autoCheckUpdates.collectAsState(initial = true)

    LumenCard {
        SectionLabel(stringResource(R.string.update_section))
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.update_installed_version, BuildConfig.VERSION_NAME),
            color = c.text,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(6.dp))
        switch(stringResource(R.string.update_auto_check), auto) { v ->
            scope.launch { Graph.settings.setAutoCheckUpdates(v) }
        }
        Text(stringResource(R.string.update_privacy), color = c.textMuted, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        val busy = state is AppUpdater.State.Checking ||
            state is AppUpdater.State.Downloading ||
            state is AppUpdater.State.Installing
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GhostButton(
                text = stringResource(R.string.update_check_now),
                enabled = !busy,
                onClick = {
                    scope.launch {
                        // Verificação manual ignora "pular esta versão".
                        Graph.settings.setSkippedVersion("")
                        AppUpdater.check()
                    }
                },
            )
            (state as? AppUpdater.State.Available)?.let { s ->
                AccentButton(
                    text = stringResource(R.string.update_to, s.info.version),
                    onClick = { startUpdate(context) { block -> scope.launch { block() } } },
                )
            }
        }
        val status = when (val s = state) {
            AppUpdater.State.Checking -> stringResource(R.string.update_checking)
            AppUpdater.State.UpToDate -> stringResource(R.string.update_up_to_date)
            is AppUpdater.State.Downloading ->
                stringResource(R.string.update_downloading, s.version) + " ${(s.progress * 100).toInt()}%"
            is AppUpdater.State.Installing -> stringResource(R.string.update_installing, s.version)
            is AppUpdater.State.Error -> stringResource(R.string.update_failed, s.message)
            else -> null
        }
        status?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                it,
                color = if (state is AppUpdater.State.Error) c.danger else c.textMuted,
                fontSize = 13.sp,
            )
        }
    }
}
