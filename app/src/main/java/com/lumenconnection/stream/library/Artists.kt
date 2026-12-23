package com.lumenconnection.stream.library

import com.lumenconnection.stream.util.TextUtils
import kotlinx.serialization.json.Json

/**
 * Quem canta cada música, com a mesma regra do computador (`src/music/artists.rs`).
 * Os arquivos trazem um texto só ("Tame Impala, JENNIE"); aqui ele vira uma lista.
 *
 * O texto da música nunca muda: a separação é calculada na hora e serve só para
 * montar os perfis. Ordem de decisão: correção da pessoa, nomes protegidos,
 * "feat."/";", vírgula e, por último, "&"/"x"/"/", que só separam quando os dois
 * lados já existem sozinhos na biblioteca.
 */
object Artists {

    /** Nomes com vírgula ou "&" que são um artista só. O que faltar se corrige na tela. */
    private val PROTECTED = listOf(
        "Tyler, The Creator", "Earth, Wind & Fire", "Crosby, Stills & Nash", "Crosby, Stills, Nash & Young",
        "Emerson, Lake & Palmer", "Blood, Sweat & Tears", "Peter, Paul and Mary", "Peter, Paul & Mary",
        "Dave Dee, Dozy, Beaky, Mick & Tich", "Simon & Garfunkel", "Hall & Oates", "Daryl Hall & John Oates",
        "Chitãozinho & Xororó", "AC/DC",
    ).map(::key).toSet()

    private val FEAT = setOf("feat.", "feat", "ft.", "ft", "featuring", "part.")
    private val WEAK = listOf(" & ", " x ", " X ", "/")
    private val SPACES = Regex("\\s+")

    /** Chave de comparação. Nomes só de símbolos ("!!!") ficam como são. */
    fun key(name: String): String {
        val folded = TextUtils.words(name)
        return folded.ifEmpty { name.trim().lowercase() }
    }

    /** As correções da pessoa. */
    data class Rules(
        /** Texto inteiro da música → artistas. Um só = "é um artista só". */
        val whole: Map<String, List<String>> = emptyMap(),
        /** Nome → o nome com que ele se junta. */
        val alias: Map<String, String> = emptyMap(),
        /** Gravadoras e canais: não são artistas. */
        val hidden: Map<String, String> = emptyMap(),
    ) {
        internal fun protects(k: String) = k in PROTECTED || whole[k]?.size == 1

        internal fun resolve(from: String): String {
            var name = from
            // O limite evita rodar para sempre se duas correções apontarem uma para a outra.
            repeat(8) {
                val to = alias[key(name)] ?: return name
                if (key(to) == key(name)) return to
                name = to
            }
            return name
        }

        companion object {
            fun of(rows: List<ArtistRuleEntity>) = Rules(
                whole = rows.filter { it.kind == ArtistRuleEntity.WHOLE }.associate { row ->
                    row.nameKey to runCatching { Json.decodeFromString<List<String>>(row.value) }.getOrDefault(emptyList())
                },
                alias = rows.filter { it.kind == ArtistRuleEntity.ALIAS }.associate { it.nameKey to it.value },
                hidden = rows.filter { it.kind == ArtistRuleEntity.HIDDEN }.associate { it.nameKey to it.value },
            )
        }
    }

