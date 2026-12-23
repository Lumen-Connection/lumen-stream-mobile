package com.lumenconnection.stream.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Fila de downloads e histórico do que foi baixado (vídeos, áudios, tags, favoritos). */
@Database(
    entities = [MediaItem::class, DownloadTask::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun downloadDao(): DownloadDao

    companion object {
        const val NAME = "lumen-stream.db"
        /** O mesmo número da anotação, que não aceita constante. */
        const val VERSION = 2

        /** 2.0: um download pode nascer dentro de uma playlist da biblioteca. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN playlistId INTEGER")
            }
        }

        // Nunca migração destrutiva: na 0.x qualquer mudança de schema apagaria
        // o histórico, as tags e os favoritos de todo mundo.
        fun build(context: Context, name: String = NAME): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
