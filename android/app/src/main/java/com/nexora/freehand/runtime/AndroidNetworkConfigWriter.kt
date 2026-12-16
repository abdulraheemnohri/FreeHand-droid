package com.nexora.freehand.runtime

import android.content.Context
import android.net.ConnectivityManager
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

/** Writes Android's current DNS configuration into Debian's app-private /etc files. */
class AndroidNetworkConfigWriter(context: Context) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    /** Returns true when at least one active-network DNS server was configured. */
    fun configure(rootfs: File, requireDns: Boolean = false): Boolean {
        require(!Files.isSymbolicLink(rootfs.toPath()) && rootfs.isDirectory) {
            "A valid Debian rootfs is required before configuring its network."
        }
        val etc = File(rootfs, "etc")
        require(!Files.isSymbolicLink(etc.toPath()) && etc.isDirectory) {
            "Debian /etc must be a real directory."
        }

        val network = connectivityManager.activeNetwork
        val dnsServers = network
            ?.let(connectivityManager::getLinkProperties)
            ?.dnsServers
            .orEmpty()
            .mapNotNull { it.hostAddress?.substringBefore('%')?.takeIf(String::isNotBlank) }
            .distinct()

        if (requireDns) {
            check(dnsServers.isNotEmpty()) {
                "No active network DNS servers are available. Connect to Wi-Fi or mobile data and retry."
            }
        }

        val resolv = buildString {
            dnsServers.forEach { address -> append("nameserver ").append(address).append('\n') }
            append("options timeout:2 attempts:2\n")
        }
        atomicWrite(File(etc, "resolv.conf"), resolv)
        atomicWrite(
            File(etc, "hosts"),
            "127.0.0.1 localhost\n::1 localhost ip6-localhost ip6-loopback\n"
        )
        atomicWrite(File(etc, "hostname"), "freehand-droid\n")
        return dnsServers.isNotEmpty()
    }

    private fun atomicWrite(destination: File, content: String) {
        val target = destination.toPath()
        require(!Files.isSymbolicLink(target)) {
            "Refusing to overwrite a symlink in Debian /etc: ${destination.name}"
        }
        require(
            !Files.exists(target, LinkOption.NOFOLLOW_LINKS) ||
                Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)
        ) { "Debian /etc/${destination.name} is not a regular file." }

        val temporary = File(destination.parentFile, ".${destination.name}.tmp").toPath()
        Files.deleteIfExists(temporary)
        try {
            FileOutputStream(temporary.toFile()).use { output ->
                output.write(content.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            try {
                Files.move(
                    temporary,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (failure: Throwable) {
            Files.deleteIfExists(temporary)
            throw failure
        }
    }
}