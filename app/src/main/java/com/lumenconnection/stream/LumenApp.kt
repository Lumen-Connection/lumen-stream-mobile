package com.lumenconnection.stream

import com.lumenconnection.stream.media.LibraryCare
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import coil3.video.VideoFrameDecoder
import com.lumenconnection.stream.extractor.NewPipeDownloaderImpl
import com.lumenconnection.stream.extractor.YtDlpEngine
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.NewPipe

class LumenApp : Application(), SingletonImageLoader.Factory {

    sealed interface YtDlpState {
        data object Starting : YtDlpState
        data object Ready : YtDlpState

        /** Exibido na tela de downloads com "Tentar de novo". */
        data class Failed(val message: String) : YtDlpState
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _ytDlp = MutableStateFlow<YtDlpState>(YtDlpState.Starting)
    val ytDlp: StateFlow<YtDlpState> = _ytDlp.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        NewPipe.init(NewPipeDownloaderImpl.instance)
        createNotificationChannels()
        // Python + yt-dlp + ffmpeg são pesados: inicializa fora da main thread
        initYtDlp()
        appScope.launch(Dispatchers.IO) {
            importHistory()
            runCatching { LibraryCare.fillTags(this@LumenApp) }.onFailure { Log.e(TAG, "could not read tags", it) }
        }
    }

    /** Inicializa yt-dlp + ffmpeg; pode ser chamada de novo após uma falha. */
    fun initYtDlp() {
        if (_ytDlp.value == YtDlpState.Ready) return
        _ytDlp.value = YtDlpState.Starting
        appScope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(this@LumenApp)
                FFmpeg.getInstance().init(this@LumenApp)
                _ytDlp.value = YtDlpState.Ready
            } catch (t: Throwable) {
                // Throwable, não Exception: falhas de <clinit> chegam como Error
                // e derrubariam o app inteiro. Sem yt-dlp o NewPipe ainda atende.
                Log.e(TAG, "yt-dlp init failed", t)
                _ytDlp.value = YtDlpState.Failed(t.message ?: t.javaClass.simpleName)
                return@launch
            }
            dailyYtDlpUpdate()
        }
    }

    /**
     * Espera a inicialização. Na primeira abertura o Python leva alguns segundos
     * para ser extraído, e um link compartilhado nesse intervalo falhava na hora.
     */
    suspend fun awaitYtDlp() {
        val state = ytDlp.first { it != YtDlpState.Starting }
        if (state is YtDlpState.Failed) throw IllegalStateException("yt-dlp failed to initialize: ${state.message}")
    }

    /**
     * O yt-dlp embarcado envelhece rápido (o YouTube muda com frequência);
     * antes só era atualizado depois de um 403. Agora: no máximo uma vez por dia.
     */
    private suspend fun dailyYtDlpUpdate() {
        val settings = Graph.settings
        val now = System.currentTimeMillis()
        if (now - settings.lastYtDlpUpdate.first() < DAY_MS) return
        if (YtDlpEngine.update(this)) settings.setLastYtDlpUpdate(now)
    }

    /** Uma vez só: depois disso, uma música apagada da biblioteca não pode voltar. */
    private suspend fun importHistory() {
        if (Graph.settings.historyImported()) return
        runCatching { Graph.library.importHistory(Graph.downloads.mediaDao().allAudio()) }
            .onSuccess { Graph.settings.setHistoryImported() }
            .onFailure { Log.e(TAG, "could not bring old audio downloads into the library", it) }
    }

    private fun createNotificationChannels() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_DOWNLOADS,
                getString(R.string.notif_channel_downloads),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()

    companion object {
        private const val TAG = "LumenApp"
        const val CHANNEL_DOWNLOADS = "downloads"
        private const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
