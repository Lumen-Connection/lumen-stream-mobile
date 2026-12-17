package com.lumenconnection.stream.extractor

import com.lumenconnection.stream.importer.PlaylistImporter
import com.lumenconnection.stream.importer.YouTubeSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpPlaylistTest {

    @Test
    fun `le a lista e pula os videos que nao existem mais`() {
        val list = YtDlpEngine.parsePlaylist(
            """{"title":"Minha lista","entries":[
                {"id":"a1","title":"Um","url":"https://www.youtube.com/watch?v=a1"},
                {"id":"b2","title":"[Deleted video]"},{"id":"c3","title":"Três"},null,{"id":"d4"}]}"""
        )
        assertEquals("Minha lista", list.title)
        assertEquals(listOf("Um", "Três"), list.entries.map { it.title })
        assertEquals("https://www.youtube.com/watch?v=c3", list.entries[1].url)
    }

    @Test
    fun `reconhece playlists e nao confunde radio nem faixa solta`() {
        listOf(
            "https://www.youtube.com/playlist?list=PL123",
            "https://www.youtube.com/watch?v=a&list=PL123",
            "https://music.youtube.com/playlist?list=OLAK5uy_x",
            "https://open.spotify.com/playlist/37i9",
            "https://open.spotify.com/intl-pt/album/1A2b",
        ).forEach { assertTrue(it, PlaylistImporter.isSupported(it)) }
        listOf(
            "https://www.youtube.com/watch?v=a&list=RDa&start_radio=1",
            "https://www.youtube.com/watch?v=a",
            "https://open.spotify.com/track/1A2b",
            "https://vimeo.com/1?list=PL123",
        ).forEach { assertFalse(it, PlaylistImporter.isSupported(it)) }
    }

    @Test
    fun `busca prefere a gravacao original ao cover que vem primeiro`() {
        val hits = listOf(
            YouTubeSearch.Hit("cover", "Som (cover)", "Fulano toca", 200),
            YouTubeSearch.Hit("certo", "Banda - Som", "Banda - Topic", 200),
        )
        assertEquals("certo", YouTubeSearch.pick("Banda", "Som", hits)?.url)
        assertEquals(null, YouTubeSearch.pick("Banda", "Som", emptyList()))
    }
}
