package com.lumenconnection.stream.ui

import com.lumenconnection.stream.library.TrackEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSheetTest {

    @Test
    fun `segue o dedo e nunca passa das pontas`() = runBlocking {
        val sheet = PlayerSheet(open = false).apply { height = 1000f }
        sheet.drag(-250f)
        assertEquals(0.25f, sheet.at.value, 0.001f)
        sheet.drag(-5000f)
        assertEquals(1f, sheet.at.value, 0f)
        sheet.drag(5000f)
        assertEquals(0f, sheet.at.value, 0f)
    }

    @Test
    fun `solto devagar vai para o lado mais perto, puxado rapido segue o sentido`() = runBlocking {
        val sheet = PlayerSheet(open = false).apply { height = 1000f }
        sheet.drag(-300f)
        assertFalse(sheet.opens(0f))
        assertTrue("puxão para cima", sheet.opens(-2000f))
        sheet.drag(-400f)
        assertTrue(sheet.opens(0f))
        assertFalse("puxão para baixo", sheet.opens(2000f))
    }

    @Test
    fun `etiquetas so dizem o que vale para a maioria`() {
        fun song(genre: String, year: Int) = TrackEntity(title = "x", genre = genre, year = year)
        assertEquals(listOf("Rock", "2001"), commonTags(listOf(song("Rock", 2001), song("rock", 2001), song("Pop", 2001))))
        assertEquals(emptyList<String>(), commonTags(listOf(song("Rock", 2001), song("Pop", 1999))))
        assertEquals(emptyList<String>(), commonTags(listOf(song("", 0))))
        assertEquals(emptyList<String>(), commonTags(emptyList()))
    }
}
