package com.lumenconnection.stream.ui

import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.config.Appearance
import com.lumenconnection.stream.config.PairedServer
import com.lumenconnection.stream.config.ThemeMode
import com.lumenconnection.stream.library.Credit
import com.lumenconnection.stream.library.CreditsEntity
import com.lumenconnection.stream.library.History
import com.lumenconnection.stream.library.LyricsEntity
import com.lumenconnection.stream.library.PlayEntity
import com.lumenconnection.stream.library.SongFactsEntity
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.online.Finder
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.lumenColors
import com.lumenconnection.stream.ui.theme.paletteOrDefault
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.junit.After
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** As telas da 2.7: letra, humor, semana, retrospectiva, pendências, pastas e controle remoto. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "pt-rBR-w411dp-h891dp-xhdpi")
class DiscoverScreensTest : ScreensBase() {

    private lateinit var tracks: List<TrackEntity>

    @Before
    fun know() = runBlocking {
        tracks = Graph.db.trackDao().all().filter { !it.isRemoteOnly }.sortedBy { it.id }
        // Som de verdade: com um endereço inventado, o player pularia todas.
        tracks.forEach { Graph.db.trackDao().update(it.copy(filePath = silence(it.id).absolutePath)) }
        val dao = Graph.db.knowledgeDao()
        dao.saveFacts(tracks.mapIndexed { i, t ->
            SongFactsEntity(t.id, bpm = 80 + i * 8, songKey = "${i + 1}A", energy = 20 + i * 8, measured = true, cutoffHz = 20_000, codec = "MP3", kbps = 320, sampleRate = 44_100)
        })
        val song = tracks.first { it.title == "Maré alta" }
        dao.saveLyrics(LyricsEntity(song.id, "[00:00]A maré subiu devagar\n[00:20]E levou o meu chapéu\n[00:40]\n[00:50]Quem me vê na areia\n[01:10]Não sabe do céu", "pc", "The tide came slowly\nAnd took my hat\nWho sees me on the sand\nKnows not the sky"))
        dao.saveCredits(CreditsEntity(song.id, Finder.encode(listOf(Credit("composer", "Rui Alves"), Credit("guitar", "Ana Lima")))))
        val day = 24L * 60 * 60 * 1000
        val now = System.currentTimeMillis()
        dao.addPlays((0..400 step 3).map { ago ->
            val t = tracks[ago % 8]
            PlayEntity(trackId = t.id, title = t.title, artist = t.artist, album = "", at = now - ago * day, ms = 150_000, plays = 1)
        }.reversed())
        Unit
    }

    @After
    fun stop() = compose.runOnUiThread { if (PlayerController.isReady) PlayerController.exoPlayer.pause() }