    /** Os artistas de um texto. [alone] são os nomes que existem sozinhos na biblioteca. */
    fun split(raw: String, rules: Rules = Rules(), alone: Set<String> = emptySet()): List<String> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyList()
        val k = key(text)
        val parts = rules.whole[k]
            ?: if (rules.protects(k)) listOf(text)
            else strong(text).flatMap { commas(it, rules, alone) }.flatMap { weak(it, rules, alone) }
        return parts.map { rules.resolve(it.trim()) }
            .filter { it.isNotEmpty() && key(it) !in rules.hidden }
            .distinctBy(::key)
    }

    /** Corta em ";" e em "feat." e parecidos, com ou sem parênteses. */
    private fun strong(s: String): List<String> {
        val out = mutableListOf<String>()
        for (piece in s.split(';')) {
            var current = ""
            for (word in piece.split(SPACES).filter { it.isNotEmpty() }) {
                val bare = word.trimStart('(', '[').lowercase()
                // Só no meio: uma banda pode se chamar "Feat".
                if (bare in FEAT && current.isNotEmpty()) {
                    out += current
                    current = ""
                    continue
                }
                current = if (current.isEmpty()) word else "$current $word"
            }
            out += current
        }
        return out.map { p ->
            // Fecha-parêntese que sobrou do "(feat. Fulano)".
            if (p.count { it == ')' || it == ']' } > p.count { it == '(' || it == '[' }) p.trimEnd(')', ']') else p
        }.filter { it.isNotBlank() }
    }

    private fun commas(s: String, rules: Rules, alone: Set<String>): List<String> {
        val pieces = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<String>()
        var i = 0
        while (i < pieces.size) {
            // O nome protegido mais comprido que começa aqui.
            val end = (pieces.lastIndex downTo i + 1)
                .firstOrNull { rules.protects(key(pieces.subList(i, it + 1).joinToString(", "))) }
            if (end != null) {
                out += pieces.subList(i, end + 1).joinToString(", ")
                i = end + 1
                continue
            }
            val k = key(pieces[i])
            val tail = (k.startsWith("the ") && k !in alone) || k == "jr" || k == "sr"
            if (tail && out.isNotEmpty()) out[out.lastIndex] = "${out.last()}, ${pieces[i]}" else out += pieces[i]
            i++
        }
        return out
    }

    private fun weak(s: String, rules: Rules, alone: Set<String>): List<String> {
        if (rules.protects(key(s))) return listOf(s)
        val parts = WEAK.fold(listOf(s)) { list, sep -> list.flatMap { it.split(sep) } }.map { it.trim() }
        val known = parts.all { key(it) in alone || key(it) in rules.alias }
        return if (parts.size > 1 && known) parts else listOf(s)
    }

    /**
     * Quem o título diz que participa: "Dracula ft. JENNIE". Só vale para quem já
     * aparece sozinho na biblioteca, porque título tem de tudo.
     */
    private fun fromTitle(title: String, rules: Rules, alone: Set<String>): List<String> =
        strong(title).drop(1)
            // Depois de um parêntese já não é nome: "feat. Fulano) [Clipe]".
            .flatMap { split(it.split(')', ']', '(', '[').first(), rules, alone) }
            .filter { key(it) in alone }

    data class Artist(
        val key: String,
        /** A grafia mais comum na biblioteca. */
        val name: String,
        /** Músicas em que vem primeiro. */
        val tracks: List<TrackEntity>,
        /** Músicas em que participa. */
        val featured: List<TrackEntity>,
        /** Foto escolhida pela pessoa; vazio usa a capa de uma música. */
        val image: String = "",
    ) {
        val all: List<TrackEntity> get() = tracks + featured
        val cover: TrackEntity? get() = all.firstOrNull { it.coverPath.isNotBlank() } ?: all.firstOrNull()
    }

    /** Todos os artistas da biblioteca, em ordem alfabética. */
    class Index(val list: List<Artist>, private val byTrack: Map<Long, List<String>>) {
        private val byKey = list.associateBy { it.key }

        fun get(name: String): Artist? = byKey[key(name)]

        /** Os artistas de uma música, o principal primeiro. */
        fun of(trackId: Long): List<String> = byTrack[trackId].orEmpty()

        fun search(needle: String): List<Artist> {
            val k = key(needle)
            if (k.isEmpty()) return emptyList()
            return list.filter { k in it.key }.sortedBy { !it.key.startsWith(k) }
        }

        companion object {
            val EMPTY = Index(emptyList(), emptyMap())
        }
    }

    fun index(tracks: List<TrackEntity>, rules: Rules = Rules(), images: Map<String, String> = emptyMap()): Index {
        // "Desconhecido" é o aviso de que não há artista, não um artista.
        fun named(t: TrackEntity) = t.artist.isNotBlank() && key(t.artist) !in UNKNOWN
        val alone = tracks.filter(::named).map { key(it.artist) }.toSet()
        // Muitas músicas dividem o mesmo texto: cada um é separado uma vez só.
        val cache = HashMap<String, List<String>>()
        val spellings = HashMap<String, HashMap<String, Int>>()
        val main = HashMap<String, MutableList<TrackEntity>>()
        val guest = HashMap<String, MutableList<TrackEntity>>()
        val byTrack = HashMap<Long, List<String>>()
        for (t in tracks) {
            val own = if (named(t)) cache.getOrPut(t.artist) { split(t.artist, rules, alone) } else emptyList()
            val names = (own + fromTitle(t.title, rules, alone)).distinctBy(::key)
            names.forEachIndexed { i, n ->
                val k = key(n)
                spellings.getOrPut(k) { HashMap() }.merge(n, 1, Int::plus)
                (if (i == 0) main else guest).getOrPut(k) { mutableListOf() } += t
            }
            byTrack[t.id] = names
        }
        val list = spellings.map { (k, names) ->
            val name = names.entries.sortedWith(compareBy({ -it.value }, { it.key })).first().key
            Artist(k, name, main[k].orEmpty(), guest[k].orEmpty(), images[k].orEmpty())
        }.sortedBy { it.key }
        return Index(list, byTrack)
    }

    private val UNKNOWN = setOf("desconhecido", "unknown artist", "artista desconhecido", "unknown")
}
