package com.lumenconnection.stream.ui

import android.content.Context
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.PlaylistEntity
import com.lumenconnection.stream.library.PlaylistTile
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.media.CoverStore
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.screens.PlayAllRow
import com.lumenconnection.stream.ui.theme.LocalScene
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.theme.colorFromHex

/** Lado mínimo da imagem para ir de borda a borda. Abaixo disso aparece como cartão. */
const val SHARP = 480

/** Do alto da página até a base da capa. */
private val BAND = 300.dp

/** Quanto o nome sobe por cima da parte já apagada da capa. */
private val OVERLAP = 64.dp
private val BAR = 56.dp

/** A capa de uma página: de onde vem a cor, e como desenhá-la. */
class PageArt(
    val path: String,
    val color: String,
    /** Mosaico de quatro capas: cada uma ocupa só metade da largura. */
    val mosaic: Boolean = false,
    val round: Boolean = false,
    val draw: @Composable (Modifier, Dp) -> Unit,
)

fun trackArt(track: TrackEntity?) = PageArt(track?.coverPath.orEmpty(), track?.coverColor1.orEmpty()) { m, r ->
    if (track != null) TrackCover(track, m, r)
}

fun playlistArt(playlist: PlaylistEntity, tiles: List<PlaylistTile>): PageArt {
    val own = playlist.coverImagePath
    return PageArt(
        own.ifBlank { tiles.firstOrNull()?.coverPath.orEmpty() },
        playlist.coverColor1,
        mosaic = own.isBlank() && tiles.size >= 4,
    ) { m, r -> PlaylistCover(playlist, tiles, m, r) }
}

/** A cor da página aberta, para o app inteiro acompanhar. */
@Stable
class PageTone {
    private var owner: Any? = null
    var tone by mutableStateOf<Color?>(null)
        private set

    fun set(who: Any, color: Color?) { owner = who; tone = color }

    /** Só quem pôs tira: na troca de telas a nova chega antes de a velha sair. */
    fun clear(who: Any) { if (owner === who) { owner = null; tone = null } }
}

val LocalPageTone = staticCompositionLocalOf { PageTone() }

/** Cor viva da capa. Capa sem cor (preto e branco) devolve nulo e o tema fica como está. */
@Composable
fun rememberTone(path: String, color: String): Color? {
    val tone by produceState<Color?>(null, path, color) {
        value = if (path.isBlank()) colorFromHex(color) else CoverStore.accentOf(path)
    }
    return tone
}

/** Se a imagem aguenta a largura da tela. Falso até o arquivo ser lido. */
@Composable
fun rememberSharp(path: String, least: Int = SHARP): Boolean {
    val sharp by produceState(false, path, least) { value = CoverStore.sideOf(path) >= least }
    return sharp
}

/** A capa desfocada. Reduzida a poucos pixels, o próprio aumento borra em qualquer Android. */
@Composable
fun BlurredArt(path: String, modifier: Modifier) {
    val context: Context = LocalContext.current
    val request = remember(path) {
        ImageRequest.Builder(context).data(path).size(24).precision(Precision.EXACT).build()
    }
    AsyncImage(request, null, contentScale = ContentScale.Crop, modifier = modifier.blur(24.dp))
}

/** Apaga o desenho aos poucos conforme [mask]: preto fica, transparente some. */
fun Modifier.dissolve(vararg mask: Brush): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        mask.forEach { drawRect(it, blendMode = BlendMode.DstIn) }
    }

/** Gênero da maioria e ano, se for um só: só o que a biblioteca sabe. */
fun commonTags(tracks: List<TrackEntity>): List<String> = buildList {
    // Rótulo comprido é lista de gêneros ou lixo da etiqueta.
    tracks.map { it.genre.trim() }.filter { it.isNotEmpty() && it.length <= 24 }
        .groupBy { it.lowercase() }.values.maxByOrNull { it.size }
        ?.takeIf { it.size * 2 > tracks.size }?.let { add(it.first()) }
    tracks.firstOrNull()?.year?.takeIf { y -> y > 0 && tracks.all { it.year == y } }?.let { add("$it") }
}

