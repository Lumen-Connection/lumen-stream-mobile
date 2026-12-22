package com.lumenconnection.stream

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.lumenconnection.stream.config.Appearance
import com.lumenconnection.stream.config.LocaleOverride
import com.lumenconnection.stream.download.DownloadService
import com.lumenconnection.stream.media.CoverStore
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.sync.AutoSync
import com.lumenconnection.stream.ui.AppNav
import com.lumenconnection.stream.ui.theme.LumenTheme
import com.lumenconnection.stream.ui.theme.colorFromHex
import com.lumenconnection.stream.update.AppUpdater
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class MainActivity : ComponentActivity() {

    private var sharedUrl by mutableStateOf<String?>(null)

    // Negar é aceitável: só as notificações (ou, no Android 9-, o download) ficam sem.
    private val permissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleOverride.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        PlayerController.ensureInitialized(applicationContext)

        // Só na criação "fria": numa recriação (rotação) a fila já está rodando e
        // o link compartilhado já foi tratado.
        if (savedInstanceState == null) {
            sharedUrl = intent?.getStringExtra(EXTRA_SHARED_URL)
            requestNeededPermissions()
            inBackground("resume downloads") { DownloadService.resumeInterrupted(applicationContext) }
            // Falhar é normal (fora de casa, PC desligado).
            inBackground("auto sync") { AutoSync.maybeSync(applicationContext) }
        }

        // Uma leitura curta do disco antes do primeiro quadro: sem ela o app abria
        // no tema padrão e trocava de cor na frente da pessoa.
        val initial = runBlocking { Graph.settings.appearance.first() }
        setContent {
            val appearance by Graph.settings.appearance.collectAsStateWithLifecycle(initial)
            LumenTheme(appearance, coverAccent(appearance)) {
                AppNav(sharedUrl = sharedUrl, onSharedUrlConsumed = { sharedUrl = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_SHARED_URL)?.let { sharedUrl = it }
    }

    private var updateResume: Job? = null

    override fun onResume() {
        super.onResume()
        updateResume?.cancel()
        updateResume = inBackground("update resume") { AppUpdater.onAppResumed(applicationContext) }
        // Aqui, e não no onCreate: o app costuma ficar dias aberto em segundo plano.
        inBackground("update check") { AppUpdater.autoCheck() }
    }

    override fun onStop() {
        super.onStop()
        PlayerController.persistState()
    }

    private fun inBackground(what: String, block: suspend () -> Unit) = lifecycleScope.launch {
        runCatching { block() }.onFailure { Log.w("MainActivity", "$what failed", it) }
    }

    private fun requestNeededPermissions() {
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT < 29) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) permissions.launch(needed.toTypedArray())
    }

    companion object {
        const val EXTRA_SHARED_URL = "shared_url"
    }
}

/** Cor da música atual: tirada da capa ou, sem imagem, do gradiente dela. */
@Composable
private fun coverAccent(appearance: Appearance): Color? {
    if (!appearance.accentFromCover) return null
    val track by PlayerController.currentTrack.collectAsStateWithLifecycle()
    val color by produceState<Color?>(null, track?.coverPath, track?.coverColor1) {
        value = track?.let { CoverStore.accentOf(it.coverPath) ?: colorFromHex(it.coverColor1) }
    }
    return color
}
