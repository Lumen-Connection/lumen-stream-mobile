package com.lumenconnection.stream.library

import com.lumenconnection.stream.util.TextUtils

/** Um verso; [atMs] nulo quando a letra não traz os tempos. */
data class LyricLine(val atMs: Long?, val text: String)

/** Leitura de letras. As regras são as do computador (`src/music/scan.rs` e `facts.rs`). */
object Lyrics {
    private val STAMP = Regex("""(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?""")
    private val META = Regex("""[a-zA-Z#]+:.*""")

    private fun stamp(tag: String): Long? {
        val m = STAMP.matchEntire(tag.trim()) ?: return null
        val (min, sec, part) = m.destructured
        return min.toLong() * 60_000 + sec.toLong() * 1000 + (part.padEnd(3, '0').take(3).toLongOrNull() ?: 0)
    }

    fun parse(raw: String): List<LyricLine> {
        val timed = mutableListOf<LyricLine>()
        val plain = mutableListOf<LyricLine>()
        for (line in raw.lines()) {
            var rest = line.trim()
            val times = mutableListOf<Long>()
            var meta = false
            while (rest.startsWith('[') && ']' in rest) {
                val tag = rest.substring(1, rest.indexOf(']'))
                val at = stamp(tag)
                if (at != null) times += at
                else if (times.isEmpty() && META.matches(tag)) meta = true
                else break
                rest = rest.substringAfter(']').trimStart()
            }
            times.forEach { timed += LyricLine(it, rest.trim()) }
            if (times.isEmpty() && !meta) plain += LyricLine(null, rest.trim())
        }
        return if (timed.isEmpty()) plain.dropWhile { it.text.isEmpty() }.dropLastWhile { it.text.isEmpty() }
        else timed.sortedBy { it.atMs }
    }

    /** O verso que se canta em [positionMs]; -1 antes do primeiro ou sem tempos. */
    fun at(lines: List<LyricLine>, positionMs: Long): Int = lines.indexOfLast { it.atMs != null && it.atMs <= positionMs }

    /** Um verso traduzido para cada verso, pulando as linhas em branco dos dois lados. */
    fun align(lines: List<LyricLine>, translation: String): List<String> {
        val other = parse(translation).map { it.text }.filter { it.isNotEmpty() }.iterator()
        return lines.map { if (it.text.isEmpty() || !other.hasNext()) "" else other.next() }
    }

    data class Hit(val trackId: Long, val line: LyricLine)

    /** As letras prontas para procurar um trecho, que pode atravessar versos. */
    class Index(bodies: List<LyricBody>) {
        private class Song(val id: Long, val flat: String, val starts: List<Pair<Int, LyricLine>>)

        private val songs = bodies.map { (id, body) ->
            val flat = StringBuilder()
            val starts = mutableListOf<Pair<Int, LyricLine>>()
            for (line in parse(body)) {
                val words = TextUtils.words(line.text)
                if (words.isEmpty()) continue
                if (flat.isNotEmpty()) flat.append(' ')
                starts += flat.length to line
                flat.append(words)
            }
            Song(id, flat.toString(), starts)
        }

        /** As músicas que têm letra. */
        val ids: Set<Long> = bodies.mapTo(HashSet()) { it.trackId }

        fun find(query: String, max: Int): List<Hit> {
            val q = TextUtils.words(query)
            // Trecho curto demais casa com tudo.
            if (q.length < 5 || ' ' !in q && q.length < 7) return emptyList()
            return songs.asSequence().mapNotNull { s ->
                // Só no começo de palavra: "amor" não é "clamor".
                val at = if (s.flat.startsWith(q)) 0 else s.flat.indexOf(" $q").takeIf { it >= 0 }?.plus(1) ?: return@mapNotNull null
                Hit(s.id, s.starts.last { it.first <= at }.second)
            }.take(max).toList()
        }
    }
}
