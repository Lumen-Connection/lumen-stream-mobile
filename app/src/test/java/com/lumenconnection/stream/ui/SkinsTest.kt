package com.lumenconnection.stream.ui

import com.lumenconnection.stream.ui.theme.DEFAULT_DARK
import com.lumenconnection.stream.ui.theme.Palettes
import com.lumenconnection.stream.ui.theme.Skin
import com.lumenconnection.stream.ui.theme.dimFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkinsTest {
    @Test
    fun `cada cenario pertence a um tema escuro do catalogo`() {
        for (skin in Skin.entries) {
            assertTrue(skin.id, Palettes.any { it.id == skin.id && it.isDark })
            assertEquals(skin, Skin.of(skin.id))
        }
        assertNull(Skin.of(DEFAULT_DARK))
    }

    @Test
    fun `imagem escura leva menos cobertura que imagem clara`() {
        assertEquals(0.4f, dimFor(0.04f), 0.001f)
        assertEquals(0.76f, dimFor(0.9f), 0.001f)
    }
}
