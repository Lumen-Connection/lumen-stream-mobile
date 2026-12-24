package com.lumenconnection.stream.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Quem atualiza para a 2.0 não pode perder a biblioteca. */
@RunWith(RobolectricTestRunner::class)
class LibraryMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `biblioteca da versao 1 abre com as faixas e aceita edicao`() = runBlocking {
        val name = "biblioteca-v1.db"
        context.deleteDatabase(name)
        // Exatamente o schema exportado da versão 1.
        val v1 = org.json.JSONObject(java.io.File("schemas/${LibraryDatabase::class.java.name}/1.json").readText())
            .getJSONObject("database")
        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        val entities = v1.getJSONArray("entities")
                        for (i in 0 until entities.length()) {
                            val e = entities.getJSONObject(i)
                            db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
                            val idx = e.optJSONArray("indices") ?: continue
                            for (j in 0 until idx.length()) {
                                db.execSQL(idx.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
                            }
                        }
                        val setup = v1.getJSONArray("setupQueries")
                        for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                        db.execSQL(
                            "INSERT INTO tracks (id, title, artist, durationMs, coverColor1, coverColor2, coverPath, " +
                                "liked, likedAt, addedAt, playCount, lastPlayedAt, missing, searchKey, origin, downloadState, " +
                                "fileSize, fileMtime, pendingPlayDelta, likeDirty) VALUES (5, 'Antiga', 'Banda', 1000, '#000000', " +
                                "'#ffffff', '/capa.jpg', 1, 0, 0, 7, 0, 0, 'antiga banda', 'LOCAL', 'NONE', 0, 0, 0, 0)"
                        )
                    }
                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, old: Int, new: Int) = Unit
                }).build()
        )
        helper.writableDatabase.close()

        val db = Room.databaseBuilder(context, LibraryDatabase::class.java, name)
            .addMigrations(LibraryDatabase.MIGRATION_1_2, LibraryDatabase.MIGRATION_2_3, LibraryDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()
        val old = db.trackDao().byId(5)!!
        assertEquals(listOf("Antiga", "/capa.jpg", "7"), listOf(old.title, old.coverPath, old.playCount.toString()))
        assertTrue(old.liked)
        assertFalse(old.localEdit)
        assertEquals(listOf("", "", 0, false), listOf(old.album, old.genre, old.year, old.tagsRead))
        assertEquals(emptyList<RulePlaylistEntity>(), db.extrasDao().observeRulePlaylists().first())
        db.knowledgeDao().saveLyrics(LyricsEntity(5, body = "Oi"))
        db.knowledgeDao().addPlay(PlayEntity(trackId = 5, title = "Antiga", artist = "Banda", album = "", at = 1, ms = 2, plays = 1))
        assertEquals("Oi", db.knowledgeDao().lyrics(5)!!.body)
        LibraryRepository(db).editTrack(5, "Nova", "Banda", "")
        assertTrue(db.trackDao().byId(5)!!.localEdit)
        db.close()
    }
}
