package com.lumenconnection.stream.player

import android.content.Context
import android.net.Uri
import com.lumenconnection.stream.convert.Ffmpeg
import com.lumenconnection.stream.library.TrackEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class Loudness(val lufs: Float, val peakDb: Float)

/** Lê o resumo do filtro `ebur128`. Silêncio não tem volume a corrigir. */
fun parseLoudness(log: String): Loudness? {
    val start = log.lastIndexOf("Summary:")
    if (start < 0) return null
    val lines = log.substring(start).lines().map { it.trim() }
    fun number(key: String) = lines.firstOrNull { it.startsWith(key) }
        ?.removePrefix(key)?.trim()?.substringBefore(' ')?.toFloatOrNull()?.takeIf { it.isFinite() }
    val lufs = number("I:")?.takeIf { it > -69f } ?: return null
    return Loudness(lufs, number("Peak:") ?: 0f)
}

/**
 * Mede o volume de cada música com o ffmpeg do app e guarda em `loudness.json`:
 * cada arquivo é medido uma vez só.
 */
class LoudnessStore(private val context: Context) {
    @Serializable
    private data class Saved(val length: Long, val loudness: Loudness)

    private val file = File(context.filesDir, "loudness.json")
    private val saved = ConcurrentHashMap<String, Saved>()
    private val failed = ConcurrentHashMap.newKeySet<String>()
    private val turn = Mutex()

    init {
        runCatching { Json.decodeFromString<Map<String, Saved>>(file.readText()) }
            .getOrNull()?.let(saved::putAll)
    }

    /** O que já se sabe, sem esperar. */
    fun peek(track: TrackEntity): Loudness? = track.filePath?.let { saved[it]?.loudness }

    suspend fun of(track: TrackEntity): Loudness? = withContext(Dispatchers.IO) {
        val path = track.filePath?.takeIf { it.isNotBlank() } ?: return@withContext null
        // Uma medida por vez: duas juntas só disputam o processador.
        turn.withLock {
            val length = length(path)
            saved[path]?.takeIf { it.length == length }?.let { return@withContext it.loudness }
            if (path in failed) return@withContext null
            val found = try {
                measure(path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (found == null) {
                failed.add(path)
            } else {
                saved[path] = Saved(length, found)
                runCatching { file.writeText(Json.encodeToString<Map<String, Saved>>(HashMap(saved))) }
            }
            found
        }
    }

    private fun length(path: String): Long = if ("://" in path) {
        runCatching { context.contentResolver.openFileDescriptor(Uri.parse(path), "r")?.use { it.statSize } }
            .getOrNull() ?: -1L
    } else {
        File(path).length()
    }

    private suspend fun measure(path: String): Loudness? {
        // O ffmpeg não abre "content://": mede uma cópia temporária.
        val copy = if ("://" in path) File.createTempFile("medir", ".audio", context.cacheDir) else null
        try {
            if (copy != null) {
                context.contentResolver.openInputStream(Uri.parse(path))?.use { input ->
                    copy.outputStream().use { input.copyTo(it) }
                } ?: return null
            }
            val log = Ffmpeg.get(context).analyze(copy ?: File(path), "ebur128=peak=sample:framelog=verbose")
            return parseLoudness(log)
        } finally {
            copy?.delete()
        }
    }
}
