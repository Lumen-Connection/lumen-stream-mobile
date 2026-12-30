package com.lumenconnection.stream.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * O caminho entre o mini player e a tela cheia: 0 é a barra, 1 é a tela. O dedo
 * leva direto; solto, termina sozinho para o lado mais perto.
 */
@Stable
class PlayerSheet(open: Boolean) {
    val at = Animatable(if (open) 1f else 0f)

    /** Onde a barra e a capa dela estão, para a tela nascer dali. */
    var bar by mutableStateOf(Rect.Zero)
    var cover by mutableStateOf(Rect.Zero)
    var height by mutableFloatStateOf(1f)

    suspend fun settle(open: Boolean, motion: Boolean) {
        val to = if (open) 1f else 0f
        if (motion) at.animateTo(to, tween(320, easing = FastOutSlowInEasing)) else at.snapTo(to)
    }

    suspend fun drag(dy: Float) = at.snapTo((at.value - dy / height).coerceIn(0f, 1f))

    /** Um puxão rápido decide pelo sentido; devagar, pelo lugar. */
    fun opens(velocity: Float) = if (abs(velocity) > FLING) velocity < 0 else at.value > 0.5f

    private companion object {
        const val FLING = 900f
    }
}

@Composable
fun Modifier.dragsPlayer(sheet: PlayerSheet, onSettle: (Boolean) -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val state = rememberDraggableState { dy -> scope.launch { sheet.drag(dy) } }
    return draggable(state, Orientation.Vertical, onDragStopped = { onSettle(sheet.opens(it)) })
}

fun LayoutCoordinates.place() = Rect(positionInRoot(), size.toSize())

/** Suave nas pontas, de 0 a 1 entre [a] e [b]. */
fun smooth(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** A tela crescendo a partir da barra. */
class SheetShape(private val from: Rect, private val radius: Float, private val t: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val whole = Rect(0f, 0f, size.width, size.height)
        val now = if (from.isEmpty) whole else lerp(from, whole, t)
        return Outline.Rounded(RoundRect(now, CornerRadius(radius * (1f - t))))
    }
}
