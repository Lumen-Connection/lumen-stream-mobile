package com.lumenconnection.stream.ui.screens

import androidx.compose.material.icons.rounded.Checklist
import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.config.Engine
import com.lumenconnection.stream.config.LanguageMode
import com.lumenconnection.stream.extractor.YtDlpEngine
import com.lumenconnection.stream.ui.BackupCard
import com.lumenconnection.stream.ui.ButtonKind
import com.lumenconnection.stream.ui.Choice
import com.lumenconnection.stream.ui.LumenButton
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.LumenTextField
import com.lumenconnection.stream.ui.Routes
import com.lumenconnection.stream.ui.SectionTitle
import com.lumenconnection.stream.ui.SubpageHeader
import com.lumenconnection.stream.ui.SwitchRow
import com.lumenconnection.stream.ui.UpdateSettingsCard
import com.lumenconnection.stream.ui.Notices
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.launch

/** Página com cabeçalho fixo e conteúdo rolável: o molde das telas de ajustes. */
@Composable
fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        SubpageHeader(title, onBack)
        Column(
            Modifier
                .weight(1f)
                // Com o teclado aberto, ainda dá para rolar até o botão do fim.
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Lumen.dimens.margin)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(Lumen.dimens.gap),
            content = content,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(options: List<Pair<T, Int>>, selected: T, onSelect: (T) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) { options.forEach { (value, label) -> Choice(stringResource(label), value == selected, { onSelect(value) }) } }

@Composable
fun SettingsScreen(onBack: () -> Unit, open: (String) -> Unit) {
    val settings = Graph.settings
    val scope = rememberCoroutineScope()
    val paired by settings.pairedServer.collectAsStateWithLifecycle(null)

    SettingsPage(stringResource(R.string.nav_settings), onBack) {
        LinkCard(Icons.Rounded.Palette, R.string.settings_appearance, stringResource(R.string.appearance_summary)) {
            open(Routes.APPEARANCE)
        }
        LinkCard(Icons.Rounded.Tune, R.string.sound_title, stringResource(R.string.sound_summary)) {
            open(Routes.SOUND)
        }
        LinkCard(
            Icons.Rounded.Computer,
            R.string.sync_title,
            paired?.let { stringResource(R.string.sync_paired_with, it.name) } ?: stringResource(R.string.sync_summary),
        ) { open(Routes.SYNC) }
        LinkCard(Icons.Rounded.Checklist, R.string.care_title, stringResource(R.string.care_summary)) { open(Routes.CARE) }
        LanguageCard()

        SectionTitle(stringResource(R.string.settings_downloads))
        EngineCard()
        StorageCard()
        LimitsCard()

        OnlineCard()
        BackupCard()
        UpdateSettingsCard { scope.launch { settings.setAutoCheckUpdates(it) } }
        LinkCard(Icons.AutoMirrored.Rounded.HelpOutline, R.string.help_title, stringResource(R.string.help_subtitle)) {
            open(Routes.HELP)
        }
    }
}

@Composable
fun LinkCard(icon: ImageVector, title: Int, subtitle: String, onClick: () -> Unit) = LumenCard(onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = Lumen.colors.muted)
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = LumenText.body)
            Text(subtitle, style = LumenText.small)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Lumen.colors.muted)
    }
}

@Composable
private fun CardTitle(title: Int) =
    Text(stringResource(title), style = LumenText.body, modifier = Modifier.padding(bottom = 8.dp))

@Composable
private fun LanguageCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val language by Graph.settings.language.collectAsStateWithLifecycle(LanguageMode.System)
    LumenCard {
        CardTitle(R.string.settings_language)
        Choices(
            listOf(
                LanguageMode.System to R.string.settings_language_system,
                LanguageMode.PtBr to R.string.language_pt,
                LanguageMode.En to R.string.language_en,
            ),
            language,
        ) {
            scope.launch {
                Graph.settings.setLanguage(it)
                // Os textos já montados só trocam de idioma numa tela nova.
                (context as? Activity)?.recreate()
            }
        }
    }
}

