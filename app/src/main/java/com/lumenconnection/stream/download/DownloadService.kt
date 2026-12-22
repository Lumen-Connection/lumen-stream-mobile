package com.lumenconnection.stream.download

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.LumenApp
import com.lumenconnection.stream.MainActivity
import com.lumenconnection.stream.R
import com.lumenconnection.stream.convert.Conversion
import com.lumenconnection.stream.db.DownloadStatus
import com.lumenconnection.stream.db.DownloadTask
import com.lumenconnection.stream.extractor.DownloadFormat
import com.lumenconnection.stream.extractor.YtDlpEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Mantém o processo vivo enquanto há downloads na fila, com a notificação de
 * progresso. A fila em si é a tabela `downloads`: sobrevive ao app ser morto.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null

    @Volatile
    private var lastStartId = 0

    /**
     * Ligada só entre o `startForeground` e o fim do serviço. O progresso chega
     * de outra thread: um aviso atrasado depois do fim recriava a notificação, já
     * sem dono, e ela ficava presa em "Baixando…" até reiniciar o aparelho.
     */
    private var foreground = false
    private val notificationLock = Any()

    @Volatile
    private var converting = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        enterForeground()

        val cancelId = intent?.getLongExtra(EXTRA_CANCEL_ID, -1L) ?: -1L
        if (cancelId > 0) {
            cancelledIds.add(cancelId)
            YtDlpEngine.cancel(cancelId.toString())
            scope.launch { Graph.downloads.downloadDao().cancelQueued(cancelId) }
        }

        if (worker?.isActive != true) {
            worker = scope.launch {
                // stopSelfResult recusa parar se chegou outro pedido nesse meio
                // tempo; com stopSelf() puro, um link adicionado no instante em que
                // a fila esvaziava ficava esperando o próximo download.
                do {
                    processQueue()
                    delay(50)
                } while (!stopSelfResult(lastStartId))
            }
        }
        return START_NOT_STICKY
    }

    /** O Android 15 limita serviços de dados a 6 h por dia e exige que parem na hora. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        scope.cancel()
        synchronized(notificationLock) {
            foreground = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
        }
        super.onDestroy()
    }

    private suspend fun processQueue() {
        val dao = Graph.downloads.downloadDao()
        val runner = DownloadRunner(applicationContext, cancelledIds::contains, ::notifyProgress)
        val finished = mutableListOf<String>()
        while (true) {
            val task = dao.nextQueued() ?: break
            converting = Conversion.Spec.isTask(task.format)
            if (task.id in cancelledIds) dao.setStatus(task.id, DownloadStatus.CANCELLED)
            else runner.run(task)
            cancelledIds.remove(task.id)
            dao.byId(task.id)?.takeIf { it.status == DownloadStatus.DONE }
                ?.let { finished += it.title ?: it.url }
        }
        notifyFinished(finished)
    }

    private fun enterForeground() = synchronized(notificationLock) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification(getString(R.string.status_queued), 0f, true), type,
        )
        foreground = true
    }

    private fun notifyProgress(title: String, progress: Float, processing: Boolean) = synchronized(notificationLock) {
        if (foreground) {
            // Convertendo não há percentual que valha: o do download já chegou ao fim.
            val indeterminate = progress <= 0f || (processing && progress >= 1f)
            getSystemService(NotificationManager::class.java)
                .notify(NOTIF_ID, buildNotification(title, progress, indeterminate, processing))
        }
    }

    /** Fica depois que o serviço acaba, até a pessoa tocar ou dispensar. */
    private fun notifyFinished(titles: List<String>) {
        if (titles.isEmpty()) return
        val text = titles.singleOrNull()
            ?: resources.getQuantityString(R.plurals.download_done_count, titles.size, titles.size)
        getSystemService(NotificationManager::class.java).notify(
            DONE_NOTIF_ID,
            NotificationCompat.Builder(this, LumenApp.CHANNEL_DOWNLOADS)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle(getString(R.string.download_done_title))
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(openApp())
                .build(),
        )
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(
        title: String,
        progress: Float,
        indeterminate: Boolean,
        processing: Boolean = false,
    ): Notification {
        return NotificationCompat.Builder(this, LumenApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(getString(if (converting || processing) R.string.convert_running else R.string.download_notification_title))
            .setContentText(title)
            .setProgress(100, (progress * 100).toInt(), indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .build()
    }

    companion object {
        internal const val NOTIF_ID = 1001
        internal const val DONE_NOTIF_ID = 1003
        private const val EXTRA_CANCEL_ID = "cancel_id"

        private val cancelledIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()

        suspend fun enqueue(context: Context, url: String, format: DownloadFormat) =
            enqueue(context, listOf(DownloadTask(url = url.trim(), format = format.name)))

        suspend fun enqueue(context: Context, tasks: List<DownloadTask>) {
            if (tasks.isEmpty()) return
            Graph.downloads.downloadDao().insertAll(tasks)
            start(context)
        }

        suspend fun retry(context: Context, task: DownloadTask) {
            cancelledIds.remove(task.id)
            Graph.downloads.downloadDao().setStatus(task.id, DownloadStatus.QUEUED)
            start(context)
        }

        /**
         * Re-enfileira o que foi interrompido pela morte do processo e retoma a
         * fila se houver algo pendente. Chamado ao abrir o app.
         */
        suspend fun resumeInterrupted(context: Context) {
            val dao = Graph.downloads.downloadDao()
            dao.requeueInterrupted()
            if (dao.countQueued() > 0) start(context)
        }

        fun cancel(context: Context, taskId: Long) = start(context) { putExtra(EXTRA_CANCEL_ID, taskId) }

        private fun start(context: Context, extras: Intent.() -> Unit = {}) =
            ContextCompat.startForegroundService(
                context, Intent(context, DownloadService::class.java).apply(extras),
            )
    }
}
