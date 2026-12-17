package com.lumenconnection.stream.importer

import com.lumenconnection.stream.extractor.YtDlpEngine
import com.lumenconnection.stream.metadata.SpotifyMetadata
import com.lumenconnection.stream.util.TrackNaming
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Importação de playlists de streaming.
 *
 * Spotify e YouTube chegam pelo mesmo funil: resolvem-se os metadados e monta-se
 * uma lista de candidatos que o usuário **aprova antes de qualquer download**.
 */
object PlaylistImporter {

    /** Uma faixa candidata a ser importada. */
    data class Candidate(
        val label: String,
        /** URL direta (YouTube) ou alvo `ytsearch1:` (Spotify). */
        val target: String,
        /** Falso quando a correspondência é duvidosa — a tela destaca para revisão. */
        val confident: Boolean,
        val approved: Boolean = true,
    )

    /** [name] é nulo quando o site não informou; a tela usa um nome genérico. */
    data class Result(val name: String?, val candidates: List<Candidate>)

    fun isSupported(url: String): Boolean =
        isSpotifyCollection(url) || isYouTubePlaylist(url)

    /** Uma faixa solta do Spotify é um download comum, não uma playlist. */
    fun isSpotifyCollection(url: String): Boolean =
        SpotifyMetadata.isSpotifyUrl(url) && (url.contains("/playlist/") || url.contains("/album/"))

    fun isYouTubePlaylist(url: String): Boolean =
        (url.contains("youtube.com") || url.contains("youtu.be")) &&
            Regex("""[?&]list=([A-Za-z0-9_-]+)""").find(url)
                // "RD…" são as rádios infinitas geradas a partir de um vídeo: não há
                // playlist nenhuma ali, só um link copiado com a fila junto.
                ?.let { !it.groupValues[1].startsWith("RD") } == true

    suspend fun resolve(url: String): Result = withContext(Dispatchers.IO) {
        if (SpotifyMetadata.isSpotifyUrl(url)) resolveSpotify(url) else resolveYouTube(url)
    }

    private suspend fun resolveSpotify(url: String): Result {
        val collection = SpotifyMetadata.collection(url)
        return Result(
            name = collection.name,
            candidates = collection.tracks.map { track ->
                Candidate(
                    label = track.label,
                    target = track.searchTarget,
                    // Sem artista o rótulo é só um título solto: vale revisar.
                    confident = TrackNaming.split(track.label).artist.isNotEmpty(),
                )
            },
        )
    }

    /** No YouTube as entradas são exatas: não há correspondência a adivinhar. */
    private suspend fun resolveYouTube(url: String): Result {
        val playlist = YtDlpEngine.listPlaylist(url)
        return Result(
            name = playlist.title,
            candidates = playlist.entries.map { Candidate(it.title, it.url, confident = true) },
        )
    }
}
