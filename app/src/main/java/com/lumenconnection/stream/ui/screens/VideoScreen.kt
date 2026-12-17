package com.lumenconnection.stream.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Rational
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.material3.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.ui.IconAction
import com.lumenconnection.stream.ui.theme.LumenText

/**
 * Vídeo em tela cheia. Pede o foco de áudio, então a música em curso pausa
 * sozinha; ao sair da tela o vídeo para, exceto em Picture-in-Picture.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoScreen(id: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    var failed by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var ratio by remember { mutableStateOf(Rational(16, 9)) }
    // Sobrevive à recriação da tela (troca de idioma, processo morto).
    var position by rememberSaveable { mutableLongStateOf(0L) }

    val player = remember {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = true }
            override fun onVideoSizeChanged(size: VideoSize) { pipRatio(size)?.let { ratio = it } }
        }
        player.addListener(listener)
        onDispose { player.release() }
    }
    LaunchedEffect(id) {
        val media = Graph.downloads.mediaDao().byId(id)
        if (media == null) {
            failed = true
            return@LaunchedEffect
        }
        player.setMediaItem(MediaItem.fromUri(Uri.parse(media.contentUri)), position)
        player.prepare()
        player.play()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        position = player.currentPosition
        if (activity?.isInPictureInPictureMode != true) player.pause()
    }
    // As barras do sistema somem no vídeo e voltam ao sair.
    DisposableEffect(activity) {
        val bars = activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    keepScreenOn = true
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { controls = it == android.view.View.VISIBLE },
                    )
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        if (failed) {
            Text(
                stringResource(R.string.video_error),
                style = LumenText.body.copy(color = Color.White),
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        // Os botões somem junto com os controles, inclusive na janelinha do PiP.
        if (controls && activity?.isInPictureInPictureMode != true) {
            Row(Modifier.fillMaxWidth().safeDrawingPadding()) {
                IconAction(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    stringResource(R.string.action_back),
                    tint = Color.White,
                    onClick = onBack,
                )
                Spacer(Modifier.weight(1f))
                if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                    IconAction(
                        Icons.Rounded.PictureInPictureAlt,
                        stringResource(R.string.video_pip),
                        tint = Color.White,
                    ) {
                        activity?.enterPictureInPictureMode(
                            PictureInPictureParams.Builder().setAspectRatio(ratio).build()
                        )
                    }
                }
            }
        }
    }
}

/** O Android recusa (com exceção) proporções fora de 1:2,39 a 2,39:1. */
internal fun pipRatio(size: VideoSize): Rational? {
    if (size.width <= 0 || size.height <= 0) return null
    val ratio = size.width * size.pixelWidthHeightRatio / size.height
    return Rational((ratio.coerceIn(0.42f, 2.38f) * 1000).toInt(), 1000)
}