@Composable
private fun Tags(labels: List<String>) {
    if (labels.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEach {
            Text(
                it,
                style = LumenText.label.copy(color = Lumen.colors.text),
                modifier = Modifier
                    .clip(RoundedCornerShape(Lumen.dimens.radiusSm))
                    .background(Lumen.colors.hover)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * Página de playlist, artista ou lista: a capa no alto se dissolve no fundo, as
 * cores saem dela e o cabeçalho encolhe quando a lista rola.
 */
@Composable
fun CoverPage(
    title: String,
    art: PageArt,
    tracks: List<TrackEntity>,
    onBack: () -> Unit,
    selection: Selection,
    actions: @Composable RowScope.() -> Unit = {},
    detail: String? = null,
    trailing: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val tone = rememberTone(art.path, art.color)
    val page = LocalPageTone.current
    val me = remember { Any() }
    val bathe = Lumen.appearance.coverPages
    DisposableEffect(tone, bathe) {
        page.set(me, tone.takeIf { bathe })
        onDispose { }
    }
    DisposableEffect(Unit) { onDispose { page.clear(me) } }

    val sharp = rememberSharp(art.path, if (art.mosaic) SHARP / 2 else SHARP) && !art.round && !Lumen.appearance.highContrast
    val list = rememberLazyListState()
    val tags = remember(tracks) { commonTags(tracks) }
    val margin = Lumen.dimens.margin
    val density = LocalDensity.current
    val passed = with(density) { (BAND - BAR).toPx() }
    val small by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > passed } }

    Column(Modifier.fillMaxSize()) {
        if (selection.active) SelectionBar(selection, tracks)
        BoxWithConstraints(Modifier.weight(1f)) {
            val wide = maxWidth >= 600.dp
            // Com a barra de seleção acima, a capa não pode subir por trás dela.
            val under = if (selection.active) 0.dp else with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
            Backdrop(art, sharp, wide, under) {
                if (list.firstVisibleItemIndex > 0) Float.MAX_VALUE else list.firstVisibleItemScrollOffset.toFloat()
            }
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 16.dp)) {
                item(key = "capa") {
                    Column {
                        SubpageHeader("", onBack, Lumen.colors.text, actions)
                        Box(
                            Modifier.fillMaxWidth().height(BAND - BAR - OVERLAP).padding(horizontal = margin),
                            contentAlignment = if (wide) Alignment.CenterStart else Alignment.Center,
                        ) {
                            if (!sharp) art.draw(Modifier.size(168.dp), if (art.round) 84.dp else Lumen.dimens.radiusLg)
                        }
                        Column(Modifier.padding(horizontal = margin), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                title,
                                style = LumenText.display,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { heading() },
                            )
                            Tags(tags)
                        }
                        if (tracks.isNotEmpty() && !selection.active) {
                            Box(Modifier.padding(start = 8.dp, end = margin, top = 8.dp)) { PlayAllRow(tracks, title, detail, trailing) }
                        }
                    }
                }
                content()
            }
            val fade = tween<Float>(if (Lumen.motion) 140 else 0)
            androidx.compose.animation.AnimatedVisibility(small && !selection.active, enter = fadeIn(fade), exit = fadeOut(fade)) {
                Pinned(title, art, tracks, onBack)
            }
        }
    }
}

/** A capa atrás do cabeçalho; sobe com a lista. */
@Composable
private fun Backdrop(art: PageArt, sharp: Boolean, wide: Boolean, under: Dp, scrolled: () -> Float) {
    if (Lumen.appearance.highContrast) return
    val c = Lumen.colors
    val height = BAND + under
    val px = with(LocalDensity.current) { height.toPx() }
    val top = with(LocalDensity.current) { under.toPx() }
    Box(
        Modifier.fillMaxWidth().height(height).graphicsLayer {
            translationY = -top - scrolled().coerceAtMost(px)
            alpha = (1f - scrolled() / px).coerceIn(0f, 1f)
        },
    ) {
        // Nos temas com cenário, o fundo é o deles.
        if (art.path.isNotBlank() && LocalScene.current == null) {
            BlurredArt(art.path, Modifier.fillMaxSize().dissolve(Brush.verticalGradient(0.35f to Color.Black.copy(alpha = 0.5f), 1f to Color.Transparent)))
        }
        if (!sharp) return@Box
        val down = Brush.verticalGradient(0.42f to Color.Black, 0.78f to Color.Black.copy(alpha = 0.18f), 1f to Color.Transparent)
        if (wide) {
            val across = Brush.horizontalGradient(0f to Color.Transparent, 0.6f to Color.Black)
            art.draw(Modifier.align(Alignment.TopEnd).size(height).dissolve(down, across), 0.dp)
        } else {
            // Quadrada e centrada: a faixa mostra o meio da capa, sem distorcer.
            Box(Modifier.fillMaxSize().dissolve(down), contentAlignment = Alignment.TopCenter) {
                art.draw(Modifier.fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = false), 0.dp)
            }
        }
        // Voltar e opções precisam ser vistos sobre qualquer capa.
        Box(
            Modifier.fillMaxWidth().height(under + 112.dp)
                .background(Brush.verticalGradient(0f to c.bg.copy(alpha = 0.72f), 0.5f to c.bg.copy(alpha = 0.6f), 1f to Color.Transparent)),
        )
    }
}

@Composable
private fun Pinned(title: String, art: PageArt, tracks: List<TrackEntity>, onBack: () -> Unit) {
    val c = Lumen.colors
    val playable = remember(tracks) { tracks.filterNot { it.isRemoteOnly } }
    Row(
        Modifier.fillMaxWidth().height(BAR).background(c.bar).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconAction(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back), tint = c.text, onClick = onBack)
        art.draw(Modifier.size(36.dp), if (art.round) 18.dp else Lumen.dimens.radiusSm)
        Text(title, style = LumenText.section, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (playable.isNotEmpty()) {
            IconAction(Icons.Rounded.PlayArrow, stringResource(R.string.action_play), tint = c.accentText, iconSize = 30.dp) {
                PlayerController.playAll(playable, title, shuffled = false)
            }
        }
    }
}
