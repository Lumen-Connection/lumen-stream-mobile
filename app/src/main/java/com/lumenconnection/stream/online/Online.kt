package com.lumenconnection.stream.online

import com.lumenconnection.stream.BuildConfig
import com.lumenconnection.stream.extractor.NewPipeDownloaderImpl
import com.lumenconnection.stream.library.Credit
import com.lumenconnection.stream.library.TitleCleaner
import com.lumenconnection.stream.util.TextUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

/** Parou por aqui: sem resposta, ou o serviço pediu uma pausa. */
class OnlineException(val busy: Boolean) : IOException(if (busy) "busy" else "offline")

/** O que o MusicBrainz conta de uma gravação. */
data class Found(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val year: Int = 0,
    val genre: String = "",
    val credits: List<Credit> = emptyList(),
    /** Nome, artista e duração batem. Sem isto, a pessoa é quem marca. */
    val sure: Boolean = false,
)

/**
 * O que se busca na internet, sempre a pedido e com a opção ligada: letras no LRCLIB
 * e dados no MusicBrainz. Nada identifica a pessoa: vão o nome da música, o artista
 * e, para a letra, a duração. As escolhas são as do computador (`src/music/online.rs`).
 */
class Online(private val lrclib: String = "https://lrclib.net", private val musicBrainz: String = "https://musicbrainz.org") {

    private class Pace(private val everyMs: Long) {
        private val turn = Mutex()
        private var last = 0L

        suspend fun wait() = turn.withLock {
            delay(last + everyMs - System.currentTimeMillis())
            last = System.currentTimeMillis()
        }
    }

    private val client = NewPipeDownloaderImpl.instance.client.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()

    /** Nulo = o serviço respondeu que não tem. */
    private suspend fun json(pace: Pace, url: String): JsonElement? = withContext(Dispatchers.IO) {
        repeat(3) { attempt ->
            pace.wait()
            val last = attempt == 2
            val request = Request.Builder().url(url).header("User-Agent", AGENT).header("Accept", "application/json").build()
            val pause = try {
                client.newCall(request).execute().use { r ->
                    when {
                        r.code == 200 -> return@withContext runCatching { Json.parseToJsonElement(r.body.string()) }
                            .getOrElse { throw OnlineException(busy = false) }
                        r.code == 400 || r.code == 404 -> return@withContext null
                        r.code != 429 && r.code < 500 -> throw OnlineException(busy = false)
                        last -> throw OnlineException(busy = true)
                        else -> (r.header("Retry-After")?.toLongOrNull() ?: 3).coerceIn(0, 60) * 1000 + Random.nextLong(500)
                    }
                }
            } catch (e: OnlineException) {
                throw e
            } catch (e: IOException) {
                if (last) throw OnlineException(busy = false)
                0L
            }
            delay(pause)
        }
        throw OnlineException(busy = true)
    }

    // --- Letra ---

    suspend fun lyrics(rawTitle: String, rawArtist: String, durationMs: Long): String? {
        val (title, artist) = TitleCleaner.clean(rawTitle, rawArtist)
        if (title.isBlank() || artist.isBlank()) return null
        json(LRCLIB, "$lrclib/api/get?track_name=${q(title)}&artist_name=${q(artist)}&duration=${(durationMs + 500) / 1000}")
            ?.let(::lyricText)?.let { return it }
        val first = firstArtist(artist)
        val list = json(LRCLIB, "$lrclib/api/search?track_name=${q(title)}&artist_name=${q(first)}") ?: return null
        fun far(v: JsonElement) = abs((v["duration"].num() * 1000).toLong() - durationMs)
        return list.list()
            .filter { sameName(it["trackName"].text(), title) && TextUtils.words(first) in TextUtils.words(it["artistName"].text()) }
            .filter { (durationMs == 0L || far(it) <= SAME_MS) && lyricText(it) != null }
            .minWithOrNull(compareBy({ it["syncedLyrics"].text().isEmpty() }, ::far))
            ?.let(::lyricText)
    }

    private fun lyricText(v: JsonElement): String? =
        listOf(v["syncedLyrics"].text(), v["plainLyrics"].text()).firstOrNull { it.isNotEmpty() }

    // --- Dados ---

    suspend fun song(rawTitle: String, rawArtist: String, durationMs: Long): Found? {
        val (title, artist) = TitleCleaner.clean(rawTitle, rawArtist)
        if (title.isBlank() || artist.isBlank()) return null
        val first = firstArtist(artist)
        fun quoted(s: String) = s.replace('\\', ' ').replace('"', ' ')
        val query = q("recording:\"${quoted(title)}\" AND artist:\"${quoted(first)}\"")
        val found = json(MUSICBRAINZ, "$musicBrainz/ws/2/recording?query=$query&fmt=json&limit=25") ?: return null
        val (id, sure) = pick(found, title, first, durationMs) ?: return null
        val inc = "artist-credits+releases+release-groups+media+genres+artist-rels+work-rels+work-level-rels"
        return json(MUSICBRAINZ, "$musicBrainz/ws/2/recording/$id?inc=$inc&fmt=json")?.let { describe(it, sure) }
    }

