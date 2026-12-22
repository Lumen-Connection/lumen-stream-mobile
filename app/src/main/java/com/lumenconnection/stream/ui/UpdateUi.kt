package com.lumenconnection.stream.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.BuildConfig
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.update.AppUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Inicia o download + instalação. Sem a permissão "instalar apps desconhecidos"
 * para este app, abre a tela do sistema onde o usuário a concede.
 */
private fun startUpdate(context: Context, scope: CoroutineScope) {
    if (!context.packageManager.canRequestPackageInstalls()) {
        AppUpdater.waitForPermission()
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return
    }
    scope.launch { AppUpdater.downloadAndInstall(context.applicationContext) }
}

/** Aviso no Início quando há versão nova (par da faixa do desktop). */
@Composable
fun UpdateBanner() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by AppUpdater.state.collectAsStateWithLifecycle()
    // Nulo até ser lido, para a versão pulada não piscar na tela ao abrir.
    val skipped by Graph.settings.skippedVersion.collectAsStateWithLifecycle(null)
    var closed by rememberSaveable { mutableStateOf(false) }

    when (val s = state) {
        is AppUpdater.State.Available -> {
            if (closed || skipped == null || s.info.version == skipped) return
            LumenCard {
                Text(stringResource(R.string.update_available_title, s.info.version), style = LumenText.body)
                Text(
                    stringResource(R.string.update_available_body, BuildConfig.VERSION_NAME),
                    style = LumenText.small,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
                Buttons {
                    LumenButton(stringResource(R.string.update_now), { startUpdate(context, scope) })
                    if (s.info.pageUrl.isNotEmpty()) {
                        LumenButton(
                            stringResource(R.string.update_whats_new),
                            { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.info.pageUrl))) },
                            kind = ButtonKind.Soft,
                        )
                    }
                    LumenButton(
                        stringResource(R.string.update_skip),
                        { scope.launch { Graph.settings.setSkippedVersion(s.info.version) } },
                        kind = ButtonKind.Soft,
                    )
                    LumenButton(stringResource(R.string.update_later), { closed = true }, kind = ButtonKind.Soft)
                }
            }
        }
        is AppUpdater.State.Downloading -> LumenCard { Progress(s) }
        is AppUpdater.State.Installing -> LumenCard {
            Text(stringResource(R.string.update_installing, s.info.version), style = LumenText.body)
        }
        // Recusa do Android: quem começou pelo Início precisa ver o motivo ali mesmo.
        is AppUpdater.State.Error -> if (s.hint != null) LumenCard {
            Text(errorText(s), style = LumenText.small.copy(color = Lumen.colors.danger))
            Buttons {
                LumenButton(stringResource(R.string.update_later), AppUpdater::dismissError, kind = ButtonKind.Soft)
            }
        }
        else -> Unit
    }
}

/** A dica em palavras simples primeiro; o erro do sistema inteiro logo abaixo. */
@Composable
private fun errorText(error: AppUpdater.State.Error): String {
    val failed = stringResource(R.string.update_failed, error.message)
    val hint = when (error.hint) {
        AppUpdater.Hint.BLOCKED -> stringResource(R.string.update_hint_blocked)
        AppUpdater.Hint.STORAGE -> stringResource(R.string.update_hint_storage)
        null -> return failed
    }
    return "$hint\n$failed"
}

@Composable
private fun ColumnScope.Progress(state: AppUpdater.State.Downloading) {
    Text(stringResource(R.string.update_downloading, state.version), style = LumenText.body)
    ProgressLine(state.progress, Modifier.padding(top = 10.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Buttons(content: @Composable () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) { content() }

/** Cartão "Atualizações do app" em Ajustes. */
@Composable
fun UpdateSettingsCard(onAutoCheck: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by AppUpdater.state.collectAsStateWithLifecycle()
    val auto by Graph.settings.autoCheckUpdates.collectAsStateWithLifecycle(true)
    val busy = state is AppUpdater.State.Checking || state is AppUpdater.State.Downloading ||
        state is AppUpdater.State.Installing

    LumenCard {
        Text(stringResource(R.string.update_section), style = LumenText.body)
        Text(stringResource(R.string.update_installed_version, BuildConfig.VERSION_NAME), style = LumenText.small)
        SwitchRow(
            stringResource(R.string.update_auto_check), auto, stringResource(R.string.update_privacy), onAutoCheck,
        )
        Buttons {
            LumenButton(
                stringResource(R.string.update_check_now),
                kind = ButtonKind.Soft,
                enabled = !busy,
                onClick = {
                    scope.launch {
                        // Verificação manual ignora "pular esta versão".
                        Graph.settings.setSkippedVersion("")
                        AppUpdater.check()
                    }
                },
            )
            (state as? AppUpdater.State.Available)?.let {
                LumenButton(stringResource(R.string.update_to, it.info.version), { startUpdate(context, scope) })
            }
        }
        val status = when (val s = state) {
            AppUpdater.State.Checking -> stringResource(R.string.update_checking)
            AppUpdater.State.UpToDate -> stringResource(R.string.update_up_to_date)
            is AppUpdater.State.Installing -> stringResource(R.string.update_installing, s.info.version)
            is AppUpdater.State.Error -> errorText(s)
            else -> null
        }
        (state as? AppUpdater.State.Downloading)?.let { Progress(it) }
        if (status != null) {
            val ink = if (state is AppUpdater.State.Error) Lumen.colors.danger else Lumen.colors.muted
            Text(status, style = LumenText.small.copy(color = ink), modifier = Modifier.padding(top = 8.dp))
        }
    }
}
