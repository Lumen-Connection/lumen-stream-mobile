package com.lumenconnection.stream.library

import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.TestGraph
import com.lumenconnection.stream.db.MediaItem
import com.lumenconnection.stream.util.TrackNaming
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A ponte entre o que se baixa e a biblioteca de músicas. */
@RunWith(RobolectricTestRunner::class)
class DownloadsToLibraryTest {

    @get:Rule val graph = TestGraph()

    private val name = TrackNaming.Name("Artista", "Canção #1")

    @Test
    fun `download de audio entra na biblioteca e na playlist pedida`() = runTest {
        val playlist = Graph.library.createPlaylist("Importada")
        val id = Graph.library.addDownloaded(name, "content://a/1", 5000, "", playlist)
        val track = Graph.db.trackDao().byId(id)!!
        assertEquals("Canção #1", track.title)
        assertEquals(Origin.DOWNLOAD, track.origin)
        assertEquals(listOf(id), Graph.db.playlistTrackDao().orderedTrackIds(playlist))
    }

    @Test
    fun `baixar de novo nao duplica`() = runTest {
        val playlist = Graph.library.createPlaylist("Importada")
        repeat(2) { Graph.library.addDownloaded(name, "content://a/1", 5000, "", playlist) }
        assertEquals(1, Graph.db.trackDao().observeCount().first())
        assertEquals(1, Graph.db.playlistTrackDao().orderedTrackIds(playlist).size)
    }

    @Test
    fun `playlist apagada durante o download nao impede a faixa de entrar`() = runTest {
        Graph.library.addDownloaded(name, "content://a/1", 5000, "", playlistId = 99)
        assertEquals(1, Graph.db.trackDao().observeCount().first())
    }

    @Test
    fun `historico antigo vira musica com favorito e data`() = runTest {
        Graph.library.importHistory(
            listOf(
                MediaItem(
                    title = "Banda - Som (Official Video)", uploader = "Canal", sourceUrl = "u",
                    contentUri = "content://a/9", kind = "audio", durationSec = 61, favorite = true, createdAt = 123,
                )
            )
        )
        val track = Graph.db.trackDao().observeLiked().first().single()
        assertEquals("Banda" to "Som", track.artist to track.title)
        assertEquals(61_000L, track.durationMs)
        assertEquals(123L, track.addedAt)
    }

    @Test
    fun `nome repetido de playlist ganha numero`() = runTest {
        Graph.library.createPlaylist("Rock")
        assertEquals("Rock (2)", Graph.library.freeName("Rock"))
        Graph.library.createPlaylist("Rock (2)")
        assertEquals("Rock (3)", Graph.library.freeName("Rock"))
        assertEquals("Pop", Graph.library.freeName("Pop"))
    }

    @Test
    fun `mosaico segue a ordem da playlist`() = runTest {
        val playlist = Graph.library.createPlaylist("Mosaico")
        val ids = (1..3).map { Graph.library.addDownloaded(name, "content://a/$it", 0, "capa$it", playlist) }
        Graph.library.moveTrack(playlist, ids[2], 0)
        val tiles = Graph.db.playlistDao().observeCoverTiles().first()
        assertEquals(listOf("capa3", "capa1", "capa2"), tiles.map { it.coverPath })
        assertTrue(tiles.all { it.playlistId == playlist })
    }
}
