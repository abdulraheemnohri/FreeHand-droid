package com.nexora.freehand.runtime.install

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

class SafeZipExtractor {
    fun extract(
        archive: File,
        destination: File,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        maxExpandedBytes: Long = DEFAULT_MAX_EXPANDED_BYTES
    ): File {
        require(archive.isFile) { "Archive does not exist" }
        require(maxEntries > 0 && maxExpandedBytes > 0) { "Extraction limits must be positive" }
        check(!destination.exists() || destination.isDirectory && destination.list().isNullOrEmpty()) {
            "Extraction destination must be new or empty"
        }
        check(destination.isDirectory || destination.mkdirs()) {
            "Cannot create extraction destination"
        }

        val root = destination.canonicalFile
        var entries = 0
        var expandedBytes = 0L

        ZipInputStream(FileInputStream(archive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries += 1
                require(entries <= maxEntries) { "Archive contains too many entries" }

                val relative = validateEntryName(entry.name)
                val output = File(root, relative).canonicalFile
                require(output.toPath().startsWith(root.toPath())) {
                    "Archive entry escapes extraction destination"
                }

                if (entry.isDirectory) {
                    check(output.isDirectory || output.mkdirs()) {
                        "Cannot create archive directory"
                    }
                } else {
                    check(output.parentFile?.isDirectory == true || output.parentFile?.mkdirs() == true) {
                        "Cannot create archive parent directory"
                    }
                    FileOutputStream(output).use { stream ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            expandedBytes += count
                            require(expandedBytes <= maxExpandedBytes) {
                                "Expanded archive exceeds configured size limit"
                            }
                            stream.write(buffer, 0, count)
                        }
                        stream.fd.sync()
                    }
                }
                zip.closeEntry()
            }
        }
        return root
    }

    private fun validateEntryName(name: String): String {
        require(name.isNotBlank()) { "Archive contains an empty entry name" }
        require(!name.startsWith("/") && !name.startsWith("\\")) {
            "Archive contains an absolute path"
        }
        require(!name.contains('\\') && name.none { it.code == 0 }) {
            "Archive contains an invalid path"
        }
        require(!Regex("^[A-Za-z]:").containsMatchIn(name)) {
            "Archive contains a drive-qualified path"
        }
        val segments = name.split('/')
        require(segments.none { it == ".." || it == "." }) {
            "Archive contains a traversal path"
        }
        return segments.filter(String::isNotEmpty).joinToString("/")
    }

    private companion object {
        const val DEFAULT_MAX_ENTRIES = 100_000
        const val DEFAULT_MAX_EXPANDED_BYTES = 8L * 1024 * 1024 * 1024
    }
}
