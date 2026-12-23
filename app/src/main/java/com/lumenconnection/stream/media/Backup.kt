package com.lumenconnection.stream.media

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.lumenconnection.stream.BuildConfig
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.db.AppDatabase
import com.lumenconnection.stream.library.LibraryDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Tudo o que o app sabe num arquivo só: biblioteca, playlists, capas, histórico de
 * downloads e ajustes. As músicas não entram (seriam gigabytes) nem o pareamento
 * com o computador, que é uma senha.
 */
object Backup {

    @Serializable
    data class Manifest(
        val app: String = APP,
        val version: String = "",
        val createdAt: Long = 0,
        val libraryVersion: Int = 0,
        val downloadsVersion: Int = 0,
        /** Pasta do app em quem gerou: os endereços das capas começam por ela. */
        val base: String = "",
        val tracks: Int = 0,
        val playlists: Int = 0,
    )

    enum class Problem { NotABackup, Newer, Damaged }

    class BackupException(val problem: Problem) : IOException(problem.name)

    private const val APP = "volumen-android"
    private const val MANIFEST = "manifest.json"
    private const val LIBRARY = "library.db"
    private const val DOWNLOADS = "downloads.db"
    private const val SETTINGS = "settings.json"
    private const val COVERS = "covers/"
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun write(context: Context, out: OutputStream, now: Long = System.currentTimeMillis()): Manifest =
        withContext(Dispatchers.IO) {
            val work = File(context.cacheDir, "backup").apply { deleteRecursively(); mkdirs() }
            try {
                val library = File(work, LIBRARY).also { snapshot(context, Graph.db, LibraryDatabase.NAME, it) }
                val downloads = File(work, DOWNLOADS).also { snapshot(context, Graph.downloads, AppDatabase.NAME, it) }
                val manifest = Manifest(
                    version = BuildConfig.VERSION_NAME,
                    createdAt = now,
                    libraryVersion = LibraryDatabase.VERSION,
                    downloadsVersion = AppDatabase.VERSION,
                    base = context.filesDir.path,
                    tracks = count(library, "tracks"),
                    playlists = count(library, "playlists"),
                )
                ZipOutputStream(out.buffered()).use { zip ->
                    fun put(name: String, bytes: InputStream) {
                        zip.putNextEntry(ZipEntry(name))
                        bytes.use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                    // Primeiro o resumo: dá para mostrar o que há sem ler o resto.
                    put(MANIFEST, json.encodeToString(manifest).byteInputStream())
                    put(LIBRARY, library.inputStream())
                    put(DOWNLOADS, downloads.inputStream())
                    put(SETTINGS, Graph.settings.export().byteInputStream())
                    File(context.filesDir, "covers").listFiles()?.filter { it.isFile }?.forEach { put(COVERS + it.name, it.inputStream()) }
                }
                manifest
            } finally {
                work.deleteRecursively()
            }
        }

    /** O arquivo do banco, parado: sem o que ainda estava no diário e sem ninguém gravando. */
    private suspend fun snapshot(context: Context, db: RoomDatabase, name: String, to: File) {
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        db.withTransaction { context.getDatabasePath(name).copyTo(to, overwrite = true) }
    }

    private fun count(file: File, table: String): Int =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.rawQuery("SELECT COUNT(*) FROM $table", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        }

    /** O resumo de um backup, para a pessoa conferir antes de trocar tudo. */
    fun peek(input: InputStream): Manifest = ZipInputStream(input.buffered()).use { zip ->
        val first = runCatching { zip.nextEntry }.getOrNull()
        if (first?.name != MANIFEST) throw BackupException(Problem.NotABackup)
        val m = runCatching { json.decodeFromString<Manifest>(zip.readBytes().decodeToString()) }.getOrNull()
        if (m == null || m.app != APP) throw BackupException(Problem.NotABackup)
        if (m.libraryVersion > LibraryDatabase.VERSION || m.downloadsVersion > AppDatabase.VERSION) {
            throw BackupException(Problem.Newer)
        }
        m
    }

    /**
     * Troca os dados do app pelos do backup. Só mexe no que existe depois de abrir e
     * conferir o backup inteiro. Os bancos ficam fechados: chame [restart] em seguida.
     */
    suspend fun restore(context: Context, open: () -> InputStream) = withContext(Dispatchers.IO) {
        val manifest = open().use(::peek)
        val work = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            val covers = File(work, COVERS).apply { mkdirs() }
            ZipInputStream(open().buffered()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    val target = when {
                        entry.name == LIBRARY || entry.name == DOWNLOADS || entry.name == SETTINGS -> File(work, entry.name)
                        // Só o nome: um zip mal-intencionado não escolhe a pasta.
                        entry.name.startsWith(COVERS) && !entry.isDirectory -> File(covers, File(entry.name).name)
                        else -> null
                    }
                    target?.outputStream()?.use { zip.copyTo(it) }
                }
            }
            val library = File(work, LIBRARY)
            val downloads = File(work, DOWNLOADS)
            check(library, "tracks")
            check(downloads, "downloads")
            adapt(context, library, manifest)

            Graph.close()
            swap(library, context.getDatabasePath(LibraryDatabase.NAME))
            swap(downloads, context.getDatabasePath(AppDatabase.NAME))
            covers.copyRecursively(File(context.filesDir, "covers"), overwrite = true)
            File(work, SETTINGS).takeIf { it.isFile }?.let { Graph.settings.import(it.readText()) }
        } finally {
            work.deleteRecursively()
        }
    }

    private fun check(file: File, table: String) {
        val fine = file.isFile && runCatching {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                db.rawQuery("PRAGMA quick_check", null).use { it.moveToFirst() && it.getString(0) == "ok" } &&
                    db.rawQuery("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst() }
            }
        }.getOrDefault(false)
        if (!fine) throw BackupException(Problem.Damaged)
    }

    /** Acerta os endereços para este aparelho, onde as músicas podem não estar. */
    private fun adapt(context: Context, library: File, manifest: Manifest) {
        val base = context.filesDir.path
        SQLiteDatabase.openDatabase(library.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            fun has(table: String) =
                db.rawQuery("SELECT 1 FROM sqlite_master WHERE name = ?", arrayOf(table)).use { it.moveToFirst() }
            if (manifest.base.isNotEmpty() && manifest.base != base) {
                val columns = listOf("tracks" to "coverPath", "tracks" to "filePath", "playlists" to "coverImagePath", "artist_images" to "image")
                for ((table, column) in columns.filter { has(it.first) }) db.execSQL(
                    "UPDATE $table SET $column = ? || substr($column, ?) WHERE substr($column, 1, ?) = ?",
                    arrayOf<Any>(base, manifest.base.length + 1, manifest.base.length, manifest.base),
                )
            }
            val files = db.rawQuery("SELECT id, filePath, origin FROM tracks WHERE filePath IS NOT NULL", null).use { c ->
                generateSequence { if (c.moveToNext()) Triple(c.getLong(0), c.getString(1), c.getString(2)) else null }.toList()
            }
            for ((id, path, origin) in files) {
                val here = LibraryCare.opens(context, path)
                when {
                    here -> db.execSQL("UPDATE tracks SET missing = 0 WHERE id = $id")
                    // A sincronização baixa de novo a que veio do computador.
                    origin == "SYNC" -> db.execSQL("UPDATE tracks SET filePath = NULL, downloadState = 'NONE' WHERE id = $id")
                    else -> db.execSQL("UPDATE tracks SET missing = 1 WHERE id = $id")
                }
            }
        }
    }

    /** O banco que sai fica guardado ao lado, como `.antes`. */
    private fun swap(from: File, to: File) {
        for (suffix in listOf("-wal", "-shm", "-journal")) File(to.path + suffix).delete()
        to.parentFile?.mkdirs()
        if (to.exists()) to.copyTo(File(to.path + ".antes"), overwrite = true)
        from.copyTo(to, overwrite = true)
    }

    /** Recomeça o app: tudo o que está na memória ainda é dos dados antigos. */
    fun restart(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        context.startActivity(Intent.makeRestartActivityTask(launch?.component))
        Runtime.getRuntime().exit(0)
    }

    fun input(context: Context, uri: Uri): InputStream =
        context.contentResolver.openInputStream(uri) ?: throw BackupException(Problem.NotABackup)
}
