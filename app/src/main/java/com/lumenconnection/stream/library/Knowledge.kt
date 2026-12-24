package com.lumenconnection.stream.library

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * O que o computador mediu e contou sobre uma música. O som não é medido aqui: a
 * conta pesa na bateria, e as músicas do computador já chegam medidas.
 */
@Entity(
    tableName = "song_facts",
    foreignKeys = [ForeignKey(TrackEntity::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)],
)
data class SongFactsEntity(
    @PrimaryKey val trackId: Long,
    val bpm: Int = 0,
    /** Na roda dos tons: `8A` é lá menor. */
    val songKey: String = "",
    /** 0 a 100. */
    val energy: Int = 0,
    /** Onde o som começa e termina, sem o silêncio das pontas. */
    val startMs: Long = 0,
    val endMs: Long = 0,
    /** Até onde vão os agudos. */
    val cutoffHz: Int = 0,
    val measured: Boolean = false,
    val codec: String = "",
    val kbps: Int = 0,
    val sampleRate: Int = 0,
    val bits: Int = 0,
    val trackNo: Int = 0,
    val discNo: Int = 0,
    /** O que o computador disse da última vez: se a pessoa não mudou aqui, segue o dele. */
    val album: String = "",
    val genre: String = "",
    val year: Int = 0,
)

@Entity(
    tableName = "lyrics",
    foreignKeys = [ForeignKey(TrackEntity::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)],
)
data class LyricsEntity(
    @PrimaryKey val trackId: Long,
    /** Com os tempos de cada verso, quando há (formato LRC). */
    val body: String = "",
    val origin: String = "",
    val translation: String = "",
    /** Colada aqui: a do computador não a troca. */
    val ownTranslation: Boolean = false,
    /** Quando se perguntou ao LRCLIB pela última vez. */
    val askedAt: Long = 0,
) {
    companion object {
        const val PC = "pc"
        const val NET = "net"
    }
}

@Entity(
    tableName = "credits",
    foreignKeys = [ForeignKey(TrackEntity::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)],
)
data class CreditsEntity(@PrimaryKey val trackId: Long, val body: String) {
    fun list(): List<Credit> = runCatching { Json.decodeFromString<List<Credit>>(body) }.getOrDefault(emptyList())
}

/** Uma pessoa e o que ela fez na música. */
@Serializable
data class Credit(val role: String, val name: String)

/**
 * Uma escuta. O nome vai junto: o registro vale mesmo se a música sair da
 * biblioteca. As do computador só vêm quando ele permite, e são trocadas inteiras.
 */
@Entity(tableName = "plays", indices = [Index("at")])
data class PlayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val at: Long,
    val ms: Long,
    val plays: Int,
    @ColumnInfo(defaultValue = "0") val fromPc: Boolean = false,
)

data class LyricBody(val trackId: Long, val body: String)

@Dao
interface KnowledgeDao {
    @Query("SELECT * FROM song_facts")
    fun observeFacts(): Flow<List<SongFactsEntity>>

    @Query("SELECT * FROM song_facts")
    suspend fun facts(): List<SongFactsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveFacts(all: List<SongFactsEntity>)

    /** Do computador e ainda sem dados: os guardados de antes não bastam. */
    @Query("SELECT COUNT(*) FROM tracks WHERE remoteId IS NOT NULL AND id NOT IN (SELECT trackId FROM song_facts)")
    suspend fun withoutFacts(): Int

    @Query("SELECT * FROM lyrics WHERE trackId = :id")
    fun observeLyrics(id: Long): Flow<LyricsEntity?>

    @Query("SELECT * FROM lyrics WHERE trackId = :id")
    suspend fun lyrics(id: Long): LyricsEntity?

    @Query("SELECT * FROM lyrics")
    suspend fun allLyrics(): List<LyricsEntity>

    @Query("SELECT trackId, body FROM lyrics WHERE body != ''")
    fun observeBodies(): Flow<List<LyricBody>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveLyrics(lyrics: LyricsEntity)

    @Query("SELECT * FROM credits WHERE trackId = :id")
    suspend fun credits(id: Long): CreditsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCredits(credits: CreditsEntity)

    @Query("DELETE FROM credits WHERE trackId = :id")
    suspend fun dropCredits(id: Long)

    @Insert
    suspend fun addPlay(play: PlayEntity): Long

    @Query("UPDATE plays SET ms = :ms WHERE id = :id")
    suspend fun setHeard(id: Long, ms: Long)

    @Insert
    suspend fun addPlays(plays: List<PlayEntity>)

    @Query("DELETE FROM plays WHERE fromPc = 1")
    suspend fun dropPcPlays()

    @Transaction
    suspend fun replacePcPlays(plays: List<PlayEntity>) {
        dropPcPlays()
        plays.chunked(500).forEach { addPlays(it) }
    }

    @Query("SELECT * FROM plays ORDER BY at, id")
    fun observePlays(): Flow<List<PlayEntity>>

    @Query("SELECT * FROM plays WHERE at >= :from ORDER BY at, id")
    suspend fun playsSince(from: Long): List<PlayEntity>
}
