package com.lumenconnection.stream.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.library.Facts
import com.lumenconnection.stream.library.Mixer
import com.lumenconnection.stream.library.PlayEntity
import com.lumenconnection.stream.library.PlaybackStateEntity
import com.lumenconnection.stream.library.RepeatMode
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.sync.SyncEngine
import com.lumenconnection.stream.util.TextUtils
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ponte entre a [PlayerQueue] (semântica portada do desktop), o ExoPlayer e o
 * banco.
 *
 * Não há ViewModel: a UI observa os StateFlows daqui. A fila de verdade é a
 * [PlayerQueue]; o ExoPlayer recebe só a faixa atual e a próxima. A próxima já
 * carregada é essencial: quando o player ficava sem nada entre uma música e
 * outra, ele soltava o wake lock e, com a tela apagada, o aparelho dormia antes
 * de a seguinte começar.
 */
object PlayerController {

    /** Por que a faixa não tocou, para a tela dizer o que fazer. */
    data class PlaybackProblem(val title: String, val why: Why)

    enum class Why {
        /** O arquivo sumiu ou não abre. */
        BROKEN,
        /** Só está no computador, e não há um pareado. */
        UNPAIRED,
        /** Só está no computador, que não respondeu. */
        UNREACHABLE,
        /** O computador respondeu, mas a faixa não veio. */
        NOT_SENT,
    }

    /** Voltar antes disso troca de faixa; depois, reinicia a atual (regra do desktop). */
    private const val PREV_RESTART_THRESHOLD_MS = 3_000L

    /** O desktop salva a cada 30 s para sobreviver a logoff/crash do Windows. */
    private const val AUTOSAVE_INTERVAL_MS = 30_000L

    private const val MAX_CONSECUTIVE_ERRORS = 3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val queue = PlayerQueue()

    lateinit var exoPlayer: ExoPlayer
        private set

    /** O player visto pelo sistema: notificação, tela de bloqueio e fone. */
    lateinit var sessionPlayer: SessionPlayer
        private set

    @Volatile
    private var initialized = false

    val isReady: Boolean get() = initialized
    private var appContext: Context? = null
    private var stateDirty = false
    private var consecutiveErrors = 0

    private val _currentTrack = MutableStateFlow<TrackEntity?>(null)
    val currentTrack: StateFlow<TrackEntity?> = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _userQueue = MutableStateFlow<List<TrackEntity>>(emptyList())
    val userQueue: StateFlow<List<TrackEntity>> = _userQueue.asStateFlow()

    private val _upcoming = MutableStateFlow<List<TrackEntity>>(emptyList())
    val upcoming: StateFlow<List<TrackEntity>> = _upcoming.asStateFlow()

    private val _contextName = MutableStateFlow("")
    val contextName: StateFlow<String> = _contextName.asStateFlow()

    /** Faixa cujo arquivo sumiu — a UI mostra um aviso, como o toast do desktop. */
    private val _playbackError = MutableStateFlow<PlaybackProblem?>(null)
    val playbackError: StateFlow<PlaybackProblem?> = _playbackError.asStateFlow()

    /** Faixa que está vindo do computador para tocar assim que chegar. */
    private val _fetching = MutableStateFlow<Long?>(null)
    val fetching: StateFlow<Long?> = _fetching.asStateFlow()
    private var fetchJob: Job? = null

