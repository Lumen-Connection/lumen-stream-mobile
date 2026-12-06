package com.lumenconnection.stream

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.lumenconnection.stream.download.DownloadService
import com.lumenconnection.stream.update.AppUpdater
import kotlinx.coroutines.launch
import com.lumenconnection.stream.config.ThemeMode
import com.lumenconnection.stream.ui.AppNav
import com.lumenconnection.stream.ui.theme.LumenTheme

class MainActivity : ComponentActivity() {

    private var sharedUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNeededPermissions()
        sharedUrl = intent?.getStringExtra(EXTRA_SHARED_URL)
        // Só na criação "fria": numa recriação (rotação) a fila já está rodando.
        if (savedInstanceState == null) {
            lifecycleScope.launch { DownloadService.resumeInterrupted(applicationContext) }
            lifecycleScope.launch { AppUpdater.autoCheck() }
        }

        setContent {
            val themeMode by Graph.settings.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
            val highContrast by Graph.settings.highContrast.collectAsState(initial = false)
            val compact by Graph.settings.compact.collectAsState(initial = false)

            val light = when (themeMode) {
                ThemeMode.LIGHT -> true
                ThemeMode.DARK -> false
                ThemeMode.SYSTEM -> !isSystemInDarkTheme()
            }

            LumenTheme(light = light, highContrast = highContrast, compact = compact) {
                AppNav(
                    sharedUrl = sharedUrl,
                    onSharedUrlConsumed = { sharedUrl = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_SHARED_URL)?.let { sharedUrl = it }
    }

    private fun requestNeededPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.WRITE_EXTERNAL_STORAGE
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 100)
        }
    }

    companion object {
        const val EXTRA_SHARED_URL = "shared_url"
    }
}
