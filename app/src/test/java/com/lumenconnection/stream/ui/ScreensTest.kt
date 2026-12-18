package com.lumenconnection.stream.ui

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import kotlinx.coroutines.flow.first
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.TestGraph
import com.lumenconnection.stream.config.Appearance
import com.lumenconnection.stream.config.ThemeMode
import com.lumenconnection.stream.db.DownloadStatus
import com.lumenconnection.stream.db.DownloadTask
import com.lumenconnection.stream.db.MediaItem
import com.lumenconnection.stream.library.Origin
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.media.CoverStore
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.theme.LumenTheme
import com.lumenconnection.stream.util.TextUtils
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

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
class ScreensTest {

    @get:Rule(order = 0) val graph = TestGraph()
    @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private fun s(id: Int, vararg args: Any) = context.getString(id, *args)

    private val songs = listOf(
        Triple("Maré alta", "Coral do Farol", 0xFF1B4965 to 0xFF62B6CB),
        Triple("Luz de varanda", "Nina Prado", 0xFFE8A44A to 0xFFD45D5D),
        Triple("Trem das onze e meia", "Os Vagões", 0xFF5F0F40 to 0xFFFB8B24),
        Triple("Cidade em neblina", "Vento Sul", 0xFF2D3142 to 0xFF9AA5C4),
        Triple("Café frio", "Nina Prado", 0xFF3E2723 to 0xFFBC8A5F),
        Triple("Antena quebrada", "Rádio Lunar", 0xFF7209B7 to 0xFF4CC9F0),
        Triple("Um nome comprido de música só para ver onde o texto corta", "Conjunto de Nome Igualmente Longo", 0xFF006D77 to 0xFF83C5BE),
        Triple("Domingo", "Os Vagões", 0xFF386641 to 0xFFA7C957),
        Triple("Sem capa", "", null),
    )

    @Before
    fun seed() = runBlocking {
        val dao = Graph.db.trackDao()
        val now = System.currentTimeMillis()
        val ids = songs.mapIndexed { i, (title, artist, colors) ->
            dao.insert(
                TrackEntity(
                    title = title, artist = artist, filePath = "content://teste/$i", durationMs = 141_000L + i * 17_000,
                    coverPath = colors?.let { CoverStore.save(context, cover(it.first, it.second, i)) }.orEmpty(),
                    coverColor1 = "#6a4c93", coverColor2 = "#1982c4",
                    liked = i % 3 == 0, likedAt = now - i, addedAt = now - i, playCount = 9 - i,
                    lastPlayedAt = now - i * 1000, searchKey = TextUtils.searchKey(title, artist),
                )
            )
        }
        dao.insert(
            TrackEntity(
                title = "Ficou no computador", artist = "Vento Sul", remoteId = 50, origin = Origin.SYNC,
                durationMs = 200_000, searchKey = TextUtils.searchKey("Ficou no computador", "Vento Sul"),
            )
        )
        listOf("Viagem" to ids, "Para cozinhar" to ids.take(2), "Nova" to emptyList()).forEach { (name, tracks) ->
            val id = Graph.library.createPlaylist(name)
            tracks.forEach { Graph.library.addTrackToPlaylist(id, it) }
        }
        Graph.downloads.downloadDao().insertAll(
            listOf(
                DownloadTask(url = "https://youtu.be/a", title = "Show completo na praça", format = "VIDEO_BEST", status = DownloadStatus.RUNNING, progress = 0.42f, engine = "yt-dlp"),
                DownloadTask(url = "https://youtu.be/b", title = null, format = "AUDIO_BEST"),
                DownloadTask(url = "https://youtu.be/c", title = "Entrevista", format = "VIDEO_720", status = DownloadStatus.FAILED, error = "HTTP Error 403: Forbidden"),
                DownloadTask(url = "https://youtu.be/d", title = "Maré alta", format = "AUDIO_BEST", status = DownloadStatus.DONE, progress = 1f),
            )
        )
        Graph.downloads.mediaDao().insert(
            MediaItem(title = "Show completo na praça", uploader = "Canal da Praça", sourceUrl = "u", contentUri = "content://v/1", kind = "video", durationSec = 3723, tags = "ao vivo, praça"),
        )
        Unit
    }

    private fun cover(from: Long, to: Long, i: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 300f, 300f, from.toInt(), to.toInt(), Shader.TileMode.CLAMP)
        Canvas(bitmap).apply {
            drawRect(0f, 0f, 300f, 300f, paint)
            paint.shader = null
            paint.color = 0x55FFFFFF
            drawCircle(60f + i * 22, 190f, 70f, paint)
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun show(appearance: Appearance, sharedUrl: String? = null) {
        runBlocking {
            Graph.settings.setThemeMode(appearance.mode)
            Graph.settings.setPalette(appearance.darkPalette, dark = true)
            Graph.settings.setPalette(appearance.lightPalette, dark = false)
            Graph.settings.setAccent(appearance.accent)
            Graph.settings.setCompact(appearance.compact)
            Graph.settings.setReduceMotion(true)
        }
        compose.setContent {
            val current by Graph.settings.appearance.collectAsStateWithLifecycle(appearance.copy(reduceMotion = true))
            LumenTheme(current) { AppNav(sharedUrl) {} }
        }
        settle()
    }

    /** Banco e capas chegam por outras threads, que o relógio do teste não espera. */
    private fun settle() = repeat(8) {
        compose.waitForIdle()
        Thread.sleep(40)
    }

    private fun shot(name: String) {
        settle()
        // Menu e diálogo são janelas próprias: a de cima é a última.
        compose.onAllNodes(isRoot()).onLast().captureRoboImage(
            File("build/outputs/telas/$name.png"),
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }

    private fun tap(text: String) {
        val match = (hasText(text) or hasContentDescription(text)) and hasClickAction()
        compose.waitUntilAtLeastOneExists(match, 5_000)
        val node = compose.onAllNodes(match).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        settle()
    }

    /** Arquivos de mentira, com o nome que o seletor do Android daria. */
    private fun file(name: String) = "file:///escolhidos/$name"

    @Test
    fun `conversor mostra opcoes conforme o arquivo`() {
        runBlocking {
            val dao = Graph.downloads.downloadDao()
            dao.insertAll(
                listOf(
                    DownloadTask(url = file("praia.mov"), title = "praia.mov → GIF", format = "CONVERT:gif:480:12", status = DownloadStatus.RUNNING, progress = 0.6f),
                    DownloadTask(url = file("mudo.mp4"), title = "mudo.mp4 → MP3", format = "CONVERT:mp3", status = DownloadStatus.FAILED, error = "Output file does not contain any stream"),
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
                    EditTrackFields(track, track.title, {}, track.artist, {}, cover, {}, {}, false)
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

    private fun back() {
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle()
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
