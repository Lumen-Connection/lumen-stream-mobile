package com.lumenconnection.stream.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lumenconnection.stream.BuildConfig
import com.lumenconnection.stream.R
import com.lumenconnection.stream.ui.BrandLogo
import com.lumenconnection.stream.ui.LumenCard
import com.lumenconnection.stream.ui.News
import com.lumenconnection.stream.ui.theme.LumenText

private val TOPICS = listOf(
    R.string.help_music_title to R.string.help_music_body,
    R.string.help_convert_title to R.string.help_convert_body,
    R.string.help_edit_title to R.string.help_edit_body,
    R.string.help_artists_title to R.string.help_artists_body,
    R.string.help_rules_title to R.string.help_rules_body,
    R.string.help_lyrics_title to R.string.help_lyrics_body,
    R.string.help_mix_title to R.string.help_mix_body,
    R.string.help_history_title to R.string.help_history_body,
    R.string.help_repair_title to R.string.help_repair_body,
    R.string.help_backup_title to R.string.help_backup_body,
    R.string.help_sync_title to R.string.help_sync_body,
    R.string.help_remote_title to R.string.help_remote_body,
    R.string.help_rename_title to R.string.help_rename_body,
    R.string.help_engines_title to R.string.help_engines_body,
    R.string.help_spotify_title to R.string.help_spotify_body,
    R.string.help_storage_title to R.string.help_storage_body,
    R.string.help_403_title to R.string.help_403_body,
)

@Composable
fun HelpScreen(onBack: () -> Unit) = SettingsPage(stringResource(R.string.help_title), onBack) {
    LinkCard(Icons.Rounded.NewReleases, R.string.update_whats_new, stringResource(R.string.help_version, BuildConfig.VERSION_NAME)) { News.open() }
    TOPICS.forEach { (title, body) ->
        LumenCard {
            Text(stringResource(title), style = LumenText.body)
            Text(stringResource(body), style = LumenText.small, modifier = Modifier.padding(top = 4.dp))
        }
    }
    LumenCard {
        BrandLogo(Modifier.padding(bottom = 8.dp))
        Text(
            stringResource(R.string.settings_about_body),
            style = LumenText.small,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        Text(stringResource(R.string.help_version, BuildConfig.VERSION_NAME), style = LumenText.label)
        Text(stringResource(R.string.help_license), style = LumenText.label)
    }
}
