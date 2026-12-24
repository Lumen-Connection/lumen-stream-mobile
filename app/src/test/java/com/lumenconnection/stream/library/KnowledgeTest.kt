package com.lumenconnection.stream.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Letras, mistura por som e contas do histórico: as mesmas regras do computador. */
class KnowledgeTest {

    private fun at(y: Int, m: Int, d: Int, h: Int = 12) =
        LocalDateTime.of(y, m, d, h, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun song(id: Long, artist: String = "A$id", plays: Int = 0, last: Long = 0, liked: Boolean = false, ms: Long = 200_000) =
        TrackEntity(id = id, title = "T$id", artist = artist, filePath = "content://$id", playCount = plays, lastPlayedAt = last, liked = liked, durationMs = ms)

    private fun fact(id: Long, bpm: Int, key: String = "8A", energy: Int = 50, start: Long = 0, end: Long = 0) =
        SongFactsEntity(id, bpm = bpm, songKey = key, energy = energy, startMs = start, endMs = end, measured = true)

    private fun play(id: Long, at: Long, plays: Int = 1) = PlayEntity(trackId = id, title = "T$id", artist = "A$id", album = "", at = at, ms = 60_000, plays = plays)

    // --- Letras ---

    @Test
    fun `letra com tempos repetidos fica em ordem e sem etiquetas`() {
        val lines = Lyrics.parse("[ti:Nome]\n[00:12.50][01:02]Refrão\n[00:05.1]Começo\n[00:20.123]")
        assertEquals(listOf(5_100L, 12_500L, 20_123L, 62_000L), lines.map { it.atMs })
        assertEquals(listOf("Começo", "Refrão", "", "Refrão"), lines.map { it.text })
        assertEquals(-1, Lyrics.at(lines, 0))
        assertEquals(1, Lyrics.at(lines, 13_000))
    }

    @Test
    fun `letra sem tempos continua legivel`() {
        val lines = Lyrics.parse("\n[Refrão]\nUm verso\n\nOutro\n\n")
        assertEquals(listOf("[Refrão]", "Um verso", "", "Outro"), lines.map { it.text })
        assertEquals(-1, Lyrics.at(lines, 9_000))
    }

    @Test
    fun `traducao acompanha os versos e pula as linhas em branco`() {
        val lines = Lyrics.parse("one\n\ntwo\nthree")
        assertEquals(listOf("um", "", "dois", ""), Lyrics.align(lines, "um\ndois"))
    }

    @Test
    fun `trecho e achado sem acento, entre versos e so no comeco da palavra`() {
        val index = Lyrics.Index(listOf(LyricBody(1, "[00:01]Olha o luar\n[00:05]Sobre o coração"), LyricBody(2, "clamorosa")))
        assertEquals(listOf(5_000L), index.find("o coracao", 9).map { it.line.atMs })
        assertEquals(listOf(1_000L), index.find("luar, sobre", 9).map { it.line.atMs })
        assertTrue(index.find("amorosa", 9).isEmpty())
        assertTrue("curto demais", index.find("luar", 9).isEmpty())
        assertEquals(setOf(1L, 2L), index.ids)
    }

    // --- Mistura ---

    @Test
    fun `tons pela roda`() {
        assertEquals(0, Mixer.keyDistance("8A", "8A"))
        assertEquals(1, Mixer.keyDistance("8A", "8B"))
        assertEquals(1, Mixer.keyDistance("12B", "1B"))
        assertNull(Mixer.keyDistance("", "1B"))
        assertEquals("Lá menor", Mixer.keyName("8A", pt = true))
        assertEquals("C major", Mixer.keyName("8B", pt = false))
    }

    @Test
    fun `ordem vai do mais lento e deixa as sem medida para o fim`() {
        val facts = listOf(fact(1, 128), fact(2, 90), fact(3, 100), fact(4, 92)).associateBy { it.trackId }
        assertEquals(listOf(2L, 4L, 3L, 1L, 9L), Mixer.order(listOf(9, 1, 2, 3, 4), facts))
        assertEquals(listOf(9L, 8L), Mixer.order(listOf(9, 8), facts))
    }

    @Test
    fun `caminho muda aos poucos`() {
        val tracks = (1L..9L).map { song(it) }
        val facts = tracks.associate { it.id to fact(it.id, 80 + it.id.toInt() * 5, energy = it.id.toInt() * 10) }
        val path = Mixer.path(tracks.first(), tracks.last(), 3, tracks, facts)!!.map { it.id }
        assertEquals(1L, path.first())
        assertEquals(9L, path.last())
        assertEquals(path.sorted(), path)
        assertEquals(5, path.size)
        assertNull(Mixer.path(tracks[0], song(77), 3, tracks, facts))
    }

    @Test
    fun `humor calmo comeca pelas lentas e nao usa as sem medida`() {
        val tracks = (1L..20L).map { song(it) }
        val facts = tracks.take(19).associate { it.id to fact(it.id, 70 + it.id.toInt() * 5, energy = it.id.toInt() * 5) }
        val calm = Mixer.mood(MoodSet(Mood.Calm), tracks, facts, 3).map { it.id }
        assertTrue(20L !in calm)
        assertTrue(calm.take(5).average() < calm.takeLast(5).average())
        assertEquals(listOf(1L, 3L, 2L), Mixer.spread(listOf(song(1, "X"), song(2, "X"), song(3, "Y"))).map { it.id })
    }

    @Test
    fun `corta silencio, menos entre faixas seguidas do mesmo disco`() {
        val (a, b) = song(1) to song(2)
        val f1 = fact(1, 100, end = 190_000).copy(album = "D", trackNo = 1)
        val f2 = fact(2, 100, start = 1_500).copy(album = "D", trackNo = 2)
        val album = mapOf(1L to f1, 2L to f2)
        assertEquals(0L, Mixer.cutAt(a, b, album))
        assertEquals(0L, Mixer.startAt(a, b, album))
        val apart = mapOf(1L to f1, 2L to f2.copy(album = "Outro"))
        assertEquals(190_000L, Mixer.cutAt(a, b, apart))
        assertEquals(1_500L, Mixer.startAt(a, b, apart))
        assertEquals("abertura longa de propósito", 0L, Mixer.startAt(a, b, mapOf(2L to f2.copy(startMs = 25_000))))
    }

    // --- Histórico ---

    @Test
    fun `retrospectiva soma e ordena`() {
        val r = History.recap(listOf(play(1, 1), play(1, 2), play(2, 3), play(3, 4, plays = 0)))
        assertEquals(listOf("T1", "T2"), r.tracks.map { it.name })
        assertEquals(listOf(2, 1), r.tracks.map { it.plays })
        assertEquals(240_000L, r.ms)
        assertEquals(3, r.plays)
    }

    @Test
    fun `maquina do tempo deixa o mes atual de fora`() {
        val now = at(2026, 12, 24)
        val rows = listOf(play(1, at(2026, 10, 2)), play(2, at(2026, 11, 2)), play(3, now))
        assertEquals(listOf(Period(2026, 11), Period(2026, 10)), History.months(rows, now).map { it.period })
        assertEquals(Period(2027, 1), Period(2026, 12).step(1))
        assertTrue(Period(2026, null).contains(now))
    }

    @Test
    fun `nesta epoca pega o ano mais recente que tenha bastante`() {
        val now = at(2026, 12, 24)
        val old = (1L..5L).map { play(it, at(2024, 12, 20)) } + play(9, at(2025, 12, 25)) + play(8, at(2024, 6, 1))
        val (year, ids) = History.thisTime(old, now)!!
        assertEquals(2024, year)
        assertEquals((1L..5L).toSet(), ids.toSet())
        assertNull(History.thisTime(old.drop(1), now))
    }

    @Test
    fun `semana e a mesma ate a segunda seguinte`() {
        val monday = at(2026, 12, 21)
        val tracks = (1L..60L).map { song(it, plays = if (it <= 20) 5 else 0) }
        val plays = (1L..20L).associateWith { 5 }
        val list = Week.build(tracks, plays, monday)
        assertEquals(list, Week.build(tracks, plays, at(2026, 12, 27, 23)))
        assertTrue(list != Week.build(tracks, plays, at(2026, 12, 28, 1)))
        assertEquals(Week.SIZE, list.distinct().size)
        assertTrue(list.any { it.id > 20 } && list.any { it.id <= 20 })
    }
}
