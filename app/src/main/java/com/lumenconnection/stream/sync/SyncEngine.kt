package com.lumenconnection.stream.sync

import androidx.annotation.StringRes
import com.lumenconnection.stream.R
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import com.lumenconnection.stream.config.DesktopPlayback
import com.lumenconnection.stream.media.AudioTags
import com.lumenconnection.stream.media.CoverStore
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.library.CreditsEntity
import com.lumenconnection.stream.library.DownloadState
import com.lumenconnection.stream.library.LyricsEntity
import com.lumenconnection.stream.library.PlayEntity
import com.lumenconnection.stream.library.SongFactsEntity
import com.lumenconnection.stream.library.Origin
import com.lumenconnection.stream.library.PlaylistEntity
import com.lumenconnection.stream.library.PlaylistTrackEntity
import com.lumenconnection.stream.library.SortMode
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.media.AudioStorage
import com.lumenconnection.stream.util.TextUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException

/**
 * Motor de sincronização: envia o estado local, puxa o snapshot e reconcilia.
 *
 * Ordem deliberada — **push antes de pull**: assim o snapshot já volta
 * refletindo o que acabou de subir, e o celular converge num passo só.
 *
 * O desktop é a fonte da verdade: entidades com `origin = SYNC` são criadas,
 * atualizadas e apagadas conforme o snapshot; as locais e as baixadas aqui
 * nunca são tocadas.
 */
object SyncEngine {

    private const val TAG = "SyncEngine"

    sealed interface State {
        data object Idle : State
        data object Pushing : State
        data object Pulling : State
        data class Downloading(val done: Int, val total: Int) : State
        data class Done(val at: Long) : State
        data class Failed(val reason: Reason) : State
    }

    /** Por que parou, com o que a pessoa pode fazer. */
    enum class Reason(@param:StringRes val text: Int) {
        UNAUTHORIZED(R.string.sync_revoked),
        PROTOCOL(R.string.sync_proto_mismatch),
        NETWORK(R.string.sync_unreachable),
        UNKNOWN(R.string.sync_unreachable),
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val running = AtomicBoolean(false)

    /**
     * Um de cada vez a mexer nos arquivos das faixas: a sincronização, que solta entre
     * uma faixa e outra, e o toque numa que só está no computador, que entra aí.
     */
    private val files = Mutex()

    sealed interface Fetch {
        /** O áudio está aqui. */
        data class Ready(val track: TrackEntity) : Fetch
        /** Não há computador pareado de onde trazer. */
        data object Unpaired : Fetch
        data object Unreachable : Fetch
        /** O computador respondeu, mas a faixa não veio. */
        data object Failed : Fetch
    }

    /** Traz do computador o áudio de uma faixa só, para tocar agora. */
    suspend fun fetch(context: Context, trackId: Long): Fetch = withContext(Dispatchers.IO) {
        val dao = Graph.db.trackDao()
        val asked = dao.byId(trackId) ?: return@withContext Fetch.Failed
        if (!asked.isRemoteOnly) return@withContext Fetch.Ready(asked)
        val remoteId = asked.remoteId ?: return@withContext Fetch.Unpaired
        val paired = Graph.settings.pairedServer.first() ?: return@withContext Fetch.Unpaired
        val server = AutoSync.locate(paired) ?: return@withContext Fetch.Unreachable
        try {
            files.withLock {
                // A sincronização pode tê-la trazido, ou apagado, durante a espera.
                val track = dao.byId(trackId) ?: return@withContext Fetch.Failed
                if (track.isRemoteOnly) {
                    val destination = destinationOf(context, track, remoteId)
                    val stamp = SyncApi(server.host, server.port, server.token).downloadCurrent(remoteId, destination)
                    dao.setFileStamp(trackId, stamp.size, stamp.mtime)
                    adopt(context, track, destination)
                }
            }
            dao.byId(trackId)?.let { Fetch.Ready(it) } ?: Fetch.Failed
        } catch (e: SyncUnauthorizedException) {
            Graph.settings.clearPairedServer()
            Fetch.Unpaired
        } catch (e: java.io.IOException) {
            Log.w(TAG, "${asked.title} não desceu", e)
            Fetch.Failed
        }
    }

