package com.lumenconnection.stream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.config.Appearance
import com.lumenconnection.stream.config.ThemeMode
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.ui.theme.LumenTheme
import com.lumenconnection.stream.util.TextUtils
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** As telas da 2.6: artistas, seleção, regras, reparo e novidades. */
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "pt-rBR-w411dp-h891dp-xhdpi")
class LibraryScreensTest : ScreensBase() {

    @Test
    fun `artista, correcoes e desfazer`() {
        runBlocking {
            Graph.db.trackDao().insert(
                TrackEntity(title = "Dueto", artist = "Nina Prado, Vento Sul", filePath = "content://teste/d", durationMs = 180_000, searchKey = TextUtils.searchKey("Dueto", "Nina Prado, Vento Sul"))
            )
        }
        show(Appearance(mode = ThemeMode.DARK))
        tap(s(R.string.nav_library))
        tap(s(R.string.library_artists))
        waitFor("Nina Prado"); shot("50-artistas")
        tap("Nina Prado")
        waitFor("Dueto"); shot("51-artista")
        tap(s(R.string.action_more)); shot("52-artista-menu")
        tap(s(R.string.artist_whole)); 
        // A linha da lista tem o mesmo texto; a do diálogo vem por último.
        compose.onAllNodes(hasText("Nina Prado, Vento Sul") and hasClickAction()).onLast().performClick(); settle()
        waitFor(s(R.string.artist_fixed))
        org.junit.Assert.assertEquals(listOf("whole"), runBlocking { Graph.db.extrasDao().observeArtistRules().first() }.map { it.kind })
        shot("53-artista-corrigido")
        tap(s(R.string.action_undo))
        org.junit.Assert.assertTrue(runBlocking { Graph.db.extrasDao().observeArtistRules().first() }.isEmpty())
    }

    @Test
    fun `selecionar varias, adicionar e tirar da biblioteca`() {
        show(Appearance(mode = ThemeMode.DARK))
        tap(s(R.string.nav_library))
        hold("Maré alta")
        tap(s(R.string.select_start))
        tap("Domingo")
        waitFor(context.resources.getQuantityString(R.plurals.selected_count, 2, 2))
        shot("54-selecao")
        tap(s(R.string.playlist_add_to)); shot("55-selecao-playlists")
        tap("Nova"); tap(s(R.string.action_done))
        val list = runBlocking { Graph.db.playlistDao().byName("Nova")!!.id }
        org.junit.Assert.assertEquals(2, runBlocking { Graph.db.playlistTrackDao().orderedTrackIds(list) }.size)

        tap(s(R.string.action_more)); shot("56-musicas-menu")
        tap(s(R.string.select_start))
        tap("Café frio")
        tap(s(R.string.action_more)); tap(s(R.string.song_delete)); tap(s(R.string.action_delete))
        org.junit.Assert.assertTrue(runBlocking { Graph.db.trackDao().all() }.none { it.title == "Café frio" })
    }

    @Test
    fun `limpar titulos com previa e desfazer`() {
        val id = runBlocking {
            Graph.db.trackDao().insert(TrackEntity(title = "Nina Prado - Aurora (Official Video)", artist = "Nina Prado", filePath = "content://teste/t", addedAt = Long.MAX_VALUE / 2))
        }
        fun title() = runBlocking { Graph.db.trackDao().byId(id)!!.title }
        show(Appearance(mode = ThemeMode.DARK))
        tap(s(R.string.nav_library))
        tap(s(R.string.action_more)); tap(s(R.string.titles_clean))
        waitFor("Aurora"); shot("57-limpar-titulos")
        tap(context.resources.getQuantityString(R.plurals.titles_clean_go, 1, 1))
        org.junit.Assert.assertEquals("Aurora", title())
        waitFor(s(R.string.action_undo)); tap(s(R.string.action_undo))
        org.junit.Assert.assertEquals("Nina Prado - Aurora (Official Video)", title())
    }

