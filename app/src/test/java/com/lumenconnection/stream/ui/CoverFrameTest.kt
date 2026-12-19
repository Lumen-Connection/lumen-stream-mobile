package com.lumenconnection.stream.ui

import com.lumenconnection.stream.media.CoverFrame
import org.junit.Assert.assertEquals
import org.junit.Test

class CoverFrameTest {
    @Test
    fun `comeca no centro e nunca sai da imagem`() {
        assertEquals(Triple(300, 0, 600), CoverFrame().crop(1200, 600))
        // Arrastar a imagem para a direita mostra o que está à esquerda.
        val left = CoverFrame().panned(10_000f, 500f, 300f, 1200, 600)
        assertEquals(Triple(0, 0, 600), left.crop(1200, 600))
    }

    @Test
    fun `aproximar diminui o quadrado ate o limite`() {
        val near = CoverFrame(zoom = 9f, x = 1f, y = 1f).clamped(1200, 600)
        assertEquals(CoverFrame.MAX_ZOOM, near.zoom, 0f)
        assertEquals(Triple(1050, 450, 150), near.crop(1200, 600))
    }
}
