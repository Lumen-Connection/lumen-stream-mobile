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
        ArtistRuleEntity::class,
        ArtistImageEntity::class,
        RulePlaylistEntity::class,
        SongFactsEntity::class,
        LyricsEntity::class,
        CreditsEntity::class,
        PlayEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class LibraryDatabase : RoomDatabase() {

    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playlistTrackDao(): PlaylistTrackDao
    abstract fun playbackStateDao(): PlaybackStateDao
    abstract fun extrasDao(): ExtrasDao
    abstract fun knowledgeDao(): KnowledgeDao

    companion object {
        const val NAME = "lumen-library.db"
        /** O mesmo número da anotação, que não aceita constante. */
        const val VERSION = 4

        fun build(context: Context): LibraryDatabase =
            Room.databaseBuilder(context, LibraryDatabase::class.java, NAME)
                // O desktop liga foreign_keys=ON; o Room faz o mesmo por padrão,
                // mas a cascata de playlist_tracks depende disso, então é explícito.
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()

        /** 2.0: edição de música feita no celular. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN localEdit INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** 2.7: som medido no computador, letras, créditos, histórico de escuta e pastas. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN folder TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playlists ADD COLUMN folderEdit INTEGER NOT NULL DEFAULT 0")
                val ofTrack = "PRIMARY KEY(`trackId`), FOREIGN KEY(`trackId`) REFERENCES `tracks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE"
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `song_facts` (`trackId` INTEGER NOT NULL, `bpm` INTEGER NOT NULL, " +
                        "`songKey` TEXT NOT NULL, `energy` INTEGER NOT NULL, `startMs` INTEGER NOT NULL, `endMs` INTEGER NOT NULL, " +
                        "`cutoffHz` INTEGER NOT NULL, `measured` INTEGER NOT NULL, `codec` TEXT NOT NULL, `kbps` INTEGER NOT NULL, " +
                        "`sampleRate` INTEGER NOT NULL, `bits` INTEGER NOT NULL, `trackNo` INTEGER NOT NULL, `discNo` INTEGER NOT NULL, " +
                        "`album` TEXT NOT NULL, `genre` TEXT NOT NULL, `year` INTEGER NOT NULL, $ofTrack)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `lyrics` (`trackId` INTEGER NOT NULL, `body` TEXT NOT NULL, `origin` TEXT NOT NULL, " +
                        "`translation` TEXT NOT NULL, `ownTranslation` INTEGER NOT NULL, `askedAt` INTEGER NOT NULL, $ofTrack)"
                )
                db.execSQL("CREATE TABLE IF NOT EXISTS `credits` (`trackId` INTEGER NOT NULL, `body` TEXT NOT NULL, $ofTrack)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `plays` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trackId` INTEGER NOT NULL, " +
                        "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `at` INTEGER NOT NULL, " +
                        "`ms` INTEGER NOT NULL, `plays` INTEGER NOT NULL, `fromPc` INTEGER NOT NULL DEFAULT 0)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_plays_at` ON `plays` (`at`)")
            }
        }

        /** 2.6: etiquetas, artistas corrigidos, playlists por regras e as que acompanham um link. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (column in listOf(
                    "album TEXT NOT NULL DEFAULT ''", "genre TEXT NOT NULL DEFAULT ''",
                    "year INTEGER NOT NULL DEFAULT 0", "tagsRead INTEGER NOT NULL DEFAULT 0",
                )) db.execSQL("ALTER TABLE tracks ADD COLUMN $column")
                db.execSQL("ALTER TABLE playlists ADD COLUMN sourceUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playlists ADD COLUMN sourceSeen TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `artist_rules` (`nameKey` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`value` TEXT NOT NULL, PRIMARY KEY(`nameKey`, `kind`))"
                )
                db.execSQL("CREATE TABLE IF NOT EXISTS `artist_images` (`nameKey` TEXT NOT NULL, `image` TEXT NOT NULL, PRIMARY KEY(`nameKey`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `rule_playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `rules` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
            }
        }
    }
}
