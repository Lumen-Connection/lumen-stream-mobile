package com.lumenconnection.stream.library

import com.lumenconnection.stream.util.TextUtils
import kotlinx.serialization.Serializable
import kotlin.math.abs

private const val DAY = 24L * 60 * 60 * 1000

/** Número embaralhado, sempre o mesmo para os mesmos dois. */
internal fun noise(id: Long, seed: Long): Long {
    var x = (id * -0x61c8864680b583ebL) xor (seed * -0x2ea5b2ce2d6e12fdL)
    x = x xor (x ushr 31)
    x *= -0x40a7b892e31b1a47L
    return (x xor (x ushr 29)) and Long.MAX_VALUE
}

/** As listas que o app monta sozinho. Calculadas na hora: não viram playlist nem vão para o computador. */
enum class Smart {
    /** Depende do histórico e fica guardada até a segunda seguinte: vem de [LibraryRepository.week]. */
    Week,
    MostPlayed, Recent, Forgotten, Unheard;

    fun of(tracks: List<TrackEntity>, now: Long): List<TrackEntity> {
        val cutoff = now - 30 * DAY
        val here = tracks.filterNot { it.missing }
        return when (this) {
            Week -> emptyList()
            MostPlayed -> here.filter { it.playCount > 0 }
                .sortedWith(compareBy({ -it.playCount }, { -it.lastPlayedAt }, { it.id })).take(TOP)
            Recent -> here.sortedWith(compareBy({ -it.addedAt }, { -it.id })).take(TOP)
            // Recém-chegada ou recém-curtida ainda não teve tempo de ficar parada.
            Forgotten -> here.filter { it.liked && maxOf(it.lastPlayedAt, it.likedAt, it.addedAt) < cutoff }
                .sortedWith(compareBy({ it.lastPlayedAt }, { it.id }))
            Unheard -> here.filter { it.playCount == 0 }.sortedWith(compareBy({ -it.addedAt }, { -it.id }))
        }
    }

    private companion object {
        const val TOP = 50
    }
}

// --- Playlists por regras -------------------------------------------------------

/** Os nomes são os do computador: o formato gravado é o mesmo dos dois lados. */
enum class RuleField(vararg val ops: RuleOp) {
    Genre(RuleOp.Contains, RuleOp.Lacks),
    Artist(RuleOp.Contains, RuleOp.Lacks),
    Album(RuleOp.Contains, RuleOp.Lacks),
    Title(RuleOp.Contains, RuleOp.Lacks),
    Year(RuleOp.AtLeast, RuleOp.AtMost),
    Minutes(RuleOp.AtLeast, RuleOp.AtMost),
    Plays(RuleOp.AtLeast, RuleOp.AtMost),
    /** Dias desde a última vez. */
    Played(RuleOp.Within, RuleOp.Before),
    /** Dias desde que entrou. */
    Added(RuleOp.Within, RuleOp.Before),
    Liked(RuleOp.Yes, RuleOp.No),
}

enum class RuleOp {
    Contains, Lacks, AtLeast, AtMost,
    /** Nos últimos N dias. */
    Within,
    /** Há mais de N dias, ou nunca. */
    Before,
    Yes, No,
}

enum class RuleOrder { Newest, MostPlayed, Oldest, Title, Shuffled }

@Serializable
data class Rule(val field: RuleField, val op: RuleOp, val value: String = "") {
    /** Falta dizer o quê: não filtra nada até ser preenchida. */
    val blank: Boolean get() = this.field != RuleField.Liked && value.isBlank()

    fun accepts(t: TrackEntity, artists: Artists.Index, now: Long): Boolean {
        val n = value.trim().replace(',', '.').toDoubleOrNull() ?: 0.0
        fun text(hay: String) = (TextUtils.words(value) in TextUtils.words(hay)) == (op != RuleOp.Lacks)
        // Ano desconhecido não entra nem em "até".
        fun number(v: Double, known: Boolean) = known && if (op == RuleOp.AtMost) v <= n else v >= n
        fun days(at: Long) = (at > 0 && at >= now - (n * DAY).toLong()) == (op != RuleOp.Before)
        return when (field) {
            RuleField.Genre -> text(t.genre)
            RuleField.Album -> text(t.album)
            RuleField.Title -> text(t.title)
            RuleField.Artist -> text(artists.of(t.id).joinToString(" ") + " " + t.artist)
            RuleField.Year -> number(t.year.toDouble(), t.year > 0)
            RuleField.Minutes -> number(t.durationMs / 60_000.0, t.durationMs > 0)
            RuleField.Plays -> number(t.playCount.toDouble(), true)
            RuleField.Played -> days(t.lastPlayedAt)
            RuleField.Added -> days(t.addedAt)
            RuleField.Liked -> t.liked == (op != RuleOp.No)
        }
    }
}

