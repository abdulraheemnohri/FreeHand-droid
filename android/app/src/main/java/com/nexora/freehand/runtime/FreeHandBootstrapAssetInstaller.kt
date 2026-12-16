package com.nexora.freehand.runtime

import android.content.res.AssetManager
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

class FreeHandBootstrapAssetInstaller {
    fun install(assets: AssetManager, rootfs: File): File =
        assets.open(ASSET_NAME).use { input -> install(input, rootfs) }

    /** Copies the APK-packaged script into Debian without following guest-controlled symlinks. */
    fun install(input: InputStream, rootfs: File): File {
        require(
            !Files.isSymbolicLink(rootfs.toPath()) &&
                Files.isDirectory(rootfs.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                Files.isRegularFile(rootfs.toPath().resolve("etc/debian_version"), LinkOption.NOFOLLOW_LINKS)
        ) { "A Debian rootfs is required before installing the bootstrap script" }
        val root = rootfs.canonicalFile.toPath()
        val tmpDirectory = root.resolve("tmp")
        Files.createDirectories(tmpDirectory)
        require(!Files.isSymbolicLink(tmpDirectory) &&
            Files.isDirectory(tmpDirectory, LinkOption.NOFOLLOW_LINKS)
        ) { "Debian /tmp must be a real directory" }

        val destination = tmpDirectory.resolve(ASSET_GUEST_NAME)
        val temporary = tmpDirectory.resolve(".$ASSET_GUEST_NAME.part")
        try {
            Files.deleteIfExists(temporary)
            FileOutputStream(temporary.toFile()).use { output ->
                val buffer = ByteArray(BUFFER_SIZE)
                var copied = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    copied += count
                    require(copied <= MAX_SCRIPT_BYTES) { "FreeHand bootstrap script exceeds size limit" }
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
            temporary.toFile().setReadable(true, true)
            temporary.toFile().setWritable(true, true)
            try {
                Files.move(
                    temporary,
                    destination,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING)
            }
            return destination.toFile()
        } catch (failure: Throwable) {
            Files.deleteIfExists(temporary)
            throw failure
        }
    }

    private companion object {
        const val ASSET_NAME = "bootstrap-freehand.sh"
        const val ASSET_GUEST_NAME = "freehand-bootstrap.sh"
        const val BUFFER_SIZE = 8 * 1024
        const val MAX_SCRIPT_BYTES = 256 * 1024L
    }
}
