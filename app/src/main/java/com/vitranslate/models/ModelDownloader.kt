package com.vitranslate.models

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Fetches a [ModelSpec] into a directory. Plain JVM code so it can be unit-tested;
 * [ModelDownloadWorker] runs it in the background on the phone.
 */
class ModelDownloader(
    private val open: (url: String) -> Download = ::httpOpen,
) {
    class Download(val stream: InputStream, val lengthBytes: Long)

    /** [onProgress] gets a fraction from 0 to 1, or -1 when the size is unknown. */
    fun install(spec: ModelSpec, dir: File, onProgress: (Float) -> Unit) {
        dir.mkdirs()
        val fileError = spec.fileBaseUrl?.let { base ->
            runCatching { downloadFiles(spec, base, dir, onProgress) }.exceptionOrNull() ?: return
        }
        val archive = spec.archiveUrl ?: throw IOException("Download failed for ${spec.id}", fileError)
        extractFromArchive(spec, archive, dir, onProgress)
    }

    private fun downloadFiles(spec: ModelSpec, base: String, dir: File, onProgress: (Float) -> Unit) {
        spec.files.forEachIndexed { index, name ->
            val target = File(dir, name)
            if (target.length() > 0) return@forEachIndexed
            val part = File(dir, "$name.part")
            open("$base/$name").use { dl ->
                copyWithProgress(dl.stream, part, dl.lengthBytes) { f ->
                    onProgress((index + f) / spec.files.size)
                }
            }
            if (!part.renameTo(target)) throw IOException("Could not move $part into place")
        }
    }

    /** One file inside an archive: its path and a way to copy its bytes. */
    private class Entry(val name: String, val isDirectory: Boolean)

    /**
     * Streams a .tar.bz2 or .zip and keeps only the files the spec names, wherever they sit in
     * the archive, plus the whole of any directory in [ModelSpec.dirs], keeping its layout.
     */
    fun extractFromArchive(spec: ModelSpec, url: String, dir: File, onProgress: (Float) -> Unit) {
        val wanted = spec.files.toMutableSet()
        val dirsSeen = mutableSetOf<String>()
        val root = dir.canonicalFile
        open(url).use { dl ->
            val counting = CountingInputStream(dl.stream)
            val entries: Sequence<Pair<Entry, InputStream>>
            val archive: java.io.Closeable
            if (url.substringBefore('?').endsWith(".zip")) {
                val zip = ZipInputStream(counting.buffered())
                archive = zip
                entries = generateSequence { zip.nextEntry }.map { Entry(it.name, it.isDirectory) to zip }
            } else {
                val tar = TarArchiveInputStream(BZip2CompressorInputStream(counting.buffered()))
                archive = tar
                entries = generateSequence { tar.nextEntry }.map { Entry(it.name, it.isDirectory) to tar }
            }
            archive.use {
                val iterator = entries.iterator()
                // Directories can be spread through the archive, so read to the end when there are any.
                while ((wanted.isNotEmpty() || spec.dirs.isNotEmpty()) && iterator.hasNext()) {
                    val (entry, input) = iterator.next()
                    if (entry.isDirectory) continue
                    val name = entry.name.substringAfterLast('/')
                    val relative = when {
                        name in wanted -> name
                        else -> keptDirPath(entry.name, spec.dirs)?.also { dirsSeen += it.substringBefore('/') }
                    } ?: continue
                    val target = File(root, relative).canonicalFile
                    // Refuse entries that would escape the model directory ("../" in the archive).
                    if (!target.path.startsWith(root.path + File.separator)) throw IOException("Bad path ${entry.name}")
                    target.parentFile?.mkdirs()
                    val part = File(target.parentFile, "${target.name}.part")
                    part.outputStream().use { input.copyTo(it) }
                    if (!part.renameTo(target)) throw IOException("Could not move $part")
                    wanted -= name
                    onProgress(if (dl.lengthBytes > 0) counting.count.toFloat() / dl.lengthBytes else -1f)
                }
            }
        }
        if (wanted.isNotEmpty()) throw IOException("Archive for ${spec.id} lacks $wanted")
        val missingDirs = spec.dirs.filter { it !in dirsSeen }
        if (missingDirs.isNotEmpty()) throw IOException("Archive for ${spec.id} lacks $missingDirs")
    }

    /** "pack/espeak-ng-data/lang/hi" with dirs [espeak-ng-data] → "espeak-ng-data/lang/hi". */
    private fun keptDirPath(entryName: String, dirs: List<String>): String? {
        val parts = entryName.split('/')
        val at = parts.indexOfFirst { it in dirs }
        return if (at >= 0 && at < parts.size - 1) parts.drop(at).joinToString("/") else null
    }

    private fun copyWithProgress(input: InputStream, out: File, length: Long, onFraction: (Float) -> Unit) {
        out.outputStream().use { o ->
            val buf = ByteArray(64 * 1024)
            var total = 0L
            var lastReport = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                o.write(buf, 0, n)
                total += n
                if (length > 0 && total - lastReport > 512 * 1024) {
                    lastReport = total
                    onFraction(total.toFloat() / length)
                }
            }
            if (length > 0 && total != length) throw IOException("Short download: $total of $length bytes")
        }
    }

    private inline fun <T> Download.use(block: (Download) -> T): T = stream.use { block(this) }

    private class CountingInputStream(private val inner: InputStream) : InputStream() {
        var count = 0L
            private set
        override fun read(): Int = inner.read().also { if (it >= 0) count++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int =
            inner.read(b, off, len).also { if (it > 0) count += it }
        override fun close() = inner.close()
    }

    companion object {
        fun httpOpen(url: String): Download {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                throw IOException("HTTP $code for $url")
            }
            return Download(conn.inputStream, conn.contentLengthLong)
        }
    }
}
