package com.lumenconnection.stream.download

import android.app.Notification
import android.app.NotificationManager
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.junit.Assert.assertFalse
import com.lumenconnection.stream.extractor.YtDlpEngine
import android.graphics.Bitmap
import android.net.Uri
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.TestGraph
import com.lumenconnection.stream.convert.Conversion
import com.lumenconnection.stream.convert.Ffmpeg
import com.lumenconnection.stream.db.DownloadStatus
import com.lumenconnection.stream.db.DownloadTask
import com.lumenconnection.stream.db.MediaItem
import com.lumenconnection.stream.extractor.DownloadFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A fila do começo ao fim. No Android 9 o destino é uma pasta comum, que dá para conferir. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28])
class DownloadRunnerTest {

    @get:Rule val graph = TestGraph()
    private val server = MockWebServer()
    private val cancelled = mutableSetOf<Long>()

    @After
    fun close() {
        Ffmpeg.override = null
        server.close()
    }

    private fun run(url: String, format: String): DownloadTask = runBlocking {
        val dao = Graph.downloads.downloadDao()
        val id = dao.insert(DownloadTask(url = url, format = format))
        DownloadRunner(graph.context, cancelled::contains) { _, _, _ -> }.run(dao.byId(id)!!)
        dao.byId(id)!!
    }

    private fun history(): List<MediaItem> = runBlocking { Graph.downloads.mediaDao().observeAll().first() }
    // No Windows o Uri.fromFile põe "C:" no lugar do servidor; aqui o caminho é montado à mão.
    private fun MediaItem.file() = File(Uri.decode(contentUri.removePrefix("file://")))
    private fun File.uri() = "file:///" + Uri.encode(path.replace('\\', '/').removePrefix("/"), "/:")

    private fun photo(name: String, width: Int = 300, height: Int = 200): File {
        val file = File(graph.context.filesDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366CC.toInt()) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    @Test
    fun `link direto de imagem guarda o original e nao sobrescreve`() {
        server.start()
        val gif = "GIF89a".toByteArray() + ByteArray(5000) { it.toByte() }
        repeat(2) { server.enqueue(MockResponse.Builder().body(Buffer().write(gif)).build()) }
        // O nome mente sobre o tipo, como acontece com WebP servido de ".jpg".
        val url = server.url("/a/Meu%20gato.jpg").toString()
        repeat(2) { assertEquals(DownloadStatus.DONE, run(url, DownloadFormat.VIDEO_BEST.name).status) }

        assertEquals("image/*", server.takeRequest().headers["Accept"])
        val items = history()
        assertEquals(listOf("image", "image"), items.map { it.kind })
        assertEquals("image/gif", items.first().mimeType)
        assertEquals(setOf("Meu gato.gif", "Meu gato (2).gif"), items.map { it.file().name }.toSet())
        assertTrue(items.first().file().path.replace('\\', '/').endsWith("Pictures/Volumen/${items.first().file().name}"))
        assertArrayEquals(gif, items.first().file().readBytes())
        assertEquals("imagem não vira música", 0, runBlocking { Graph.db.trackDao().observeCount().first() })
    }

    @Test
    fun `fim da fila avisa que finalizou`() {
        server.start()
        val gif = "GIF89a".toByteArray() + ByteArray(5000) { it.toByte() }
        server.enqueue(MockResponse.Builder().body(Buffer().write(gif)).build())
        runBlocking {
            Graph.downloads.downloadDao()
                .insert(DownloadTask(url = server.url("/gato.gif").toString(), format = DownloadFormat.VIDEO_BEST.name))
        }
        val service = Robolectric.buildService(DownloadService::class.java).create().startCommand(0, 1).get()
        val notifications = shadowOf(service.getSystemService(NotificationManager::class.java))
        var done: Notification? = null
        for (i in 0 until 500) {
            done = notifications.getNotification(DownloadService.DONE_NOTIF_ID)
            if (done != null) break
            Thread.sleep(10)
        }
        assertEquals("gato", shadowOf(done!!).contentText.toString())
    }

    @Test
    fun `reconhece as etapas de conversao do yt-dlp`() {
        assertTrue(YtDlpEngine.isConverting("[ExtractAudio] Destination: a.mp3"))
        assertTrue(YtDlpEngine.isConverting("[Merger] Merging formats into \"a.mp4\""))
        assertFalse(YtDlpEngine.isConverting("[download] 100% of 3.00MiB"))
    }

    @Test
    fun `varias fotos viram um PDF so`() {
        val sources = listOf(photo("um.png"), photo("dois.png", 200, 900)).joinToString("\n") { it.uri() }
        val task = run(sources, Conversion.Spec("pdf").encode())
        assertEquals(task.error, DownloadStatus.DONE, task.status)
        val pdf = history().single()
        assertEquals("um.pdf" to "application/pdf", pdf.file().name to pdf.mimeType)
        val text = pdf.file().readText(Charsets.ISO_8859_1)
        assertTrue("/Count 2" in text && "/MediaBox[0 0 842 561]" in text && "/MediaBox[0 0 187 842]" in text)
        // Cada endereço da tabela tem de apontar para o começo do objeto dele.
        val offsets = Regex("(\\d{10}) 00000 n").findAll(text).map { it.groupValues[1].toInt() }.toList()
        assertEquals(8, offsets.size)
        offsets.forEachIndexed { i, at -> assertTrue(text.startsWith("${i + 1} 0 obj", at)) }
        pdf.file().copyTo(File("build/outputs/fotos.pdf"), overwrite = true)
    }

    @Test
    fun `arquivo que sumiu falha com motivo`() {
        val task = run("file:///nao/existe.png", Conversion.Spec("jpg").encode())
        assertEquals(DownloadStatus.FAILED, task.status)
        assertTrue(task.error!!.isNotBlank())
    }

    @Test
    fun `converte pela fila, cancela e explica video mudo`() {
        val binary = System.getenv("LUMEN_FFMPEG")
        assumeTrue(binary != null)
        Ffmpeg.override = Ffmpeg(File(binary!!))
        val source = photo("foto.png")
        val uri = source.uri()
        val done = run(uri, Conversion.Spec("webp").encode())
        assertEquals(done.error, DownloadStatus.DONE, done.status)
        assertEquals("foto.webp", history().single().file().name)
        assertTrue("a original fica", source.exists())

        val video = File(graph.context.filesDir, "mudo.mp4")
        ProcessBuilder(binary, "-loglevel", "quiet", "-y", "-f", "lavfi", "-i", "testsrc=s=1280x720:d=20", "-pix_fmt", "yuv420p", video.path)
            .start().waitFor()
        val silent = run(video.uri(), Conversion.Spec("mp3").encode())
        assertEquals(DownloadStatus.FAILED, silent.status)
        assertTrue(silent.error, Ffmpeg.NO_STREAM in silent.error!!)

        cancelled += silent.id + 1
        assertEquals(DownloadStatus.CANCELLED, run(video.uri(), Conversion.Spec("webm").encode()).status)
        assertEquals(1, history().size)
        assertEquals("nada sobra no cache", 0, File(graph.context.cacheDir, "convert").listFiles().orEmpty().size)
    }
}