    private val soundProcessor = SoundProcessor()
    private var sound = SoundSettings()
    private var loudness: LoudnessStore? = null
    private var levelJob: Job? = null

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            exoPlayer = ExoPlayer.Builder(context.applicationContext, renderers(context.applicationContext))
                // Divide o som com o resto do aparelho: para quando outro app
                // começa a tocar, baixa numa notificação, volta depois da ligação.
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    /* handleAudioFocus = */ true,
                )
                // Fone desconectado não pode virar alto-falante no ônibus.
                .setHandleAudioBecomingNoisy(true)
                // Sem isto o processador dorme com a tela apagada e a música para.
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()
                .apply { addListener(PlayerListener) }
            sessionPlayer = SessionPlayer(exoPlayer)
            initialized = true
        }
        loudness = LoudnessStore(context.applicationContext)
        scope.launch { Graph.settings.sound.collect(::applySound) }
        scope.launch { restoreSession() }
        scope.launch { followEdits() }
        scope.launch { Graph.facts.collect { facts = it } }
        scope.launch { Graph.settings.trimSilence.collect { trim = it; if (_currentTrack.value != null) refreshQueues() } }
        scope.launch { followHints() }
        startTicker()
        startAutosave()
    }

    // --- Som ---

    /** O player de sempre, com o equalizador e a normalização na saída. */
    @OptIn(UnstableApi::class)
    private fun renderers(context: Context) = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioOutputPlaybackParameters: Boolean,
        ): AudioSink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParameters)
            .setAudioProcessors(arrayOf(soundProcessor))
            .build()
    }

    /** Vale na hora, inclusive na música que está tocando. */
    fun applySound(settings: SoundSettings) {
        val levelChanged = settings.activeLevel != sound.activeLevel
        sound = settings
        soundProcessor.eq = settings.activeEq
        if (levelChanged) applyLevel()
    }

    /** Ajusta o ganho para a faixa atual e já mede a próxima. */
    private fun applyLevel() {
        levelJob?.cancel()
        val level = sound.activeLevel
        val track = _currentTrack.value
        val store = loudness
        if (level == null || track == null || store == null) {
            soundProcessor.gainDb = 0f
            return
        }
        soundProcessor.gainDb = store.peek(track)?.let(level::gainDb) ?: 0f
        levelJob = scope.launch {
            soundProcessor.gainDb = store.of(track)?.let(level::gainDb) ?: 0f
            val nextId = queue.peekNext() ?: return@launch
            val next = withContext(Dispatchers.IO) { Graph.db.trackDao().byId(nextId) } ?: return@launch
            store.of(next)
        }
    }

    // --- Entre uma música e outra ---

    private var facts: Facts = emptyMap()
    private var trim = false
    /** Arquivos que o player não sabe cortar: tocam inteiros. */
    private val uncut = mutableSetOf<Long>()

    /** O sorteio evita quem tocou há pouco e o mesmo artista em seguida. */
    private suspend fun followHints() = combine(Graph.settings.freshShuffle, Graph.db.trackDao().observeAll()) { on, tracks ->
        if (!on) return@combine null
        val now = System.currentTimeMillis()
        tracks.associate { t ->
            val ago = if (t.lastPlayedAt > 0) (now - t.lastPlayedAt).coerceAtLeast(0) / 3_600_000 else Long.MAX_VALUE
            t.id to PlayerQueue.Hint(TextUtils.normalized(t.artist), ago)
        }
    }.flowOn(Dispatchers.Default).collect { queue.hints = it }

    private fun MediaItem.trimmed(startMs: Long, endMs: Long): MediaItem =
        if (startMs <= 0 && endMs <= 0) this
        else buildUpon().setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(startMs)
                .setEndPositionMs(if (endMs > 0) endMs else C.TIME_END_OF_SOURCE)
                .build()
        ).build()

    private fun canTrim(track: TrackEntity) = trim && track.id !in uncut

    /** Onde [track] termina para emendar na seguinte da fila; 0 = no fim do arquivo. */
    private suspend fun cutAt(track: TrackEntity, nextId: Long?): Long {
        if (!canTrim(track) || nextId == null || facts[track.id]?.measured != true) return 0
        val next = withContext(Dispatchers.IO) { Graph.db.trackDao().byId(nextId) } ?: return 0
        return Mixer.cutAt(track, next, facts)
    }

    /** O começo cortado de quem toca. Para a tela, a posição é a do arquivo inteiro. */
    private fun cutStart(): Long = exoPlayer.currentMediaItem?.clippingConfiguration?.startPositionMs ?: 0
    private fun here(): Long = exoPlayer.currentPosition + cutStart()
    private fun length(): Long = exoPlayer.duration.let { if (it > 0) it + cutStart() else 0 }

    // --- Escuta ---

    private class Listening(val track: TrackEntity, val plays: Int) {
        val at = System.currentTimeMillis()
        var ms = 0L
        var row = 0L
        var saved = -1L
    }

    private var listening: Listening? = null
    private var lastTick = 0L
    private val playsLock = Mutex()

    private fun startListening(track: TrackEntity, plays: Int): Listening {
        saveListening()
        return Listening(track, plays).also { listening = it }
    }

    /** Soma o que saiu de fato no alto-falante: pausa e pulo não contam. */
    private fun hear() {
        val now = SystemClock.elapsedRealtime()
        val passed = (now - lastTick).coerceIn(0, 1_000)
        lastTick = now
        if (!exoPlayer.isPlaying) return
        val track = _currentTrack.value ?: return
        val l = listening?.takeIf { it.track.id == track.id } ?: startListening(track, plays = 0)
        l.ms += passed
    }

    private fun saveListening() {
        val l = listening ?: return
        val ms = l.ms
        if (frozen || ms == l.saved || (l.plays == 0 && ms < 1_000)) return
        scope.launch(Dispatchers.IO) {
            playsLock.withLock {
                val dao = Graph.db.knowledgeDao()
                val t = l.track
                if (l.row == 0L) l.row = dao.addPlay(PlayEntity(trackId = t.id, title = t.title, artist = t.artist, album = t.album, at = l.at, ms = ms, plays = l.plays))
                else dao.setHeard(l.row, ms)
                l.saved = ms
            }
        }
    }

    // --- Transporte ---

    fun playTrack(track: TrackEntity, context: List<Long>, contextName: String) {
        if (queue.currentId == track.id) {
            togglePlay()
            return
        }
        playTrackAt(track, context, contextName, positionMs = 0)
    }

    /** Fila parecida com [track], só do que está na biblioteca. Se ela já toca, segue sem recomeçar. */
    fun playRadio(track: TrackEntity, songs: List<TrackEntity>, contextName: String) {
        // Embaralhar desfaria a ordem da rádio.
        if (queue.shuffle) setShuffle(false)
        if (queue.currentId != track.id) {
            playTrackAt(track, songs.map { it.id }, contextName, positionMs = 0)
            return
        }
        queue.playTrack(track.id, songs.map { it.id }, contextName)
        _contextName.value = contextName
        if (!exoPlayer.playWhenReady) togglePlay()
        refreshQueues()
        markDirty()
    }

    // --- Timer para dormir ---

    /** [endsAt] nulo é "no fim da música". */
    data class Sleep(val endsAt: Long?)

    private val _sleep = MutableStateFlow<Sleep?>(null)
    val sleep: StateFlow<Sleep?> = _sleep.asStateFlow()
    private var sleepJob: Job? = null

    fun sleepIn(minutes: Int) {
        cancelSleep()
        val wait = minutes * 60_000L
        _sleep.value = Sleep(System.currentTimeMillis() + wait)
        sleepJob = scope.launch {
            delay(wait)
            _sleep.value = null
            exoPlayer.pause()
        }
    }

    fun sleepAfterTrack() {
        cancelSleep()
        _sleep.value = Sleep(null)
        exoPlayer.pauseAtEndOfMediaItems = true
    }

    fun cancelSleep() {
        sleepJob?.cancel()
        sleepJob = null
        _sleep.value = null
        if (initialized) exoPlayer.pauseAtEndOfMediaItems = false
    }

    /** Toca a lista toda, na ordem ou embaralhada. */
    fun playAll(tracks: List<TrackEntity>, contextName: String, shuffled: Boolean) {
        val first = if (shuffled) tracks.randomOrNull() else tracks.firstOrNull()
        if (first == null) return
        if (queue.shuffle != shuffled) setShuffle(shuffled)
        playTrackAt(first, tracks.map { it.id }, contextName, positionMs = 0)
    }

    /**
     * Retoma uma faixa numa posição específica — usado pelo "continuar de onde
     * parou no PC", que recebe do sync a posição em que o desktop estava.
     */
    fun playTrackAt(track: TrackEntity, context: List<Long>, contextName: String, positionMs: Long) {
        // Sem áudio aqui, vai buscar; até chegar, deixa o que está tocando em paz.
        if (track.isRemoteOnly) {
            fetchThen(track) { playTrackAt(it, context, contextName, positionMs) }
            return
        }
        cancelFetch()
        queue.playTrack(track.id, context, contextName)
        _contextName.value = contextName
        markDirty()
        loadAndPlay(track, seekToMs = positionMs)
    }

    fun togglePlay() {
        if (!initialized) return
        // playWhenReady, e não isPlaying: tocar "pausar" durante o carregamento
        // tem de pausar, e não mandar tocar de novo.
        if (exoPlayer.playWhenReady && exoPlayer.playbackState != Player.STATE_ENDED) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0)
            if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
            exoPlayer.play()
            ensureServiceRunning()
        }
        markDirty()
    }

    fun next() {
        val id = queue.next() ?: return
        loadById(id)
    }

    fun prev() {
        if (!initialized) return
        // Depois de alguns segundos, "anterior" reinicia a faixa atual.
        if (exoPlayer.currentPosition > PREV_RESTART_THRESHOLD_MS) {
            exoPlayer.seekTo(0)
            return
        }
        val id = queue.prev() ?: return
        loadById(id)
    }

    fun seek(ms: Long) {
        if (!initialized) return
        exoPlayer.seekTo((ms - cutStart()).coerceAtLeast(0))
        markDirty()
    }

    // --- Modos ---

    fun setShuffle(on: Boolean) {
        queue.setShuffleMode(on)
        _shuffle.value = queue.shuffle
        refreshQueues()
        markDirty()
    }

    fun cycleRepeatMode() {
        queue.cycleRepeatMode()
        _repeatMode.value = queue.repeat
        applyRepeatOne()
        refreshQueues()
        markDirty()
    }

    /** "Repetir uma" é do próprio player, que recomeça a faixa sem intervalo. */
    private fun applyRepeatOne() {
        exoPlayer.repeatMode =
            if (queue.repeat == RepeatMode.ONE) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    /** O botão de "próxima" do sistema só deve acender quando há para onde ir. */
    fun hasNext(): Boolean = queue.peekNext() != null

    // --- Fila ---

    fun jumpTo(track: TrackEntity) {
        cancelFetch()
        queue.jumpTo(track.id)
        loadAndPlay(track)
    }

    fun jumpToQueued(index: Int) {
        cancelFetch()
        queue.jumpToQueued(index)?.let { loadById(it) }
    }

    fun enqueue(track: TrackEntity) {
        val shouldPlayNow = queue.enqueue(track.id)
        if (shouldPlayNow) loadAndPlay(track) else refreshQueues()
        markDirty()
    }

    fun removeFromQueue(index: Int) {
        queue.removeFromQueue(index)
        refreshQueues()
        markDirty()
    }

    fun clearUserQueue() {
        queue.clearUserQueue()
        refreshQueues()
        markDirty()
    }

    fun reorderUserQueue(from: Int, to: Int) {
        queue.reorderUserQueue(from, to)
        refreshQueues()
        markDirty()
    }

    fun consumeError() {
        _playbackError.value = null
    }

    /** Um backup vai tomar o lugar dos dados: para o som e não grava mais nada. */
    fun freeze(on: Boolean) {
        frozen = on
        if (on && initialized) exoPlayer.pause()
    }

    private var frozen = false

    /** Uma música da fila mudou de nome ou de capa. */
    fun refresh() {
        if (initialized) refreshQueues()
    }

    /** Editar a música que toca muda na hora a barra, a tela e a notificação. */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun followEdits() = _currentTrack.map { it?.id }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else Graph.db.trackDao().observeById(id) }
        .collect { fresh ->
            if (fresh == null || fresh.id != _currentTrack.value?.id) return@collect
            _currentTrack.value = fresh
            val playing = exoPlayer.currentMediaItem ?: return@collect
            val item = mediaItem(fresh) ?: return@collect
            if (playing.mediaId != item.mediaId) return@collect
            val (old, new) = playing.mediaMetadata to item.mediaMetadata
            val same = old.title.toString() == new.title.toString() && old.artist.toString() == new.artist.toString() &&
                old.artworkUri == new.artworkUri
            // Mesmo arquivo: a troca não interrompe o som.
            if (!same) exoPlayer.replaceMediaItem(
                exoPlayer.currentMediaItemIndex,
                item.buildUpon().setClippingConfiguration(playing.clippingConfiguration).build(),
            )
        }

    // --- Carga ---

    /** Traz a faixa do computador e segue com [play]. Escolher outra música desiste desta. */
    private fun fetchThen(track: TrackEntity, play: (TrackEntity) -> Unit) {
        if (_fetching.value == track.id) return
        cancelFetch()
        val context = appContext ?: return
        _fetching.value = track.id
        fetchJob = scope.launch {
            val result = SyncEngine.fetch(context, track.id)
            _fetching.value = null
            val why = when (result) {
                is SyncEngine.Fetch.Ready -> return@launch play(result.track)
                SyncEngine.Fetch.Unpaired -> Why.UNPAIRED
                SyncEngine.Fetch.Unreachable -> Why.UNREACHABLE
                SyncEngine.Fetch.Failed -> Why.NOT_SENT
            }
            _playbackError.value = PlaybackProblem(track.title, why)
        }
    }

    private fun cancelFetch() {
        fetchJob?.cancel()
        fetchJob = null
        _fetching.value = null
    }

    private fun loadById(id: Long) = scope.launch {
        val track = withContext(Dispatchers.IO) { Graph.db.trackDao().byId(id) } ?: return@launch
        loadAndPlay(track)
    }

    private fun loadAndPlay(track: TrackEntity, seekToMs: Long = 0, autoPlay: Boolean = true) {
        val item = mediaItem(track)
        if (item == null) {
            // Faixa sincronizada cujo áudio não está aqui. Não é "perdida": marcá-la
            // assim impediria o próximo sync de baixá-la. Ao reabrir o app nada toca
            // sozinho, então também não há o que buscar.
            if (autoPlay) fetchThen(track) { loadAndPlay(it, seekToMs) }
            return
        }

        _currentTrack.value = track
        _positionMs.value = seekToMs
        _durationMs.value = track.durationMs
        applyLevel()
        exoPlayer.setMediaItem(item, seekToMs)
        exoPlayer.prepare()
        if (autoPlay) {
            exoPlayer.play()
            ensureServiceRunning()
            registerPlay(track)
        }
        refreshQueues()
        markDirty()
    }

    private fun mediaItem(track: TrackEntity): MediaItem? {
        val uri = track.mediaUri() ?: return null
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .apply {
                if (track.coverPath.isNotBlank()) {
                    setArtworkUri(
                        if (track.coverPath.startsWith('/')) Uri.fromFile(File(track.coverPath))
                        else Uri.parse(track.coverPath)
                    )
                } else {
                    GradientArtwork.forColors(track.coverColor1, track.coverColor2)?.let {
                        setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    }
                }
            }
            .build()
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(track.id.toString())
            .setMediaMetadata(metadata)
            .build()
    }

    private fun registerPlay(track: TrackEntity) {
        startListening(track, plays = 1)
        saveListening()
        scope.launch(Dispatchers.IO) {
            Graph.db.trackDao().registerPlay(track.id, System.currentTimeMillis())
        }
    }

    /** Deixa a próxima faixa logo atrás da atual, trocando-a se a fila mudou. */
    private suspend fun preloadNext() {
        val nextId = queue.peekNext()
        val loaded = (exoPlayer.currentMediaItemIndex + 1).takeIf { it < exoPlayer.mediaItemCount }
            ?.let { exoPlayer.getMediaItemAt(it).mediaId }
        if (loaded == nextId?.toString()) return

        val next = nextId?.let { id -> withContext(Dispatchers.IO) { Graph.db.trackDao().byId(id) } }
        val start = if (next != null && canTrim(next)) Mixer.startAt(_currentTrack.value, next, facts) else 0
        val item = next?.let { mediaItem(it)?.trimmed(start, 0) }
        // A fila pode ter andado enquanto o banco respondia.
        if (queue.peekNext() != nextId || exoPlayer.mediaItemCount == 0) return
        val from = exoPlayer.currentMediaItemIndex + 1
        if (from < exoPlayer.mediaItemCount) exoPlayer.removeMediaItems(from, exoPlayer.mediaItemCount)
        item?.let { exoPlayer.addMediaItem(it) }
        skipTail(nextId)
    }

    private var tailJob: Job? = null

    /**
     * Passa para a seguinte quando a atual já só tem silêncio. Cortar o fim na própria
     * faixa exigiria recarregá-la a cada mudança na fila.
     */
    private suspend fun skipTail(nextId: Long?) {
        tailJob?.cancel()
        val track = _currentTrack.value ?: return
        if (exoPlayer.currentMediaItem?.mediaId != track.id.toString()) return
        val cut = cutAt(track, nextId)
        if (cut <= 0) return
        tailJob = scope.launch {
            while (_currentTrack.value?.id == track.id) {
                val left = cut - here()
                if (exoPlayer.isPlaying && left <= 0) {
                    // Só quando se chegou tocando: quem pulou para depois do corte quer ouvir o fim.
                    val wantsMore = here() - cut > 1_500 || queue.repeat == RepeatMode.ONE || exoPlayer.pauseAtEndOfMediaItems
                    if (!wantsMore) {
                        // A seguinte já está carregada: emenda como se esta tivesse acabado.
                        val ready = exoPlayer.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let(exoPlayer::getMediaItemAt)
                        if (ready?.mediaId != nextId.toString()) return@launch next()
                        exoPlayer.seekToNextMediaItem()
                        return@launch onAdvancedByPlayer(ready.mediaId)
                    }
                }
                delay(if (left in 1..600) left else 500)
            }
        }
    }

    /** O player emendou sozinho na faixa que estava carregada: a fila o acompanha. */
    private fun onAdvancedByPlayer(mediaId: String) {
        val expected = queue.next()
        // Descarta a que terminou, para a atual voltar a ser a primeira da lista.
        if (exoPlayer.currentMediaItemIndex > 0) {
            exoPlayer.removeMediaItems(0, exoPlayer.currentMediaItemIndex)
        }
        if (expected == null) return
        if (expected.toString() != mediaId) {
            loadById(expected)
            return
        }
        scope.launch {
            val track = withContext(Dispatchers.IO) { Graph.db.trackDao().byId(expected) } ?: return@launch
            _currentTrack.value = track
            registerPlay(track)
            applyLevel()
            _positionMs.value = here()
            _durationMs.value = length().takeIf { it > 0 } ?: track.durationMs
            refreshQueues()
            markDirty()
        }
    }

    /**
     * O serviço é quem mantém a reprodução viva em segundo plano; iniciá-lo aqui
     * garante que ele exista mesmo quando o player é acionado direto pela UI.
     */
    private fun ensureServiceRunning() {
        val ctx = appContext ?: return
        runCatching { ctx.startService(Intent(ctx, PlaybackService::class.java)) }
    }

    private fun refreshQueues() = scope.launch {
        val manualIds = queue.userQueue
        val upcomingIds = queue.upcomingContext().take(50)
        val (manual, upcoming) = withContext(Dispatchers.IO) {
            val dao = Graph.db.trackDao()
            // `byIds` não preserva a ordem do IN, então reordenamos pelo id.
            val manualMap = dao.byIds(manualIds).associateBy { it.id }
            val upcomingMap = dao.byIds(upcomingIds).associateBy { it.id }
            manualIds.mapNotNull { manualMap[it] } to upcomingIds.mapNotNull { upcomingMap[it] }
        }
        _userQueue.value = manual
        _upcoming.value = upcoming
        preloadNext()
    }

    // --- Persistência ---

    private fun markDirty() {
        stateDirty = true
    }

    private fun startTicker() = scope.launch {
        while (true) {
            if (initialized && exoPlayer.isPlaying) {
                _positionMs.value = here()
                _durationMs.value = length()
            }
            if (initialized) hear()
            delay(500)
        }
    }

    private fun startAutosave() = scope.launch {
        while (true) {
            delay(AUTOSAVE_INTERVAL_MS)
            if (stateDirty) persistState() else saveListening()
        }
    }

    /** Salva o estado; chamado no autosave, em eventos e ao destruir o serviço. */
    fun persistState() {
        if (!initialized || frozen) return
        saveListening()
        val trackId = queue.currentId
        val position = runCatching { here() }.getOrDefault(0L)
        val volume = runCatching { exoPlayer.volume }.getOrDefault(1f)
        stateDirty = false
        // Montado aqui, na thread principal: lida de outra thread, a fila manual
        // podia mudar no meio da cópia.
        val state = PlaybackStateEntity(
            id = 1,
            currentTrackId = trackId,
            positionMs = position,
            volume = volume,
            muted = volume == 0f,
            shuffle = queue.shuffle,
            repeatMode = queue.repeat,
            contextIds = queue.context,
            userQueueIds = queue.userQueue.toList(),
            contextIndex = queue.contextIndex,
            contextName = queue.contextName,
        )
        scope.launch(Dispatchers.IO) { Graph.db.playbackStateDao().save(state) }
    }

    /**
     * Restaura a sessão anterior sem começar a tocar: o app reabre exatamente
     * onde parou.
     */
    private suspend fun restoreSession() {
        val saved = withContext(Dispatchers.IO) { Graph.db.playbackStateDao().get() } ?: return
        if (queue.currentId != null) return
        queue.restore(
            currentTrackId = saved.currentTrackId,
            contextIds = saved.contextIds,
            userQueueIds = saved.userQueueIds,
            savedContextIndex = saved.contextIndex,
            name = saved.contextName,
            shuffleOn = saved.shuffle,
            repeatMode = saved.repeatMode,
        )
        _shuffle.value = saved.shuffle
        _repeatMode.value = saved.repeatMode
        _contextName.value = saved.contextName
        exoPlayer.volume = if (saved.muted) 0f else saved.volume
        applyRepeatOne()

        // Quem já tocou alguma coisa nesse meio tempo tem preferência.
        val trackId = saved.currentTrackId ?: return
        val track = withContext(Dispatchers.IO) { Graph.db.trackDao().byId(trackId) } ?: return
        // autoPlay = false: reabrir o app não deve começar a tocar sozinho.
        loadAndPlay(track, seekToMs = saved.positionMs, autoPlay = false)
    }

    private object PlayerListener : Player.Listener {

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            markDirty()
        }

        // O ticker só anda com a música tocando: pausado, um salto (pela tela, pelo
        // "anterior" ou pela notificação do sistema) precisa chegar à barra por aqui.
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            _positionMs.value = newPosition.positionMs + (newPosition.mediaItem?.clippingConfiguration?.startPositionMs ?: 0)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && mediaItem != null) {
                onAdvancedByPlayer(mediaItem.mediaId)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                _durationMs.value = length()
                consecutiveErrors = 0
                val track = _currentTrack.value
                if (track != null && track.durationMs <= 0 && exoPlayer.duration > 0) {
                    val ms = length()
                    scope.launch(Dispatchers.IO) { Graph.db.trackDao().fillDuration(track.id, ms) }
                }
            }
            // A faixa acabou antes de a próxima ficar carregada (muito curta, banco
            // lento, pulo para o fim): sem isto a música para no meio da fila.
            if (playbackState == Player.STATE_ENDED && exoPlayer.playWhenReady) {
                if (_sleep.value?.endsAt == null && _sleep.value != null) {
                    cancelSleep()
                    exoPlayer.pause()
                } else {
                    next()
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) cancelSleep()
        }

        override fun onPlayerError(error: PlaybackException) {
            val track = _currentTrack.value ?: return
            // Alguns arquivos não deixam começar do meio: toca este inteiro.
            if (cutStart() > 0 && uncut.add(track.id)) {
                mediaItem(track)?.let {
                    exoPlayer.setMediaItem(it)
                    exoPlayer.prepare()
                    refreshQueues()
                    return
                }
            }
            _playbackError.value = PlaybackProblem(track.title, Why.BROKEN)
            if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND) {
                scope.launch(Dispatchers.IO) { Graph.db.trackDao().setMissing(track.id, true) }
            }
            // Um arquivo ruim no meio da playlist não encerra a festa; vários
            // seguidos (cartão removido, por exemplo) param em vez de varrer tudo.
            consecutiveErrors++
            if (consecutiveErrors < MAX_CONSECUTIVE_ERRORS) next()
        }
    }
}
