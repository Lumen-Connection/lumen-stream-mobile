package com.lumenconnection.stream.ui

import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.geometry.Offset
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.config.Appearance
import com.lumenconnection.stream.config.ThemeMode
import com.lumenconnection.stream.db.DownloadStatus
import com.lumenconnection.stream.db.DownloadTask
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.media.CoverStore
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.LumenTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Percorre o app como uma pessoa faria, com uma biblioteca inventada, e deixa uma
 * imagem de cada tela em `build/outputs/telas`. Falha se alguma tela quebrar ou se
 * um caminho de navegação sumir.
 *
 * O SDK diferente do resto isola o player: ele é único por processo.
 */
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "pt-rBR-w411dp-h891dp-xhdpi")
class ScreensTest : ScreensBase() {

    @Test
    fun `conversor mostra opcoes conforme o arquivo`() {
        runBlocking {
            val dao = Graph.downloads.downloadDao()
            dao.insertAll(
                listOf(
                    DownloadTask(url = file("praia.mov"), title = "praia.mov (GIF)", format = "CONVERT:gif:480:12", status = DownloadStatus.RUNNING, progress = 0.6f),
                    DownloadTask(url = file("mudo.mp4"), title = "mudo.mp4 (MP3)", format = "CONVERT:mp3", status = DownloadStatus.FAILED, error = "Output file does not contain any stream"),
                )
            )
        }
        var initial by androidx.compose.runtime.mutableStateOf(file("Aniversário da vó.mp4"))
        compose.setContent {
            LumenTheme(Appearance(mode = ThemeMode.DARK, reduceMotion = true)) {
                androidx.compose.runtime.key(initial) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(com.lumenconnection.stream.ui.theme.Lumen.colors.bg)) {
                        com.lumenconnection.stream.ui.screens.ConverterScreen(initial) {}
                    }
                }
            }
        }
        shot("40-converter-video")
        tap("GIF"); shot("41-converter-gif")
        compose.onNode(hasText(s(R.string.convert_no_sound))).assertExists()
        initial = file("foto.heic")
        shot("42-converter-foto")
        initial = file("contrato.docx")
        shot("43-converter-recusa")
    }

    @Test
    fun `editar musica com capa`() {
        val track = com.lumenconnection.stream.library.TrackEntity(
            id = 9, title = "Trem das onze e meia", artist = "Os Vagões",
            coverColor1 = "#7a2f5d", coverColor2 = "#f08a3c",
        )
        // Campo de texto dentro de diálogo nunca fica ocioso no Robolectric: o miolo
        // vai num cartão igual ao do diálogo.
        val cover = runBlocking { CoverStore.save(context, cover(0xFF5F0F40, 0xFFFB8B24, 2))!! }
        compose.setContent {
            LumenTheme(Appearance(mode = ThemeMode.DARK, reduceMotion = true)) {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier.background(com.lumenconnection.stream.ui.theme.Lumen.colors.bg)
                        .padding(24.dp)
                        .background(com.lumenconnection.stream.ui.theme.Lumen.colors.card, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                        .padding(24.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                ) {
                    androidx.compose.material3.Text(s(R.string.song_edit), style = com.lumenconnection.stream.ui.theme.LumenText.section)
                    EditTrackFields(track, SongDraft(track.title, track.artist, "Estação", "Rock", "2019"), {}, cover, {}, {}, false)
                }
            }
        }
        shot("44-editar-musica")
        compose.onNode(hasText(s(R.string.song_cover_remove))).assertExists()
        compose.onNode(hasText(s(R.string.song_cover_choose))).assertExists()
        compose.onNode(hasText(s(R.string.song_edit_note))).assertExists()
    }

    @Test
    fun `enquadrar a capa arrastando`() {
        var frame by androidx.compose.runtime.mutableStateOf(com.lumenconnection.stream.media.CoverFrame())
        // Imagem deitada: sobra para os lados, então arrastar tem efeito.
        val wide = Bitmap.createBitmap(600, 300, Bitmap.Config.ARGB_8888)
        Canvas(wide).apply {
            drawColor(0xFF1B4965.toInt())
            drawCircle(150f, 150f, 110f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8A44A.toInt() })
        }
        compose.setContent {
            LumenTheme(Appearance(mode = ThemeMode.DARK, reduceMotion = true)) {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier.background(com.lumenconnection.stream.ui.theme.Lumen.colors.bg).padding(24.dp),
                ) { CoverFramer(wide.asImageBitmap(), frame) { frame = it } }
            }
        }
        compose.onNode(hasContentDescription(s(R.string.cover_frame_hint))).performTouchInput { swipeRight() }
        compose.waitForIdle()
        org.junit.Assert.assertTrue("arrastar para a direita mostra a esquerda: $frame", frame.x < 0.5f)
        shot("45-enquadrar-capa")
    }

    @Test
    fun `controles de volume pelo ajustes e pelo player`() {
        try {
            show(Appearance(mode = ThemeMode.DARK))
            compose.runOnUiThread {
                PlayerController.ensureInitialized(context)
                PlayerController.playTrack(runBlocking { Graph.db.trackDao().byId(1)!! }, (1L..9L).toList(), "Viagem")
            }
            settle()
            // Abre o player pela barra pequena e vai dali aos controles.
            val open = SemanticsMatcher("abrir o player") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == s(R.string.player_open)
            }
            compose.waitUntilAtLeastOneExists(open, 5_000)
            compose.onAllNodes(open).onFirst().performClick()
            settle()
            tap(s(R.string.sound_eq))
            compose.onNode(hasText(s(R.string.sound_title))).assertExists()
            tap(s(R.string.sound_normalize))
            tap(s(R.string.sound_level_loud))
            tap(s(R.string.sound_eq))
            val band = hasContentDescription(s(R.string.sound_band, "60Hz"))
            compose.onNode(band).performScrollTo()
            compose.onNode(band).performTouchInput { down(androidx.compose.ui.geometry.Offset(centerX, height * 0.2f)); up() }
            settle()
            val stored = runBlocking { Graph.settings.sound.first() }
            org.junit.Assert.assertTrue("$stored", stored.normalize && stored.eqOn && stored.gains[0] > 5f)
            org.junit.Assert.assertEquals(com.lumenconnection.stream.player.VolumeLevel.Loud, stored.level)
            org.junit.Assert.assertEquals(List(5) { 0f }, stored.gains.drop(1))
            compose.onNode(band).performScrollTo()
            shot("46-controles-de-volume")
            tap(s(R.string.sound_reset))
            org.junit.Assert.assertEquals(com.lumenconnection.stream.player.EQ_FLAT, runBlocking { Graph.settings.sound.first() }.gains)
        } finally {
            val off = com.lumenconnection.stream.player.SoundSettings()
            runBlocking { Graph.settings.setSound(off) }
            compose.runOnUiThread { if (PlayerController.isReady) PlayerController.applySound(off) }
        }
    }

    @Test
    fun `o player cresce com o dedo e a pagina encolhe o cabecalho`() {
        runBlocking {
            val playlist = Graph.db.playlistDao().observeAllByName().first().first { it.name == "Viagem" }.id
            repeat(12) {
                val id = Graph.db.trackDao().insert(TrackEntity(title = "Mais uma $it", filePath = "content://mais/$it", durationMs = 1000))
                Graph.library.addTrackToPlaylist(playlist, id)
            }
        }
        show(Appearance(mode = ThemeMode.DARK))
        tap("Viagem"); shot("90-pagina-capa")
        compose.runOnUiThread { PlayerController.ensureInitialized(context) }
        tap(s(R.string.action_play))
        compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(12)
        settle()
        compose.onNode(hasText("Viagem")).assertExists(); shot("91-cabecalho-preso")
        val bar = SemanticsMatcher("abre o player") { it.config.getOrNull(SemanticsActions.OnClick)?.label == s(R.string.player_open) }
        // Com o dedo ainda na tela, o player fica no meio do caminho.
        compose.onNode(bar).performTouchInput { down(center); repeat(6) { moveBy(Offset(0f, -60f), 60) } }
        settle(); compose.onNode(hasContentDescription(s(R.string.player_close))).assertExists(); shot("92-player-no-meio")
        compose.onNode(bar).performTouchInput { repeat(12) { moveBy(Offset(0f, -60f), 60) }; up() }
        settle(); settle(); shot("93-player-aberto")
        val close = compose.onNode(hasContentDescription(s(R.string.player_close)))
        close.assertExists()
        // Um puxão curto e rápido para baixo fecha, mesmo longe do meio.
        compose.onNode(hasText(s(R.string.player_now_playing))).performTouchInput { down(center); repeat(6) { moveBy(Offset(0f, 60f), 16) }; up() }
        settle(); settle()
        close.assertDoesNotExist()
    }

    @Test
    fun `no inicio da para editar a musica`() {
        show(Appearance(mode = ThemeMode.DARK))
        tap(s(R.string.action_more_for, "Maré alta"))
        shot("02b-inicio-menu")
        compose.onNode(hasText(s(R.string.song_edit))).assertExists()
    }

    @Test
    fun `passeio completo no celular`() {
        show(Appearance(mode = ThemeMode.DARK))
        shot("01-inicio")
        tap(s(R.string.library_liked)); shot("02-curtidas"); back()

        compose.runOnUiThread {
            PlayerController.ensureInitialized(context)
            val tracks = runBlocking { Graph.db.trackDao().byId(1)!! to (1L..9L).toList() }
            PlayerController.playTrack(tracks.first, tracks.second, "Viagem")
        }
        tap(s(R.string.nav_library)); shot("03-musicas")
        tap(s(R.string.library_playlists)); shot("04-playlists")
        tap("Viagem"); shot("05-playlist"); back()
        tap(s(R.string.library_files)); shot("06-arquivos")
        tap(s(R.string.library_add)); shot("07-menu")
        back()

        tap(s(R.string.nav_downloads)); shot("09-downloads")
        tap(s(R.string.convert_title)); shot("09b-converter"); back()
        tap(s(R.string.nav_search))
        compose.onNode(hasSetTextAction()).performTextInput("nina")
        shot("10-busca")

        tap(s(R.string.nav_home))
        tap(s(R.string.nav_settings)); shot("11-ajustes")
        tap(s(R.string.settings_appearance)); shot("12-aparencia"); back()
        tap(s(R.string.sync_title)); shot("13-computador"); back()
        tap(s(R.string.help_title)); shot("14-ajuda"); back()
        back()
        compose.onNode(SemanticsMatcher("abre o player") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == s(R.string.player_open)
        }).performClick()
        shot("15-tocando")
        tap(s(R.string.queue_up_next)); shot("16-fila")
        hold("Luz de varanda"); compose.onNode(hasText(s(R.string.song_edit))).assertExists(); shot("16b-fila-menu")
        tap(s(R.string.artist_go, "Nina Prado")); waitFor("Café frio")
        compose.onNode(hasContentDescription(s(R.string.player_close))).assertDoesNotExist()
        compose.onNode(SemanticsMatcher("abre o player") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == s(R.string.player_open)
        }).performClick()
        settle()
        tap(s(R.string.sleep_title)); shot("16c-timer"); tap(s(R.string.sleep_track))
        org.junit.Assert.assertEquals(PlayerController.Sleep(null), PlayerController.sleep.value)
        shot("16d-timer-ligado")
        compose.runOnUiThread { PlayerController.cancelSleep() }
    }

    @Test
    fun `temas claros e compacto`() {
        show(Appearance(mode = ThemeMode.LIGHT, compact = true))
        shot("20-inicio-claro")
        tap(s(R.string.nav_library)); shot("21-musicas-claro")
        tap(s(R.string.nav_downloads)); shot("22-downloads-claro")
    }

    @Test
    fun `tablet deitado troca a barra por trilho lateral`() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w1000dp-h600dp-land-mdpi")
        compose.activityRule.scenario.recreate()
        show(Appearance(mode = ThemeMode.DARK, darkPalette = "dracula"))
        shot("30-tablet")
        tap(s(R.string.nav_library)); shot("31-tablet-musicas")
    }
}
