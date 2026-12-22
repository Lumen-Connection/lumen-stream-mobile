package com.lumenconnection.stream.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import com.lumenconnection.stream.BuildConfig
import com.lumenconnection.stream.Graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Autoatualizador via GitHub Releases — par do `src/updater.rs` do desktop.
 *
 * Consulta o release mais recente, escolhe o APK da ABI do aparelho (ou o
 * universal), confere o SHA-256 contra o `SHA256SUMS.txt` do release e
 * instala por [PackageInstaller]. O Android pede a confirmação do usuário e
 * só aceita o APK se a assinatura for a mesma do app instalado.
 *
 * Privacidade: um GET anônimo à API pública do GitHub, nada mais.
 */
object AppUpdater {

    private const val TAG = "AppUpdater"
    private const val REPO = "Lumen-Connection/lumen-stream-mobile"
    private const val CHECKSUMS_ASSET = "SHA256SUMS.txt"
    private const val AUTO_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000
    const val ACTION_INSTALL_STATUS = "com.lumenconnection.stream.UPDATE_INSTALL_STATUS"

    data class Asset(val name: String, val url: String, val size: Long)

    data class ReleaseInfo(
        val version: String,
        val notes: String,
        val pageUrl: String,
        val assets: List<Asset>,
    )

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val info: ReleaseInfo) : State
        data class Downloading(val version: String, val progress: Float) : State
        data class Installing(val info: ReleaseInfo, val attempt: Int) : State
        data class Error(val message: String, val hint: Hint? = null) : State
    }

    /** O que dizer a quem usa quando o Android recusa a instalação. */
    enum class Hint { BLOCKED, STORAGE }

    private const val INSTALL_GRACE_MS = 15_000L

    /** O usuário foi mandado à tela de permissão: ao voltar, a atualização segue sozinha. */
    @Volatile private var awaitingPermission = false

    @Volatile private var currentSession = -1
    private var attempts = 0

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val http by lazy { OkHttpClient() }

    /** Trocado só nos testes, por um servidor local com um release falso. */
    internal var latestUrl = "https://api.github.com/repos/$REPO/releases/latest"
    private val userAgent = "lumen-stream-mobile-updater/${BuildConfig.VERSION_NAME}"

    // ---- lógica pura (testável) ----

    /** "v1.2.3" > "1.2.2"? Pre-releases não são oferecidos a versões estáveis. */
    fun isNewer(remote: String, current: String): Boolean {
        val r = parseVersion(remote) ?: return false
        val c = parseVersion(current) ?: return false
        if (r.second && !c.second) return false
        for (i in 0 until maxOf(r.first.size, c.first.size)) {
            val a = r.first.getOrElse(i) { 0 }
            val b = c.first.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** (números, éPreRelease) ou null se não for uma versão. */
    private fun parseVersion(v: String): Pair<List<Int>, Boolean>? {
        val clean = v.trim().removePrefix("v")
        val core = clean.substringBefore('-')
        val nums = core.split('.').map { it.toIntOrNull() ?: return null }
        if (nums.isEmpty()) return null
        return nums to clean.contains('-')
    }

    fun parseRelease(json: String): ReleaseInfo {
        val root = Json.parseToJsonElement(json).jsonObject
        val tag = root["tag_name"]?.jsonPrimitive?.content
            ?: throw IOException("release without tag_name")
        val assets = root["assets"]?.jsonArray.orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            Asset(
                name = o["name"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                url = o["browser_download_url"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                size = o["size"]?.jsonPrimitive?.longOrNull ?: 0L,
            )
        }
        return ReleaseInfo(
            version = tag.removePrefix("v"),
            notes = root["body"]?.jsonPrimitive?.content.orEmpty().trim(),
            pageUrl = root["html_url"]?.jsonPrimitive?.content.orEmpty(),
            assets = assets,
        )
    }

    /** APK da primeira ABI suportada que tiver build; senão, o universal. */
    fun apkFor(info: ReleaseInfo, abis: List<String>): Asset? {
        for (abi in abis) {
            info.assets.firstOrNull { it.name == "app-$abi-release.apk" }?.let { return it }
        }
        return info.assets.firstOrNull { it.name == "app-universal-release.apk" }
    }

    /** Hash de [fileName] num arquivo no formato do `sha256sum`. */
    fun checksumFor(sums: String, fileName: String): String? =
        sums.lineSequence().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 2) return@mapNotNull null
            val hash = parts[0]
            val name = parts[1].removePrefix("*")
            val valid = hash.length == 64 && hash.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
            if (valid && name == fileName) hash.lowercase() else null
        }.firstOrNull()

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ---- rede / instalação ----

    /**
     * Verificação automática ao abrir o app ou voltar para ele: respeita o ajuste e o
     * intervalo. Só a que dá certo conta; sem internet, a próxima volta tenta de novo.
     */
    suspend fun autoCheck() {
        val settings = Graph.settings
        if (!settings.autoCheckUpdates.first()) return
        val now = System.currentTimeMillis()
        if (now - settings.lastAppUpdateCheck.first() < AUTO_CHECK_INTERVAL_MS) return
        // Não passa por cima de uma atualização em andamento nem do motivo de uma recusa.
        val s = _state.value
        if (s !is State.Idle && s !is State.UpToDate && !(s is State.Error && s.hint == null)) return
        check()
        val result = _state.value
        if (result is State.UpToDate || result is State.Available) settings.setLastAppUpdateCheck(now)
    }

    suspend fun check() {
        val s = _state.value
        if (s is State.Checking || s is State.Downloading || s is State.Installing) return
        _state.value = State.Checking
        _state.value = try {
            val info = fetchLatest()
            if (isNewer(info.version, BuildConfig.VERSION_NAME)) State.Available(info) else State.UpToDate
        } catch (e: Exception) {
            Log.w(TAG, "update check failed", e)
            State.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun fetchLatest(): ReleaseInfo = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(latestUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", userAgent)
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("GitHub HTTP ${resp.code}")
            parseRelease(resp.body.string())
        }
    }

    private fun getText(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", userAgent).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body.string()
        }
    }

    /** Baixa, verifica e entrega ao instalador do sistema. */
    suspend fun downloadAndInstall(context: Context) {
        val info = (_state.value as? State.Available)?.info ?: return
        try {
            val apk = apkFor(info, Build.SUPPORTED_ABIS.toList())
                ?: throw IOException("No APK for this device in the release")
            val sumsAsset = info.assets.firstOrNull { it.name == CHECKSUMS_ASSET }
                ?: throw IOException("Release has no $CHECKSUMS_ASSET — update refused")
            _state.value = State.Downloading(info.version, 0f)
            val file = withContext(Dispatchers.IO) {
                val expected = checksumFor(getText(sumsAsset.url), apk.name)
                    ?: throw IOException("${apk.name} is not listed in $CHECKSUMS_ASSET")
                val file = download(context, apk, info.version)
                val actual = sha256Hex(file)
                if (actual != expected) {
                    file.delete()
                    throw IOException("SHA-256 mismatch for ${apk.name}")
                }
                file
            }
            _state.value = State.Installing(info, ++attempts)
            withContext(Dispatchers.IO) { install(context, file) }
        } catch (e: Exception) {
            Log.w(TAG, "update failed", e)
            _state.value = State.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun download(context: Context, asset: Asset, version: String): File {
        val dir = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val dest = File(dir, asset.name)
        val req = Request.Builder().url(asset.url).header("User-Agent", userAgent).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body
            val total = body.contentLength().takeIf { it > 0 } ?: asset.size.coerceAtLeast(1)
            var done = 0L
            var lastEmit = -1
            body.byteStream().use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val pct = (done * 100 / total).toInt()
                        if (pct != lastEmit) {
                            lastEmit = pct
                            _state.value = State.Downloading(version, (done.toFloat() / total).coerceAtMost(1f))
                        }
                    }
                }
            }
        }
        return dest
    }

    private fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            .apply { setAppPackageName(context.packageName) }
        // Uma tentativa anterior que ficou sem resposta não pode sobrar aberta.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val sessionId = installer.createSession(params)
        currentSession = sessionId
        installer.openSession(sessionId).use { session ->
            session.openWrite("lumen-stream.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, InstallStatusReceiver::class.java)
                .setAction(ACTION_INSTALL_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pending.intentSender)
        }
    }

    fun waitForPermission() {
        awaitingPermission = true
    }

    /**
     * Chamado quando o app volta à frente. Retoma a atualização depois da permissão
     * e devolve o botão se o instalador ficou sem responder.
     */
    suspend fun onAppResumed(context: Context, graceMs: Long = INSTALL_GRACE_MS) {
        if (awaitingPermission) {
            awaitingPermission = false
            if (context.packageManager.canRequestPackageInstalls()) downloadAndInstall(context)
            return
        }
        val installing = _state.value as? State.Installing ?: return
        delay(graceMs)
        _state.compareAndSet(installing, State.Available(installing.info))
    }

    fun hintFor(status: Int, message: String?): Hint? = when {
        status == PackageInstaller.STATUS_FAILURE_STORAGE -> Hint.STORAGE
        status == PackageInstaller.STATUS_FAILURE_BLOCKED ||
            status == PackageInstaller.STATUS_FAILURE_ABORTED ||
            message?.contains("VERIFICATION") == true -> Hint.BLOCKED
        else -> null
    }

    internal fun onInstallStatus(status: Int, message: String?, sessionId: Int = -1) {
        // Resposta atrasada de uma tentativa já descartada.
        if (sessionId != -1 && sessionId != currentSession) return
        if (status == PackageInstaller.STATUS_SUCCESS) return // o app é substituído
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            _state.value = State.Error(message ?: "Install failed ($status)", hintFor(status, message))
        }
    }

    internal fun resetForTest() {
        _state.value = State.Idle
        awaitingPermission = false
        currentSession = -1
    }

    /** Limpa um erro exibido (ex.: usuário cancelou a confirmação do sistema). */
    fun dismissError() {
        if (_state.value is State.Error) _state.value = State.Idle
    }
}

/**
 * Recebe o resultado do [PackageInstaller]. Em PENDING_USER_ACTION abre a
 * tela de confirmação do sistema ("Deseja atualizar este app?").
 */
class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_INTENT)
            }
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let(context::startActivity)
        }
        AppUpdater.onInstallStatus(
            status,
            intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
            intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1),
        )
    }
}
