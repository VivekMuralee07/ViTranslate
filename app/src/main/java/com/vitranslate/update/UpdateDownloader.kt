package com.vitranslate.update

import com.vitranslate.models.ModelDownloader
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Fetches the manifest and the APK; the APK is kept only if its SHA-256 matches. */
class UpdateDownloader(
    private val open: (String) -> ModelDownloader.Download = ModelDownloader::httpOpen,
) {
    fun fetchManifest(url: String): UpdateManifest {
        val dl = open(url)
        val text = dl.stream.use { it.readBytes().toString(Charsets.UTF_8) }
        return UpdateManifest.parse(text)
    }

    /** Downloads into [dir] and returns the verified file. [onProgress] gets 0..1, or -1 if unknown. */
    fun downloadApk(manifest: UpdateManifest, dir: File, onProgress: (Float) -> Unit): File {
        dir.mkdirs()
        val target = File(dir, "vitranslate-${manifest.versionCode}.apk")
        if (target.exists() && sha256(target) == manifest.sha256) return target
        dir.listFiles()?.forEach { it.delete() } // older downloads

        val part = File(dir, target.name + ".part")
        val dl = open(manifest.apkUrl)
        val length = if (dl.lengthBytes > 0) dl.lengthBytes else manifest.sizeBytes
        val digest = MessageDigest.getInstance("SHA-256")
        dl.stream.use { input ->
            part.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                var lastReport = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    digest.update(buf, 0, n)
                    total += n
                    if (total - lastReport > 1024 * 1024) {
                        lastReport = total
                        onProgress(if (length > 0) total.toFloat() / length else -1f)
                    }
                }
            }
        }
        val actual = digest.digest().toHex()
        if (actual != manifest.sha256) {
            part.delete()
            throw IOException("Update download is corrupt (checksum mismatch)")
        }
        if (!part.renameTo(target)) throw IOException("Could not save the update")
        return target
    }

    companion object {
        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            return digest.digest().toHex()
        }

        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    }
}
