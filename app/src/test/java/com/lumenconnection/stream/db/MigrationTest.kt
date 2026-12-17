package com.lumenconnection.stream.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Quem atualiza da 0.3 não pode perder histórico, tags, favoritos nem a fila. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `banco da 0_3 abre na versao nova com tudo dentro`() = runTest {
        val file = context.getDatabasePath("antigo.db").apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            // Como o Room da 0.3 criava (a versão 1 não exportava o schema).
            db.execSQL(
                "CREATE TABLE `media` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, " +
                    "`uploader` TEXT, `sourceUrl` TEXT NOT NULL, `contentUri` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                    "`mimeType` TEXT, `thumbnailUrl` TEXT, `durationSec` INTEGER, `tags` TEXT NOT NULL, " +
                    "`favorite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE `downloads` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `url` TEXT NOT NULL, " +
                    "`title` TEXT, `format` TEXT NOT NULL, `status` TEXT NOT NULL, `progress` REAL NOT NULL, " +
                    "`error` TEXT, `engine` TEXT, `createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "INSERT INTO media VALUES (7,'Canção','Canal','https://x','content://m/7','audio','audio/mp4'," +
                    "NULL,201,'calma, noite',1,1000)"
            )
            db.execSQL("INSERT INTO downloads VALUES (3,'https://y',NULL,'AUDIO_BEST','QUEUED',0,NULL,NULL,2000)")
            db.version = 1
        }

        val db = AppDatabase.build(context, "antigo.db")
        val media = db.mediaDao().observeAll().first().single()
        assertEquals("Canção", media.title)
        assertEquals("calma, noite", media.tags)
        assertEquals(true, media.favorite)
        val task = db.downloadDao().nextQueued()!!
        assertEquals("https://y", task.url)
        assertNull(task.playlistId)
        db.close()
    }
}
