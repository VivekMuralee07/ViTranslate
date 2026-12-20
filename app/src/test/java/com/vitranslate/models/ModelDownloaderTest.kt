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
}