    private suspend fun destinationOf(context: Context, track: TrackEntity, remoteId: Long): File {
        val playlistId = Graph.db.playlistTrackDao().playlistsOf(track.id).firstOrNull()
        val dirName = playlistId?.let { Graph.db.playlistDao().byId(it)?.dirName }
        return File(
            AudioStorage.playlistDir(context, dirName),
            // O id evita que duas faixas homônimas disputem o mesmo arquivo.
            safeFileName("${track.artist} - ${track.title}") + " [$remoteId].audio",
        )
    }

    private suspend fun adopt(context: Context, track: TrackEntity, file: File) {
        val dao = Graph.db.trackDao()
        dao.markDownloaded(track.id, file.absolutePath)
        // O computador embute a capa no arquivo; é dele que ela sai.
        if (!track.localEdit) AudioTags.read(context, Uri.fromFile(file)).picture
            ?.let { CoverStore.save(context, it) }
            ?.let { dao.setCover(track.id, it) }
    }

    /**
     * Roda uma sincronização inteira; o desfecho fica em [state]. Devolve falso só
     * quando já havia outra em curso, que continua dona do serviço.
     */
    suspend fun syncNow(context: Context): Boolean {
        if (!running.compareAndSet(false, true)) return false
        // Limpa o resultado anterior antes de qualquer espera.
        _state.value = State.Pushing
        try {
            val settings = Graph.settings
            val server = settings.pairedServer.first() ?: run {
                _state.value = State.Failed(Reason.UNAUTHORIZED)
                return true
            }

            val api = SyncApi(server.host, server.port, server.token)
            val deviceId = settings.deviceId()

            _state.value = State.Pushing
            pushLocalState(api, deviceId)

            _state.value = State.Pulling
            val snapshot = api.library()
            files.withLock { applySnapshot(context, snapshot) }
            pullExtras(api)

            // Guarda onde o desktop parou, para oferecer "continuar de onde
            // parou no PC". Só o estado desce — o celular nunca manda o seu.
            val remote = snapshot.playbackState
            settings.saveDesktopPlayback(
                if (remote == null || remote.currentTrackId <= 0) null
                else DesktopPlayback(
                    trackRemoteId = remote.currentTrackId,
                    positionMs = remote.positionMs,
                    contextName = remote.contextName,
                )
            )

            downloadPlaylistCovers(context, api, snapshot)
            downloadSelectedAudio(context, api)

            settings.setLastSyncAt(System.currentTimeMillis())
            _state.value = State.Done(System.currentTimeMillis())
            return true
        } catch (e: SyncUnauthorizedException) {
            // O usuário revogou este aparelho no PC.
            Graph.settings.clearPairedServer()
            _state.value = State.Failed(Reason.UNAUTHORIZED)
            return true
        } catch (e: SyncProtocolMismatchException) {
            _state.value = State.Failed(Reason.PROTOCOL)
            return true
        } catch (e: java.io.IOException) {
            Log.w(TAG, "falha de rede no sync", e)
            _state.value = State.Failed(Reason.NETWORK)
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "falha inesperada no sync", t)
            _state.value = State.Failed(Reason.UNKNOWN)
            return true
        } finally {
            running.set(false)
        }
    }

    // --- Push -----------------------------------------------------------------

    private suspend fun pushLocalState(api: SyncApi, deviceId: String) {
        val trackDao = Graph.db.trackDao()
        val playlistDao = Graph.db.playlistDao()
        val linkDao = Graph.db.playlistTrackDao()

        val dirtyLikes = trackDao.dirtyLikes().filter { it.remoteId != null }
        val pendingPlays = trackDao.pendingPlays().filter { it.remoteId != null }

        // Playlists nascidas aqui: sobem inteiras, com as faixas que o desktop
        // conhece (as só-locais não têm remoteId e ficam de fora).
        val localPlaylists = playlistDao.notYetPushed().filter { it.origin != Origin.SYNC }
        val newPlaylists = localPlaylists.mapNotNull { playlist ->
            val key = playlist.clientKey ?: return@mapNotNull null
            val trackIds = linkDao.orderedTrackIds(playlist.id)
                .mapNotNull { trackDao.byId(it)?.remoteId }
            PushNewPlaylistDto(
                clientKey = key,
                name = playlist.name,
                coverColor1 = playlist.coverColor1,
                coverColor2 = playlist.coverColor2,
                trackIds = trackIds,
            )
        }

        if (dirtyLikes.isEmpty() && pendingPlays.isEmpty() && newPlaylists.isEmpty()) return

        val response = api.push(
            PushDto(
                deviceId = deviceId,
                likes = dirtyLikes.map { PushLikeDto(it.remoteId!!, it.liked, it.likedAt) },
                playCounts = pendingPlays.map {
                    PushPlayCountDto(it.remoteId!!, it.pendingPlayDelta, it.lastPlayedAt)
                },
                newPlaylists = newPlaylists,
            )
        )

        // Só limpa as marcas depois do 200: se o push falhar, tudo é reenviado.
        trackDao.clearLikeDirty(dirtyLikes.map { it.id })
        trackDao.clearPendingPlays(pendingPlays.map { it.id })

        // O desktop devolve o id que adotou para cada clientKey; guardá-lo é o
        // que impede um reenvio de duplicar a playlist.
        val byKey = localPlaylists.associateBy { it.clientKey }
        response.createdPlaylists.forEach { created ->
            byKey[created.clientKey]?.let { playlist ->
                playlistDao.update(playlist.copy(remoteId = created.id))
            }
        }
    }

