package com.nexora.freehand.runtime.install

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SafeZipExtractorTest {
    @Test
    fun extractsFilesInsideDestination() {
        val temp = Files.createTempDirectory("freehand-zip-test").toFile()
        try {
            val archive = File(temp, "safe.zip")
            writeZip(archive, "bin/proot" to "binary".toByteArray())
            val destination = File(temp, "out")

            SafeZipExtractor().extract(archive, destination)

            assertEquals("binary", File(destination, "bin/proot").readText())
        } finally {
            temp.deleteRecursively()
        }
    }

    @Test
    fun rejectsParentTraversalEntry() {
        val temp = Files.createTempDirectory("freehand-zip-test").toFile()
        try {
            val archive = File(temp, "unsafe.zip")
            writeZip(archive, "../escaped.txt" to "bad".toByteArray())

            try {
                SafeZipExtractor().extract(archive, File(temp, "out"))
                fail("Expected traversal archive to be rejected")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message.orEmpty().contains("traversal"))
            }
            assertTrue(!File(temp, "escaped.txt").exists())
        } finally {
            temp.deleteRecursively()
        }
    }

    @Test
    fun rejectsAbsoluteEntry() {
        val temp = Files.createTempDirectory("freehand-zip-test").toFile()
        try {
            val archive = File(temp, "unsafe.zip")
            writeZip(archive, "/tmp/escaped.txt" to "bad".toByteArray())

            try {
                SafeZipExtractor().extract(archive, File(temp, "out"))
                fail("Expected absolute archive path to be rejected")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message.orEmpty().contains("absolute"))
            }
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun writeZip(file: File, vararg entries: Pair<String, ByteArray>) {
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }
}
