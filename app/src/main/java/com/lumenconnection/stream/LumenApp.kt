package com.lumenconnection.stream

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.lumenconnection.stream.extractor.NewPipeDownloaderImpl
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
import com.lumenconnection.stream.extractor.YtDlpEngine
import org.schabi.newpipe.extractor.NewPipe

class LumenApp : Application(), ImageLoaderFactory {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    var ytDlpReady: Boolean = false
        private set

    /**
     * Erro da inicialização do yt-dlp/ffmpeg, exibido na Home com "Tentar de
     * novo". Antes a falha só ia para o logcat e o app seguia com o NewPipe
     * sem avisar — e tudo que exige yt-dlp falhava com uma mensagem crua.
     */
    private val _ytDlpInitError = MutableStateFlow<String?>(null)
    val ytDlpInitError: StateFlow<String?> = _ytDlpInitError.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        NewPipe.init(NewPipeDownloaderImpl.instance)
        createNotificationChannels()
        // Python + yt-dlp + ffmpeg são pesados: inicializa fora da main thread
        initYtDlp()
    }

    /** Inicializa yt-dlp + ffmpeg; pode ser chamada de novo após uma falha. */
    fun initYtDlp() {
        if (ytDlpReady) return
        _ytDlpInitError.value = null
        appScope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(this@LumenApp)
                FFmpeg.getInstance().init(this@LumenApp)
                ytDlpReady = true
            } catch (t: Throwable) {
                // Throwable, não Exception: falhas de <clinit> chegam como Error
                // e derrubariam o app inteiro. Sem yt-dlp o NewPipe ainda atende.
                Log.e("LumenApp", "yt-dlp init failed", t)
                _ytDlpInitError.value = t.message ?: t.javaClass.simpleName
                return@launch
            }
            dailyYtDlpUpdate()
        }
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

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_DOWNLOADS,
                getString(R.string.notif_channel_downloads),
                NotificationManager.IMPORTANCE_LOW
            )
        )
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()

    companion object {
        const val CHANNEL_DOWNLOADS = "downloads"
        private const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