    /** Um minuto de silêncio em WAV. */
    private fun silence(id: Long): File = File(context.cacheDir, "silencio$id.wav").apply {
        if (exists()) return@apply
        val size = 8000 * 2 * 60
        writeBytes(ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + size); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(1); putInt(8000); putInt(16000); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(size)
        }.array())
    }

    /** No fim do Início, que só monta o que está à vista. */
    private fun fromHome(text: String) {
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))
        tap(text)
    }

    private fun play(title: String) {
        compose.runOnUiThread {
            PlayerController.ensureInitialized(context)
            val track = tracks.first { it.title == title }.let { it.copy(filePath = silence(it.id).absolutePath) }
            PlayerController.playTrack(track, listOf(track.id), "Teste")
            PlayerController.exoPlayer.pause()
        }
        settle()
        val open = SemanticsMatcher("abrir o player") { it.config.getOrNull(SemanticsActions.OnClick)?.label == s(R.string.player_open) }
        compose.waitUntilAtLeastOneExists(open, 5_000)
        compose.onAllNodes(open).onFirst().performClick()
        settle()
        tap(s(R.string.player_lyrics))
    }

    private fun library() { show(Appearance(mode = ThemeMode.DARK)); tap(s(R.string.nav_library)) }

    @Test
    fun `letra no player, traducao e trecho`() {
        library()
        play("Maré alta")
        waitFor("E levou o meu chapéu"); waitFor("And took my hat"); shot("70-letra")
        tap(s(R.string.lyrics_card)); waitFor(s(R.string.lyrics_card_hint, 6)); shot("71-letra-trecho")
        tap(s(R.string.action_cancel))
        back()
        waitFor(s(R.string.player_now_playing))
    }

    @Test
    fun `sem letra, avisa o que envia antes de buscar`() {
        library()
        play("Domingo")
        waitFor(s(R.string.lyrics_none))
        tap(s(R.string.lyrics_find)); waitFor(s(R.string.consent_lyrics_sent)); shot("73-letra-permissao")
    }

    @Test
    @Config(qualifiers = "pt-rBR-w1000dp-h700dp-land-mdpi")
    fun `letra ao lado da capa na tela larga`() {
        library()
        play("Maré alta")
        waitFor("E levou o meu chapéu"); shot("74-letra-larga")
    }

    @Test
    fun `humor, semana e caminho`() {
        compose.runOnUiThread { PlayerController.ensureInitialized(context) }
        show(Appearance(mode = ThemeMode.DARK))
        shot("75-inicio")
        tap(s(R.string.mood_adjust)); shot("76-humor-ajuste"); tap(s(R.string.action_cancel))
        tap(s(R.string.mood_calm))
        compose.waitUntil(5_000) { PlayerController.contextName.value == s(R.string.mood_calm) }
        tap(s(R.string.auto_week)); waitFor(s(R.string.auto_week)); shot("77-semana"); back()
        tap(s(R.string.nav_library))
        hold("Domingo"); shot("78-menu-musica")
        waitFor(s(R.string.path_title)); back()
        // O diálogo do caminho tem campo de texto e é visto no DialogsTest.
        val (from, to) = listOf("Domingo", "Café frio").map { name -> runBlocking { Graph.db.trackDao().all() }.first { it.title == name } }
        CoroutineScope(Dispatchers.Main).launch { startPath(context.resources, from, to, 8) }
        settle()
        compose.waitUntil(5_000) { PlayerController.contextName.value == s(R.string.path_name, "Café frio") }
    }

    @Test
    fun `ficha da musica`() {
        library()
        hold("Maré alta"); tap(s(R.string.sheet_title))
        waitFor("Rui Alves"); waitFor("80 BPM"); shot("80-ficha")
    }

    @Test
    fun `retrospectiva, cartaz e imagem do trecho`() {
        show(Appearance(mode = ThemeMode.DARK))
        fromHome(s(R.string.recap_title))
        waitFor(s(R.string.poster_share)); shot("81-retrospectiva")
        tap(s(R.string.recap_year)); shot("82-retrospectiva-ano")

        val c = lumenColors(paletteOrDefault("lumen", true))
        val rows = runBlocking { Graph.db.knowledgeDao().playsSince(0) }
        val poster = Cards.festival(History.recap(rows), Cards.Poster("Volumen apresenta", "Dezembro de 2026", "12 h · 8 músicas · 6 artistas", "O hino da plateia"), c)
        val lyric = Cards.lyric(listOf("A maré subiu devagar", "E levou o meu chapéu"), "Maré alta", "Coral do Farol", colorFrom("#1B4965"), colorFrom("#62B6CB"))
        mapOf("83-cartaz" to poster, "84-trecho" to lyric).forEach { (name, image) ->
            File("build/outputs/telas/$name.png").apply { parentFile?.mkdirs() }.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        // O FileProvider compara caminhos com "/": no Windows ele nunca acharia a pasta.
        if (File.separatorChar == '/') {
            val uri = runBlocking { Cards.save(context, lyric, "teste") }
            assertTrue(uri, uri.startsWith("content://${context.packageName}.cards/"))
        }
    }

    private fun colorFrom(hex: String) = com.lumenconnection.stream.ui.theme.colorFromHex(hex)!!

    @Test
    fun `pendencias levam a cada lista`() {
        show(Appearance(mode = ThemeMode.DARK))
        fromHome(s(R.string.care_title))
        waitFor(s(R.string.care_lyrics)); shot("85-pendencias")
        tap(s(R.string.care_fill)); waitFor(s(R.string.consent_info_sent)); tap(s(R.string.action_cancel))
        runBlocking { Graph.settings.setOnlineInfo(false) }
    }

    @Test
    fun `pastas de playlists e ordem por ritmo`() {
        val list = runBlocking { Graph.db.playlistDao().byName("Viagem")!!.id }
        library()
        tap(s(R.string.library_playlists))
        // O diálogo da pasta tem campo de texto e é visto no DialogsTest.
        runBlocking { Graph.db.playlistDao().setFolder(list, "Estrada") }
        waitFor("Estrada"); waitFor(s(R.string.folder_other)); shot("86-pastas")
        tap("Estrada")
        compose.onNode(hasText("Viagem")).assertDoesNotExist()
        tap("Estrada")
        val before = runBlocking { Graph.db.playlistTrackDao().orderedTrackIds(list) }
        runBlocking { Graph.library.reorder(list, before.reversed()) }
        hold("Viagem"); tap(s(R.string.rhythm_order)); waitFor(s(R.string.rhythm_done))
        assertEquals(tracks.map { it.id }, runBlocking { Graph.db.playlistTrackDao().orderedTrackIds(list) })
        tap(s(R.string.action_undo))
        assertEquals(before.reversed(), runBlocking { Graph.db.playlistTrackDao().orderedTrackIds(list) })
    }

    @Test
    fun `busca por um trecho da letra`() {
        show(Appearance(mode = ThemeMode.DARK))
        tap(s(R.string.nav_search))
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("levou o meu chapeu")
        waitFor("“E levou o meu chapéu”"); shot("87-busca-letra")
    }

    @Test
    fun `controle remoto mostra o que toca no computador`() {
        val pc = MockWebServer()
        val sent = mutableListOf<String>()
        pc.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "POST") synchronized(sent) { sent += request.body!!.utf8() }
                return if (request.url.encodedPath != "/v1/player") MockResponse(code = 404) else MockResponse(
                    body = """{"current":{"trackId":1,"title":"No computador","artist":"Vento Sul","coverColor1":"#1B4965","coverColor2":"#62B6CB"},
                        "playing":false,"positionMs":60000,"durationMs":200000,"volume":0.6,"repeat":1,"next":[{"trackId":2,"title":"Depois","artist":"Nina"}]}"""
                )
            }
        }
        pc.start()
        try {
            runBlocking { Graph.settings.savePairedServer(PairedServer("pc", "PC", pc.hostName, pc.port, "t")) }
            show(Appearance(mode = ThemeMode.DARK))
            tap(s(R.string.nav_settings)); tap(s(R.string.sync_title)); tap(s(R.string.remote_title))
            waitFor("No computador"); shot("88-controle-remoto")
            tap(s(R.string.player_next))
            compose.waitUntil(5_000) { synchronized(sent) { """{"cmd":"next"}""" in sent } }
        } finally {
            runBlocking { Graph.settings.clearPairedServer() }
            pc.close()
        }
    }
}
