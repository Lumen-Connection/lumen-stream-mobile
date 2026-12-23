package com.lumenconnection.stream.importer

import com.lumenconnection.stream.library.Artists
import com.lumenconnection.stream.library.PlaylistEntity
import com.lumenconnection.stream.library.TitleCleaner
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.util.TrackNaming

/** Playlist que acompanha um link: o que há lá e ainda não apareceu aqui. */
object FollowedLink {

    fun seen(candidates: List<PlaylistImporter.Candidate>): String = candidates.joinToString("\n") { it.target }

    /**
     * Novidade é o que não estava no link da última vez. Quem a pessoa recusou ou
     * tirou da playlist já foi visto, então não volta a aparecer. O que já está na
     * playlist também não, mesmo que tenha vindo de outro lugar.
     */
    fun news(
        playlist: PlaylistEntity,
        candidates: List<PlaylistImporter.Candidate>,
        tracks: List<TrackEntity>,
    ): List<PlaylistImporter.Candidate> {
        val seen = playlist.sourceSeen.lines().toSet()
        val here = tracks.map { name(it.title, it.artist) }.toSet()
        return candidates.filter { c ->
            val parts = TrackNaming.split(c.label)
            c.target !in seen && name(parts.title, parts.artist) !in here
        }
    }

    private fun name(title: String, artist: String): Pair<String, String> {
        val (t, a) = TitleCleaner.clean(title, artist)
        return Artists.key(t) to Artists.split(a).firstOrNull()?.let(Artists::key).orEmpty()
    }
}
