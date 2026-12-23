package com.lumenconnection.stream.library

import android.net.Uri

/** Playlists em `.m3u8`: para outros programas e de volta. */
object M3u {

    data class Entry(val file: String, /** "Artista - Título", quando o arquivo diz. */ val label: String)

    /** [fileName] dá o nome do arquivo de cada música: o endereço do Android não serve em outro lugar. */
    fun write(tracks: List<TrackEntity>, fileName: (TrackEntity) -> String): String = buildString {
        append("#EXTM3U\n")
        for (t in tracks) {
            val name = if (t.artist.isBlank()) t.title else "${t.artist} - ${t.title}"
            val seconds = if (t.durationMs > 0) t.durationMs / 1000 else -1
            append("#EXTINF:$seconds,${name.replace(Regex("[\\r\\n]+"), " ")}\n")
            append(fileName(t).replace(Regex("[\\r\\n]+"), " ")).append('\n')
        }
    }

    fun parse(bytes: ByteArray): List<Entry> {
        // `.m3u8` é UTF-8; `.m3u` antigo costuma vir na página de código do Windows.
        val utf = bytes.toString(Charsets.UTF_8)
        val text = if ('\uFFFD' in utf) bytes.toString(Charsets.ISO_8859_1) else utf.removePrefix("\uFEFF")
        val out = mutableListOf<Entry>()
        var label = ""
        for (line in text.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            when {
                line.startsWith("#EXTINF:") -> label = line.substringAfter(',', "").trim()
                line.startsWith("#") -> Unit
                else -> {
                    val path = if (line.startsWith("file://")) Uri.decode(line) else line
                    // Rádios e links não são arquivos.
                    if ("://" !in path || path.startsWith("file://")) {
                        out += Entry(path.substringAfterLast('/').substringAfterLast('\\'), label)
                    }
                    label = ""
                }
            }
        }
        return out
    }

    /** As músicas da biblioteca que cada linha indica; nulo quando não há. */
    fun match(entries: List<Entry>, tracks: List<TrackEntity>, fileName: (TrackEntity) -> String): List<TrackEntity?> {
        val byFile = tracks.filterNot { it.isRemoteOnly }.associateBy { fileName(it).lowercase() }
        val byName = tracks.associateBy { Artists.key("${it.artist} ${it.title}") }
        return entries.map { e ->
            byFile[e.file.lowercase()]
                ?: byName[Artists.key(e.label)]
                ?: byName[Artists.key(e.file.substringBeforeLast('.'))]
        }
    }
}
