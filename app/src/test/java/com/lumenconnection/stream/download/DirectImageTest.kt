package com.lumenconnection.stream.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DirectImageTest {

    @Test
    fun `reconhece link direto pelo nome`() {
        assertTrue(DirectImage.looksLike("https://x.com/a/gato.GIF?x=1"))
        assertFalse(DirectImage.looksLike("https://giphy.com/gifs/cat-JIX9t2j0ZTN9S"))
        assertFalse(DirectImage.looksLike("https://x.com/video.mp4"))
        assertFalse(DirectImage.looksLike("ytsearch1:algo.gif"))
        assertEquals("Meu gato é", DirectImage.title("https://x.com/a/Meu%20gato%20%C3%A9.gif?x=1"))
        assertEquals("imagem", DirectImage.title("https://x.com/.gif"))
    }

    @Test
    fun `acha o original por tras da pagina do Giphy`() {
        val gif = "https://i.giphy.com/JIX9t2j0ZTN9S.gif"
        assertEquals(gif, DirectImage.giphyOriginal("https://giphy.com/gifs/cat-kitten-JIX9t2j0ZTN9S?x=1"))
        assertEquals(gif, DirectImage.giphyOriginal("https://giphy.com/gifs/JIX9t2j0ZTN9S"))
        assertNull(DirectImage.giphyOriginal("https://giphy.com/search/cat"))
        assertNull(DirectImage.giphyOriginal("https://tenor.com/view/cat-gif-18110512"))
    }

    @Test
    fun `confere o tipo pelo conteudo`() {
        fun sniff(s: String) = DirectImage.sniff(s.toByteArray(Charsets.ISO_8859_1))
        assertEquals("gif", sniff("GIF89a....."))
        assertEquals("webp", sniff("RIFF\u0000\u0000\u0000\u0000WEBPVP8 "))
        assertEquals("avif", sniff("\u0000\u0000\u0000\u0020ftypavif"))
        assertEquals("jpg", sniff("\u00FF\u00D8\u00FF\u00E0"))
        assertEquals("svg", sniff("<?xml version=\"1.0\"?><svg xmlns"))
        assertNull(sniff("<!doctype html><html><svg>"))
        assertNull(sniff(""))
    }
}