    /** A gravação mais provável e se há certeza. */
    private fun pick(v: JsonElement, title: String, artist: String, durationMs: Long): Pair<String, Boolean>? {
        fun live(s: String) = TextUtils.words(s).split(' ').any { it == "live" || it == "vivo" }
        return v["recordings"].list().mapNotNull { r ->
            val id = r["id"].text()
            if (r["score"].num() < 80 || id.isEmpty() || !sameName(r["title"].text(), title)) return@mapNotNull null
            if (TextUtils.words(artist) !in TextUtils.words(creditLine(r["artist-credit"]))) return@mapNotNull null
            val length = r["length"].num().toLong()
            val off = if (length > 0 && durationMs > 0) abs(length - durationMs) else SAME_MS + 1
            val release = bestRelease(r)
            var bad = min(off, 60_000) / 250 + if (off > SAME_MS) 60 else 0
            bad += release?.let { (if (extra(it)) 25 else 0) + kind(it) * 4 + if (it["status"].text() != "Official") 10 else 0 } ?: 40
            if (live(r["disambiguation"].text()) != live(title)) bad += 50
            Triple(bad, id, off <= SAME_MS && release != null)
        }.minWithOrNull(compareBy({ it.first }, { it.second }))?.let { it.second to it.third }
    }

    private fun describe(v: JsonElement, sure: Boolean): Found {
        val release = bestRelease(v)
        val group = release?.get("release-group")
        val recorded = year(v["first-release-date"])
        val first = year(group["first-release-date"])
        fun byVotes(list: JsonElement?) = list.list().maxByOrNull { it["count"].num() }?.get("name").text().ifEmpty { null }
        val genre = byVotes(v["genres"]) ?: byVotes(group["genres"])
            ?: byVotes(v["artist-credit"].list().firstOrNull()?.get("artist")["genres"])
        return Found(
            title = v["title"].text(),
            artist = creditLine(v["artist-credit"]),
            album = release["title"].text(),
            // Coletânea nova de música antiga: o ano é o da gravação.
            year = if (recorded == 0 || first in 1..<recorded) first else recorded,
            genre = genre.orEmpty().replaceFirstChar { it.uppercase() },
            credits = credits(v),
            sure = sure,
        )
    }

    private fun credits(v: JsonElement): List<Credit> = v["relations"].list().flatMap { r ->
        when (r["target-type"].text()) {
            "work" -> r["work"]["relations"].list().filter { it["type"].text() in AUTHORS }.map { it["type"].text() to it["artist"] }
            "artist" -> {
                val role = r["type"].text()
                val what = r["attributes"].list().firstOrNull().text()
                // "instrument" sozinho não diz nada: vale o instrumento.
                listOf((if (role == "instrument" && what.isNotEmpty()) what else role) to r["artist"])
            }
            else -> emptyList()
        }
    }.map { (role, who) -> Credit(role, plain(who["name"].text())) }.filter { it.name.isNotEmpty() }.distinct()

    private fun creditLine(v: JsonElement?) = plain(v.list().joinToString("") { it["name"].text() + it["joinphrase"].raw() }).trim()

    private fun extra(release: JsonElement) = release["release-group"]["secondary-types"].list().isNotEmpty()

    private fun kind(release: JsonElement) = when (release["release-group"]["primary-type"].text()) {
        "Album" -> 0; "EP" -> 1; "Single" -> 2; else -> 3
    }

    /** O disco que dá nome ao álbum: o de estúdio, o primeiro. */
    private fun bestRelease(v: JsonElement): JsonElement? = v["releases"].list().minWithOrNull(
        compareBy(
            ::extra, ::kind, { it["status"].text() != "Official" },
            { r -> listOf(year(r["release-group"]["first-release-date"]), year(r["date"])).firstOrNull { it > 0 } ?: 9999 },
            { it["title"].text() },
        )
    )

    private companion object {
        const val AGENT = "Volumen/${BuildConfig.VERSION_NAME} ( https://github.com/Lumen-Connection/lumen-stream-mobile )"
        /** Quanto a gravação achada pode diferir da que se tem. */
        const val SAME_MS = 5_000L
        val AUTHORS = setOf("composer", "lyricist", "writer", "arranger", "librettist")
        // Um para o app todo: o MusicBrainz recusa tudo de quem passa de um por segundo.
        val MUSICBRAINZ = Pace(1_100)
        val LRCLIB = Pace(700)

        fun q(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        fun firstArtist(s: String) = s.split(',', '&', ';').first().trim().ifEmpty { s }
        /** O hífen especial do MusicBrainz não casa com o que as pessoas digitam. */
        fun plain(s: String) = s.replace('\u2010', '-')
        fun year(v: JsonElement?) = v.text().take(4).toIntOrNull() ?: 0

        /** O mesmo nome, sem o que vem entre parênteses. */
        fun sameName(a: String, b: String): Boolean {
            fun bare(s: String) = TextUtils.words(s.substringBefore('(').substringBefore('['))
            return bare(a).isNotEmpty() && bare(a) == bare(b)
        }

        operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
        fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray).orEmpty()
        fun JsonElement?.raw(): String = (this as? JsonPrimitive)?.contentOrNull.orEmpty()
        fun JsonElement?.text(): String = raw().trim()
        fun JsonElement?.num(): Double = (this as? JsonPrimitive)?.doubleOrNull ?: 0.0
    }
}
