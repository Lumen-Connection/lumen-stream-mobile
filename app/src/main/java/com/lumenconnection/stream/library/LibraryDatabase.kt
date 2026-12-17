package com.lumenconnection.stream.library

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Biblioteca de músicas, vinda do Lumen Music. Fica num arquivo separado do
 * histórico de downloads: as duas metades evoluem e migram sem se tocar.
 *
 * O desktop mantém um migrador próprio com backup e `foreign_key_check` a cada
 * passo (`src/database/migrator.cpp`); aqui o Room cuida disso. Enquanto o
 * schema não sair da versão 1 não há migração a escrever — quando sair, migração
 * explícita, nunca `fallbackToDestructiveMigration`: a biblioteca do usuário
 * inclui faixas locais que não vêm de nenhum sync e não podem ser recriadas.
 */
@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        PlaybackStateEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class LibraryDatabase : RoomDatabase() {

    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playlistTrackDao(): PlaylistTrackDao
    abstract fun playbackStateDao(): PlaybackStateDao

    companion object {
        const val NAME = "lumen-library.db"

        fun build(context: Context): LibraryDatabase =
            Room.databaseBuilder(context, LibraryDatabase::class.java, NAME)
                // O desktop liga foreign_keys=ON; o Room faz o mesmo por padrão,
                // mas a cascata de playlist_tracks depende disso, então é explícito.
                .addMigrations(MIGRATION_1_2)
                .build()

        /** 2.0: edição de música feita no celular. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN localEdit INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
