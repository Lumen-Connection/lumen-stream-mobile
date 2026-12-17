package com.lumenconnection.stream.util

/** Descobre artista e título a partir do que cada fonte sabe dizer sobre a faixa. */
object TrackNaming {

    data class Name(val artist: String, val title: String)

    // Hífen simples, en dash ou em dash, sempre entre espaços: "Jay-Z" não é separador.
    private val SEPARATORS = listOf(" - ", " – ", " — ")

    /** Enfeites de título de vídeo que não fazem parte do nome da música. */
    private val NOISE = Regex(
        """\s*[(\[](?:official|oficial|clipe oficial|lyric|lyrics|letra|audio|áudio|visualizer|hd|hq|4k|mv|m/v)""" +
            """[^)\]]*[)\]]""",
        RegexOption.IGNORE_CASE,
    )

    /** "Artista - Título" → as duas partes; sem separador, o artista vem vazio. */
    fun split(label: String): Name {
        for (sep in SEPARATORS) {
            val at = label.indexOf(sep)
            if (at <= 0) continue
            val artist = label.substring(0, at).trim()
            val title = label.substring(at + sep.length).trim()
            if (artist.isNotEmpty() && title.isNotEmpty()) return Name(artist, title)
        }
        return Name("", label.trim())
    }

    /**
     * @param track e [artist] vêm dos metadados musicais do site, quando existem;
     *   são mais confiáveis que qualquer adivinhação em cima do título do vídeo.
     */
    fun resolve(
        title: String,
        uploader: String? = null,
        track: String? = null,
        artist: String? = null,
    ): Name {
        if (!track.isNullOrBlank() && !artist.isNullOrBlank()) return Name(artist.trim(), track.trim())
        val clean = NOISE.replace(title, "").trim().ifBlank { title.trim() }
        val parts = split(clean)
        if (parts.artist.isNotEmpty()) return parts
        // Os canais gerados pelo YouTube Music se chamam "Artista - Topic".
        val channel = uploader.orEmpty().removeSuffix(" - Topic").trim()
        return Name(artist?.trim().orEmpty().ifEmpty { channel }, clean)
    }
}
