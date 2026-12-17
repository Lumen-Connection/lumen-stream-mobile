package com.lumenconnection.stream.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadOutputTest {

    @get:Rule val dir = TemporaryFolder()

    private fun file(name: String, text: String = "x") = dir.newFile(name).apply { writeText(text) }

    @Test
    fun `junta cada midia com a capa, os metadados e as legendas dela`() {
        val files = listOf(
            file("Um.mp4"), file("Um.webp"), file("Um.pt-BR.srt"), file("Um.en.srt"),
            file("Um.info.json", """{"title":"Um!","channel":"Canal","duration":12.7,"thumbnail":"https://t"}"""),
            file("Um Dois.mp4"), file("Um Dois.jpg"),
        )
        val out = DownloadOutput.group(files).associateBy { it.media.name }
        assertEquals(2, out.size)
        val um = out.getValue("Um.mp4")
        assertEquals("Um.webp", um.thumbnail?.name)
        assertEquals(setOf("Um.pt-BR.srt", "Um.en.srt"), um.subtitles.map { it.name }.toSet())
        assertEquals("Um!", um.info.title)
        assertEquals("Canal", um.info.uploader)
        assertEquals(12L, um.info.durationSec)
        val dois = out.getValue("Um Dois.mp4")
        assertEquals("Um Dois.jpg", dois.thumbnail?.name)
        assertEquals(0, dois.subtitles.size)
    }

    @Test
    fun `metadados quebrados nao perdem o arquivo baixado`() {
        val out = DownloadOutput.group(listOf(file("a.m4a"), file("a.info.json", "{corrompido"))).single()
        assertNull(out.info.title)
    }

    @Test
    fun `nome de arquivo cabe no limite sem partir caractere`() {
        assertEquals("a_b_c", DownloadRunner.sanitizeFileName("a/b:c"))
        assertEquals("media", DownloadRunner.sanitizeFileName("   "))
        val long = DownloadRunner.sanitizeFileName("ã🎵".repeat(200))
        assert(long.toByteArray().size <= 180)
        assertEquals(long, String(long.toByteArray()))
    }
}
