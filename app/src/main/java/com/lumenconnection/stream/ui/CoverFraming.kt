package com.lumenconnection.stream.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lumenconnection.stream.R
import com.lumenconnection.stream.media.CoverFrame
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlin.math.roundToInt

/** O quadrado da capa: arrastar posiciona, a pinça ou o controle aproximam. */
@Composable
internal fun ColumnScope.CoverFramer(image: ImageBitmap, frame: CoverFrame, onChange: (CoverFrame) -> Unit) {
    val c = Lumen.colors
    val current by rememberUpdatedState(frame)
    val hint = stringResource(R.string.cover_frame_hint)
    // Sobra lugar para os botões mesmo com o celular deitado.
    val side = (LocalConfiguration.current.screenHeightDp - 300).coerceIn(150, 280)
    Text(hint, style = LumenText.small)
    Canvas(
        Modifier
            .size(side.dp)
            .align(Alignment.CenterHorizontally)
            .border(2.dp, c.accent)
            .clipToBounds()
            .semantics { contentDescription = hint }
            .pointerInput(image) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val zoomed = current.copy(zoom = current.zoom * zoom).clamped(image.width, image.height)
                    onChange(zoomed.panned(pan.x, pan.y, size.width.toFloat(), image.width, image.height))
                }
            },
    ) {
        val (left, top, crop) = frame.crop(image.width, image.height)
        drawImage(
            image,
            srcOffset = IntOffset(left, top),
            srcSize = IntSize(crop, crop),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        )
        // Terços, para alinhar o rosto ou o título do disco.
        val line = Color.White.copy(alpha = 0.3f)
        for (i in 1..2) {
            val at = size.width * i / 3f
            drawLine(line, Offset(at, 0f), Offset(at, size.height))
            drawLine(line, Offset(0f, at), Offset(size.width, at))
        }
    }
    Slider(
        value = frame.zoom,
        onValueChange = { onChange(frame.copy(zoom = it).clamped(image.width, image.height)) },
        valueRange = 1f..CoverFrame.MAX_ZOOM,
        modifier = Modifier.semantics { contentDescription = "Zoom" },
    )
    TextButton({ onChange(CoverFrame()) }, Modifier.align(Alignment.CenterHorizontally)) {
        Text(stringResource(R.string.cover_frame_center))
    }
}
