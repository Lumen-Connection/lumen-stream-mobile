package com.lumenconnection.stream.media

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.config.PairedServer
import com.lumenconnection.stream.config.ThemeMode
import com.lumenconnection.stream.library.Origin
import com.lumenconnection.stream.library.TrackEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
class BackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun open() = Graph.init(context)
    @After fun close() = Graph.close()

    @Test
    fun `backup traz de volta biblioteca, capas e ajustes`() = runBlocking {
        val song = File(context.filesDir, "a.mp3").apply { writeText("som") }
        val cover = File(context.filesDir, "covers").apply { mkdirs() }.resolve("c.jpg").apply { writeText("capa") }
        val dao = Graph.db.trackDao()
        val here = dao.insert(TrackEntity(title = "Aqui", filePath = song.path, coverPath = cover.path, playCount = 4))
        dao.insert(TrackEntity(title = "Sumida", filePath = "content://nada/1", liked = true))
        dao.insert(TrackEntity(title = "Do PC", filePath = "/nao/existe", remoteId = 9, origin = Origin.SYNC))
        val list = Graph.library.createPlaylist("Lista")
        Graph.library.addTrackToPlaylist(list, here)
        Graph.settings.setThemeMode(ThemeMode.LIGHT)
        Graph.settings.setRateLimitKbps(300)
        Graph.settings.setSubtitles(true)
        Graph.settings.savePairedServer(PairedServer("s", "PC", "1.2.3.4", 1, "segredo"))

        val bytes = ByteArrayOutputStream().also { Backup.write(context, it) }.toByteArray()
        assertTrue("o pareamento é uma senha: não sai do aparelho", "segredo" !in Graph.settings.export())
        val summary = Backup.peek(bytes.inputStream())
        assertEquals(listOf(3, 1), listOf(summary.tracks, summary.playlists))

        // Depois do backup tudo muda.
        dao.all().forEach { dao.deleteById(it.id) }
        cover.delete()
        Graph.settings.setThemeMode(ThemeMode.DARK)
        Graph.settings.setRateLimitKbps(0)
        Graph.settings.setSubtitles(false)

        Backup.restore(context) { bytes.inputStream() }
        Graph.init(context)
        val back = Graph.db.trackDao().all().associateBy { it.title }
        assertEquals(setOf("Aqui", "Sumida", "Do PC"), back.keys)
        assertEquals(4, back.getValue("Aqui").playCount)
        assertTrue(!back.getValue("Aqui").missing && back.getValue("Sumida").missing)
        assertTrue("a do computador baixa de novo na sincronização", back.getValue("Do PC").isRemoteOnly)
        assertEquals("capa", cover.readText())
        assertEquals(listOf(back.getValue("Aqui").id), Graph.db.playlistTrackDao().orderedTrackIds(list))
        assertEquals(ThemeMode.LIGHT, Graph.settings.appearance.first().mode)
        assertEquals(300, Graph.settings.rateLimitKbps.first())
        assertTrue(Graph.settings.subtitles.first())
        assertNotNull("o pareamento deste aparelho continua", Graph.settings.pairedServer.first())
        Graph.settings.clearPairedServer()
    }

    @Test
    fun `arquivo que nao e backup nao muda nada`() = runBlocking {
        val dao = Graph.db.trackDao()
        dao.insert(TrackEntity(title = "Fica", filePath = "/x"))
        val good = ByteArrayOutputStream().also { Backup.write(context, it) }.toByteArray()
        for (bad in listOf("nada".toByteArray(), good.copyOf(good.size / 3))) {
            try {
                Backup.restore(context) { bad.inputStream() }
                fail("devia recusar")
            } catch (_: java.io.IOException) {
            }
        }
        assertTrue("os dados continuam lá", dao.all().any { it.title == "Fica" })
        dao.all().forEach { dao.deleteById(it.id) }
    }

    @Test
    fun `ano vem de qualquer formato de data`() {
        assertEquals(listOf(2019, 2019, 2019, 0, 0, 0), listOf("2019", "2019-05-03", "20190503T000000.000Z", "19040101T000000.000Z", "", null).map(AudioTags::year))
    }
}
