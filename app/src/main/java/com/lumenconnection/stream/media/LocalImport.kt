package com.lumenconnection.stream.media

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.lumenconnection.stream.library.Origin
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.util.TextUtils
import com.lumenconnection.stream.util.TrackNaming
import kotlin.random.Random

/**
 * Importação de áudio do próprio aparelho, equivalente ao arrastar-e-soltar do
 * `src/pages/addmusicpage.cpp`.
 *
 * Regra inviolável herdada do desktop: **o app nunca move nem copia o arquivo do
 * usuário**. Guardamos o URI do SAF com permissão persistente e tocamos dali —
 * o arquivo continua onde o dono o deixou.
 */
object LocalImport {

    /** Mesmas extensões aceitas pelo desktop (`src/widgets/mediatools.h`). */
    val SUPPORTED_EXTENSIONS = setOf(
        "opus", "webm", "m4a", "mp3", "ogg", "oga", "flac", "wav", "aac",
    )

    val MIME_FILTER = arrayOf("audio/*", "application/ogg", "video/webm")

    fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }

    /**
     * Monta a faixa a partir de um URI escolhido pelo usuário, tomando a
     * permissão persistente para que ela continue tocável depois de reiniciar.
     */
    fun buildTrack(context: Context, uri: Uri, unknownArtist: String): TrackEntity? {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }

        val name = displayName(context, uri) ?: uri.lastPathSegment ?: return null
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension.isNotEmpty() && extension !in SUPPORTED_EXTENSIONS) return null

        // Etiquetas do arquivo primeiro; o nome dele só quando elas faltam.
        val tags = AudioTags.read(context, uri)
        val (artist, title) = TrackNaming.resolve(
            title = name.substringBeforeLast('.', name),
            track = tags.title,
            artist = tags.artist,
        )
        val finalArtist = artist.ifBlank { unknownArtist }
        val now = System.currentTimeMillis()
        val (c1, c2) = randomGradient()

        return TrackEntity(
            title = title,
            artist = finalArtist,
            filePath = uri.toString(),
            durationMs = tags.durationMs,
            coverColor1 = c1,
            coverColor2 = c2,
            coverPath = tags.picture?.let { CoverStore.save(context, it) }.orEmpty(),
            addedAt = now,
            searchKey = TextUtils.searchKey(title, finalArtist),
            origin = Origin.LOCAL,
            album = tags.album,
            genre = tags.genre,
            year = tags.year,
            tagsRead = true,
        )
    }

    val GRADIENTS = listOf(
        "#e8a44a" to "#d45d5d",
        "#4aa8e8" to "#5d7fd4",
        "#6bcf7f" to "#3fa16a",
        "#c084fc" to "#7b5cd6",
        "#ff5722" to "#c1440e",
        "#f06292" to "#d4145d",
        "#4dd0e1" to "#0097a7",
        "#ffb74d" to "#f57c00",
    )

    /** Gradiente sorteado para a capa de quem não tem imagem. */
    fun randomGradient(rng: Random = Random.Default): Pair<String, String> = GRADIENTS.random(rng)
}
