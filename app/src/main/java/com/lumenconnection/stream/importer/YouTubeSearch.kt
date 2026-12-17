package com.lumenconnection.stream.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/**
 * Acha no YouTube o vídeo que corresponde a "Artista - Título".
 *
 * O `ytsearch1` do yt-dlp pega o primeiro resultado seja ele qual for — cover,
 * ao vivo, reação. Aqui os primeiros resultados são pontuados por [MatchScore] e,
 * de quebra, a busca pelo NewPipe dispensa subir o Python inteiro.
 */
object YouTubeSearch {

    private const val CANDIDATES = 8

    data class Hit(val url: String, val title: String, val channel: String, val seconds: Long)

    suspend fun best(artist: String, title: String): String? = withContext(Dispatchers.IO) {
        val query = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ")
        val service = ServiceList.YouTube
        val handler = service.searchQHFactory
            .fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
        val hits = SearchInfo.getInfo(service, handler).relatedItems
            .filterIsInstance<StreamInfoItem>()
            .take(CANDIDATES)
            .map { Hit(it.url, it.name.orEmpty(), it.uploaderName.orEmpty(), it.duration) }
        pick(artist, title, hits)?.url
    }

    /** O mais bem pontuado; no empate vale a ordem de relevância do YouTube. */
    fun pick(artist: String, title: String, hits: List<Hit>): Hit? =
        hits.maxByOrNull { MatchScore.score(title, artist, 0, it.title, it.channel, it.seconds).score }
}
