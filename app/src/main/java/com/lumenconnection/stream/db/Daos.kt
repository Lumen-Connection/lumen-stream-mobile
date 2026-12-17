package com.lumenconnection.stream.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Query("SELECT * FROM media ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MediaItem>>

    @Query(
        "SELECT * FROM media WHERE title LIKE '%' || :query || '%' " +
            "OR uploader LIKE '%' || :query || '%' OR tags LIKE '%' || :query || '%' " +
            "ORDER BY createdAt DESC"
    )
    fun search(query: String): Flow<List<MediaItem>>

    @Query("SELECT * FROM media WHERE favorite = 1 ORDER BY createdAt DESC")
    fun observeFavorites(): Flow<List<MediaItem>>

    @Query("SELECT * FROM media WHERE id = :id")
    suspend fun byId(id: Long): MediaItem?

    @Query("SELECT * FROM media WHERE kind = 'audio'")
    suspend fun allAudio(): List<MediaItem>

    @Insert
    suspend fun insert(item: MediaItem): Long

    @Update
    suspend fun update(item: MediaItem)

    @Delete
    suspend fun delete(item: MediaItem)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadTask>>

    @Query("SELECT * FROM downloads WHERE status = 'QUEUED' ORDER BY createdAt ASC LIMIT 1")
    suspend fun nextQueued(): DownloadTask?

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun byId(id: Long): DownloadTask?

    @Insert
    suspend fun insert(task: DownloadTask): Long

    @Insert
    suspend fun insertAll(tasks: List<DownloadTask>)

    @Query("SELECT COUNT(*) FROM downloads WHERE status IN ('QUEUED','RUNNING','PROCESSING')")
    fun observeActiveCount(): Flow<Int>

    @Update
    suspend fun update(task: DownloadTask)

    @Query("UPDATE downloads SET status = :status, error = :error WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, error: String? = null)

    /** Quem ainda não começou é cancelado aqui mesmo; o que está rodando para sozinho. */
    @Query("UPDATE downloads SET status = 'CANCELLED' WHERE id = :id AND status = 'QUEUED'")
    suspend fun cancelQueued(id: Long)

    @Query("UPDATE downloads SET progress = :progress, status = :status, engine = :engine, title = :title WHERE id = :id")
    suspend fun setProgress(id: Long, progress: Float, status: String, engine: String?, title: String?)

    /**
     * Tarefas que estavam em andamento quando o processo morreu (sistema matou
     * o app, reboot) voltam para a fila — senão ficavam em RUNNING para sempre,
     * já que [nextQueued] só pega QUEUED. Retorna quantas foram re-enfileiradas.
     */
    @Query("UPDATE downloads SET status = 'QUEUED', progress = 0 WHERE status IN ('RUNNING','PROCESSING')")
    suspend fun requeueInterrupted(): Int

    @Query("SELECT COUNT(*) FROM downloads WHERE status = 'QUEUED'")
    suspend fun countQueued(): Int

    @Query("DELETE FROM downloads WHERE status IN ('DONE','FAILED','CANCELLED')")
    suspend fun clearFinished()
}
