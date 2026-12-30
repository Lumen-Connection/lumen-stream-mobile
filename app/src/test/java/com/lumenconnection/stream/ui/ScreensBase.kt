package com.lumenconnection.stream.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.TestGraph
import com.lumenconnection.stream.config.Appearance
import com.lumenconnection.stream.db.DownloadStatus
import com.lumenconnection.stream.db.DownloadTask
import com.lumenconnection.stream.db.MediaItem
import com.lumenconnection.stream.library.Origin
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.media.CoverStore
import com.lumenconnection.stream.ui.theme.LumenTheme
import com.lumenconnection.stream.util.TextUtils
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.robolectric.annotation.Config

/** O chão dos testes de tela: uma biblioteca inventada e os gestos de quem usa. */
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class)
abstract class ScreensBase {

    @get:Rule(order = 0) val graph = TestGraph()
    // A regra v2 entrega os dados na thread principal, como no app. A antiga mudava as
    // listas pela thread do banco, no meio do desenho.
    @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()

    protected val context: Context get() = ApplicationProvider.getApplicationContext()
    protected fun s(id: Int, vararg args: Any) = context.getString(id, *args)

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
        // A primeira leitura de imagem inicia a parte nativa do Robolectric. Se ela começar
        // numa capa em segundo plano que a tela cancela, o processo inteiro aborta no Linux.
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(dao.byId(ids.first())!!.coverPath)))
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

    /** A primeira é grande, como a de um disco de verdade; as outras, do tamanho das do YouTube. */
    protected fun cover(from: Long, to: Long, i: Int): ByteArray {
        val side = if (i == 0) 600 else 300
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 300f, 300f, from.toInt(), to.toInt(), Shader.TileMode.CLAMP)
        Canvas(bitmap).apply {
            scale(side / 300f, side / 300f)
            drawRect(0f, 0f, 300f, 300f, paint)
            paint.shader = null
            paint.color = 0x55FFFFFF
            drawCircle(60f + i * 22, 190f, 70f, paint)
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    protected fun show(appearance: Appearance, sharedUrl: String? = null) {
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
    protected fun settle() = repeat(8) {
        compose.waitForIdle()
        Thread.sleep(40)
    }

    protected fun shot(name: String) {
        settle()
        // Menu e diálogo são janelas próprias: a de cima é a última.
        compose.onAllNodes(isRoot()).onLast().captureRoboImage(
            File("build/outputs/telas/$name.png"),
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }

    protected fun tap(text: String) {
        val match = (hasText(text) or hasContentDescription(text)) and hasClickAction()
        compose.waitUntilAtLeastOneExists(match, 5_000)
        val node = compose.onAllNodes(match).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        settle()
    }

    /** Arquivos de mentira, com o nome que o seletor do Android daria. */
    protected fun file(name: String) = "file:///escolhidos/$name"

    protected fun back() {
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    protected fun hold(text: String) {
        val match = hasText(text) and hasClickAction()
        compose.waitUntilAtLeastOneExists(match, 5_000)
        // Com o player aberto, a tela de trás tem a mesma música: a da frente é a última.
        compose.onAllNodes(match).onLast().performTouchInput { longClick() }
        settle()
    }

    protected fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 5_000)
}