    @Test
    fun `playlist por regras do comeco ao fim`() {
        runBlocking { Graph.db.trackDao().run { all().take(3).forEach { update(it.copy(genre = "Rock", year = 1999)) } } }
        show(Appearance(mode = ThemeMode.DARK))
        tap(s(R.string.nav_library)); tap(s(R.string.library_playlists))
        shot("58-playlists-automaticas")
        tap(s(R.string.library_add)); tap(s(R.string.rules_create))
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("Só rock")
        tap(s(R.string.song_artist)); shot("59-regras-campos"); tap(s(R.string.song_genre))
        compose.onAllNodes(hasSetTextAction())[1].performTextInput("rock")
        waitFor(context.resources.getQuantityString(R.plurals.rules_match, 3, 3))
        shot("60-regras")
        tap(s(R.string.action_save))
        waitFor(context.resources.getQuantityString(R.plurals.track_count, 3, 3))
        shot("61-playlist-de-regras")
        tap(s(R.string.nav_home)); waitFor(s(R.string.home_recently_played)); settle()
        val row = hasScrollToIndexAction() and hasAnyDescendant(hasText(s(R.string.auto_most_played))) and hasAnyAncestor(hasScrollToIndexAction())
        compose.onNode(row).performTouchInput { swipeLeft() }; waitFor("Só rock"); shot("62-inicio-automaticas")
        tap(s(R.string.auto_unheard)); waitFor("Ficou no computador"); shot("63-nunca-ouvidas")
    }

    @Test
    fun `reparo junta repetidas e lista as que sumiram`() {
        runBlocking {
            val dao = Graph.db.trackDao()
            dao.all().drop(2).forEach { dao.deleteById(it.id) }
            val here = java.io.File(context.filesDir, "a.mp3").apply { writeText("x") }.path
            val other = java.io.File(context.filesDir, "b.mp3").apply { writeText("x") }.path
            dao.insert(TrackEntity(title = "Aurora", artist = "Nina Prado", filePath = here, durationMs = 200_000, playCount = 3))
            dao.insert(TrackEntity(title = "Aurora (Official Video)", artist = "Nina Prado", filePath = other, durationMs = 200_500, playCount = 2))
        }
        show(Appearance(mode = ThemeMode.DARK))
        tap(s(R.string.nav_library))
        tap(s(R.string.action_more)); tap(s(R.string.repair_title))
        waitFor(s(R.string.repair_missing)); waitFor(s(R.string.repair_copies)); shot("64-reparo")
        tap(s(R.string.repair_merge))
        org.junit.Assert.assertEquals(listOf(5), runBlocking { Graph.db.trackDao().all() }.filter { "Aurora" in it.title }.map { it.playCount })
    }

    @Test
    fun `novidades abrem pela ajuda`() {
        show(Appearance(mode = ThemeMode.DARK))
        tap(s(R.string.nav_settings)); compose.onNode(hasText(s(R.string.backup_title))).performScrollTo(); shot("65-ajustes-backup")
        tap(s(R.string.help_title)); tap(s(R.string.update_whats_new))
        waitFor(s(R.string.news_site)); shot("66-novidades")
        tap(s(R.string.news_all)); compose.onNode(hasText(News.releases.first { it.more.isNotEmpty() }.more.last().pt, substring = true)).performScrollTo()
        shot("67-novidades-tudo")
        tap(s(R.string.news_start))
        compose.onNode(hasText(s(R.string.news_site))).assertDoesNotExist()
        // Experimentar leva à tela da novidade.
        tap(s(R.string.update_whats_new)); tap(s(R.string.news_try))
        compose.onNode(hasText(s(R.string.news_site))).assertDoesNotExist()
        waitFor(s(R.string.appearance_cover_pages))
    }

    @Test
    fun `editar varias campos`() {
        compose.setContent {
            LumenTheme(Appearance(mode = ThemeMode.DARK, reduceMotion = true)) {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier.background(com.lumenconnection.stream.ui.theme.Lumen.colors.card).padding(24.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                ) { BatchFields(BatchDraft(genre = "Rock", year = "1999")) {} }
            }
        }
        shot("68-editar-varias")
        val change = BatchDraft(genre = " Rock ", year = "1999").change()
        org.junit.Assert.assertEquals(listOf(null, null, " Rock ", 1999), listOf(change.artist, change.album, change.genre, change.year))
    }
}
