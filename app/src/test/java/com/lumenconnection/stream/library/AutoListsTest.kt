package com.lumenconnection.stream.library

import com.lumenconnection.stream.importer.FollowedLink
import com.lumenconnection.stream.importer.PlaylistImporter.Candidate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AutoListsTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1000 * day

    private fun t(id: Long, title: String = "M$id", artist: String = "A$id", f: TrackEntity.() -> TrackEntity = { this }) =
        TrackEntity(id = id, title = title, artist = artist, filePath = "/m/$id.mp3", durationMs = 200_000, addedAt = now - 100 * day).f()

    private fun List<TrackEntity>.ids() = map { it.id }

    @Test
    fun `as quatro listas automaticas`() {
        val all = listOf(
            t(1) { copy(playCount = 5, lastPlayedAt = now) },
            t(2) { copy(playCount = 9, lastPlayedAt = now - 40 * day, liked = true) },
            t(3) { copy(addedAt = now) },
            t(4) { copy(liked = true, likedAt = now - day) },
            t(5) { copy(playCount = 99, missing = true) },
        )
        assertEquals(listOf(2L, 1L), Smart.MostPlayed.of(all, now).ids())
        assertEquals(3L, Smart.Recent.of(all, now).first().id)
        assertEquals("curtida há pouco ainda não está esquecida", listOf(2L), Smart.Forgotten.of(all, now).ids())
        assertEquals(listOf(3L, 4L), Smart.Unheard.of(all, now).ids())
    }

    @Test
    fun `regras filtram, ordenam e limitam`() {
        val all = listOf(
            t(1, artist = "Nina") { copy(genre = "Rock Alternativo", year = 1998) },
            t(2, artist = "Nina, Vento Sul") { copy(genre = "Pop", year = 2020, playCount = 3) },
            t(3) { copy(genre = "rock", liked = true) },
        )
        val index = Artists.index(all)
        fun run(s: RuleSet) = s.of(all, index, now).ids()
        assertEquals(listOf(3L, 1L), run(RuleSet(rules = listOf(Rule(RuleField.Genre, RuleOp.Contains, "ROCK")))))
        assertEquals("ano desconhecido não entra", listOf(1L), run(RuleSet(rules = listOf(Rule(RuleField.Year, RuleOp.AtMost, "2000")))))
        assertEquals(listOf(2L), run(RuleSet(rules = listOf(Rule(RuleField.Artist, RuleOp.Contains, "vento sul")))))
        val either = listOf(Rule(RuleField.Liked, RuleOp.Yes), Rule(RuleField.Plays, RuleOp.AtLeast, "1"))
        assertEquals(setOf(2L, 3L), run(RuleSet(all = false, rules = either)).toSet())
        assertTrue(run(RuleSet(rules = either)).isEmpty())
        assertEquals(1, run(RuleSet(all = false, rules = either, limit = 1)).size)
        assertTrue("regra em branco não traz a biblioteca inteira", run(RuleSet()).isEmpty())
        val set = RuleSet(all = false, rules = either, order = RuleOrder.Title, limit = 7)
        assertEquals(set, Json.decodeFromString<RuleSet>(Json.encodeToString(set)))
    }

    @Test
    fun `radio comeca pela musica e nao repete artista em seguida`() {
        val all = listOf(
            t(1, artist = "Nina"), t(2, artist = "Nina"), t(3, artist = "Nina"),
            t(4) { copy(genre = "Rock") }, t(5), t(6, artist = "Nina") { copy(missing = true) },
        ) + (10L..60L).map { t(it, artist = "Outro") }
        val radio = Radio.build(all[0], all, Artists.index(all), mapOf(1L to listOf(1L, 5L)), 7).ids()
        assertEquals(1L, radio.first())
        assertEquals("só as parecidas, e a que divide playlist", setOf(1L, 2L, 3L, 5L), radio.toSet())
        assertEquals("a de outro artista entra no meio", 5L, radio[1])
    }

    @Test
    fun `repetidas acham a mesma gravacao e poupam a do computador`() {
        val all = listOf(
            t(1, "ZEN", "JENNIE") { copy(playCount = 9) },
            t(2, "JENNIE - ZEN (Official Video)", "JENNIE") { copy(durationMs = 201_500) },
            t(3, "ZEN", "JENNIE") { copy(durationMs = 260_000) },
            t(4, "Par", "X") { copy(origin = Origin.SYNC) }, t(5, "Par", "X"), t(6, "Dois", "Y") { copy(origin = Origin.SYNC) },
            t(7, "Dois", "Y") { copy(origin = Origin.SYNC) },
        )
        assertEquals(listOf(listOf(4L, 5L), listOf(1L, 2L)), Duplicates.find(all).map { it.ids() })
    }

    @Test
    fun `m3u vai e volta`() {
        val all = listOf(t(1, "Café frio", "Nina"), t(2, "Sem nome", ""), t(3, "Outra", "Zé"))
        val name = { x: TrackEntity -> "${x.id}.mp3" }
        val text = M3u.write(all.take(2), name)
        assertTrue(text, text.startsWith("#EXTM3U\n#EXTINF:200,Nina - Café frio\n1.mp3\n"))
        assertEquals(listOf(1L, 2L), M3u.match(M3u.parse(text.toByteArray()), all, name).map { it?.id })
        val foreign = "\uFEFF#EXTM3U\r\n#EXTINF:1,Zé - Outra\r\nC:\\Músicas\\qualquer.mp3\r\nhttp://radio/x\r\nsumiu.mp3\r\n"
        assertEquals(listOf(3L, null), M3u.match(M3u.parse(foreign.toByteArray()), all, name).map { it?.id })
        val old = "#EXTINF:1,Zé - Outra\nx.mp3".toByteArray(Charsets.ISO_8859_1)
        assertEquals("Zé - Outra", M3u.parse(old).single().label)
    }

    @Test
    fun `so o que e novo no link aparece`() {
        val list = PlaylistEntity(id = 1, name = "L", sourceUrl = "u", sourceSeen = "a\nb")
        val link = listOf(
            Candidate("Nina - Um", "a", true), Candidate("Nina - Dois", "b", true),
            Candidate("Nina - Três (Official Video)", "c", true), Candidate("Nina - Quatro", "d", true),
        )
        assertEquals(listOf("d"), FollowedLink.news(list, link, listOf(t(1, "Três", "Nina"))).map { it.target })
    }
}
