package com.lumenconnection.stream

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
    }
}
