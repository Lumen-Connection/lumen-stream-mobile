package com.lumenconnection.stream.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lumenconnection.stream.util.PositionGap
import com.lumenconnection.stream.util.TextUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Cobre as operações compostas do facade: CRUD de playlist, vínculos N:N e a
 * reordenação por vãos de 1024, incluindo o caso em que o vão fecha e a
 * playlist precisa ser renormalizada.
 */
@RunWith(RobolectricTestRunner::class)
class LibraryRepositoryTest {

    private lateinit var db: LibraryDatabase
    private lateinit var repo: LibraryRepository

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = LibraryRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun newTrack(title: String): Long =
        db.trackDao().insert(
            TrackEntity(title = title, artist = "Artista", searchKey = TextUtils.searchKey(title, "Artista"))
        )

    @Test
    fun `criar playlist gera dirName, clientKey e chave de busca`() = runTest {
        val id = repo.createPlaylist("Rock Nacional")
        val playlist = db.playlistDao().byId(id)!!

        assertEquals("Rock Nacional", playlist.name)
        assertEquals("Rock Nacional", playlist.dirName)
        assertEquals(TextUtils.normalized("Rock Nacional"), playlist.searchName)
        // clientKey dá idempotência ao push do sync (fase 6).
        assertNotNull(playlist.clientKey)
    }

    @Test
    fun `dirName sanitiza caracteres proibidos em nome de pasta`() = runTest {
        val id = repo.createPlaylist("Rock: o melhor / 2026")
        assertEquals("Rock_ o melhor _ 2026", db.playlistDao().byId(id)!!.dirName)
    }

    @Test
    fun `renomear preserva o dirName`() = runTest {
        val id = repo.createPlaylist("Antigo")
        repo.renamePlaylist(id, "Novo Nome")

        val playlist = db.playlistDao().byId(id)!!
        assertEquals("Novo Nome", playlist.name)
        // A pasta em disco é estável, como no desktop.
        assertEquals("Antigo", playlist.dirName)
        assertEquals(TextUtils.normalized("Novo Nome"), playlist.searchName)
    }

    @Test
    fun `adicionar faixas empilha em multiplos de 1024`() = runTest {
        val pid = repo.createPlaylist("Lista")
        val a = newTrack("A"); val b = newTrack("B"); val c = newTrack("C")

        repo.addTrackToPlaylist(pid, a)
        repo.addTrackToPlaylist(pid, b)
        repo.addTrackToPlaylist(pid, c)

        val positions = db.playlistTrackDao().orderedPositions(pid)
        assertEquals(listOf(1024L, 2048L, 3072L), positions.map { it.position })
        assertEquals(listOf(a, b, c), positions.map { it.trackId })
    }

    @Test
    fun `mover para o meio usa o vao sem tocar nos vizinhos`() = runTest {
        val pid = repo.createPlaylist("Lista")
        val ids = listOf("A", "B", "C", "D").map { newTrack(it) }
        ids.forEach { repo.addTrackToPlaylist(pid, it) }

        // Move D (índice 3) para o índice 1, entre A e B.
        repo.moveTrack(pid, ids[3], 1)

        assertEquals(
            listOf(ids[0], ids[3], ids[1], ids[2]),
            db.playlistTrackDao().orderedTrackIds(pid),
        )
        val positions = db.playlistTrackDao().orderedPositions(pid).associate { it.trackId to it.position }
        // A e B ficaram onde estavam; só D mudou.
        assertEquals(1024L, positions[ids[0]])
        assertEquals(2048L, positions[ids[1]])
        assertEquals(1536L, positions[ids[3]])
    }

    @Test
    fun `mover para o inicio coloca antes do primeiro`() = runTest {
        val pid = repo.createPlaylist("Lista")
        val ids = listOf("A", "B", "C").map { newTrack(it) }
        ids.forEach { repo.addTrackToPlaylist(pid, it) }

        repo.moveTrack(pid, ids[2], 0)

        assertEquals(listOf(ids[2], ids[0], ids[1]), db.playlistTrackDao().orderedTrackIds(pid))
    }

