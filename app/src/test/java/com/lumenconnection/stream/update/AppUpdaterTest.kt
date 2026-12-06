package com.lumenconnection.stream.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppUpdaterTest {

    private val releaseJson = """
        {
          "tag_name": "v0.3.0",
          "html_url": "https://github.com/Lumen-Connection/lumen-stream-mobile/releases/tag/v0.3.0",
          "body": "Notes",
          "assets": [
            {"name": "app-arm64-v8a-release.apk", "browser_download_url": "https://x/arm64.apk", "size": 10},
            {"name": "app-armeabi-v7a-release.apk", "browser_download_url": "https://x/v7.apk", "size": 9},
            {"name": "app-universal-release.apk", "browser_download_url": "https://x/uni.apk", "size": 30},
            {"name": "SHA256SUMS.txt", "browser_download_url": "https://x/sums", "size": 1}
          ]
        }
    """.trimIndent()

    @Test
    fun versionComparison() {
        assertTrue(AppUpdater.isNewer("v0.3.0", "0.2.2"))
        assertTrue(AppUpdater.isNewer("0.2.10", "0.2.9"))
        assertFalse(AppUpdater.isNewer("0.2.2", "0.2.2"))
        assertFalse(AppUpdater.isNewer("0.2.1", "0.2.2"))
        assertFalse(AppUpdater.isNewer("garbage", "0.2.2"))
        assertFalse(AppUpdater.isNewer("1.0.0-beta", "0.2.2"))
    }

    @Test
    fun parsesRelease() {
        val r = AppUpdater.parseRelease(releaseJson)
        assertEquals("0.3.0", r.version)
        assertEquals(4, r.assets.size)
        assertEquals(30L, r.assets.first { it.name.contains("universal") }.size)
    }

    @Test
    fun picksApkForDeviceAbi() {
        val r = AppUpdater.parseRelease(releaseJson)
        assertEquals("app-arm64-v8a-release.apk", AppUpdater.apkFor(r, listOf("arm64-v8a", "armeabi-v7a"))?.name)
        assertEquals("app-armeabi-v7a-release.apk", AppUpdater.apkFor(r, listOf("armeabi-v7a"))?.name)
        assertEquals("app-universal-release.apk", AppUpdater.apkFor(r, listOf("x86"))?.name)
    }

    @Test
    fun checksumLookup() {
        val h = "a".repeat(64)
        val sums = "$h  app-arm64-v8a-release.apk\n${"B".repeat(64)} *app-universal-release.apk\n"
        assertEquals(h, AppUpdater.checksumFor(sums, "app-arm64-v8a-release.apk"))
        assertEquals("b".repeat(64), AppUpdater.checksumFor(sums, "app-universal-release.apk"))
        assertNull(AppUpdater.checksumFor(sums, "other.apk"))
    }

    @Test
    fun sha256OfFile() {
        val f = File.createTempFile("lumen", ".bin").apply { writeText("abc"); deleteOnExit() }
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            AppUpdater.sha256Hex(f),
        )
    }
}
