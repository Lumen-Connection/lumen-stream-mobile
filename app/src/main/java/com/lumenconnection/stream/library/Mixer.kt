package com.lumenconnection.stream.library

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

typealias Facts = Map<Long, SongFactsEntity>

enum class Mood(val energy: Int, val bpm: Int) { Calm(25, 80), Focus(45, 100), Happy(70, 118), Workout(85, 140) }

/** [discover]: 0 = só as mais ouvidas, 100 = só as quase nunca ouvidas. */
data class MoodSet(val mood: Mood, val energy: Int = mood.energy, val bpm: Int = mood.bpm, val discover: Int = 35)

/**
 * Combinar músicas pelo som: ordem por ritmo e tom, humor e caminho entre duas.
 * As contas são as do computador (`src/music/mix.rs`).
 */
object Mixer {
    private const val RADIO = 50
    /** Cortes menores que isto não se percebem. */
    private const val WORTH_CUTTING = 700L
    /** Um silêncio enorme no começo pode ser de propósito. */
    private const val MAX_LEAD = 20_000L

    private fun wheel(key: String): Pair<Int, Boolean>? {
        val n = key.dropLast(1).toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        return when (key.last()) { 'A' -> n to true; 'B' -> n to false; else -> null }
    }

    /** 0 é o mesmo tom, 1 combina, 6 é o mais distante. */
    fun keyDistance(a: String, b: String): Int? {
        val (x, minorX) = wheel(a) ?: return null
        val (y, minorY) = wheel(b) ?: return null
        val d = (x - y).mod(12)
        return min(d, 12 - d) + if (minorX != minorY) 1 else 0
    }

    private val MINOR = listOf(8, 3, 10, 5, 0, 7, 2, 9, 4, 11, 6, 1)
    private val MAJOR = listOf(11, 6, 1, 8, 3, 10, 5, 0, 7, 2, 9, 4)
    private val PT = listOf("Dó", "Dó♯", "Ré", "Mi♭", "Mi", "Fá", "Fá♯", "Sol", "Lá♭", "Lá", "Si♭", "Si")
    private val EN = listOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")

    /** `8A` → "Lá menor". */
    fun keyName(key: String, pt: Boolean): String {
        val (n, minor) = wheel(key) ?: return ""
        val note = (if (minor) MINOR else MAJOR)[n - 1]
        return if (pt) "${PT[note]} ${if (minor) "menor" else "maior"}" else "${EN[note]} ${if (minor) "minor" else "major"}"
    }

    private fun known(facts: Facts, id: Long) = facts[id]?.takeIf { it.measured }

    /** Diferença de ritmo, em fração. Metade e dobro contam como parecidos. */
    private fun tempoGap(a: Double, b: Double): Double? {
        if (a <= 0 || b <= 0) return null
        val r = max(a / b, b / a)
        return min(r - 1, abs(r / 2 - 1) + 0.05)
    }

    private fun bpm(facts: Facts, id: Long) = (facts[id]?.bpm ?: 0).toDouble()

    /** Quanto a passagem de uma para a outra incomoda. */
    private fun cost(a: Long, b: Long, facts: Facts): Double {
        val tempo = tempoGap(bpm(facts, a), bpm(facts, b))?.let { min(it * 10, 4.0) } ?: 1.2
        val x = known(facts, a)
        val y = known(facts, b)
        if (x == null || y == null) return tempo + 2
        val key = keyDistance(x.songKey, y.songKey)?.let { max(it - 1, 0) * 0.4 } ?: 1.0
        return tempo + key + abs(x.energy - y.energy) / 25.0
    }

    /** Da mais lenta em diante, sempre para a que melhor combina. As sem medida vão ao final. */
    fun order(ids: List<Long>, facts: Facts): List<Long> {
        val (measured, blind) = ids.partition { bpm(facts, it) > 0 }
        val left = measured.toMutableList()
        var now = left.minByOrNull { bpm(facts, it) } ?: return ids
        left.remove(now)
        val out = mutableListOf(now)
        while (left.isNotEmpty()) {
            val here = now
            now = left.minBy { cost(here, it, facts) + max(0.0, (bpm(facts, here) - bpm(facts, it)) / 8) }
            left.remove(now)
            out += now
        }
        return out + blind
    }

