package com.lumenconnection.stream.ui

import android.content.res.Resources
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.preferences.core.edit
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.LibraryRepository
import com.lumenconnection.stream.library.Radio
import com.lumenconnection.stream.library.TrackEntity
import com.lumenconnection.stream.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Abre uma tela de qualquer lugar, inclusive de dentro do player em tela cheia. */
val LocalOpen = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Avisos no rodapé, com "Desfazer" quando dá para voltar atrás. */
object Notices {
    class Notice(val text: String, val undo: (suspend () -> Unit)? = null)

    private val _current = MutableStateFlow<Notice?>(null)
    val current: StateFlow<Notice?> = _current.asStateFlow()

    fun show(text: String, undo: (suspend () -> Unit)? = null) {
        _current.value = Notice(text, undo)
    }

    /** Só se ainda for o mesmo: outro pode ter chegado enquanto este estava na tela. */
    fun done(notice: Notice) {
        _current.compareAndSet(notice, null)
    }
}

/** Grava as mudanças em várias músicas e oferece desfazer. */
suspend fun editSongs(resources: Resources, changes: Map<Long, LibraryRepository.Change>) {
    val before = Graph.library.edit(changes)
    if (before.isEmpty()) return
    PlayerController.refresh()
    Notices.show(resources.getQuantityString(R.plurals.songs_changed, before.size, before.size)) {
        Graph.library.restore(before)
        PlayerController.refresh()
    }
}

/** Toca uma fila parecida com a música, montada só com o que está na biblioteca. */
suspend fun startRadio(resources: Resources, track: TrackEntity) {
    val songs = withContext(Dispatchers.Default) {
        Radio.build(
            track,
            Graph.db.trackDao().all(),
            Graph.artists.filterNotNull().first(),
            Graph.db.playlistTrackDao().all().groupBy({ it.playlistId }, { it.trackId }),
            System.currentTimeMillis(),
        )
    }
    if (songs.size < 2) Notices.show(resources.getString(R.string.radio_alone))
    PlayerController.playRadio(track, songs, resources.getString(R.string.radio_of, track.title))
}
