package com.lumenconnection.stream.online

import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.TestGraph
import com.lumenconnection.stream.library.Credit
import com.lumenconnection.stream.library.TrackEntity
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** LRCLIB e MusicBrainz de mentira: o que se pede, o que se escolhe e o que se grava. */
@RunWith(RobolectricTestRunner::class)
class OnlineTest {

    @get:Rule val graph = TestGraph()
    private val server = MockWebServer()
    private val seen = mutableListOf<RecordedRequest>()
    private var answer: (RecordedRequest) -> MockResponse = { MockResponse(code = 404) }
    private lateinit var online: Online

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(seen) { seen += request }
                return answer(request)
            }
        }
        server.start()
        val base = server.url("").toString().trimEnd('/')
        online = Online(base, base)
    }

    @After fun tearDown() = server.close()

    private fun json(s: String) = MockResponse(body = s)

    @Test
    fun `letra exata, e so nome, artista e duracao saem daqui`() = runBlocking {
        answer = { json("""{"syncedLyrics":"[00:01.00]Oi","plainLyrics":"Oi"}""") }
        assertEquals("[00:01.00]Oi", online.lyrics("Maré alta (Official Video)", "Coral", 141_400))
        val url = seen.single().url
        assertEquals(setOf("track_name", "artist_name", "duration"), url.queryParameterNames)
        assertEquals("141", url.queryParameter("duration"))
        assertTrue(seen.single().headers["User-Agent"]!!.startsWith("Volumen/"))
    }

    @Test
    fun `sem a exata, escolhe a parecida com tempos`() = runBlocking {
        answer = {
            if (it.url.encodedPath == "/api/get") MockResponse(code = 404) else json(
                """[{"trackName":"Outra","artistName":"Coral","duration":141,"syncedLyrics":"x"},
                    {"trackName":"Maré alta","artistName":"Coral","duration":141,"plainLyrics":"sem tempos"},
                    {"trackName":"Mare Alta (Live)","artistName":"Coral do Farol","duration":143,"syncedLyrics":"[00:01]com"},
                    {"trackName":"Maré alta","artistName":"Coral","duration":300,"syncedLyrics":"longe"}]"""
            )
        }
        assertEquals("[00:01]com", online.lyrics("Maré alta", "Coral", 141_000))
    }

    @Test
    fun `servico ocupado nao vira letra inexistente`() {
        answer = { MockResponse.Builder().code(429).addHeader("Retry-After", "0").build() }
        val e = assertThrows(OnlineException::class.java) { runBlocking { online.lyrics("Maré", "Coral", 1000) } }
        assertTrue(e.busy)
        assertEquals(3, seen.size)
    }

    private val search = """{"recordings":[
        {"id":"vivo","score":100,"title":"Maré alta","length":141000,"disambiguation":"live","artist-credit":[{"name":"Coral"}],
          "releases":[{"title":"Show","status":"Official","release-group":{"primary-type":"Album","secondary-types":["Live"]}}]},
        {"id":"estudio","score":95,"title":"Maré alta","length":142000,"artist-credit":[{"name":"Coral"}],
          "releases":[{"title":"Mar","status":"Official","release-group":{"primary-type":"Album"}}]},
        {"id":"outro","score":100,"title":"Maré alta","length":141000,"artist-credit":[{"name":"Banda"}]}]}"""

    private val detail = """{"title":"Maré alta","first-release-date":"1999-03-01","artist-credit":[{"name":"Coral","joinphrase":" & "},{"name":"Nina"}],
        "genres":[{"name":"rock","count":1},{"name":"mpb","count":4}],
        "releases":[{"title":"Melhores","status":"Official","release-group":{"primary-type":"Album","secondary-types":["Compilation"],"first-release-date":"1990"}},
                    {"title":"Mar","status":"Official","release-group":{"primary-type":"Album","first-release-date":"1998-01-01"}}],
        "relations":[{"target-type":"artist","type":"instrument","attributes":["guitar"],"artist":{"name":"Ana"}},
                     {"target-type":"work","type":"performance","work":{"relations":[{"type":"composer","artist":{"name":"Rui"}},{"type":"publishing","artist":{"name":"X"}}]}}]}"""

    @Test
    fun `dados do disco de estudio, com creditos, e o desfazer devolve tudo`() = runBlocking {
        answer = { json(if (it.url.encodedPath.endsWith("/recording")) search else detail) }
        val found = online.song("Maré alta", "Coral", 141_000)!!
        assertTrue(seen.last().url.encodedPath.endsWith("/estudio"))
        assertEquals(listOf("Mar", "Mpb", "Coral & Nina"), listOf(found.album, found.genre, found.artist))
        assertEquals(1998, found.year)
        assertTrue(found.sure)
        assertEquals(listOf(Credit("guitar", "Ana"), Credit("composer", "Rui")), found.credits)

        val dao = Graph.db.trackDao()
        val id = dao.insert(TrackEntity(title = "Maré alta", artist = "Coral", genre = "Samba", filePath = "content://1"))
        val (n, undo) = Finder.apply(listOf(Finder.Suggestion(dao.byId(id)!!, found)), replace = false)
        assertEquals(1, n)
        val after = dao.byId(id)!!
        assertEquals("o que já havia fica", listOf("Coral", "Mar", "Samba"), listOf(after.artist, after.album, after.genre))
        assertEquals(2, Graph.db.knowledgeDao().credits(id)!!.list().size)
        undo()
        assertEquals("", dao.byId(id)!!.album)
        assertNull(Graph.db.knowledgeDao().credits(id))
    }

    @Test
    fun `gravacao de outra duracao pede conferencia`() = runBlocking {
        answer = { json(if (it.url.encodedPath.endsWith("/recording")) search else detail) }
        assertFalse(online.song("Maré alta", "Coral", 230_000)!!.sure)
    }
}
