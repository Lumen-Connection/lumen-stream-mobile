package com.lumenconnection.stream.update

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import com.lumenconnection.stream.BuildConfig
import com.lumenconnection.stream.TestGraph
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.security.MessageDigest

/**
 * A atualização inteira contra um GitHub de mentira: aviso, download, conferência do
 * SHA-256 e entrega ao instalador do Android, que pede a confirmação do usuário.
 */
@RunWith(RobolectricTestRunner::class)
class AppUpdaterFlowTest {

    @get:Rule val graph = TestGraph()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()
    private val apk = ByteArray(300_000) { (it * 31).toByte() }
    private var sums = ""
    private var hasSums = true

    private fun hex(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    @Before
    fun setUp() {
        sums = "${hex(apk)}  app-universal-release.apk\n"
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val base = server.url("/").toString()
                return when (request.url.encodedPath) {
                    "/latest" -> MockResponse(
                        body = """{"tag_name":"v9.9.9","html_url":"${base}pagina","body":"Novidades",
                            "assets":[{"name":"app-universal-release.apk","browser_download_url":"${base}apk","size":${apk.size}}
                            ${if (hasSums) """,{"name":"SHA256SUMS.txt","browser_download_url":"${base}sums","size":1}""" else ""}]}"""
                    )
                    "/apk" -> MockResponse.Builder().body(Buffer().write(apk)).build()
                    "/sums" -> MockResponse(body = sums)
                    else -> MockResponse(code = 404)
                }
            }
        }
        server.start()
        AppUpdater.latestUrl = server.url("/latest").toString()
        AppUpdater.resetForTest()
    }

    @After
    fun tearDown() {
        server.close()
        AppUpdater.resetForTest()
    }

    private fun available(): AppUpdater.ReleaseInfo {
        runBlocking { AppUpdater.check() }
        val s = AppUpdater.state.value
        assertTrue("$s", s is AppUpdater.State.Available)
        return (s as AppUpdater.State.Available).info
    }

    @Test
    fun `versao nova baixa, confere e vai para o instalador`() = runBlocking {
        assertEquals("9.9.9", available().version)
        AppUpdater.downloadAndInstall(app)
        val installing = AppUpdater.state.value
        assertTrue("$installing", installing is AppUpdater.State.Installing && installing.info.version == "9.9.9")
        val downloaded = File(app.cacheDir, "updates/app-universal-release.apk")
        assertEquals(hex(apk), hex(downloaded.readBytes()))
        val session = app.packageManager.packageInstaller.allSessions.single()
        assertEquals(app.packageName, session.appPackageName)

        // O Android responde "precisa de confirmação": abre a tela dele.
        val confirm = Intent("android.content.pm.action.CONFIRM_INSTALL")
        InstallStatusReceiver().onReceive(
            app,
            Intent(AppUpdater.ACTION_INSTALL_STATUS)
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                .putExtra(Intent.EXTRA_INTENT, confirm),
        )
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(confirm.action, opened.action)
        assertTrue(opened.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)

        // Usuário cancelou: aparece o erro, que some ao fechar.
        InstallStatusReceiver().onReceive(
            app,
            Intent(AppUpdater.ACTION_INSTALL_STATUS)
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_ABORTED),
        )
        assertEquals(AppUpdater.Hint.BLOCKED, (AppUpdater.state.value as AppUpdater.State.Error).hint)
        AppUpdater.dismissError()
        assertEquals(AppUpdater.State.Idle, AppUpdater.state.value)
    }

    @Test
    fun `instalador sem resposta devolve o botao ao voltar para o app`() = runBlocking {
        available()
        AppUpdater.downloadAndInstall(app)
        AppUpdater.onAppResumed(app, graceMs = 0)
        assertTrue(AppUpdater.state.value is AppUpdater.State.Available)
    }

    @Test
    fun `depois da permissao a atualizacao segue sozinha`() = runBlocking {
        available()
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        AppUpdater.waitForPermission()
        AppUpdater.onAppResumed(app)
        assertTrue(AppUpdater.state.value is AppUpdater.State.Installing)
    }

    @Test
    fun `sem a permissao o botao continua la`() = runBlocking {
        available()
        shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        AppUpdater.waitForPermission()
        AppUpdater.onAppResumed(app)
        assertTrue(AppUpdater.state.value is AppUpdater.State.Available)
    }

    @Test
    fun `apk adulterado e recusado e apagado`() = runBlocking {
        sums = "${"0".repeat(64)}  app-universal-release.apk\n"
        available()
        AppUpdater.downloadAndInstall(app)
        val s = AppUpdater.state.value
        assertTrue("$s", s is AppUpdater.State.Error && "SHA-256" in s.message)
        assertTrue(File(app.cacheDir, "updates").listFiles().orEmpty().isEmpty())
        assertTrue(app.packageManager.packageInstaller.allSessions.isEmpty())
    }

    @Test
    fun `release sem lista de hashes nao instala`() = runBlocking {
        hasSums = false
        available()
        AppUpdater.downloadAndInstall(app)
        val s = AppUpdater.state.value
        assertTrue("$s", s is AppUpdater.State.Error && "SHA256SUMS" in s.message)
        assertTrue(app.packageManager.packageInstaller.allSessions.isEmpty())
    }

    @Test
    fun `checagem automatica que falha nao gasta o intervalo`() = runBlocking {
        AppUpdater.latestUrl = server.url("/fora-do-ar").toString()
        AppUpdater.autoCheck()
        assertTrue(AppUpdater.state.value is AppUpdater.State.Error)

        AppUpdater.latestUrl = server.url("/latest").toString()
        AppUpdater.autoCheck()
        assertTrue(AppUpdater.state.value is AppUpdater.State.Available)

        // Deu certo: até o intervalo passar, voltar ao app não pergunta de novo.
        AppUpdater.resetForTest()
        AppUpdater.autoCheck()
        assertEquals(AppUpdater.State.Idle, AppUpdater.state.value)
    }

    @Test
    fun `mesma versao nao avisa`() = runBlocking {
        AppUpdater.latestUrl = server.url("/latest").toString()
        assertTrue(AppUpdater.isNewer("9.9.9", BuildConfig.VERSION_NAME))
        assertTrue(!AppUpdater.isNewer(BuildConfig.VERSION_NAME, BuildConfig.VERSION_NAME))
    }
}
