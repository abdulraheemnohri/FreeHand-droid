package com.nexora.freehand.runtime.install

import java.net.URL

/**
 * Debian Bookworm ARM64 rootfs published in this repository.
 * The archive is fetched from the immutable main-branch asset path and verified before extraction.
 */
object DebianRootfsArtifact {
    const val ID = "debian-bookworm-arm64-2026-12-16"
    const val SHA256 = "78a53dda30c4412b8a6d6907cde95cf9008cb04325ce1b5ba346a31c8b2aa8bc"
    const val MAX_ARCHIVE_BYTES = 512L * 1024L * 1024L
    const val DOWNLOAD_URL = "https://raw.githubusercontent.com/abdulraheemnohri/FreeHand-droid/main/runtime-assets/debian-bookworm-arm64-rootfs.tar.gz"

    fun verifiedDownload(): VerifiedArtifact = VerifiedArtifact(
        id = ID,
        url = URL(DOWNLOAD_URL),
        sha256 = SHA256,
        allowedHosts = setOf("raw.githubusercontent.com"),
        maxBytes = MAX_ARCHIVE_BYTES
    )
}
