package com.lumenconnection.stream

import com.lumenconnection.stream.library.Artists
import com.lumenconnection.stream.library.Lyrics
import com.lumenconnection.stream.library.SongFactsEntity
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import android.content.Context
import com.lumenconnection.stream.config.SettingsRepository
import com.lumenconnection.stream.db.AppDatabase
import com.lumenconnection.stream.library.LibraryDatabase
import com.lumenconnection.stream.library.LibraryRepository

/**
 * Service locator simples (sem DI framework, espelhando a simplicidade do desktop).
 */
object Graph {
    /** Fila e histórico de downloads. */
    lateinit var downloads: AppDatabase
        private set

    /** Músicas, playlists e estado de reprodução. */
    lateinit var db: LibraryDatabase
        private set
    lateinit var library: LibraryRepository
        private set
    /** Os artistas da biblioteca, já separados. Nulo até a primeira conta. */
    lateinit var artists: StateFlow<Artists.Index?>
        private set
    /** O que o computador mediu de cada música, por número da música daqui. */
    lateinit var facts: StateFlow<Map<Long, SongFactsEntity>>
        private set
    /** Todas as letras, prontas para procurar um trecho. */
    lateinit var lyrics: StateFlow<Lyrics.Index?>
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var settings: SettingsRepository
        private set

    fun init(context: Context) {
        val app = context.applicationContext
        settings = SettingsRepository(app)
        use(AppDatabase.build(app), LibraryDatabase.build(app))
    }

    /** Os testes injetam bancos em memória por aqui. */
    internal fun use(downloads: AppDatabase, library: LibraryDatabase) {
        this.downloads = downloads
        db = library
        this.library = LibraryRepository(library)
        artists = combine(
            library.trackDao().observeAll(),
            library.extrasDao().observeArtistRules(),
            library.extrasDao().observeArtistImages(),
        ) { tracks, rules, images ->
            Artists.index(tracks, Artists.Rules.of(rules), images.associate { it.nameKey to it.image })
        }
            // Contar uma reprodução mexe na tabela várias vezes seguidas.
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)
        facts = library.knowledgeDao().observeFacts().map { all -> all.associateBy { it.trackId } }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())
        lyrics = library.knowledgeDao().observeBodies().map { Lyrics.Index(it) }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)
    }

    /** Fecha os bancos para um backup tomar o lugar deles; o app recomeça em seguida. */
    fun close() {
        db.close()
        downloads.close()
    }
}