    @Test
    fun `mover para o fim empilha depois do maior`() = runTest {
        val pid = repo.createPlaylist("Lista")
        val ids = listOf("A", "B", "C").map { newTrack(it) }
        ids.forEach { repo.addTrackToPlaylist(pid, it) }

        repo.moveTrack(pid, ids[0], 2)

        assertEquals(listOf(ids[1], ids[2], ids[0]), db.playlistTrackDao().orderedTrackIds(pid))
        assertEquals(4096L, db.playlistDao().maxPosition(pid))
    }

    @Test
    fun `vao fechado dispara renormalizacao da playlist inteira`() = runTest {
        val pid = repo.createPlaylist("Lista")
        val a = newTrack("A"); val b = newTrack("B"); val c = newTrack("C")

        // Posições coladas de propósito: não há espaço entre A e B.
        db.playlistTrackDao().insert(PlaylistTrackEntity(pid, a, 100))
        db.playlistTrackDao().insert(PlaylistTrackEntity(pid, b, 101))
        db.playlistTrackDao().insert(PlaylistTrackEntity(pid, c, 500))

        repo.moveTrack(pid, c, 1)

        assertEquals(listOf(a, c, b), db.playlistTrackDao().orderedTrackIds(pid))
        // Depois da renormalização todas voltam a ser múltiplos de 1024.
        val positions = db.playlistTrackDao().orderedPositions(pid).map { it.position }
        assertEquals(listOf(1024L, 2048L, 3072L), positions)
    }

    @Test
    fun `excluir playlist mantem as faixas como avulsas`() = runTest {
        val pid = repo.createPlaylist("Temporaria")
        val tid = newTrack("Sobrevivente")
        repo.addTrackToPlaylist(pid, tid)

        repo.deletePlaylist(pid)

        assertNotNull(db.trackDao().byId(tid))
        assertEquals(1, db.trackDao().observeStandalone().first().size)
    }

    @Test
    fun `pertencimento a playlists é consultavel e reversivel`() = runTest {
        val rock = repo.createPlaylist("Rock")
        val pop = repo.createPlaylist("Pop")
        val tid = newTrack("Compartilhada")

        repo.addTrackToPlaylist(rock, tid)
        repo.addTrackToPlaylist(pop, tid)
        assertEquals(setOf(rock, pop), repo.playlistsOf(tid))

        repo.removeTrackFromPlaylist(pop, tid)
        assertEquals(setOf(rock), repo.playlistsOf(tid))
    }

    @Test
    fun `editar faixa atualiza a chave de busca`() = runTest {
        val tid = newTrack("Titulo Antigo")
        repo.editTrack(tid, "Coração", "Anitta", "")

        val track = db.trackDao().byId(tid)!!
        assertEquals("Coração", track.title)
        assertEquals("Anitta", track.artist)
        // A busca sem acento tem de encontrar o título novo.
        assertTrue(track.searchKey.contains(TextUtils.normalized("coracao")))
    }

    @Test
    fun `alternar curtida marca como pendente de envio`() = runTest {
        val tid = newTrack("Faixa")
        repo.toggleLike(tid)

        val track = db.trackDao().byId(tid)!!
        assertTrue(track.liked)
        assertTrue(track.likeDirty)

        repo.toggleLike(tid)
        assertTrue(!db.trackDao().byId(tid)!!.liked)
    }

