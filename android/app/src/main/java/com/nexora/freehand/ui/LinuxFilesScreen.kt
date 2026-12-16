package com.nexora.freehand.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files

private data class LinuxFileEntry(val file: File, val directory: Boolean, val bytes: Long)

private const val MAX_TRANSFER_BYTES = 512L * 1024L * 1024L

@Composable
fun LinuxFilesScreen(padding: PaddingValues) {
    val context = LocalContext.current
    val rootfs = remember(context) { File(context.filesDir, "linux/debian-arm64").canonicalFile }
    var current by remember(rootfs) { mutableStateOf(rootfs) }
    var entries by remember { mutableStateOf<List<LinuxFileEntry>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableStateOf(0) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var selectedForRename by remember { mutableStateOf<File?>(null) }
    var preview by remember { mutableStateOf<Pair<String, String>?>(null) }
    var selectedForExport by remember { mutableStateOf<File?>(null) }
    var transferStatus by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    requireSafeLinuxPath(rootfs, current)
                    val displayName = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: "imported-file"
                    require(displayName.isNotBlank() && displayName != "." && displayName != ".." && !displayName.contains("/") && !displayName.contains(92.toChar())) { "Unsafe document name." }
                    val target = File(current, displayName)
                    require(!target.exists()) { "A file with this name already exists." }
                    val staging = File(current, ".freehand-import-${System.nanoTime()}.part")
                    try {
                        val input = requireNotNull(context.contentResolver.openInputStream(uri)) { "Could not open selected document." }
                        input.use { source ->
                            staging.outputStream().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                var total = 0L
                                while (true) {
                                    val count = source.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    require(total <= MAX_TRANSFER_BYTES) { "Import exceeds 512 MiB limit." }
                                    output.write(buffer, 0, count)
                                }
                            }
                        }
                        require(!target.exists() && staging.renameTo(target)) { "Could not activate imported file." }
                    } finally {
                        staging.delete()
                    }
                    target.name
                }
            }
            result.onSuccess { transferStatus = "Imported $it"; refreshKey++ }
                .onFailure { transferStatus = it.message ?: "Import failed." }
        }
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val source = selectedForExport
        if (uri != null && source != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    requireSafeLinuxPath(rootfs, source)
                    require(source.isFile && source.length() <= MAX_TRANSFER_BYTES) { "Only files up to 512 MiB can be exported." }
                    val output = requireNotNull(context.contentResolver.openOutputStream(uri, "w")) { "Could not create destination document." }
                    source.inputStream().use { input -> output.use { target -> input.copyTo(target, 64 * 1024) } }
                    source.name
                }
            }
            result.onSuccess { transferStatus = "Exported $it" }
                .onFailure { transferStatus = it.message ?: "Export failed." }
        }
        selectedForExport = null
    }

    suspend fun refresh() {
        loading = true
        val result = withContext(Dispatchers.IO) {
            runCatching {
                requireSafeLinuxPath(rootfs, current)
                current.listFiles().orEmpty()
                    .filterNot { Files.isSymbolicLink(it.toPath()) }
                    .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
                    .map { LinuxFileEntry(it, it.isDirectory, if (it.isFile) it.length() else 0L) }
            }
        }
        result.onSuccess { entries = it; error = null }
            .onFailure { error = it.message ?: "Could not read this directory."; entries = emptyList() }
        loading = false
    }

    LaunchedEffect(current, refreshKey) { refresh() }

    Column(
        modifier = Modifier.fillMaxSize().padding(padding).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Linux Files", style = MaterialTheme.typography.headlineSmall)
        Text("Debian private filesystem · read/write", style = MaterialTheme.typography.bodySmall)
        if (!rootfs.isDirectory) {
            Text("Debian is not installed yet. Install Debian from Settings before browsing Linux files.", color = MaterialTheme.colorScheme.error)
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(current.relativeTo(rootfs).path.let { if (it.isBlank()) "/" else "/$it" })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { importPicker.launch(arrayOf("*/*")) }, enabled = rootfs.isDirectory) { Text("Import from Android") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { current.parentFile?.let { if (it == rootfs || it.toPath().startsWith(rootfs.toPath())) current = it } },
                        enabled = current != rootfs
                    ) { Text("Up") }
                    OutlinedButton(onClick = { dialog = "folder"; name = "" }) { Text("New folder") }
                    Button(onClick = { refreshKey++ }) { Text("Refresh") }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        transferStatus?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        if (loading) Text("Loading directory…")
        if (entries.isEmpty() && !loading && error == null) Text("This directory is empty.")
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(entries, key = { it.file.absolutePath }) { entry ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            if (entry.directory) current = entry.file
                            else {
                                preview = runCatching {
                                    requireSafeLinuxPath(rootfs, entry.file)
                                    require(entry.bytes <= 256 * 1024L) { "Preview limited to files up to 256 KiB." }
                                    entry.file.name to entry.file.readText(Charsets.UTF_8)
                                }.getOrElse { entry.file.name to (it.message ?: "Cannot preview file.") }
                            }
                        }.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text((if (entry.directory) "📁 " else "📄 ") + entry.file.name)
                            Text(if (entry.directory) "Directory" else "${entry.bytes} bytes", style = MaterialTheme.typography.bodySmall)
                        }
                        if (!entry.directory) TextButton(onClick = { selectedForExport = entry.file; exportPicker.launch(entry.file.name) }) { Text("Export") }
                        if (!entry.directory) TextButton(onClick = {
                            selectedForExport = entry.file
                            exportPicker.launch(entry.file.name)
                        }) { Text("Export") }
                        TextButton(onClick = { name = entry.file.name; selectedForRename = entry.file; dialog = "rename" }) { Text("Rename") }
                        TextButton(onClick = {
                            runCatching {
                                requireSafeLinuxPath(rootfs, entry.file)
                                require(entry.file != rootfs) { "Cannot delete the Debian root." }
                                deleteLinuxEntry(rootfs, entry.file)
                            }.onFailure { error = it.message ?: "Delete failed." }
                            entries = entries.filterNot { it.file == entry.file }
                            refreshKey++
                        }) { Text("Delete") }
                    }
                }
            }
        }
        Text(
            "Import and export use Android's system document picker (SAF); no broad storage permission is requested. Symlinks are not followed.",
            style = MaterialTheme.typography.bodySmall
        )
    }

    if (dialog != null) {
        val mode = dialog!!
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(if (mode == "folder") "Create folder" else "Rename entry") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = {
                TextButton(onClick = {
                    val requested = name.trim()
                    runCatching {
                        require(requested.isNotBlank() && requested !in setOf(".", "..") && '/' !in requested && '\\' !in requested) {
                            "Enter a simple file or folder name."
                        }
                        requireSafeLinuxPath(rootfs, current)
                        if (mode == "folder") {
                            require(File(current, requested).mkdir()) { "Folder could not be created (it may already exist)." }
                        } else {
                            val source = requireNotNull(selectedForRename)
                            requireSafeLinuxPath(rootfs, source)
                            val target = File(current, requested)
                            require(source.exists() && !target.exists()) { "Source missing or destination already exists." }
                            require(source.renameTo(target)) { "Rename failed." }
                        }
                    }.onFailure { error = it.message ?: "Operation failed." }
                    dialog = null
                    selectedForRename = null
                    refreshKey++
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { dialog = null; selectedForRename = null }) { Text("Cancel") } }
        )
    }

    preview?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(title) },
            text = { Text(body, style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton(onClick = { preview = null }) { Text("Close") } }
        )
    }
}

private fun requireSafeLinuxPath(root: File, target: File) {
    val canonicalRoot = root.canonicalFile.toPath()
    val canonicalTarget = target.canonicalFile.toPath()
    require(canonicalTarget.startsWith(canonicalRoot)) { "Path escapes the Debian root." }
    var cursor: File? = target.absoluteFile
    while (cursor != null && cursor.toPath().startsWith(root.absoluteFile.toPath())) {
        require(!Files.isSymbolicLink(cursor.toPath())) { "Symbolic links are not followed by this file manager." }
        cursor = cursor.parentFile
    }
}

private fun deleteLinuxEntry(root: File, target: File) {
    requireSafeLinuxPath(root, target)
    if (target.isDirectory) {
        target.listFiles().orEmpty().forEach { child ->
            requireSafeLinuxPath(root, child)
            deleteLinuxEntry(root, child)
        }
    }
    require(target.delete()) { "Could not delete ${target.name}." }
}
