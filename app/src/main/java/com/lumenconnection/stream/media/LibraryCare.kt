package com.lumenconnection.stream.media

import android.content.Context
import android.net.Uri
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.library.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Cuidados com a biblioteca que precisam abrir os arquivos. */
object LibraryCare {

    /**
     * Lê duração, álbum, gênero e ano de quem ainda não tem. É o que conserta as
     * músicas que apareciam sem duração. Uma vez por música.
     */
    suspend fun fillTags(context: Context) = withContext(Dispatchers.IO) {
        val dao = Graph.db.trackDao()
        while (true) {
            val batch = dao.withoutTags(40)
            if (batch.isEmpty()) break
            for (track in batch) {
                val tags = track.mediaUri()?.let { AudioTags.read(context, it, picture = false) } ?: AudioTags()
                dao.fillTags(track.id, tags.durationMs, tags.album, tags.genre, tags.year)
            }
        }
    }

    /** Confere quais arquivos ainda abrem, acerta a marca e devolve os que sumiram. */
    suspend fun findMissing(context: Context): List<TrackEntity> = withContext(Dispatchers.IO) {
        val dao = Graph.db.trackDao()
        dao.all().filterNot { it.isRemoteOnly }.mapNotNull { track ->
            val gone = !opens(context, track.filePath.orEmpty())
            if (gone != track.missing) dao.setMissing(track.id, gone)
            track.takeIf { gone }
        }
    }

    fun opens(context: Context, path: String): Boolean =
        if ("://" !in path) File(path).isFile
        else runCatching { context.contentResolver.openAssetFileDescriptor(Uri.parse(path), "r")?.use { true } }
            .getOrNull() ?: false

    /** Nome do arquivo, para o `.m3u8`. */
    fun fileName(context: Context, track: TrackEntity): String {
        val path = track.filePath.orEmpty()
        val shown = if (path.startsWith("content://")) {
            runCatching { LocalImport.displayName(context, Uri.parse(path)) }.getOrNull()
        } else null
        return shown ?: Uri.decode(path).substringAfterLast('/').ifEmpty { "${track.artist} - ${track.title}" }
    }
}
