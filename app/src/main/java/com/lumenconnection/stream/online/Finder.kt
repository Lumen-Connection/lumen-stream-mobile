package com.lumenconnection.stream.online

import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.library.Credit
import com.lumenconnection.stream.library.CreditsEntity
import com.lumenconnection.stream.library.LibraryRepository
import com.lumenconnection.stream.library.LyricsEntity
import com.lumenconnection.stream.library.TrackEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** As buscas longas na internet: seguem enquanto o app estiver aberto, em qualquer tela. */
object Finder {
    enum class What { Lyrics, Info }

    data class Progress(val what: What, val done: Int, val total: Int, val hits: Int, val busy: Boolean? = null, val over: Boolean = false)

    data class Suggestion(val track: TrackEntity, val found: Found)

    /** Letra que não existia pode ter sido escrita depois; antes disso, não se insiste. */
    private const val ASK_AGAIN_MS = 30L * 24 * 60 * 60 * 1000

    internal var online = Online()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()

    private val _suggestions = MutableStateFlow<List<Suggestion>>(emptyList())
    /** À espera de a pessoa conferir. */
    val suggestions: StateFlow<List<Suggestion>> = _suggestions.asStateFlow()

    fun needsInfo(t: TrackEntity) = t.album.isBlank() || t.genre.isBlank() || t.year <= 0

    private fun run(what: What, tracks: List<TrackEntity>, one: suspend (TrackEntity) -> Boolean) {
        job?.cancel()
        val start = Progress(what, 0, tracks.size, 0)
        _progress.value = start
        job = scope.launch {
            var p = start
            for (track in tracks) {
                try {
                    if (one(track)) p = p.copy(hits = p.hits + 1)
                } catch (e: OnlineException) {
                    // O que já veio fica; insistir só cansaria o serviço.
                    _progress.value = p.copy(busy = e.busy, over = true)
                    return@launch
                }
                p = p.copy(done = p.done + 1)
                _progress.value = p
            }
            _progress.value = p.copy(over = true)
        }
    }

    fun lyrics(tracks: List<TrackEntity>, insist: Boolean = false) = run(What.Lyrics, tracks) { t ->
        val dao = Graph.db.knowledgeDao()
        val old = dao.lyrics(t.id) ?: LyricsEntity(t.id)
        val now = System.currentTimeMillis()
        if (old.body.isNotEmpty() || (!insist && old.askedAt > now - ASK_AGAIN_MS)) return@run false
        val body = online.lyrics(t.title, t.artist, t.durationMs)
        // A sincronização pode ter trazido a do computador durante a espera.
        val fresh = dao.lyrics(t.id) ?: old
        // Apagada nesse meio tempo: não há a quem dar a letra.
        if (Graph.db.trackDao().byId(t.id) == null) return@run false
        dao.saveLyrics(
            if (body == null || fresh.body.isNotEmpty()) fresh.copy(askedAt = now)
            else fresh.copy(body = body, origin = LyricsEntity.NET, askedAt = now)
        )
        body != null
    }

    fun info(tracks: List<TrackEntity>) {
        _suggestions.value = emptyList()
        run(What.Info, tracks) { t ->
            val found = online.song(t.title, t.artist, t.durationMs) ?: return@run false
            _suggestions.value += Suggestion(t, found)
            true
        }
    }

    fun stop() {
        job?.cancel()
        _progress.value = _progress.value?.copy(over = true)
    }

    fun dismiss() {
        if (_progress.value?.over == true) _progress.value = null
    }

    fun clearSuggestions() {
        _suggestions.value = emptyList()
    }

    /** O que mudaria na música. Sem [replace], só completa o que falta. */
    fun change(s: Suggestion, replace: Boolean): LibraryRepository.Change {
        val (t, f) = s
        fun text(now: String, new: String) = new.takeIf { it.isNotEmpty() && it != now && (replace || now.isBlank()) }
        return LibraryRepository.Change(
            title = text(t.title, f.title),
            artist = text(t.artist, f.artist),
            album = text(t.album, f.album),
            genre = text(t.genre, f.genre),
            year = f.year.takeIf { it > 0 && it != t.year && (replace || t.year <= 0) },
        )
    }

    /** Grava as escolhidas e devolve quantas mudaram e como desfazer tudo. */
    suspend fun apply(chosen: List<Suggestion>, replace: Boolean): Pair<Int, suspend () -> Unit> {
        val dao = Graph.db.knowledgeDao()
        val before = Graph.library.edit(chosen.associate { it.track.id to change(it, replace) })
        val credited = chosen.filter { it.found.credits.isNotEmpty() && Graph.db.trackDao().byId(it.track.id) != null }
        val old = credited.associate { it.track.id to dao.credits(it.track.id) }
        credited.forEach { dao.saveCredits(CreditsEntity(it.track.id, encode(it.found.credits))) }
        return (before.map { it.id } + old.keys).distinct().size to {
            Graph.library.restore(before)
            old.forEach { (id, was) ->
                if (was == null) dao.dropCredits(id)
                else if (Graph.db.trackDao().byId(id) != null) dao.saveCredits(was)
            }
        }
    }

    fun encode(credits: List<Credit>): String = Json.encodeToString(credits)
}
