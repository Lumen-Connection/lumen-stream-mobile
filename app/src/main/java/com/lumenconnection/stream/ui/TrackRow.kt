package com.lumenconnection.stream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.flow.map

/**
 * A lista que segue tocando: o que já está no celular e a tocada, que pode estar vindo
 * do computador. As outras de lá não descem sozinhas.
 */
internal fun playableWith(track: TrackEntity, list: List<TrackEntity>): List<Long> =
    list.filter { !it.isRemoteOnly || it.id == track.id }.map { it.id }

/**
 * Linha de faixa ligada ao player e ao menu. Tocar define a lista visível como
 * contexto: a próxima música é a de baixo, seja na playlist, seja na busca.
 */
@Composable
fun TrackRow(
    track: TrackEntity,
    context: List<TrackEntity>,
    contextName: String,
    modifier: Modifier = Modifier,
    inPlaylistId: Long? = null,
    /** Numa lista reordenável o toque longo é do arrastar; o menu fica nos três pontos. */
    longPressMenu: Boolean = true,
    /** Onde se pode marcar várias; com a seleção aberta, o toque marca em vez de tocar. */
    selection: Selection? = null,
) {
    val c = Lumen.colors
    val current by PlayerController.currentTrack.collectAsStateWithLifecycle()
    val isCurrent = current?.id == track.id
    val fetching by PlayerController.fetching.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    val picking = selection?.active == true
    val picked = picking && track.id in selection.ids

    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
            .background(if (picked) c.selected else if (isCurrent) c.accentSoft else Color.Transparent)
            .then(if (picking) Modifier.semantics { selected = picked } else Modifier)
            .combinedClickable(
                onClickLabel = stringResource(if (picking) R.string.select_start else R.string.action_play),
                onLongClick = if (longPressMenu && !picking) ({ menuOpen = true }) else null,
                onClick = { 
                    if (picking) {
                        selection.toggle(track.id)
                    } else {
                        val playable = playableWith(track, context)
                        PlayerController.playTrack(track, playable, contextName)
                    }
                 },
            )
            .heightIn(min = Lumen.dimens.row)
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(Lumen.dimens.cover)) {
            TrackCover(track, Modifier.fillMaxSize())
            if (isCurrent) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Equalizer,
                        stringResource(R.string.player_now_playing),
                        tint = Color.White,
                    )
                }
            }
        }

        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = LumenText.body.copy(color = if (isCurrent) c.accentText else c.text),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (fetching == track.id) {
                    val label = stringResource(R.string.track_fetching)
                    CircularProgressIndicator(
                        Modifier.size(14.dp).semantics { contentDescription = label },
                        color = c.accentText,
                        strokeWidth = 2.dp,
                    )
                } else if (track.isRemoteOnly) {
                    Icon(
                        Icons.Rounded.CloudDownload,
                        stringResource(R.string.track_on_pc_only),
                        tint = c.muted,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (track.liked) {
                    Icon(
                        Icons.Rounded.Favorite,
                        stringResource(R.string.track_liked),
                        tint = c.accentText,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Text(
                    track.artist.ifBlank { stringResource(R.string.unknown_artist) },
                    style = LumenText.small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (track.durationMs > 0) Text(formatDuration(track.durationMs), style = LumenText.label)
        if (picking) Checkbox(picked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        else Box {
            IconAction(
                Icons.Rounded.MoreVert,
                stringResource(R.string.action_more_for, track.title),
            ) { menuOpen = true }
            TrackMenu(track, menuOpen, inPlaylistId, selection?.let { { it.start(track.id) } }) { menuOpen = false }
        }
    }
}
