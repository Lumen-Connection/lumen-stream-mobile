package com.lumenconnection.stream.player

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import androidx.media3.common.Player
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.TestGraph
import com.lumenconnection.stream.config.PairedServer
import com.lumenconnection.stream.library.Origin
import com.lumenconnection.stream.library.SongFactsEntity
import com.lumenconnection.stream.library.TrackEntity
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/**
 * O que os usuários do Lumen Music no celular relatavam: tocar por cima de outro
 * app, seguir no alto-falante ao tirar o fone e parar com a tela apagada.
 *
 * Um teste só porque o player é único no processo.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerControllerTest {

    @get:Rule val graph = TestGraph()

    /**
     * Um minuto de silêncio em WAV, que dispensa decodificador. O áudio simulado é
     * consumido bem mais depressa que o relógio: com faixas de segundos, a fila
     * acabava no meio de um passo.
     */
    private fun wav(name: String): File {
        val samples = 8000 * 2 * SECONDS
        val data = ByteBuffer.allocate(44 + samples).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + samples); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(1); putInt(8000); putInt(16000); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(samples)
        }
        return File(graph.context.cacheDir, name).apply { parentFile?.mkdirs(); writeBytes(data.array()) }
    }

    /** "Anterior" só troca de faixa nos primeiros segundos; depois, reinicia a atual. */
    private fun pressPrevious() {
        PlayerController.seek(0)
        PlayerController.sessionPlayer.seekToPreviousMediaItem()
    }

    private fun seekToEnd() = PlayerController.seek(SECONDS * 1000L - 500)

    private fun track(title: String, path: String?) = runBlocking {
        Graph.db.trackDao().byId(Graph.db.trackDao().insert(TrackEntity(title = title, filePath = path)))!!
    }

    /**
     * Deixa o player e o banco trabalharem até a condição valer. O relógio simulado
     * anda pouco por volta: ele faz a música correr, e o banco responde no relógio real.
     */
    private fun waitFor(what: String, condition: () -> Boolean) {
        repeat(2000) {
            if (condition()) return
            shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.MILLISECONDS)
            Thread.sleep(5)
        }
        val p = PlayerController.exoPlayer
        throw AssertionError(
            "não aconteceu: $what (estado ${p.playbackState}, tocar ${p.playWhenReady}, itens ${p.mediaItemCount}, " +
                "faixa ${PlayerController.currentTrack.value?.title}, erro ${p.playerError})",
            p.playerError,
        )
    }

    @Test
    fun `divide o som com o aparelho e emenda a fila`() {
        val app = graph.context as Application
        val audio = app.getSystemService(AudioManager::class.java)
        val tracks = listOf("um #1", "dois", "tres").map { track(it, wav("$it.wav").absolutePath) }
        PlayerController.ensureInitialized(app)
        val player = PlayerController.exoPlayer
        val session = PlayerController.sessionPlayer

        PlayerController.playTrack(tracks[0], tracks.map { it.id }, "Teste")
        waitFor("começar a tocar") { player.playbackState == Player.STATE_READY && player.playWhenReady }

        // Foco de áudio pedido ao sistema, e respeitado quando outro app o toma.
        val request = shadowOf(audio).lastAudioFocusRequest
        assertNotNull("sem pedido de foco", request)
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        waitFor("pausar na ligação") { !player.isPlaying }
        request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        waitFor("voltar depois da ligação") { player.isPlaying }

        // Fone desconectado: pausa.
        app.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        waitFor("pausar ao tirar o fone") { !player.playWhenReady }

        // Pausado, a barra acompanha o salto: pela tela e pela notificação do sistema.
        waitFor("parar de vez") { !PlayerController.isPlaying.value }
        PlayerController.seek(30_000)
        waitFor("barra em 30 s") { PlayerController.positionMs.value == 30_000L }
        session.seekTo(10_000)
        waitFor("barra em 10 s") { PlayerController.positionMs.value == 10_000L }
        PlayerController.togglePlay()

        // A seguinte já está carregada, e o sistema vê os dois botões acesos.
        waitFor("carregar a próxima") { player.mediaItemCount == 2 }
        assertTrue(session.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(session.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))

        seekToEnd()
        waitFor("emendar na segunda") { PlayerController.currentTrack.value?.title == "dois" }
        session.seekToNext()
        waitFor("avançar pelo botão do fone") { PlayerController.currentTrack.value?.title == "tres" }
        waitFor("apagar o botão no fim") { !session.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT) }
        pressPrevious()
        waitFor("voltar pelo botão do fone") { PlayerController.currentTrack.value?.title == "dois" }

        // A faixa acaba antes de a seguinte ser carregada: segue mesmo assim.
        waitFor("carregar a última") { player.mediaItemCount == 2 }
        player.removeMediaItem(1)
        seekToEnd()
        waitFor("seguir sem a próxima carregada") { PlayerController.currentTrack.value?.title == "tres" }
        pressPrevious()
        waitFor("voltar para a segunda") { PlayerController.currentTrack.value?.title == "dois" }

        // Faixa que só existe no computador, sem um pareado: avisa e não derruba a que toca.
        PlayerController.playTrack(track("longe", null), emptyList(), "")
        waitFor("avisar que está só no computador") { PlayerController.playbackError.value != null }
        assertEquals(
            PlayerController.PlaybackProblem("longe", PlayerController.Why.UNPAIRED),
            PlayerController.playbackError.value,
        )
        assertEquals("dois", PlayerController.currentTrack.value?.title)
        assertFalse(player.mediaItemCount == 0)

        // Com o computador pareado, a faixa vem e toca, no lugar dela na lista.
        val pc = MockWebServer()
        val bytes = wav("pc.wav").readBytes()
        pc.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.url.encodedPath) {
                "/v1/ping" -> MockResponse(body = """{"serverId":"pc","proto":1}""")
                "/v1/tracks/7/file" -> MockResponse.Builder().body(Buffer().write(bytes)).build()
                else -> MockResponse(code = 404)
            }
        }
        pc.start()
        try {
            val far = runBlocking {
                Graph.settings.savePairedServer(PairedServer("pc", "PC", pc.hostName, pc.port, "t"))
                val dao = Graph.db.trackDao()
                dao.byId(dao.insert(TrackEntity(title = "do pc", remoteId = 7, origin = Origin.SYNC)))!!
            }
            PlayerController.playTrack(far, listOf(tracks[0].id, far.id, tracks[2].id), "PC")
            assertEquals(far.id, PlayerController.fetching.value)
            waitFor("tocar a que veio do computador") { PlayerController.currentTrack.value?.title == "do pc" }
            assertEquals(null, PlayerController.fetching.value)
            PlayerController.next()
            waitFor("seguir a lista depois dela") { PlayerController.currentTrack.value?.title == "tres" }

            // Escolher outra música enquanto uma vem: a que vinha não toma o lugar.
            val other = runBlocking {
                val dao = Graph.db.trackDao()
                dao.byId(dao.insert(TrackEntity(title = "desistida", remoteId = 8, origin = Origin.SYNC)))!!
            }
            PlayerController.consumeError()
            PlayerController.playTrack(other, listOf(other.id), "PC")
            PlayerController.playTrack(tracks[0], listOf(tracks[0].id), "Teste")
            assertEquals(null, PlayerController.fetching.value)
            waitFor("tocar a escolhida") { PlayerController.currentTrack.value?.title == "um #1" }
            assertEquals(null, PlayerController.playbackError.value)
        } finally {
            pc.close()
            runBlocking { Graph.settings.clearPairedServer() }
        }

        // Pular silêncios: sai da primeira no fim do som e entra na segunda já no som.
        val (first, second) = runBlocking {
            Graph.settings.setTrimSilence(true)
            listOf("com fim mudo", "com começo mudo").map { name ->
                val dao = Graph.db.trackDao()
                dao.byId(dao.insert(TrackEntity(title = name, artist = name, filePath = wav("$name.wav").absolutePath, durationMs = SECONDS * 1000L)))!!
            }.also { (a, b) ->
                Graph.db.knowledgeDao().saveFacts(
                    listOf(
                        SongFactsEntity(a.id, bpm = 100, measured = true, endMs = 45_000),
                        SongFactsEntity(b.id, bpm = 100, measured = true, startMs = 5_000, endMs = SECONDS * 1000L),
                    )
                )
            }
        }
        PlayerController.playTrack(first, listOf(first.id, second.id), "Corte")
        waitFor("carregar a segunda já cortada") {
            player.mediaItemCount == 2 && player.getMediaItemAt(1).clippingConfiguration.startPositionMs == 5_000L
        }
        PlayerController.seek(44_500)
        waitFor("passar no fim do som") { PlayerController.currentTrack.value?.title == second.title }
        waitFor("contar a posição do arquivo inteiro") { PlayerController.positionMs.value >= 5_000L }
        waitFor("e a duração inteira") { PlayerController.durationMs.value == SECONDS * 1000L }
        PlayerController.seek(20_000)
        waitFor("saltar para 20 s do arquivo") { PlayerController.positionMs.value in 20_000L..21_000L && player.currentPosition in 15_000L..16_000L }

        // Cada música que tocou entrou no histórico, com o tempo ouvido.
        waitFor("gravar a escuta") {
            val plays = runBlocking { Graph.db.knowledgeDao().playsSince(0) }
            plays.any { it.title == "um #1" && it.plays == 1 && it.ms > 0 } && plays.count { it.title == first.title } == 1
        }
    }

    private companion object {
        const val SECONDS = 60
    }
}