    // --- Pull -----------------------------------------------------------------

    private suspend fun applySnapshot(context: Context, snapshot: SnapshotDto) =
        withContext(Dispatchers.IO) {
            val trackDao = Graph.db.trackDao()
            val playlistDao = Graph.db.playlistDao()
            val linkDao = Graph.db.playlistTrackDao()

            // --- playlists ---
            val remotePlaylistIds = snapshot.playlists.map { it.id }.toSet()
            val localByRemote = playlistDao.allSynced().associateBy { it.remoteId }

            snapshot.playlists.forEach { dto ->
                val existing = localByRemote[dto.id]
                val sortMode = runCatching { SortMode.valueOf(dto.sortMode.uppercase()) }
                    .getOrDefault(SortMode.CUSTOM)

                if (existing == null) {
                    runCatching {
                        playlistDao.insert(
                            PlaylistEntity(
                                remoteId = dto.id,
                                name = Graph.library.freeName(dto.name),
                                searchName = TextUtils.normalized(dto.name),
                                coverColor1 = dto.coverColor1,
                                coverColor2 = dto.coverColor2,
                                dirName = dto.name,
                                sortMode = sortMode,
                                createdAt = dto.createdAt,
                                origin = Origin.SYNC,
                                folder = dto.folder.orEmpty(),
                            )
                        )
                    }.onFailure { Log.w(TAG, "playlist ${dto.name} não pôde ser inserida", it) }
                } else {
                    playlistDao.update(
                        existing.copy(
                            name = existing.name,     // renomear local não é sobrescrito
                            coverColor1 = dto.coverColor1,
                            coverColor2 = dto.coverColor2,
                            sortMode = sortMode,
                            folder = if (existing.folderEdit) existing.folder else dto.folder ?: existing.folder,
                        )
                    )
                }
            }

            // Playlist que sumiu do desktop some daqui — só as sincronizadas.
            playlistDao.allSynced()
                .filter { it.remoteId != null && it.remoteId !in remotePlaylistIds }
                .forEach { playlistDao.deleteById(it.id) }

            // --- faixas ---
            val remoteTrackIds = snapshot.tracks.map { it.id }.toSet()
            val localTracksByRemote = trackDao.allSynced().associateBy { it.remoteId }

            snapshot.tracks.forEach { dto ->
                val existing = localTracksByRemote[dto.id]
                if (existing == null) {
                    trackDao.insert(
                        TrackEntity(
                            remoteId = dto.id,
                            title = dto.title,
                            artist = dto.artist,
                            filePath = null,          // desce depois, se escolhido
                            durationMs = dto.durationMs,
                            coverColor1 = dto.coverColor1,
                            coverColor2 = dto.coverColor2,
                            liked = dto.liked,
                            likedAt = dto.likedAt,
                            addedAt = dto.addedAt,
                            playCount = dto.playCount,
                            lastPlayedAt = dto.lastPlayedAt,
                            missing = dto.missing,
                            searchKey = TextUtils.searchKey(dto.title, dto.artist),
                            origin = Origin.SYNC,
                            downloadState = DownloadState.NONE,
                            fileSize = dto.fileSize,
                            fileMtime = dto.fileMtime,
                        )
                    )
                } else {
                    // O conteúdo mudou no PC: o arquivo local não vale mais.
                    val contentChanged = existing.fileSize != dto.fileSize ||
                        existing.fileMtime != dto.fileMtime
                    // Editada aqui: nome e capa do celular valem mais que os do computador.
                    val mine = existing.localEdit
                    if (contentChanged) {
                        existing.filePath?.let { File(it).delete() }
                        if (!mine) CoverStore.delete(context, existing.coverPath)
                    }

                    trackDao.update(
                        existing.copy(
                            title = if (mine) existing.title else dto.title,
                            artist = if (mine) existing.artist else dto.artist,
                            durationMs = dto.durationMs,
                            coverColor1 = dto.coverColor1,
                            coverColor2 = dto.coverColor2,
                            // Marcas locais ainda não enviadas têm precedência.
                            liked = if (existing.likeDirty) existing.liked else dto.liked,
                            likedAt = if (existing.likeDirty) existing.likedAt else dto.likedAt,
                            playCount = dto.playCount + existing.pendingPlayDelta,
                            lastPlayedAt = maxOf(dto.lastPlayedAt, existing.lastPlayedAt),
                            missing = dto.missing,
                            searchKey = if (mine) existing.searchKey else TextUtils.searchKey(dto.title, dto.artist),
                            fileSize = dto.fileSize,
                            fileMtime = dto.fileMtime,
                            filePath = if (contentChanged) null else existing.filePath,
                            coverPath = if (contentChanged && !mine) "" else existing.coverPath,
                            downloadState = if (contentChanged) DownloadState.NONE
                            else existing.downloadState,
                        )
                    )
                }
            }

            // Faixa apagada no desktop some daqui, com arquivo e tudo.
            trackDao.allSynced()
                .filter { it.remoteId != null && it.remoteId !in remoteTrackIds }
                .forEach { stale ->
                    stale.filePath?.let { File(it).delete() }
                    CoverStore.delete(context, stale.coverPath)
                    trackDao.deleteById(stale.id)
                }

            // --- vínculos ---
            val playlistIdByRemote = playlistDao.allSynced()
                .mapNotNull { p -> p.remoteId?.let { it to p.id } }.toMap()
            val trackIdByRemote = trackDao.allSynced()
                .mapNotNull { t -> t.remoteId?.let { it to t.id } }.toMap()

            playlistIdByRemote.values.forEach { linkDao.clearPlaylist(it) }
            linkDao.insertAll(
                snapshot.playlistTracks.mapNotNull { link ->
                    val playlistId = playlistIdByRemote[link.playlistId] ?: return@mapNotNull null
                    val trackId = trackIdByRemote[link.trackId] ?: return@mapNotNull null
                    PlaylistTrackEntity(playlistId, trackId, link.position, link.addedAt)
                }
            )
        }

