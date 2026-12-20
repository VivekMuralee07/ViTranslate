package com.vitranslate.update

import com.vitranslate.models.ModelDownloader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.MessageDigest

class UpdateTest {
    @get:Rule val tmp = TemporaryFolder()

    private val apkBytes = ByteArray(300_000) { (it % 251).toByte() }
    private val apkSha = MessageDigest.getInstance("SHA-256").digest(apkBytes).joinToString("") { "%02x".format(it) }

    private fun manifestJson(code: Int = 5, sha: String = apkSha) = """
        {"versionCode": $code, "versionName": "0.2.$code",
         "apkUrl": "https://example.com/app.apk", "sha256": "$sha", "sizeBytes": ${apkBytes.size},
         "notes": "Taiwan Mandarin"}
    """.trimIndent()

    private fun server(manifest: String) = { url: String ->
        val body = if (url.endsWith(".json")) manifest.toByteArray() else apkBytes
        ModelDownloader.Download(ByteArrayInputStream(body), body.size.toLong())
    }

    @Test fun parsesManifestAndComparesVersions() {
        val m = UpdateManifest.parse(manifestJson())
        assertEquals(5, m.versionCode)
        assertEquals("Taiwan Mandarin", m.notes)
        assertTrue(m.isNewerThan(4))
        assertFalse(m.isNewerThan(5))
    }

    @Test fun rejectsInsecureOrMalformedManifest() {
        assertThrows(IllegalArgumentException::class.java) {
            UpdateManifest.parse(manifestJson().replace("https://", "http://"))
        }
        assertThrows(IllegalArgumentException::class.java) { UpdateManifest.parse(manifestJson(sha = "abc")) }
    }

    @Test fun downloadsAndVerifiesApk() {
        val d = UpdateDownloader(server(manifestJson()))
        val m = d.fetchManifest("https://example.com/update.json")
        val dir = tmp.newFolder()
        val apk = d.downloadApk(m, dir) {}
        assertEquals(apkSha, UpdateDownloader.sha256(apk))
        assertEquals(listOf(apk.name), dir.list()!!.toList())
        // A second call reuses the verified file.
        assertEquals(apk, UpdateDownloader(server(manifestJson())).downloadApk(m, dir) {})
    }

    @Test fun corruptDownloadIsDiscarded() {
        val wrong = "0".repeat(64)
        val d = UpdateDownloader(server(manifestJson(sha = wrong)))
        val m = d.fetchManifest("https://example.com/update.json")
        val dir = tmp.newFolder()
        assertThrows(IOException::class.java) { d.downloadApk(m, dir) {} }
        assertTrue(dir.list()!!.isEmpty())
    }
}
