package com.lumenconnection.stream.library

import androidx.room.withTransaction
import com.lumenconnection.stream.config.SettingsRepository
import com.lumenconnection.stream.db.MediaItem
import com.lumenconnection.stream.media.LocalImport
import com.lumenconnection.stream.util.PositionGap
import com.lumenconnection.stream.util.TextUtils
import com.lumenconnection.stream.util.TrackNaming

/**
 * Operações que envolvem mais de um DAO, no espírito do facade `TrackModel` do
 * desktop. Os composables continuam lendo Flows direto dos DAOs; só as escritas
 * compostas passam por aqui.
 */
class LibraryRepository(private val db: LibraryDatabase) {

    private val tracks get() = db.trackDao()
    private val playlists get() = db.playlistDao()
    private val links get() = db.playlistTrackDao()

    // --- Playlists ---

    suspend fun createPlaylist(
        name: String,
        color1: String? = null,
        color2: String? = null,
        image: String = "",
    ): Long {
        val (c1, c2) = if (color1 != null && color2 != null) color1 to color2
        else LocalImport.randomGradient()
        return playlists.insert(
            PlaylistEntity(
                name = name,
                searchName = TextUtils.normalized(name),
                coverColor1 = c1,
                coverColor2 = c2,
                coverImagePath = image,
                dirName = sanitizeDirName(name),
                createdAt = System.currentTimeMillis(),
                origin = Origin.LOCAL,
                clientKey = java.util.UUID.randomUUID().toString(),
            )
        )
    }

    /**
     * Renomear **não** muda `dirName`, como no desktop: a pasta em disco é
     * estável para não invalidar caminhos já gravados.
     */
    suspend fun renamePlaylist(id: Long, newName: String) {
        val current = playlists.byId(id) ?: return
        playlists.update(
            current.copy(name = newName, searchName = TextUtils.normalized(newName))
        )
    }

    /**
     * O nome é único. Reimportar a mesma playlist, ou importar outra de nome
     * igual, ganha um sufixo em vez de falhar no meio.
     */
    suspend fun freeName(wanted: String): String {
        var candidate = wanted
        var n = 2
        while (playlists.byName(candidate) != null) candidate = "$wanted (${n++})"
        return candidate
    }

    suspend fun setPlaylistCover(id: Long, color1: String, color2: String, imagePath: String = "") {
        val current = playlists.byId(id) ?: return
        playlists.update(
            current.copy(coverColor1 = color1, coverColor2 = color2, coverImagePath = imagePath)
        )
    }

    /**
     * Apagar a playlist não apaga as faixas — elas viram avulsas, exatamente
     * como o desktop avisa no diálogo de confirmação. A cascata do
     * `playlist_tracks` cuida só dos vínculos.
     */
    suspend fun deletePlaylist(id: Long) = playlists.deleteById(id)

    // --- Vínculos playlist ↔ faixa ---

    suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        // Quem já está na playlist fica onde está, em vez de pular para o fim.
        if (playlistId in links.playlistsOf(trackId)) return
        val position = PositionGap.nextAfter(playlists.maxPosition(playlistId))
        links.insert(
            PlaylistTrackEntity(
                playlistId = playlistId,
                trackId = trackId,
                position = position,
                addedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) =
        links.remove(playlistId, trackId)

    suspend fun playlistsOf(trackId: Long): Set<Long> = links.playlistsOf(trackId).toSet()

    /**
     * Move uma faixa para uma nova posição na ordenação manual.
     *
     * Tenta inserir no vão entre os vizinhos; se o vão fechou, renormaliza a
     * playlist inteira em múltiplos de 1024 — a mesma estratégia do desktop.
     */
    suspend fun moveTrack(playlistId: Long, trackId: Long, targetIndex: Int) {
        val rows = links.orderedPositions(playlistId)
        val positions = rows.associate { it.trackId to it.position }

        val ordered = rows.map { it.trackId }.toMutableList()
        val from = ordered.indexOf(trackId)
        if (from < 0) return

        ordered.removeAt(from)
        val clamped = targetIndex.coerceIn(0, ordered.size)
        ordered.add(clamped, trackId)

        val prevId = ordered.getOrNull(clamped - 1)
        val nextId = ordered.getOrNull(clamped + 1)
        val prev = prevId?.let { positions[it] } ?: 0L
        val next = nextId?.let { positions[it] }

        val newPosition = when {
            // Foi para o fim: basta um vão depois do maior.
            next == null -> PositionGap.nextAfter(positions.values.maxOrNull() ?: 0L)
            // Foi para o começo: metade da posição do primeiro.
            prevId == null -> if (next > 1) next / 2 else -1L
            else -> PositionGap.between(prev, next)
        }

        // Vão fechado: redistribui a playlist inteira, como o desktop.
        if (newPosition <= 0) {
            links.renormalise(playlistId, ordered)
        } else {
            links.setPosition(playlistId, trackId, newPosition)
        }
    }

    // --- Faixas ---

    /**
     * Um download de áudio entra na biblioteca. Baixar de novo o mesmo arquivo
     * não duplica a faixa: só garante que ela está na playlist pedida.
     */
    suspend fun addDownloaded(
        name: TrackNaming.Name,
        path: String,
        durationMs: Long,
        cover: String,
        playlistId: Long? = null,
        liked: Boolean = false,
        addedAt: Long = System.currentTimeMillis(),
    ): Long {
        val (c1, c2) = LocalImport.randomGradient()
        val id = tracks.byPath(path)?.id ?: tracks.insert(
            TrackEntity(
                title = name.title,
                artist = name.artist,
                filePath = path,
                durationMs = durationMs,
                coverColor1 = c1,
                coverColor2 = c2,
                coverPath = cover,
                ownerPlaylistId = playlistId,
                liked = liked,
                likedAt = if (liked) addedAt else 0,
                addedAt = addedAt,
                searchKey = TextUtils.searchKey(name.title, name.artist),
                origin = Origin.DOWNLOAD,
                downloadState = DownloadState.DONE,
            )
        )
        // A playlist pode ter sido apagada enquanto a fila andava.
        if (playlistId != null && playlists.byId(playlistId) != null) addTrackToPlaylist(playlistId, id)
        return id
    }

    /** Áudios baixados antes da 2.0, que só existiam no histórico de downloads. */
    suspend fun importHistory(items: List<MediaItem>) = items.forEach { item ->
        addDownloaded(
            name = TrackNaming.resolve(item.title, item.uploader),
            path = item.contentUri,
            durationMs = (item.durationSec ?: 0) * 1000,
            cover = item.thumbnailUrl.orEmpty(),
            liked = item.favorite,
            addedAt = item.createdAt,
        )
    }

    /** Devolve a capa que saiu, para o arquivo dela ser apagado. */
    suspend fun editTrack(trackId: Long, title: String, artist: String, coverPath: String): String? {
        val before = tracks.byId(trackId) ?: return null
        tracks.editTags(trackId, title, artist, TextUtils.searchKey(title, artist), coverPath)
        return before.coverPath.takeIf { it.isNotBlank() && it != coverPath }
    }

    /** O que mudar em várias músicas de uma vez. Nulo deixa como está. */
    data class Change(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val genre: String? = null,
        val year: Int? = null,
    )

    /** Grava as mudanças e devolve como as músicas estavam, para [restore]. */
    suspend fun edit(changes: Map<Long, Change>): List<TrackEntity> = db.withTransaction {
        changes.mapNotNull { (id, c) ->
            val before = tracks.byId(id) ?: return@mapNotNull null
            val title = c.title?.trim()?.ifEmpty { null } ?: before.title
            val artist = c.artist?.trim() ?: before.artist
            val after = before.copy(
                title = title,
                artist = artist,
                album = c.album?.trim() ?: before.album,
                genre = c.genre?.trim() ?: before.genre,
                year = c.year ?: before.year,
                searchKey = TextUtils.searchKey(title, artist),
                // Só nome e artista brigam com o que vem do computador.
                localEdit = before.localEdit || title != before.title || artist != before.artist,
            )
            if (after == before) return@mapNotNull null
            tracks.update(after)
            before
        }
    }

    /** Desfaz [edit]. Mexe só no que ele muda: a música pode ter tocado nesse meio tempo. */
    suspend fun restore(before: List<TrackEntity>) = db.withTransaction {
        before.forEach { b ->
            val now = tracks.byId(b.id) ?: return@forEach
            tracks.update(
                now.copy(
                    title = b.title, artist = b.artist, album = b.album, genre = b.genre, year = b.year,
                    searchKey = b.searchKey, localEdit = b.localEdit,
                )
            )
        }
    }

    // --- Som, letra e semana ---

    /** Põe a playlist na ordem [ids]; devolve como estava, para desfazer. */
    suspend fun reorder(playlistId: Long, ids: List<Long>): suspend () -> Unit {
        val order = links.orderedTrackIds(playlistId)
        val mode = playlists.byId(playlistId)?.sortMode ?: SortMode.CUSTOM
        links.renormalise(playlistId, ids)
        playlists.setSortMode(playlistId, SortMode.CUSTOM)
        return {
            links.renormalise(playlistId, order)
            playlists.setSortMode(playlistId, mode)
        }
    }

    /** Tradução colada pela pessoa; vazia a tira. */
    suspend fun setTranslation(trackId: Long, text: String) {
        val dao = db.knowledgeDao()
        dao.saveLyrics((dao.lyrics(trackId) ?: LyricsEntity(trackId)).copy(translation = text.trim(), ownTranslation = true))
    }

    /** "Sua semana", a mesma até a próxima segunda. */
    suspend fun week(settings: SettingsRepository, now: Long): List<Long> {
        val monday = Week.monday(now)
        settings.week().takeIf { it.first == monday && it.second.size >= Week.SIZE }?.let { return it.second }
        val plays = db.knowledgeDao().playsSince(now - Week.WINDOW).groupBy { it.trackId }.mapValues { (_, l) -> l.sumOf { it.plays } }
        val ids = Week.build(tracks.all(), plays.filterValues { it > 0 }, now).map { it.id }
        settings.setWeek(monday, ids)
        return ids
    }

    // --- Artistas ---

    /**
     * Guarda uma correção de artista e devolve como desfazê-la. O texto da música
     * nunca muda.
     */
    suspend fun fixArtist(name: String, kind: String, value: String): suspend () -> Unit {
        val dao = db.extrasDao()
        val key = Artists.key(name)
        val before = dao.artistRule(key, kind)
        dao.setArtistRule(ArtistRuleEntity(key, kind, value))
        return { if (before != null) dao.setArtistRule(before) else dao.dropArtistRule(key, kind) }
    }

    // --- Conserto ---

    /**
     * Junta a mesma música em uma só: as outras deixam para [keep] as reproduções, a
     * curtida e as playlists, e saem da lista. Nenhum arquivo é apagado.
     */
    suspend fun merge(keep: Long, others: List<Long>) = db.withTransaction {
        var best = tracks.byId(keep) ?: return@withTransaction
        for (gone in others.filter { it != keep }.mapNotNull { tracks.byId(it) }) {
            val liked = best.liked || gone.liked
            best = best.copy(
                playCount = best.playCount + gone.playCount,
                pendingPlayDelta = best.pendingPlayDelta + gone.playCount,
                lastPlayedAt = maxOf(best.lastPlayedAt, gone.lastPlayedAt),
                addedAt = minOf(best.addedAt, gone.addedAt),
                likeDirty = best.likeDirty || liked != best.liked,
                liked = liked,
                likedAt = maxOf(best.likedAt, gone.likedAt),
                coverPath = best.coverPath.ifBlank { gone.coverPath },
            )
            // A letra e os créditos da que sai completam a que fica.
            val know = db.knowledgeDao()
            if (know.lyrics(keep)?.body.isNullOrEmpty()) {
                know.lyrics(gone.id)?.takeIf { it.body.isNotEmpty() }?.let { know.saveLyrics(it.copy(trackId = keep)) }
            }
            if (know.credits(keep) == null) know.credits(gone.id)?.let { know.saveCredits(it.copy(trackId = keep)) }
            links.all().filter { it.trackId == gone.id && it.playlistId !in links.playlistsOf(keep) }
                .forEach { links.insert(it.copy(trackId = keep)) }
            tracks.deleteById(gone.id)
        }
        tracks.update(best)
    }

    /**
     * Uma música que a pessoa acabou de escolher no aparelho. Se é uma que tinha
     * sumido, ela volta com curtidas, playlists e reproduções; se já existe, nada muda.
     */
    suspend fun addOrRelink(track: TrackEntity): Long {
        track.filePath?.let { tracks.byPath(it) }?.let {
            if (it.missing) tracks.setMissing(it.id, false)
            return it.id
        }
        fun name(t: TrackEntity) = TitleCleaner.clean(t.title, t.artist).let { (t, a) -> Artists.key("$a $t") }
        val lost = tracks.all().filter { it.missing && it.origin != Origin.SYNC && name(it) == name(track) }
            .singleOrNull { it.durationMs == 0L || track.durationMs == 0L || kotlin.math.abs(it.durationMs - track.durationMs) <= 2_500 }
        if (lost == null) return tracks.insert(track)
        tracks.update(lost.copy(filePath = track.filePath, missing = false, tagsRead = false))
        return lost.id
    }

    /**
     * Remove a faixa da biblioteca. O arquivo em si não é tocado — para faixas
     * locais ele nem pertence ao app (é um URI do SAF).
     */
    suspend fun deleteTrack(trackId: Long) = tracks.deleteById(trackId)

    suspend fun toggleLike(trackId: Long) {
        val track = tracks.byId(trackId) ?: return
        tracks.setLiked(trackId, !track.liked, System.currentTimeMillis())
    }

    private fun sanitizeDirName(name: String): String =
        name.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { "playlist" }
}