    // --- Som, letras, créditos e histórico ---

    /** É um complemento: se falhar, a biblioteca já chegou e a próxima vez tenta de novo. */
    private suspend fun pullExtras(api: SyncApi) = withContext(Dispatchers.IO) {
        val settings = Graph.settings
        // Uma música recriada aqui perdeu o que se sabia dela: pede tudo outra vez.
        val rev = if (Graph.db.knowledgeDao().withoutFacts() == 0) settings.extrasRev() else ""
        try {
            val extras = api.extras(rev) ?: return@withContext
            if (extras.unchanged) return@withContext
            Graph.db.withTransaction { applyExtras(extras) }
            settings.setExtrasRev(extras.rev)
        } catch (e: SyncUnauthorizedException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "os dados a mais não vieram", e)
        }
    }

    private suspend fun applyExtras(extras: ExtrasDto) {
        val tracks = Graph.db.trackDao()
        val dao = Graph.db.knowledgeDao()
        val local = tracks.allSynced().filter { it.remoteId != null }.associateBy { it.remoteId }
        val before = dao.facts().associateBy { it.trackId }

        dao.saveFacts(extras.facts.mapNotNull { f ->
            val track = local[f.trackId] ?: return@mapNotNull null
            // Segue o computador enquanto a pessoa não escreveu outra coisa aqui.
            val was = before[track.id]
            fun text(now: String, old: String?, new: String) = if (now.isBlank() || now == old) new.ifBlank { now } else now
            val filled = track.copy(
                album = text(track.album, was?.album, f.album),
                genre = text(track.genre, was?.genre, f.genre),
                year = if ((track.year <= 0 || track.year == was?.year) && f.year > 0) f.year else track.year,
            )
            if (filled != track) tracks.update(filled)
            SongFactsEntity(
                trackId = track.id, bpm = f.bpm, songKey = f.key, energy = f.energy, startMs = f.startMs, endMs = f.endMs,
                cutoffHz = f.cutoffHz, measured = f.measured, codec = f.codec, kbps = f.kbps, sampleRate = f.sampleRate,
                bits = f.bits, trackNo = f.trackNo, discNo = f.discNo, album = f.album, genre = f.genre, year = f.year,
            )
        })

        val lyrics = dao.allLyrics().associateBy { it.trackId }
        val sent = extras.lyrics.associateBy { it.trackId }
        for ((remoteId, track) in local) {
            val old = lyrics[track.id] ?: LyricsEntity(track.id)
            val new = sent[remoteId]
            val next = old.copy(
                body = new?.body ?: if (old.origin == LyricsEntity.PC) "" else old.body,
                origin = if (new != null) LyricsEntity.PC else if (old.origin == LyricsEntity.PC) "" else old.origin,
                translation = if (old.ownTranslation) old.translation else new?.translation.orEmpty(),
            )
            if (next != old) dao.saveLyrics(next)
        }
        extras.credits.forEach { c ->
            local[c.trackId]?.let { dao.saveCredits(CreditsEntity(it.id, Json.encodeToString(c.list))) }
        }
        dao.replacePcPlays(extras.plays.orEmpty().map {
            PlayEntity(
                trackId = local[it.trackId]?.id ?: 0, title = it.title, artist = it.artist, album = it.album,
                at = it.at, ms = it.ms, plays = it.plays, fromPc = true,
            )
        })
    }

    // --- Capas ---

    /** Uma capa que falha não derruba a sincronização: a playlist fica no gradiente. */
    private suspend fun downloadPlaylistCovers(context: Context, api: SyncApi, snapshot: SnapshotDto) {
        val dao = Graph.db.playlistDao()
        for (dto in snapshot.playlists) {
            val playlist = dao.byRemoteId(dto.id) ?: continue
            if (dto.hasCoverImage == playlist.coverImagePath.isNotBlank()) continue
            val path = if (dto.hasCoverImage) {
                runCatching { api.playlistCover(dto.id) }
                    .onFailure { Log.w(TAG, "capa de ${dto.name} não desceu", it) }
                    .getOrNull()
                    ?.let { CoverStore.save(context, it) } ?: continue
            } else {
                CoverStore.delete(context, playlist.coverImagePath)
                ""
            }
            dao.update(playlist.copy(coverImagePath = path))
        }
    }

    // --- Áudio ----------------------------------------------------------------

    /**
     * Baixa o áudio das playlists marcadas (ou de tudo, se o usuário pediu).
     * Metadados sempre descem inteiros; o áudio é a parte cara, por isso é
     * escolhida.
     */
    private suspend fun downloadSelectedAudio(context: Context, api: SyncApi) =
        withContext(Dispatchers.IO) {
            val trackDao = Graph.db.trackDao()
            val playlistDao = Graph.db.playlistDao()
            val linkDao = Graph.db.playlistTrackDao()

            val all = Graph.settings.syncAllPlaylists.first()
            val wanted = LinkedHashSet<Long>()

            if (all) {
                trackDao.allSynced().forEach { wanted.add(it.id) }
            } else {
                playlistDao.allSynced().filter { it.syncFiles }.forEach { playlist ->
                    wanted.addAll(linkDao.orderedTrackIds(playlist.id))
                }
            }

            val pending = wanted.mapNotNull { trackDao.byId(it) }
                .filter { it.origin == Origin.SYNC && it.filePath.isNullOrBlank() && !it.missing }

            if (pending.isEmpty()) return@withContext

            pending.forEachIndexed { index, track ->
                _state.value = State.Downloading(index, pending.size)
                val remoteId = track.remoteId ?: return@forEachIndexed

                files.withLock {
                    // Tocada enquanto esperava a vez: já desceu.
                    if (trackDao.byId(track.id)?.isRemoteOnly != true) return@forEachIndexed
                    val destination = destinationOf(context, track, remoteId)
                    trackDao.setDownloadState(track.id, DownloadState.DOWNLOADING)
                    val ok = runCatching {
                        api.downloadTrack(remoteId, destination, track.fileSize)
                    }.getOrElse {
                        Log.w(TAG, "falha ao baixar ${track.title}", it)
                        false
                    }
                    if (ok) adopt(context, track, destination)
                    else trackDao.setDownloadState(track.id, DownloadState.FAILED)
                }
            }

            _state.value = State.Downloading(pending.size, pending.size)
        }

    private fun safeFileName(name: String): String =
        name.replace(Regex("""[\\/:*?"<>|]"""), "_").take(180).trim().ifBlank { "faixa" }
}
