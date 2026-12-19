package com.lumenconnection.stream.convert

import android.content.Context
import com.lumenconnection.stream.LumenApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** O ffmpeg que já vem com o yt-dlp, chamado direto. */
class Ffmpeg(private val binary: File, private val environment: Map<String, String> = emptyMap()) {

    class Cancelled : IOException("cancelled")

    /**
     * Converte [input] em [output]. [args] é o que vai entre os dois. Encerra o
     * processo se a corrotina for cancelada ou [isCancelled] passar a valer.
     */
    suspend fun run(
        input: File,
        args: List<String>,
        output: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float) -> Unit = {},
    ): Unit = withContext(Dispatchers.IO) {
        val command = listOf(
            binary.path, "-hide_banner", "-nostdin", "-y", "-nostats", "-progress", "pipe:1", "-i", input.path,
        ) + args + output.path
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .apply { environment().putAll(environment) }
            .start()
        val log = ArrayDeque<String>()
        try {
            var duration = 0.0
            process.inputStream.bufferedReader().forEachLine { line ->
                ensureActive()
                if (isCancelled()) throw Cancelled()
                val done = OUT_TIME.matchEntire(line)?.groupValues?.get(1)?.toLongOrNull()
                when {
                    done != null -> if (duration > 0) onProgress((done / 1e6 / duration).toFloat().coerceIn(0f, 1f))
                    PROGRESS.matches(line) -> Unit
                    else -> {
                        if (duration == 0.0) duration = duration(line) ?: 0.0
                        if (line.isNotBlank()) log.addLast(line.trim())
                        if (log.size > 40) log.removeFirst()
                    }
                }
            }
            val code = process.waitFor()
            if (isCancelled()) throw Cancelled()
            if (code != 0 || output.length() == 0L) throw IOException(reason(log))
        } catch (e: Throwable) {
            process.destroy()
            output.delete()
            throw e
        }
    }

    /** Só analisa: devolve o que o ffmpeg escreveu sobre o áudio de [input]. */
    suspend fun analyze(input: File, filter: String): String = withContext(Dispatchers.IO) {
        val command = listOf(
            binary.path, "-hide_banner", "-nostdin", "-nostats", "-i", input.path,
            "-map", "0:a:0", "-af", filter, "-f", "null", "-",
        )
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .apply { environment().putAll(environment) }
            .start()
        try {
            val log = StringBuilder()
            process.inputStream.bufferedReader().forEachLine { line ->
                ensureActive()
                log.appendLine(line)
            }
            if (process.waitFor() != 0) throw IOException(reason(log.lines().takeLast(40)))
            log.toString()
        } finally {
            process.destroy()
        }
    }

    companion object {
        private val OUT_TIME = Regex("out_time_us=(-?\\d+)")
        private val PROGRESS = Regex("[a-z0-9_]+=.*")
        private val DURATION = Regex("Duration: (\\d+):(\\d+):([\\d.]+)")
        const val NO_STREAM = "does not contain any stream"

        /** Os testes usam o ffmpeg do computador. */
        internal var override: Ffmpeg? = null

        internal fun duration(line: String): Double? = DURATION.find(line)?.destructured?.let { (h, m, s) ->
            h.toInt() * 3600 + m.toInt() * 60 + s.toDouble()
        }

        /** A última linha do ffmpeg costuma ser só "Conversion failed!". */
        internal fun reason(log: List<String>): String =
            log.lastOrNull { NO_STREAM in it } ?: log.lastOrNull { it != "Conversion failed!" } ?: "ffmpeg failed"

        suspend fun get(context: Context): Ffmpeg {
            override?.let { return it }
            // A mesma inicialização que extrai o Python extrai as bibliotecas do ffmpeg.
            (context.applicationContext as LumenApp).awaitYtDlp()
            val packages = File(context.noBackupFilesDir, "youtubedl-android/packages")
            return Ffmpeg(
                File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so"),
                mapOf(
                    "LD_LIBRARY_PATH" to listOf("ffmpeg", "python").joinToString(":") { "$packages/$it/usr/lib" },
                    "TMPDIR" to context.cacheDir.path,
                ),
            )
        }
    }
}