    @Test
    fun `editar varias e desfazer nao perde o que tocou no meio`() = runTest {
        val a = newTrack("A"); val b = newTrack("B")
        val before = repo.edit(mapOf(a to LibraryRepository.Change(artist = "Nina", year = 1999), b to LibraryRepository.Change(genre = "Rock")))
        assertEquals(2, before.size)
        val now = db.trackDao().byId(a)!!
        assertEquals(listOf("A", "Nina", 1999, "a nina"), listOf(now.title, now.artist, now.year, now.searchKey))
        assertTrue("a sincronização não pode trazer o nome antigo", now.localEdit)
        assertTrue("gênero não vem do computador", !db.trackDao().byId(b)!!.localEdit)
        db.trackDao().registerPlay(a, 5)
        repo.restore(before)
        val back = db.trackDao().byId(a)!!
        assertEquals(listOf("Artista", 0, 1, false), listOf(back.artist, back.year, back.playCount, back.localEdit))
        assertTrue("sem mudança, nada a desfazer", repo.edit(mapOf(a to LibraryRepository.Change(artist = "Artista"))).isEmpty())
    }

    @Test
    fun `corrigir artista se desfaz ate a correcao anterior`() = runTest {
        val dao = db.extrasDao()
        repo.fixArtist("Jennie Kim", ArtistRuleEntity.ALIAS, "JENNIE")
        val undo = repo.fixArtist("jennie kim", ArtistRuleEntity.ALIAS, "Outra")
        assertEquals("Outra", dao.observeArtistRules().first().single().value)
        undo()
        assertEquals("JENNIE", dao.observeArtistRules().first().single().value)
        repo.fixArtist("X", ArtistRuleEntity.HIDDEN, "X")()
        assertEquals(1, dao.observeArtistRules().first().size)
    }

    @Test
    fun `juntar repetidas soma e guarda as playlists`() = runTest {
        val a = newTrack("A"); val b = newTrack("A2")
        val both = repo.createPlaylist("As duas"); val only = repo.createPlaylist("Só a outra")
        repo.addTrackToPlaylist(both, a); repo.addTrackToPlaylist(both, b); repo.addTrackToPlaylist(only, b)
        repeat(3) { db.trackDao().registerPlay(b, 7) }
        db.trackDao().registerPlay(a, 9)
        repo.toggleLike(b)
        repo.merge(a, listOf(a, b))
        val kept = db.trackDao().all().single()
        assertEquals(listOf(a, 4, 9L, true), listOf(kept.id, kept.playCount, kept.lastPlayedAt, kept.liked))
        assertEquals(listOf(a), db.playlistTrackDao().orderedTrackIds(both))
        assertEquals(listOf(a), db.playlistTrackDao().orderedTrackIds(only))
    }

    @Test
    fun `escolher de novo o arquivo que sumiu traz a musica de volta`() = runTest {
        val old = db.trackDao().insert(
            TrackEntity(title = "Zen", artist = "Nina", filePath = "content://velho", durationMs = 200_000, playCount = 8, missing = true)
        )
        val picked = TrackEntity(title = "Nina - Zen (Official Video)", artist = "Nina", filePath = "content://novo", durationMs = 201_000)
        assertEquals(old, repo.addOrRelink(picked))
        val back = db.trackDao().byId(old)!!
        assertEquals(listOf("content://novo", false, 8), listOf(back.filePath, back.missing, back.playCount))
        assertEquals("o mesmo arquivo não duplica", old, repo.addOrRelink(picked))
        assertTrue(repo.addOrRelink(picked.copy(filePath = "content://mais")) != old)
    }

    @Test
    fun `duracao zero e preenchida e o que a pessoa escreveu fica`() = runTest {
        val id = db.trackDao().insert(TrackEntity(title = "Z", filePath = "/z", genre = "Meu"))
        assertEquals(1, db.trackDao().withoutTags(9).size)
        db.trackDao().fillTags(id, 123_000, "Disco", "Outro", 2001)
        val t = db.trackDao().byId(id)!!
        assertEquals(listOf(123_000L, "Disco", "Meu", 2001), listOf(t.durationMs, t.album, t.genre, t.year))
        assertTrue(db.trackDao().withoutTags(9).isEmpty())
        db.trackDao().fillDuration(id, 5)
        assertEquals(123_000L, db.trackDao().byId(id)!!.durationMs)
    }
}
