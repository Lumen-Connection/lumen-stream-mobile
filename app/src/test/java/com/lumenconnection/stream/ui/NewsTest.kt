package com.lumenconnection.stream.ui

import com.lumenconnection.stream.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NewsTest {

    @Test
    fun `toda versao tem novidades e o texto do release confere`() {
        val release = News.releases.first()
        assertEquals("escreva as novidades desta versão em News.kt", BuildConfig.VERSION_NAME, release.version)
        // Uma correção (x.y.1) pode ter um destaque só.
        val least = if (release.version.endsWith(".0")) 3 else 1
        assertTrue(release.main.size in least..5)
        val text = News.markdown(release)
        val file = File("../docs/novidades/v${release.version}.md")
        if (System.getenv("ESCREVER_NOVIDADES") != null) file.apply { parentFile?.mkdirs() }.writeText(text)
        assertEquals("rode com ESCREVER_NOVIDADES=1 para refazer o arquivo", text, file.takeIf { it.exists() }?.readText()?.replace("\r\n", "\n"))
    }

    @Test
    fun `so aparece para quem atualizou`() {
        fun shown(seen: String, now: String, fresh: Boolean = false) = News.toShow(seen, now, fresh).map { it.version }
        assertEquals(listOf("2.6.0"), shown("", "2.6.0"))
        assertEquals("instalação nova", emptyList<String>(), shown("", "2.6.0", fresh = true))
        assertEquals("já viu", emptyList<String>(), shown("2.6.0", "2.6.0"))
        assertEquals("só a correção", listOf("2.6.1"), shown("2.6.0", "2.6.1"))
        assertEquals("pulou versões", listOf("2.7.3", "2.7.2", "2.7.1", "2.7.0", "2.6.1", "2.6.0"), shown("2.4.0", "2.10.0"))
        assertEquals("voltou para uma antiga", emptyList<String>(), shown("2.6.0", "2.4.0"))
    }
}