@Serializable
data class RuleSet(
    /** Todas as regras, ou qualquer uma. */
    val all: Boolean = true,
    val rules: List<Rule> = listOf(Rule(RuleField.Artist, RuleOp.Contains)),
    val order: RuleOrder = RuleOrder.Newest,
    /** 0 = sem limite. */
    val limit: Int = 0,
) {
    fun of(tracks: List<TrackEntity>, artists: Artists.Index, now: Long): List<TrackEntity> {
        val active = rules.filterNot { it.blank }
        // Sem regra nenhuma seria a biblioteca inteira, que já tem a tela dela.
        if (active.isEmpty()) return emptyList()
        val found = tracks.filter { t ->
            !t.missing && if (all) active.all { it.accepts(t, artists, now) } else active.any { it.accepts(t, artists, now) }
        }
        val sorted = when (order) {
            RuleOrder.Newest -> found.sortedWith(compareBy({ -it.addedAt }, { -it.id }))
            RuleOrder.MostPlayed -> found.sortedWith(compareBy({ -it.playCount }, { -it.lastPlayedAt }, { it.id }))
            RuleOrder.Oldest -> found.sortedWith(compareBy({ it.lastPlayedAt }, { it.id }))
            RuleOrder.Title -> found.sortedWith(compareBy({ Artists.key(it.title) }, { it.id }))
            // Muda a cada dia, não a cada redesenho.
            RuleOrder.Shuffled -> found.sortedBy { noise(it.id, now / DAY) }
        }
        return if (limit > 0) sorted.take(limit) else sorted
    }
}

// --- Rádio ------------------------------------------------------------------------

/** Rádio da música: uma fila parecida com ela, só com o que está na biblioteca. Nada é buscado na internet. */
object Radio {
    private const val SIZE = 50

    private fun genres(t: TrackEntity): Set<String> =
        t.genre.split(',', ';', '/', '|').map(TextUtils::words).filter { it.isNotEmpty() }.toSet()

    /**
     * A própria música e depois as parecidas. Estar na mesma playlist conta: foi a
     * pessoa quem juntou, e muito arquivo baixado não traz gênero nem ano.
     */
    fun build(
        seed: TrackEntity,
        tracks: List<TrackEntity>,
        artists: Artists.Index,
        playlists: Map<Long, List<Long>>,
        dice: Long,
    ): List<TrackEntity> {
        val who = artists.of(seed.id).map(Artists::key).toSet()
        val mood = genres(seed)
        val together = HashMap<Long, Int>()
        // Uma playlist com a biblioteca inteira não diz nada sobre ninguém.
        playlists.values.filter { seed.id in it && it.size * 2 < maxOf(tracks.size, 40) }
            .forEach { ids -> ids.forEach { together.merge(it, 1, Int::plus) } }

        val pool = tracks.filter { it.id != seed.id && !it.missing && !it.isRemoteOnly }.mapNotNull { t ->
            val same = artists.of(t.id).any { Artists.key(it) in who }
            val genre = genres(t).any { it in mood }
            val shared = minOf(together[t.id] ?: 0, 3)
            var like = (if (same) 4.0 else 0.0) + (if (genre) 3.0 else 0.0) + shared * 1.5
            if (seed.year > 0 && t.year > 0) {
                like += when (abs(seed.year - t.year)) { in 0..3 -> 1.5; in 4..8 -> 0.7; else -> 0.0 }
            }
            // Só o ano igual é pouco para chamar de parecida.
            if (!same && !genre && shared == 0) return@mapNotNull null
            if (t.liked) like += 0.5
            like += noise(t.id, dice) % 1000 / 1000.0 * 2
            like to t
        }.sortedWith(compareBy({ -it.first }, { it.second.id })).map { it.second }.toMutableList()

        fun lead(t: TrackEntity) = artists.of(t.id).firstOrNull()?.let(Artists::key)
        val out = mutableListOf(seed)
        while (out.size < SIZE && pool.isNotEmpty()) {
            // A melhor que não repita quem acabou de tocar; só com ele, segue assim mesmo.
            val at = pool.indexOfFirst { lead(it) != lead(out.last()) }.coerceAtLeast(0)
            out += pool.removeAt(at)
        }
        return out
    }
}

// --- Repetidas ----------------------------------------------------------------------

object Duplicates {
    /** Quanto duas cópias da mesma gravação podem diferir. */
    private const val SAME_MS = 2_500L

    /**
     * Grupos da mesma música; a que vale manter vem primeiro. As que vieram do
     * computador nunca são descartadas: a próxima sincronização as traria de volta.
     */
    fun find(tracks: List<TrackEntity>): List<List<TrackEntity>> =
        tracks.filter { !it.missing && !it.isRemoteOnly && it.durationMs > 0 }
            .groupBy { t ->
                val (title, artist) = TitleCleaner.clean(t.title, t.artist)
                Artists.key(title) to Artists.split(artist).firstOrNull()?.let(Artists::key).orEmpty()
            }
            .values.flatMap { list ->
                val runs = mutableListOf<MutableList<TrackEntity>>()
                for (t in list.sortedBy { it.durationMs }) {
                    val last = runs.lastOrNull()
                    if (last != null && t.durationMs - last.last().durationMs <= SAME_MS) last += t else runs += mutableListOf(t)
                }
                runs
            }
            .mapNotNull { run ->
                val synced = run.filter { it.origin == Origin.SYNC }
                val own = run.filter { it.origin != Origin.SYNC }.sortedWith(compareBy({ -it.playCount }, { it.id }))
                val group = synced.take(1) + own
                group.takeIf { it.size > 1 }
            }
            .sortedBy { Artists.key(it.first().title) }
}
