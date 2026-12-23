package com.lumenconnection.stream.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Os mesmos casos do computador (`src/music/artists.rs` e `titles.rs`): os dois têm de concordar. */
class ArtistsTest {

    private fun cut(raw: String, vararg alone: String) =
        Artists.split(raw, Artists.Rules(), alone.map(Artists::key).toSet())

    @Test
    fun `virgula separa mas nomes protegidos ficam inteiros`() {
        assertEquals(listOf("Tame Impala", "JENNIE"), cut("Tame Impala, JENNIE"))
        assertEquals(listOf("Tyler, The Creator"), cut("Tyler, The Creator"))
        assertEquals(listOf("Kali Uchis", "Tyler, The Creator"), cut("Kali Uchis, Tyler, The Creator"))
        assertEquals(listOf("Kali Uchis", "Earth, Wind & Fire", "JENNIE"), cut("Kali Uchis, Earth, Wind & Fire, JENNIE"))
        assertEquals(listOf("JENNIE", "The Weeknd"), cut("JENNIE, The Weeknd", "The Weeknd"))
        assertEquals(listOf("Florence, The Machine"), cut("Florence, The Machine"))
        assertEquals(listOf("Sammy Davis, Jr."), cut("Sammy Davis, Jr."))
        assertEquals(listOf("Lotus Juice", "ATLUS"), cut("Lotus Juice, ATLUS, Lotus Juice"))
    }

    @Test
    fun `e comercial precisa dos dois lados conhecidos`() {
        assertEquals(listOf("Simon & Garfunkel"), cut("Simon & Garfunkel", "Simon", "Garfunkel"))
        assertEquals(listOf("Bob Marley & The Wailers"), cut("Bob Marley & The Wailers", "Bob Marley"))
        assertEquals(listOf("JENNIE", "Dua Lipa"), cut("JENNIE & Dua Lipa", "JENNIE", "Dua Lipa"))
        assertEquals(listOf("AC/DC"), cut("AC/DC", "AC", "DC"))
    }

    @Test
    fun `feat e ponto e virgula sempre separam`() {
        assertEquals(listOf("Drake", "Rihanna"), cut("Drake feat. Rihanna"))
        assertEquals(listOf("Drake", "Rihanna"), cut("Drake (ft. Rihanna)"))
        assertEquals(listOf("A", "B", "C"), cut("A;B; C"))
        assertEquals(listOf("Feat"), cut("Feat"))
        assertEquals(listOf("Swift"), cut("Swift"))
        assertEquals(listOf("Banda (Ao Vivo)"), cut("Banda (Ao Vivo)"))
        assertTrue(cut("  ").isEmpty())
    }

    @Test
    fun `a correcao da pessoa vale mais`() {
        val r = Artists.Rules(
            whole = mapOf(
                Artists.key("Fulano, Beltrano") to listOf("Fulano, Beltrano"),
                Artists.key("Um e Dois") to listOf("Um", "Dois"),
            ),
            alias = mapOf(Artists.key("Jennie Kim") to "JENNIE", "a" to "b", "b" to "a"),
            hidden = mapOf(Artists.key("Atlantic Records") to "Atlantic Records"),
        )
        assertEquals(listOf("Fulano, Beltrano"), Artists.split("Fulano, Beltrano", r))
        assertEquals(listOf("Ciclano", "Fulano, Beltrano"), Artists.split("Ciclano, Fulano, Beltrano", r))
        assertEquals(listOf("Um", "Dois"), Artists.split("Um e Dois", r))
        assertEquals(listOf("JENNIE"), Artists.split("Atlantic Records, Jennie Kim", r))
        assertTrue(Artists.split("Atlantic Records", r).isEmpty())
        assertEquals("duas correções em círculo não travam", 1, Artists.split("a", r).size)
    }

    private fun track(id: Long, title: String, artist: String) = TrackEntity(id = id, title = title, artist = artist)

    @Test
    fun `o indice junta as musicas e as participacoes`() {
        val tracks = listOf(
            track(1, "ZEN", "JENNIE"), track(2, "Like", "JENNIE"),
            track(3, "Power Trip", "Atlantic Records, Jennie"),
            track(4, "Dracula (Remix) ft. JENNIE [Clipe]", "Tame Impala"),
            track(5, "Solta", ""), track(6, "Outra ft. Ninguém", "Tame Impala"), track(7, "Sem dono", "Desconhecido"),
        )
        val i = Artists.index(tracks)
        val j = i.get("jennie")!!
        assertEquals("JENNIE", j.name)
        assertEquals(listOf(1L, 2L), j.tracks.map { it.id })
        assertEquals(listOf(3L, 4L), j.featured.map { it.id })
        assertEquals(listOf("Tame Impala", "JENNIE"), i.of(4))
        assertNull(i.get("Ninguém"))
        assertNull("sem artista não é um artista", i.get("Desconhecido"))
        assertEquals(listOf("JENNIE"), i.search("jen").map { it.name })
        val hidden = Artists.index(tracks, Artists.Rules(hidden = mapOf(Artists.key("Atlantic Records") to "")))
        assertEquals("sem a gravadora, é a principal", listOf(1L, 2L, 3L), hidden.get("JENNIE")!!.tracks.map { it.id })
    }

    private fun clean(title: String, artist: String, wantTitle: String, wantArtist: String) =
        assertEquals(wantTitle to wantArtist, TitleCleaner.clean(title, artist))

    @Test
    fun `titulo de video vira musica`() {
        clean("JENNIE - ZEN (Official Video)", "JENNIE", "ZEN", "JENNIE")
        clean("JENNIE - F.T.S. (Official Lyric Video)", "JENNIE", "F.T.S.", "JENNIE")
        clean("JENNIE & Dominic Fike - Love Hangover (Official Video)", "JENNIE", "Love Hangover", "JENNIE & Dominic Fike")
        clean("Caleb Arredondo - Feeling Blue", "Kurate Music", "Feeling Blue", "Caleb Arredondo")
        clean("JENNIE - with the IE (way up) (Open'er Festival 2026)", "Open'er Festival", "with the IE (way up) (Open'er Festival 2026)", "JENNIE")
        clean(
            "Tame Impala - Dracula (JENNIE Remix - Official Lyric Video) ft. JENNIE", "Tame Impala, JENNIE",
            "Dracula (JENNIE Remix) ft. JENNIE", "Tame Impala, JENNIE",
        )
        clean("JENNIE - Power Trip", "Atlantic Records, JENNIE", "Power Trip", "JENNIE")
        clean("Legião Urbana - Tempo Perdido | Clipe Oficial", "", "Tempo Perdido", "Legião Urbana")
        clean("Creep Official Video", "Radiohead", "Creep", "Radiohead")
        clean("Artista - \"Nome\" (Vídeo Oficial)", "Artista", "Nome", "Artista")
    }

    @Test
    fun `nome de verdade nao muda`() {
        listOf(
            "Full Moon Full Life" to "Lotus Juice", "Video Killed the Radio Star" to "The Buggles",
            "Alive (Live)" to "Pearl Jam", "One More Time (Radio Edit)" to "Daft Punk",
            "Construção - Ao Vivo" to "Chico Buarque", "Video" to "India.Arie", "(Official Video)" to "X",
            "Musica (New)" to "X", "A (B (C)" to "X",
        ).forEach { (t, a) -> clean(t, a, t, a) }
    }
}