    /** Um caminho que muda aos poucos de uma até a outra. Nulo se uma delas não foi medida. */
    fun path(from: TrackEntity, to: TrackEntity, steps: Int, tracks: List<TrackEntity>, facts: Facts): List<TrackEntity>? {
        fun ready(id: Long) = known(facts, id)?.takeIf { it.bpm > 0 }
        val a = ready(from.id) ?: return null
        val b = ready(to.id) ?: return null
        if (from.id == to.id) return null
        val pool = tracks.filter { !it.missing && !it.isRemoteOnly && it.id != from.id && it.id != to.id && ready(it.id) != null }.toMutableList()
        val out = mutableListOf(from)
        for (i in 1..steps) {
            val k = i / (steps + 1.0)
            val tempo = a.bpm + (b.bpm - a.bpm) * k
            val energy = a.energy + (b.energy - a.energy) * k
            val last = out.last()
            val best = pool.minByOrNull { t ->
                val f = facts.getValue(t.id)
                val off = (tempoGap(f.bpm.toDouble(), tempo) ?: 1.0) * 14 + abs(f.energy - energy) / 14
                // Perto do fim, o tom da chegada passa a importar.
                val end = (keyDistance(f.songKey, b.songKey) ?: 3) * 0.35 * k
                val same = if (t.artist.isNotEmpty() && t.artist == last.artist) 1.2 else 0.0
                off + cost(last.id, t.id, facts) * 0.6 + end + same
            } ?: break
            pool.remove(best)
            out += best
        }
        return out + to
    }

    /** Uma fila com o clima pedido. Só entra quem já foi medido e está no aparelho. */
    fun mood(set: MoodSet, tracks: List<TrackEntity>, facts: Facts, dice: Long): List<TrackEntity> {
        val here = tracks.filter { !it.missing && !it.isRemoteOnly && known(facts, it.id) != null }
        // A energia vale pelo lugar dentro da biblioteca: quem só tem música calma
        // também tem as mais agitadas dela.
        val levels = here.map { facts.getValue(it.id).energy }.sorted()
        fun rank(e: Int) = levels.binarySearchBy(e * 2 - 1) { it * 2 }.let { -it - 1 } * 100.0 / max(levels.size, 1)
        val most = max(here.maxOfOrNull { it.playCount } ?: 0, 1)
        return here.map { t ->
            val f = facts.getValue(t.id)
            val energy = abs(rank(f.energy) * 0.6 + f.energy * 0.4 - set.energy) / 100
            val tempo = min(tempoGap(f.bpm.toDouble(), set.bpm.toDouble()) ?: 0.5, 1.0)
            val heard = ln(1.0 + t.playCount) / ln(1.0 + most)
            // Tom menor puxa para o calmo; maior, para o alegre.
            val minor = f.songKey.endsWith('A')
            val color = if (set.mood == Mood.Calm && !minor) 0.05 else if (set.mood == Mood.Happy && minor) 0.12 else 0.0
            val luck = noise(t.id, dice) % 1000 / 1000.0 * 0.22
            (energy * 1.6 + tempo + abs(1 - heard - set.discover / 100.0) * 0.5 + color + luck) to t
        }.sortedWith(compareBy({ it.first }, { it.second.id })).take(RADIO).map { it.second }.let(::spread)
    }

    /** Afasta músicas do mesmo artista, mexendo o mínimo na ordem. */
    fun spread(list: List<TrackEntity>): List<TrackEntity> {
        val left = list.toMutableList()
        val out = mutableListOf<TrackEntity>()
        while (left.isNotEmpty()) {
            val near = out.takeLast(2).map { it.artist }.filter { it.isNotEmpty() }
            out += left.removeAt(left.indexOfFirst { it.artist !in near }.coerceAtLeast(0))
        }
        return out
    }

    /** Faixas vizinhas do mesmo disco emendam como no disco, silêncio incluído. */
    private fun neighbours(a: TrackEntity, b: TrackEntity, facts: Facts): Boolean {
        val x = facts[a.id] ?: return false
        val y = facts[b.id] ?: return false
        return x.album.isNotEmpty() && x.album == y.album && x.discNo == y.discNo && x.trackNo > 0 && y.trackNo == x.trackNo + 1
    }

    /** Onde cortar o fim de [a] quando [b] vem depois; 0 = não corta. */
    fun cutAt(a: TrackEntity, b: TrackEntity, facts: Facts): Long {
        val end = known(facts, a.id)?.endMs ?: return 0
        return if (end > 30_000 && a.durationMs - end > WORTH_CUTTING && !neighbours(a, b, facts)) end else 0
    }

    /** De onde [b] começa quando entra depois de [a]. */
    fun startAt(a: TrackEntity?, b: TrackEntity, facts: Facts): Long {
        val start = known(facts, b.id)?.startMs ?: return 0
        return if (start in WORTH_CUTTING..<MAX_LEAD && (a == null || !neighbours(a, b, facts))) start else 0
    }
}
