package com.lumenconnection.stream.sync

import android.graphics.Bitmap
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.TestGraph
import com.lumenconnection.stream.config.PairedServer
import com.lumenconnection.stream.util.TrackNaming
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.put
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/** O protocolo inteiro contra um computador de mentira que fala HTTP de verdade. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SyncEngineTest {

    @get:Rule val graph = TestGraph()
    private val server = MockWebServer()
    private val audio = ByteArray(5000) { it.toByte() }
    private val seen = mutableListOf<RecordedRequest>()
    private var library = snapshot()
    private var libraryCode = 200
    private var fileMtime = "1"
    /** Nulo: um computador anterior à 2.7. */
    private var extras: String? = null
    private var player: MockResponse = MockResponse(code = 404)

    private fun snapshot(mtime: Long = 1, tracks: String? = null) = """{"serverId":"pc","proto":1,"generatedAt":1,
        "playlists":[{"id":10,"name":"Rock","hasCoverImage":true,"sortMode":"title"}],
        "tracks":${tracks ?: """[{"id":1,"title":"Faixa #1","artist":"Banda","liked":true,"likedAt":5,"playCount":3,
            "fileSize":5000,"fileMtime":$mtime},{"id":2,"title":"Sumida","missing":true}]"""},
        "playlistTracks":[{"playlistId":10,"trackId":1,"position":1024},{"playlistId":10,"trackId":2,"position":2048}],
        "playbackState":{"currentTrackId":1,"positionMs":42000,"contextName":"Rock"}}"""

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(seen) { seen += request }
                val path = request.url.encodedPath
                return when {
                    path == "/v1/ping" -> MockResponse(body = """{"serverId":"pc","proto":1}""")
                    path == "/v1/library" -> MockResponse(code = libraryCode, body = library)
                    path == "/v1/extras" && extras != null -> MockResponse(body = extras!!)
                    path == "/v1/player" -> player
                    path == "/v1/push" -> MockResponse(body = """{"createdPlaylists":[],"skipped":[]}""")
                    path == "/v1/tracks/1/file" ->
                        MockResponse.Builder().addHeader("X-Lumen-Mtime", fileMtime).body(Buffer().write(audio)).build()
                    path == "/v1/playlists/10/cover" ->
                        MockResponse.Builder().body(Buffer().write(png())).build()
                    else -> MockResponse(code = 404)
                }
            }
        }
        server.start()
        runBlocking {
            Graph.settings.savePairedServer(PairedServer("pc", "PC", server.hostName, server.port, "segredo"))
            Graph.settings.setSyncAllPlaylists(true)
            Graph.settings.saveDesktopPlayback(null)
        }
    }

    @After fun tearDown() = server.close()

    private fun png(): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private fun sync() = runBlocking { assertTrue(SyncEngine.syncNow(graph.context)) }

    private fun paths() = seen.map { it.url.encodedPath }

    @Test
    fun `biblioteca, capa e audio chegam inteiros`() = runBlocking {
        sync()
        assertTrue(SyncEngine.state.value is SyncEngine.State.Done)
        assertTrue(seen.all { it.headers["X-Lumen-Token"] == "segredo" })

        val track = Graph.db.trackDao().byRemoteId(1)!!
        val file = File(track.filePath!!)
        assertTrue(file.readBytes().contentEquals(audio))
        // O "#" do nome não pode cortar o endereço na hora de tocar.
        assertTrue(track.mediaUri()!!.path!!.endsWith("Banda - Faixa #1 [1].audio"))
        assertTrue(track.liked)

        val playlist = Graph.db.playlistDao().byRemoteId(10)!!
        assertTrue(File(playlist.coverImagePath).length() > 0)
        assertEquals(2, Graph.db.playlistTrackDao().orderedTrackIds(playlist.id).size)
        assertEquals(42_000L, Graph.settings.desktopPlayback.first()!!.positionMs)

        // Uma segunda vez não baixa nada de novo.
        seen.clear()
        sync()
        assertFalse(paths().any { it.endsWith("/file") || it.endsWith("/cover") })
    }

    @Test
    fun `som, letra, creditos, historico e pasta vem do computador`() = runBlocking {
        library = snapshot().replace("\"name\":\"Rock\"", "\"name\":\"Rock\",\"folder\":\"Festa\"")
        extras = """{"rev":"r1","facts":[{"trackId":1,"album":"Disco","genre":"Rock","year":1999,"bpm":120,"key":"8A","energy":70,"measured":true,
            "codec":"FLAC","kbps":900,"futuro":1},{"trackId":2,"bpm":0}],"lyrics":[{"trackId":1,"body":"[00:01]Oi","translation":"Hi"}],
            "credits":[{"trackId":1,"list":[{"role":"composer","name":"Rui"}]}],
            "plays":[{"id":5,"trackId":1,"title":"Faixa #1","artist":"Banda","album":"","at":7,"ms":9000,"plays":1}]}"""
        sync()
        val dao = Graph.db.knowledgeDao()
        val track = Graph.db.trackDao().byRemoteId(1)!!
        assertEquals(listOf("Disco", "Rock", 1999), listOf(track.album, track.genre, track.year))
        assertEquals(120, dao.facts().first { it.trackId == track.id }.bpm)
        assertEquals("[00:01]Oi" to "Hi", dao.lyrics(track.id)!!.let { it.body to it.translation })
        assertEquals("Rui", dao.credits(track.id)!!.list().single().name)
        assertEquals(track.id, dao.playsSince(0).single().trackId)
        val list = Graph.db.playlistDao().byRemoteId(10)!!
        assertEquals("Festa", list.folder)

        // O que a pessoa mudou aqui fica; o resto segue o computador.
        Graph.library.setTranslation(track.id, "Olá")
        Graph.db.playlistDao().setFolder(list.id, "Minha")
        Graph.library.edit(mapOf(track.id to com.lumenconnection.stream.library.LibraryRepository.Change(genre = "Samba")))
        extras = extras!!.replace("r1", "r2").replace("\"Disco\"", "\"Disco 2\"").replace("\"Rock\"", "\"Pop\"")
        seen.clear()
        sync()
        assertEquals("r1", seen.single { it.url.encodedPath == "/v1/extras" }.headers["X-Lumen-Rev"])
        val after = Graph.db.trackDao().byRemoteId(1)!!
        assertEquals(listOf("Disco 2", "Samba"), listOf(after.album, after.genre))
        assertEquals("Olá", dao.lyrics(track.id)!!.translation)
        assertEquals("Minha", Graph.db.playlistDao().byRemoteId(10)!!.folder)
        assertEquals("trocado inteiro, sem repetir", 1, dao.playsSince(0).size)

        // Sem mudança lá, nada muda aqui.
        extras = """{"rev":"r2","unchanged":true}"""
        sync()
        assertEquals(1, dao.playsSince(0).size)
        assertEquals("[00:01]Oi", dao.lyrics(track.id)!!.body)
    }

    @Test
    fun `controle remoto manda o comando e explica quando nao da`() = runBlocking {
        assertEquals(RemoteControl.Problem.Old, RemoteControl.state().problem)
        player = MockResponse(code = 403)
        assertEquals(RemoteControl.Problem.Off, RemoteControl.state().problem)
        player = MockResponse(body = """{"current":{"trackId":1,"title":"Faixa"},"playing":true,"positionMs":5,"durationMs":9,"novo":0}""")
        assertEquals("Faixa", RemoteControl.state().value!!.current!!.title)
        seen.clear()
        assertNull(RemoteControl.send("play") { put("trackId", 1L) })
        assertEquals("""{"cmd":"play","trackId":1}""", seen.single().body!!.utf8())
        player = MockResponse(code = 401)
        assertEquals(RemoteControl.Problem.Unpaired, RemoteControl.state().problem)
        assertNull(Graph.settings.pairedServer.first())
    }

    @Test
    fun `arquivo trocado no computador desce de novo`() {
        sync()
        seen.clear()
        library = snapshot(mtime = 2)
        sync()
        assertTrue("/v1/tracks/1/file" in paths())
    }

    @Test
    fun `musica editada aqui continua editada depois de sincronizar`() = runBlocking {
        sync()
        val pc = File(graph.context.filesDir, "covers/do-pc.jpg").apply { parentFile?.mkdirs(); writeBytes(png()) }
        Graph.db.trackDao().setCover(Graph.db.trackDao().byRemoteId(1)!!.id, pc.path)
        val before = Graph.db.trackDao().byRemoteId(1)!!
        val mine = File(graph.context.filesDir, "covers/minha.jpg").apply { parentFile?.mkdirs(); writeBytes(png()) }
        assertEquals(before.coverPath, Graph.library.editTrack(before.id, "Meu nome", "Eu", mine.path))
        library = snapshot(mtime = 2) // e o arquivo ainda mudou no computador
        sync()
        val after = Graph.db.trackDao().byRemoteId(1)!!
        assertEquals(listOf("Meu nome", "Eu", mine.path), listOf(after.title, after.artist, after.coverPath))
        assertTrue(mine.exists())
        assertTrue("/v1/tracks/1/file" in paths())
    }

    private fun fetch(remoteId: Long) = runBlocking {
        SyncEngine.fetch(graph.context, Graph.db.trackDao().byRemoteId(remoteId)!!.id)
    }

    @Test
    fun `tocar numa faixa so do computador traz so ela, e a sincronizacao a mantem`() = runBlocking {
        Graph.settings.setSyncAllPlaylists(false)
        sync()
        assertTrue(Graph.db.trackDao().byRemoteId(1)!!.isRemoteOnly)
        // Editada no computador depois da última sincronização.
        fileMtime = "2"
        val ready = fetch(1) as SyncEngine.Fetch.Ready
        val file = File(ready.track.filePath!!)
        assertTrue(file.readBytes().contentEquals(audio))
        assertEquals(listOf(file.name), file.parentFile!!.list()!!.filter { "[1]" in it })

        library = snapshot(mtime = 2)
        sync()
        assertEquals(file.path, Graph.db.trackDao().byRemoteId(1)!!.filePath)
        seen.clear()
        assertTrue(fetch(1) is SyncEngine.Fetch.Ready)
        assertTrue("já está aqui", seen.isEmpty())
    }

    @Test
    fun `o motivo de a faixa nao vir`() = runBlocking {
        Graph.settings.setSyncAllPlaylists(false)
        sync()
        assertEquals(SyncEngine.Fetch.Failed, fetch(2))
        server.close()
        assertEquals(SyncEngine.Fetch.Unreachable, fetch(1))
        Graph.settings.clearPairedServer()
        assertEquals(SyncEngine.Fetch.Unpaired, fetch(1))
    }

    @Test
    fun `curtida feita aqui vai para o computador e nao e desfeita`() = runBlocking {
        sync()
        val id = Graph.db.trackDao().byRemoteId(1)!!.id
        Graph.library.toggleLike(id)
        seen.clear()
        sync()
        val push = seen.single { it.url.encodedPath == "/v1/push" }.body!!.utf8()
        assertTrue(push, """"trackId":1,"liked":false""" in push)
    }

    @Test
    fun `sumiu no computador some daqui, mas o que e do celular fica`() = runBlocking {
        val mine = Graph.library.addDownloaded(TrackNaming.Name("Eu", "Minha"), "content://a/1", 0, "")
        sync()
        val file = File(Graph.db.trackDao().byRemoteId(1)!!.filePath!!)
        library = snapshot(tracks = "[]")
        sync()
        assertNull(Graph.db.trackDao().byRemoteId(1))
        assertFalse(file.exists())
        assertEquals("Minha", Graph.db.trackDao().byId(mine)!!.title)
    }

    @Test
    fun `aparelho revogado desfaz o pareamento`() = runBlocking {
        libraryCode = 401
        sync()
        assertEquals(SyncEngine.State.Failed(SyncEngine.Reason.UNAUTHORIZED), SyncEngine.state.value)
        assertNull(Graph.settings.pairedServer.first())
    }

    @Test
    fun `computador desligado e falha de rede e mantem o pareamento`() = runBlocking {
        server.close()
        sync()
        assertEquals(SyncEngine.State.Failed(SyncEngine.Reason.NETWORK), SyncEngine.state.value)
        assertEquals("PC", Graph.settings.pairedServer.first()!!.name)
    }
}
