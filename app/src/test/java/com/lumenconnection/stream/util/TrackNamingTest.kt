package com.lumenconnection.stream.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackNamingTest {

    private fun check(artist: String, title: String, name: TrackNaming.Name) =
        assertEquals(artist to title, name.artist to name.title)

    @Test
    fun `separa artista e titulo`() {
        check("Jay-Z", "99 Problems", TrackNaming.split("Jay-Z - 99 Problems"))
        check("A", "B – C", TrackNaming.split("A — B – C".replace(" — ", " - ")))
        check("", "Sem separador", TrackNaming.split(" Sem separador "))
        check("", "- Estranho", TrackNaming.split("- Estranho"))
    }

    @Test
    fun `tira enfeites de titulo de video mas preserva o resto`() {
        check("Banda", "Som", TrackNaming.resolve("Banda - Som (Official Video) [4K]"))
        check("Banda", "Som (Ao Vivo)", TrackNaming.resolve("Banda - Som (Ao Vivo)"))
        check("", "(Official Video)", TrackNaming.resolve("(Official Video)"))
    }

    @Test
    fun `metadados do site valem mais que o titulo`() =
        check("Artista", "Faixa", TrackNaming.resolve("Outro - Nome", "Canal", "Faixa", "Artista"))

    @Test
    fun `canal automatico do YouTube Music da o artista`() =
        check("Cantora", "Canção", TrackNaming.resolve("Canção", "Cantora - Topic"))
}
