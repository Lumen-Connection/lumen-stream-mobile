package com.lumenconnection.stream.library

import com.lumenconnection.stream.util.TextUtils
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/** Um mês, ou o ano inteiro com [month] nulo. */
data class Period(val year: Int, val month: Int?) {
    fun step(by: Long): Period =
        if (month == null) Period(year + by.toInt(), null)
        else YearMonth.of(year, month).plusMonths(by).let { Period(it.year, it.monthValue) }

    private fun start(zone: ZoneId) = LocalDate.of(year, month ?: 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun contains(at: Long, zone: ZoneId = ZoneId.systemDefault()) = at >= start(zone) && at < step(1).start(zone)

    companion object {
        fun monthOf(at: Long, zone: ZoneId = ZoneId.systemDefault()): Period =
            Instant.ofEpochMilli(at).atZone(zone).let { Period(it.year, it.monthValue) }
    }
}

data class Top(val name: String, val artist: String, val plays: Int, val ms: Long, val trackId: Long)

data class Recap(
    val ms: Long,
    val plays: Int,
    val songs: Int,
    val artistCount: Int,
    val tracks: List<Top>,
    val artists: List<Top>,
)

data class Memory(val period: Period, val ms: Long, val trackIds: List<Long>)

/** Contas sobre o histórico de escuta, as mesmas do computador (`src/music/history.rs`). */
object History {
    private const val TOP = 10
    private const val DAY = 24L * 60 * 60 * 1000

    private fun rank(rows: List<PlayEntity>, key: (PlayEntity) -> String?, name: (PlayEntity) -> String): List<Top> =
        rows.mapNotNull { r -> key(r)?.let { it to r } }.groupBy({ it.first }, { it.second }).values
            .map { g -> Top(name(g.first()), g.first().artist, g.sumOf { it.plays }, g.sumOf { it.ms }, g.last().trackId) }
            .filter { it.plays > 0 }
            .sortedWith(compareBy({ -it.plays }, { -it.ms }, { it.name }))

    fun recap(rows: List<PlayEntity>): Recap {
        fun f(s: String) = TextUtils.normalized(s)
        val tracks = rank(rows, { f(it.title) + "\u0000" + f(it.artist) }, { it.title })
        val artists = rank(rows, { f(it.artist).ifEmpty { null } }, { it.artist })
        return Recap(rows.sumOf { it.ms }, rows.sumOf { it.plays }, tracks.size, artists.size, tracks.take(TOP), artists.take(TOP))
    }

    /** Da mais ouvida para a menos. */
    fun favourites(rows: List<PlayEntity>, max: Int = 50): List<Long> =
        rows.filter { it.trackId > 0 }.groupBy { it.trackId }
            .map { (id, g) -> Triple(id, g.sumOf { it.plays }, g.sumOf { it.ms }) }
            .filter { it.second > 0 }
            .sortedWith(compareBy({ -it.second }, { -it.third }, { it.first }))
            .take(max).map { it.first }

    /** Os meses com o que ouvir de novo. O atual fica fora: ainda não é lembrança. */
    fun months(rows: List<PlayEntity>, now: Long): List<Memory> {
        val current = Period.monthOf(now)
        return rows.groupBy { Period.monthOf(it.at) }.filterKeys { it != current }
            .map { (p, g) -> Memory(p, g.sumOf { it.ms }, favourites(g)) }
            .filter { it.trackIds.isNotEmpty() }
            .sortedWith(compareBy({ -it.period.year }, { -(it.period.month ?: 0) }))
    }

    /** O que se ouvia nesta época, no ano mais recente que tenha algo: 10 dias para cada lado. */
    fun thisTime(rows: List<PlayEntity>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<Int, List<Long>>? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (1L..20L).firstNotNullOfOrNull { back ->
            val then = today.minusYears(back)
            val at = then.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            favourites(rows.filter { abs(it.at - at) <= 10 * DAY }).takeIf { it.size >= 5 }?.let { then.year to it }
        }
    }
}

/** "Sua semana": renovada toda segunda. */
object Week {
    const val SIZE = 30
    private const val DAY = 24L * 60 * 60 * 1000
    /** De quantos dias de escuta saem as favoritas. */
    const val WINDOW = 35 * DAY

    fun monday(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().let { it.minusDays(it.dayOfWeek.value - 1L).toEpochDay() }

    /** Metade do que mais se ouviu, um terço do que ficou parado e o resto do que nunca tocou. */
    fun build(tracks: List<TrackEntity>, plays: Map<Long, Int>, now: Long): List<TrackEntity> {
        val seed = monday(now)
        val cutoff = now - 30 * DAY
        fun dice(t: TrackEntity) = noise(t.id, seed)
        val have = tracks.filter { !it.missing && !it.isRemoteOnly }
        val loved = have.filter { (plays[it.id] ?: 0) > 0 }.sortedWith(compareBy({ -plays.getValue(it.id) }, ::dice)).take(SIZE)
            // Das favoritas, um sorteio: senão seriam sempre as mesmas.
            .sortedBy { dice(it) % 1000 / plays.getValue(it.id) }.iterator()
        val old = have.filter { (it.liked || it.playCount > 0) && it.lastPlayedAt < cutoff && it.addedAt < cutoff && it.id !in plays }
            .sortedWith(compareBy({ !it.liked }, ::dice)).iterator()
        val new = have.filter { it.playCount == 0 && !it.liked }.sortedBy(::dice).iterator()
        val out = LinkedHashMap<Long, TrackEntity>()
        for (i in 0 until SIZE) {
            // Faltando de um lado, os outros completam.
            val order = when (i % 6) { 0, 2, 4 -> listOf(loved, old, new); 1, 3 -> listOf(old, new, loved); else -> listOf(new, old, loved) }
            val t = order.firstOrNull { it.hasNext() }?.next() ?: break
            out.putIfAbsent(t.id, t)
        }
        return Mixer.spread(out.values.toList())
    }
}
