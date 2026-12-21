package com.vitranslate.models

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

class ModelDownloaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val spec = ModelSpec(
        id = "test",
        displayName = "Test",
        approxDownloadMb = 1,
        kind = ModelKind.Whisper("enc.onnx", "dec.onnx", "tokens.txt"),
        files = listOf("enc.onnx", "dec.onnx", "tokens.txt"),
        fileBaseUrl = "https://files.example",
        archiveUrl = "https://archive.example/m.tar.bz2",
        licence = "MIT",
    )

    private fun tarBz2(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        TarArchiveOutputStream(BZip2CompressorOutputStream(out)).use { tar ->
            entries.forEach { (name, body) ->
                val bytes = body.toByteArray()
                tar.putArchiveEntry(TarArchiveEntry(name).apply { size = bytes.size.toLong() })
                tar.write(bytes)
                tar.closeArchiveEntry()
            }
        }
        return out.toByteArray()
    }

    private fun dl(bytes: ByteArray) = ModelDownloader.Download(ByteArrayInputStream(bytes), bytes.size.toLong())

    @Test fun downloadsIndividualFiles() {
        val dir = tmp.newFolder()
        val fetched = mutableListOf<String>()
        ModelDownloader { url -> fetched += url; dl(url.substringAfterLast('/').toByteArray()) }
            .install(spec, dir) {}
        assertEquals(spec.files.map { "https://files.example/$it" }, fetched)
        assertEquals("dec.onnx", dir.resolve("dec.onnx").readText())
        assertFalse(dir.resolve("dec.onnx.part").exists())
    }

    @Test fun fallsBackToArchiveAndKeepsOnlyNeededFiles() {
        val dir = tmp.newFolder()
        val archive = tarBz2(
            mapOf(
                "m/enc.onnx" to "E",
                "m/enc.fp32.onnx" to "big",
                "m/dec.onnx" to "D",
                "m/test_wavs/0.wav" to "wav",
                "m/tokens.txt" to "T",
            )
        )
        ModelDownloader { url ->
            if (url.startsWith("https://files.example")) throw IOException("blocked") else dl(archive)
        }.install(spec, dir) {}
        assertEquals(setOf("enc.onnx", "dec.onnx", "tokens.txt"), dir.list()!!.toSet())
        assertEquals("T", dir.resolve("tokens.txt").readText())
    }

    @Test fun archiveMissingAFileFails() {
        val dir = tmp.newFolder()
        val archive = tarBz2(mapOf("m/enc.onnx" to "E"))
        val result = runCatching {
            ModelDownloader { url ->
                if (url.endsWith(".bz2")) dl(archive) else throw IOException("blocked")
            }.install(spec, dir) {}
        }
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("lacks"))
    }

    private val withDir = spec.copy(id = "kokoro", files = listOf("model.onnx"), fileBaseUrl = null, dirs = listOf("espeak-ng-data"))

    @Test fun keepsWholeDirectoriesWithTheirLayout() {
        val dir = tmp.newFolder()
        val archive = tarBz2(
            mapOf(
                "k/model.onnx" to "M",
                "k/espeak-ng-data/hi_dict" to "H",
                "k/espeak-ng-data/lang/inc/hi" to "L",
                "k/other/skip.txt" to "x",
            )
        )
        ModelDownloader { dl(archive) }.install(withDir, dir) {}
        assertEquals("M", dir.resolve("model.onnx").readText())
        assertEquals("L", dir.resolve("espeak-ng-data/lang/inc/hi").readText())
        assertFalse(dir.resolve("other").exists())
    }

    @Test fun refusesArchiveEntriesThatEscapeTheFolder() {
        val dir = tmp.newFolder()
        val archive = tarBz2(mapOf("k/model.onnx" to "M", "k/espeak-ng-data/../../evil" to "x"))
        val result = runCatching { ModelDownloader { dl(archive) }.install(withDir, dir) {} }
        assertTrue(result.isFailure)
        assertFalse(dir.parentFile!!.resolve("evil").exists())
    }

    @Test fun failsWhenAKeptDirectoryIsMissing() {
        val dir = tmp.newFolder()
        val archive = tarBz2(mapOf("k/model.onnx" to "M"))
        val result = runCatching { ModelDownloader { dl(archive) }.install(withDir, dir) {} }
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("espeak-ng-data"))
    }

    private fun zip(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { z ->
            entries.forEach { (name, body) ->
                z.putNextEntry(java.util.zip.ZipEntry(name))
                z.write(body.toByteArray())
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test fun extractsAVoskZipKeepingItsDirectories() {
        val dir = tmp.newFolder()
        val vosk = ModelCatalog.voskEnIn
        val archive = zip(
            mapOf(
                "m-onnx-int8/README.md" to "skip",
                "m-onnx-int8/am/final.int8.onnx" to "AM",
                "m-onnx-int8/conf/model.conf" to "C",
                "m-onnx-int8/graph/phones/word_boundary.int" to "W",
                "m-onnx-int8/ivector/final.ie" to "I",
                "m-onnx-int8/test_wavs/en.wav" to "skip",
            )
        )
        ModelDownloader { dl(archive) }.install(vosk, dir) {}
        assertEquals("AM", dir.resolve("am/final.int8.onnx").readText())
        assertEquals("W", dir.resolve("graph/phones/word_boundary.int").readText())
        assertFalse(dir.resolve("README.md").exists())
        assertFalse(dir.resolve("test_wavs").exists())
    }
}
