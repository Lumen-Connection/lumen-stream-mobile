package com.lumenconnection.stream.convert

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.imageio.ImageIO

class ConversionTest {

    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `pedido vai e volta pela fila`() {
        val spec = Conversion.Spec("gif", listOf("320", "8"))
        assertEquals(spec, Conversion.Spec.parse(spec.encode()))
        assertEquals(Conversion.Spec("mp3"), Conversion.Spec.parse(Conversion.Spec("mp3").encode()))
        assertNull(Conversion.Spec.parse("AUDIO_BEST"))
    }

    @Test
    fun `selecao misturada so oferece o que serve a todos`() {
        assertTrue("mp4" in Conversion.formatsFor(listOf("GIF")))
        assertFalse("mp4" in Conversion.formatsFor(listOf("gif", "png")))
        assertEquals(listOf("mp3", "m4a", "wav"), Conversion.formatsFor(listOf("flac", "mp4")))
        assertEquals(emptyList<String>(), Conversion.formatsFor(listOf("mp4", "docx")))
        assertEquals(emptyList<String>(), Conversion.formatsFor(emptyList()))
    }

    @Test
    fun `le a duracao e o motivo da falha`() {
        assertEquals(3723.5, Ffmpeg.duration("  Duration: 01:02:03.50, start: 0.0")!!, 0.001)
        assertNull(Ffmpeg.duration("  Duration: N/A, bitrate: N/A"))
        assertEquals("a causa", Ffmpeg.reason(listOf("a causa", "Conversion failed!")))
    }

    /**
     * Converte de verdade cada entrada em cada saída oferecida. Precisa de um ffmpeg
     * no computador: `LUMEN_FFMPEG=C:/…/ffmpeg.exe ./gradlew testDebugUnitTest`.
     */
    @Test
    fun `toda saida oferecida converte mesmo`() = runBlocking {
        val ffmpeg = System.getenv("LUMEN_FFMPEG")?.let(::File)
        assumeTrue(ffmpeg != null)
        val engine = Ffmpeg(ffmpeg!!)
        val dir = tmp.root

        fun make(name: String, vararg args: String): File {
            val file = File(dir, name)
            val command = listOf(ffmpeg.path, "-loglevel", "error", "-nostdin", "-y") + args + file.path
            val p = ProcessBuilder(command).redirectErrorStream(true).start()
            val log = p.inputStream.bufferedReader().readText()
            check(p.waitFor() == 0) { "$name: $log" }
            return file
        }
        val video = arrayOf("-f", "lavfi", "-i", "testsrc=s=321x241:r=25:d=1.5")
        val tone = arrayOf("-f", "lavfi", "-i", "sine=d=1.5")
        val surround = arrayOf("-f", "lavfi", "-i", "anullsrc=channel_layout=5.1(side):sample_rate=48000")
        val clear = arrayOf(
            "-f", "lavfi", "-i", "color=c=black@0.0:s=161x121,format=rgba,drawbox=20:20:60:60:lime@1:fill:replace=1",
            "-frames:v", "1",
        )
        val photo = arrayOf("-f", "lavfi", "-i", "testsrc2=s=641x361", "-frames:v", "1")
        val inputs = buildList {
            listOf("mp3", "m4a", "opus", "ogg", "wav", "flac", "aiff", "wma", "tta", "wv", "mka").forEach { add(make("a.$it", *tone)) }
            listOf("ac3", "dts").forEach { add(make("s.$it", *surround, "-t", "1", "-strict", "-2")) }
            add(make("v.mp4", *video, *tone, "-vf", "scale=322:242", "-pix_fmt", "yuv420p10le", "-c:v", "libx265"))
            add(make("v.mkv", *video, *tone))
            add(make("v.webm", *video, *tone, "-pix_fmt", "yuv420p"))
            listOf("avi", "mov", "flv", "wmv", "ts").forEach { add(make("v.$it", *video, *tone, "-ar", "44100")) }
            add(make("v.3gp", "-f", "lavfi", "-i", "testsrc=s=352x288:d=1", "-c:v", "h263"))
            add(make("t.png", *clear))
            add(make("anim.gif", "-f", "lavfi", "-i", "testsrc=s=161x121:r=5:d=1"))
            listOf("jpg", "webp", "bmp", "tiff", "tga", "jp2").forEach { add(make("i.$it", *photo)) }
            add(make("i.avif", *photo, "-pix_fmt", "yuv420p", "-c:v", "libaom-av1", "-still-picture", "1", "-cpu-used", "8"))
        }
        assertEquals(emptyList<String>(), inputs.filter { Conversion.kindOf(it.extension) == null }.map { it.name })

        val problems = mutableListOf<String>()
        var count = 0
        for (input in inputs) {
            val silent = input.name in setOf("v.3gp")
            val specs = Conversion.formatsFor(listOf(input.extension)).filter { it != "pdf" }.flatMap { format ->
                val sizes = Conversion.Spec(format, listOf("480"))
                when {
                    format in Conversion.VIDEO_OUT -> listOf(Conversion.Spec(format), sizes, Conversion.Spec(format, listOf(Conversion.SMALL)))
                    format == "gif" -> listOf(Conversion.Spec(format), Conversion.Spec(format, listOf("0", "24")))
                    else -> listOf(Conversion.Spec(format))
                }
            }
            for (spec in specs) {
                count++
                val label = "${input.name} → ${spec.encode()}"
                val out = File(dir, "out-$count.${spec.format}")
                try {
                    engine.run(input, Conversion.args(input.extension, spec), out)
                    val back = File(dir, "back-$count.png")
                    if (spec.format !in Conversion.AUDIO_OUT) {
                        // Reabre o resultado; no AVIF a transparência é outro fluxo.
                        val alpha = spec.format == "avif" && input.name == "t.png"
                        val merge = if (alpha) listOf("-filter_complex", "[0:v:0][0:v:1]alphamerge") else emptyList()
                        engine.run(out, merge + listOf("-frames:v", "1", "-update", "1"), back)
                        val image = ImageIO.read(back)
                        val keepsAlpha = spec.format in setOf("png", "webp", "avif", "gif", "tiff", "ico")
                        if (input.name == "t.png" && keepsAlpha && image.getRGB(2, 2) ushr 24 != 0) problems += "$label: perdeu a transparência"
                        if (input.name == "t.png" && spec.format == "jpg" && image.getRGB(2, 2) and 0xFF < 250) problems += "$label: fundo não é branco"
                        if (image.width < 100) problems += "$label: ${image.width}x${image.height}"
                    } else {
                        engine.run(out, listOf("-f", "wav"), back)
                    }
                } catch (e: Exception) {
                    val expected = silent && e.message.orEmpty().contains(Ffmpeg.NO_STREAM)
                    if (!expected) problems += "$label: ${e.message}"
                }
            }
        }
        println("$count conversões, ${problems.size} com problema")
        assertEquals("", problems.joinToString("\n"))
    }
}
