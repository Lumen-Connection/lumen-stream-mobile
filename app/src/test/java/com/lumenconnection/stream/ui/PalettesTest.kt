package com.lumenconnection.stream.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.lumenconnection.stream.ui.theme.Accents
import com.lumenconnection.stream.ui.theme.DEFAULT_DARK
import com.lumenconnection.stream.ui.theme.DEFAULT_LIGHT
import com.lumenconnection.stream.ui.theme.Palettes
import com.lumenconnection.stream.ui.theme.bathed
import com.lumenconnection.stream.ui.theme.colorFromHex
import com.lumenconnection.stream.ui.theme.contrast
import com.lumenconnection.stream.ui.theme.lumenColors
import com.lumenconnection.stream.ui.theme.paletteOrDefault
import com.lumenconnection.stream.ui.theme.toHex
import com.lumenconnection.stream.ui.theme.vibrant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PalettesTest {

    @Test
    fun `sao os 54 temas do desktop, sem id repetido`() {
        assertEquals(54, Palettes.size)
        assertEquals(54, Palettes.map { it.id }.toSet().size)
        assertEquals(19, Accents.size)
    }

    @Test
    fun `texto legivel em todo tema com todo destaque`() {
        val custom = listOf(Color.Black, Color.White, Color.Yellow, Color.Blue)
        for (palette in Palettes) for (accent in listOf(null) + Accents.map { it.color } + custom) {
            for (high in listOf(false, true)) {
                val c = lumenColors(palette, accent, high)
                val where = "${palette.id} ${accent?.toHex()} alto=$high"
                for (ground in listOf(c.bg, c.card, c.bar, c.hover)) {
                    assertTrue("texto $where", contrast(c.text, ground) >= 7f)
                    assertTrue("suave $where", contrast(c.muted, ground) >= 4.5f)
                    assertTrue("destaque $where", contrast(c.accentText, ground) >= 4.5f)
                    assertTrue("perigo $where", contrast(c.danger, ground) >= 4.5f)
                }
                // Rótulo de botão é negrito: vale o mínimo de texto grande.
                assertTrue("botao $where", contrast(c.onAccent, c.accent) >= 3f)
                // O item selecionado escreve com o destaque sobre o destaque suave.
                assertTrue("selecionado $where", contrast(c.accentText, c.accentSoft) >= 4.5f)
            }
        }
    }

    @Test
    fun `texto legivel com o tema banhado em qualquer capa`() {
        for (palette in Palettes) for (hue in 0 until 360 step 15) for (s in listOf(0.5f, 0.85f)) for (v in listOf(0.7f, 0.95f)) {
            val bathed = palette.bathed(Color.hsv(hue.toFloat(), s, v))
            assertEquals("${palette.id} trocou de claro para escuro", palette.isDark, bathed.isDark)
            val c = lumenColors(bathed)
            for (ground in listOf(c.bg, c.card, c.bar, c.hover)) {
                assertTrue("texto ${palette.id} $hue", contrast(c.text, ground) >= 4.5f)
                assertTrue("suave ${palette.id} $hue", contrast(c.muted, ground) >= 4.5f)
                assertTrue("destaque ${palette.id} $hue", contrast(c.accentText, ground) >= 4.5f)
            }
            assertTrue("botao ${palette.id} $hue", contrast(c.onAccent, c.accent) >= 3f)
        }
    }

    @Test
    fun `id desconhecido ou do modo errado cai no padrao`() {
        assertEquals(DEFAULT_DARK, paletteOrDefault("sumiu", dark = true).id)
        assertEquals(DEFAULT_LIGHT, paletteOrDefault("dracula", dark = false).id)
        assertEquals("dracula", paletteOrDefault("dracula", dark = true).id)
    }

    @Test
    fun `hex vai e volta e recusa lixo`() {
        assertEquals("#3b82f6", colorFromHex("#3b82f6")?.toHex())
        listOf(null, "", "azul", "#12", "#gggggg").forEach { assertNull(it, colorFromHex(it)) }
    }

    @Test
    fun `cor da capa ignora o cinza e o preto`() {
        val gray = Color(0xFF777777).toArgb()
        val red = Color(0xFFD02030).toArgb()
        val got = vibrant(IntArray(100) { if (it < 70) gray else red })!!
        assertTrue(got.red > got.green && got.red > got.blue)
        assertNull(vibrant(IntArray(100) { gray }))
        assertNull(vibrant(IntArray(0)))
    }
}
