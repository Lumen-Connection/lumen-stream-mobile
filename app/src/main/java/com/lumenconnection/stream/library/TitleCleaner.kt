package com.lumenconnection.stream.library

import com.lumenconnection.stream.util.TextUtils

/**
 * Limpa títulos vindos do YouTube: "JENNIE - ZEN (Official Video)" → "ZEN", de
 * JENNIE. Só propõe; quem grava é a tela, depois de a pessoa conferir. Mesma regra
 * do computador (`src/music/titles.rs`).
 */
object TitleCleaner {

    /** Palavras que só descrevem o vídeo. */
    private val NOISE = setOf(
        "official", "oficial", "music", "musica", "video", "videoclipe", "videoclip", "clipe", "clip", "lyric",
        "lyrics", "letra", "letras", "audio", "hd", "hq", "4k", "8k", "uhd", "1080p", "720p", "60fps", "visualizer",
        "visualiser", "mv", "legendado", "legendada", "remastered4k", "full", "completo", "com", "new",
    )

    /** Sozinhas não bastam: "(Music)" e "(New)" podem ser parte do nome. */
    private val NEUTRAL = setOf("music", "musica", "full", "com", "new")
    private val TAILS = setOf(
        "official music video", "official lyric video", "official video", "official audio", "official visualizer",
        "lyric video", "video oficial", "clipe oficial", "audio oficial", "music video",
    )

    /** Quem publica, e não quem canta. */
    private val CHANNEL = setOf(
        "records", "recordings", "music", "vevo", "channel", "canal", "festival", "entertainment", "topic", "tv", "label",
    )
    private val SPACES = Regex("\\s+")

    private fun isNoise(s: String): Boolean {
        val words = TextUtils.words(s).split(' ').filter { it.isNotEmpty() }
        return words.isNotEmpty() && words.all { it in NOISE } && words.any { it !in NEUTRAL }
    }

    private fun isChannel(artist: String): Boolean {
        val f = TextUtils.words(artist)
        return f.endsWith("vevo") || f.split(' ').any { it in CHANNEL }
    }

    /** Tira os parênteses que só falam do vídeo; de "(Remix - Official Video)" fica "(Remix)". */
    private fun brackets(s: String): String {
        val out = StringBuilder()
        var rest = s
        while (true) {
            val at = rest.indexOfAny(charArrayOf('(', '[', '【'))
            if (at < 0) break
            val open = rest[at]
            val close = when (open) { '(' -> ')'; '[' -> ']'; else -> '】' }
            val body = rest.substring(at + 1)
            val end = body.indexOf(close)
            // Parêntese dentro de parêntese fica como está.
            if (end < 0 || open in body.substring(0, end)) {
                out.append(rest, 0, at + 1)
                rest = body
                continue
            }
            out.append(rest, 0, at)
            val kept = body.substring(0, end).split(" - ").filterNot(::isNoise)
            if (kept.isNotEmpty()) out.append(open).append(kept.joinToString(" - ")).append(close)
            rest = body.substring(end + 1)
        }
        return out.append(rest).toString()
    }

    private fun tail(text: String): String {
        var s = text.trim()
        while (true) {
            val before = s
            for (sep in listOf(" | ", " - ", " // ", " • ")) {
                val at = s.lastIndexOf(sep)
                if (at > 0 && isNoise(s.substring(at + sep.length)) && s.substring(0, at).isNotBlank()) {
                    s = s.substring(0, at).trimEnd()
                }
            }
            // "Música Official Video", sem nada separando.
            val words = s.split(SPACES).filter { it.isNotEmpty() }
            for (n in listOf(3, 2)) {
                if (words.size > n && TextUtils.words(words.takeLast(n).joinToString(" ")) in TAILS) {
                    s = words.dropLast(n).joinToString(" ")
                    break
                }
            }
            if (s == before) return s
        }
    }

    /** Título e artista limpos. Sem nada a mudar, devolve os mesmos. */
    fun clean(title: String, artist: String): Pair<String, String> {
        var t = tail(brackets(title))
        var a = artist.trim().removeSuffix(" - Topic").trim()
        val at = t.indexOf(" - ")
        if (at >= 0) {
            val left = t.substring(0, at).trim()
            val right = t.substring(at + 3).trim()
            val mine = Artists.key(a)
            val credited = Artists.split(a)
            val among = credited.size > 1 && credited.any { Artists.key(it) == Artists.key(left) }
            val same = Artists.key(left) == mine || among ||
                Artists.split(left).any { Artists.key(it) == mine } ||
                (mine.isNotEmpty() && " $mine " in " ${TextUtils.words(left)} ")
            if (left.isNotEmpty() && right.isNotEmpty() && (a.isEmpty() || same || isChannel(a))) {
                // A música já credita mais gente do que o título: fica com ela.
                if (!among || isChannel(a)) a = left
                t = right
            }
        }
        t = t.split(SPACES).filter { it.isNotEmpty() }.joinToString(" ")
        for ((open, close) in listOf('"' to '"', '“' to '”')) {
            if (t.length > 2 && t.first() == open && t.last() == close) {
                val inner = t.substring(1, t.length - 1)
                if (open !in inner && close !in inner) t = inner
            }
        }
        return if (t.isEmpty()) title.trim() to artist.trim() else t to a
    }
}