@Composable
private fun EngineCard() {
    val settings = Graph.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine by settings.engine.collectAsStateWithLifecycle(Engine.AUTO)
    var updating by remember { mutableStateOf(false) }
    var updated by remember { mutableStateOf(false) }
    LumenCard {
        CardTitle(R.string.settings_engine)
        Choices(
            listOf(
                Engine.AUTO to R.string.engine_auto,
                Engine.NEWPIPE to R.string.engine_newpipe,
                Engine.YTDLP to R.string.engine_ytdlp,
            ),
            engine,
        ) { scope.launch { settings.setEngine(it) } }
        LumenButton(
            stringResource(
                when {
                    updating -> R.string.update_checking
                    updated -> R.string.ytdlp_updated
                    else -> R.string.settings_update_ytdlp
                },
            ),
            enabled = !updating,
            kind = ButtonKind.Soft,
            modifier = Modifier.padding(top = 12.dp),
            onClick = {
                updating = true
                scope.launch {
                    val ok = YtDlpEngine.update(context.applicationContext)
                    updating = false
                    updated = ok
                    if (!ok) Notices.show(context.resources.getString(R.string.ytdlp_update_failed))
                }
            },
        )
    }
}

@Composable
private fun StorageCard() {
    val settings = Graph.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tree by settings.customTreeUri.collectAsStateWithLifecycle(null)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            scope.launch { settings.setCustomTreeUri(uri.toString()) }
        }
    }
    LumenCard {
        CardTitle(R.string.settings_storage)
        Choices(
            listOf(false to R.string.settings_storage_default, true to R.string.settings_storage_custom),
            tree != null,
        ) { custom -> if (custom) picker.launch(null) else scope.launch { settings.setCustomTreeUri(null) } }
        tree?.let {
            // "content://…/tree/primary%3AMusic" → "Music", que é o que a pessoa reconhece.
            val folder = Uri.parse(it).lastPathSegment?.substringAfter(':').orEmpty()
            if (folder.isNotEmpty()) {
                Text(
                    folder,
                    style = LumenText.small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** O que o app pode procurar fora, com o que cada busca envia. */
@Composable
private fun OnlineCard() {
    val settings = Graph.settings
    val scope = rememberCoroutineScope()
    val lyrics by settings.onlineLyrics.collectAsStateWithLifecycle(false)
    val info by settings.onlineInfo.collectAsStateWithLifecycle(false)
    LumenCard {
        CardTitle(R.string.online_title)
        SwitchRow(stringResource(R.string.consent_lyrics), lyrics, stringResource(R.string.consent_lyrics_sent)) {
            scope.launch { settings.setOnlineLyrics(it) }
        }
        SwitchRow(stringResource(R.string.consent_info), info, stringResource(R.string.consent_info_sent)) {
            scope.launch { settings.setOnlineInfo(it) }
        }
    }
}

@Composable
private fun LimitsCard() {
    val settings = Graph.settings
    val scope = rememberCoroutineScope()
    val rate by settings.rateLimitKbps.collectAsStateWithLifecycle(null)
    val subtitles by settings.subtitles.collectAsStateWithLifecycle(false)
    val playlist by settings.playlist.collectAsStateWithLifecycle(false)
    var typed by remember { mutableStateOf<String?>(null) }
    LumenCard {
        CardTitle(R.string.settings_rate_limit)
        LumenTextField(
            typed ?: rate?.takeIf { it > 0 }?.toString().orEmpty(),
            { text ->
                val digits = text.filter(Char::isDigit).take(7)
                typed = digits
                scope.launch { settings.setRateLimitKbps(digits.toIntOrNull() ?: 0) }
            },
            stringResource(R.string.settings_rate_unlimited),
            modifier = Modifier.width(200.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        SwitchRow(stringResource(R.string.settings_subtitles), subtitles) { scope.launch { settings.setSubtitles(it) } }
        SwitchRow(stringResource(R.string.settings_playlist), playlist) { scope.launch { settings.setPlaylist(it) } }
    }
}
