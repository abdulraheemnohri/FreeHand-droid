package com.nexora.freehand.runtime

import android.content.Context
import java.io.File

data class ProotRuntimePaths(
    val executable: File,
    val loader: File
) {
    val isAvailable: Boolean
        get() = executable.isFile && executable.canExecute() && loader.isFile && loader.canRead()

    companion object {
        fun from(context: Context): ProotRuntimePaths {
            val nativeDirectory = File(context.applicationInfo.nativeLibraryDir)
            return ProotRuntimePaths(
                executable = File(nativeDirectory, "libproot.so"),
                loader = File(nativeDirectory, "libproot-loader.so")
            )
        }
    }
}
