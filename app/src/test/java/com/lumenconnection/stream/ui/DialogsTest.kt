package com.lumenconnection.stream.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.lumenconnection.stream.TestGraph
import com.lumenconnection.stream.config.Appearance
import com.lumenconnection.stream.config.ThemeMode
import com.lumenconnection.stream.library.PlaylistEntity
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.ui.screens.FolderDialog
import com.lumenconnection.stream.ui.screens.PresetNameDialog
import com.lumenconnection.stream.ui.theme.LumenTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Campo de texto dentro de diálogo nunca fica "parado" no Robolectric, nem um
 * vazio do próprio Compose; por isso aqui se dirige a janela à mão, sem a regra
 * de testes do Compose.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "pt-rBR-w411dp-h891dp-xhdpi")
class DialogsTest {

    @get:Rule val graph = TestGraph()

    @Test
    fun `nova playlist`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        activity.get().setContent {
            LumenTheme(Appearance(mode = ThemeMode.DARK)) { PlaylistDialog(onDismiss = {}) { _, _, _, _ -> } }
        }
        shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        assertTrue(view.height > 0)
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        File("build/outputs/telas/08-nova-playlist.png").apply { parentFile?.mkdirs() }
            .outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        activity.destroy()
    }

    private fun shoot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        activity.get().setContent { LumenTheme(Appearance(mode = ThemeMode.DARK)) { content() } }
        shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        assertTrue(view.height > 0)
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        File("build/outputs/telas/$name.png").apply { parentFile?.mkdirs() }
            .outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        activity.destroy()
    }

    @Test
    fun `mover para pasta`() = shoot("86b-mover-para-pasta") {
        FolderDialog(PlaylistEntity(id = 1, name = "Viagem", folder = "Estrada")) {}
    }

    @Test
    fun `caminho ate outra musica`() = shoot("79-caminho") { PathDialog(TrackEntity(id = 1, title = "Domingo")) {} }

    @Test
    fun `colar traducao`() = shoot("72-letra-traducao") {
        TranslationDialog(TrackEntity(id = 1, title = "Maré alta"), "The tide came slowly\nAnd took my hat") {}
    }

    @Test
    fun `nome da predefinicao do equalizador`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        activity.get().setContent {
            LumenTheme(Appearance(mode = ThemeMode.DARK)) { PresetNameDialog(onDismiss = {}) {} }
        }
        shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        assertTrue(view.height > 0)
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        File("build/outputs/telas/47-nome-da-predefinicao.png").apply { parentFile?.mkdirs() }
            .outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        activity.destroy()
    }
}
