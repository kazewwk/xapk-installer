package io.github.kazewwk.xapkinstaller.core.install

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import io.github.kazewwk.xapkinstaller.core.archive.ArchiveReader
import io.github.kazewwk.xapkinstaller.core.archive.LoadedPackage
import io.github.kazewwk.xapkinstaller.core.archive.ObbEntry
import io.github.kazewwk.xapkinstaller.core.archive.copyBytes
import java.io.File
import java.io.IOException
import java.io.InputStream

@Suppress("DEPRECATION")
class ObbCopier(private val context: Context) {
    fun copyInstalled(archive: LoadedPackage, checkActive: () -> Unit, progress: (Long) -> Unit) {
        val directory = File(Environment.getExternalStorageDirectory(), "Android/obb/${archive.header.packageName}")
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create OBB directory")
        copyEntries(archive, checkActive, progress) { entry, input, onBytes ->
            writeFile(directory, entry.filename, entry.entry.size, input, onBytes)
        }
    }

    fun copyDownloads(archive: LoadedPackage, checkActive: () -> Unit, progress: (Long) -> Unit): String {
        val subdirectory = "XAPK-OBB/${archive.header.packageName}"
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$subdirectory"
        if (Build.VERSION.SDK_INT >= 29) {
            copyEntries(archive, checkActive, progress) { entry, input, onBytes ->
                writeDownload(relativePath, entry.filename, entry.entry.size, input, onBytes)
            }
        } else {
            val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), subdirectory)
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create Download directory")
            copyEntries(archive, checkActive, progress) { entry, input, onBytes ->
                writeFile(directory, entry.filename, entry.entry.size, input, onBytes)
            }
        }
        return "$relativePath/"
    }

    private fun copyEntries(
        archive: LoadedPackage,
        checkActive: () -> Unit,
        progress: (Long) -> Unit,
        write: (ObbEntry, InputStream, (Long) -> Unit) -> Unit,
    ) {
        val entries = archive.expansions.associateBy { it.entry.path }
        var completed = 0L
        var lastProgress = 0L
        ArchiveReader.visit(archive.snapshot, archive.expansions.map { it.entry }) { entry, input ->
            checkActive()
            val path = entry.path
            val obb = entries.getValue(path)
            write(obb, input) { written ->
                checkActive()
                if (completed + written - lastProgress >= 256 * 1024) {
                    lastProgress = completed + written
                    progress(lastProgress)
                }
                if (written > obb.entry.size) throw IOException("OBB size changed: $path")
            }
            completed += obb.entry.size
            progress(completed)
        }
    }

    private fun writeFile(
        directory: File, name: String, expected: Long, input: InputStream, progress: (Long) -> Unit,
    ) {
        val temporary = File.createTempFile(".xapk-", ".obb", directory)
        try {
            val actual = temporary.outputStream().use { copyBytes(input, it, progress) }
            if (actual != expected) throw IOException("OBB size changed: $name")
            if (!temporary.renameTo(File(directory, name))) throw IOException("Cannot write $name")
        } finally {
            temporary.delete()
        }
    }

    @RequiresApi(29)
    private fun writeDownload(
        relativePath: String, name: String, expected: Long, input: InputStream, progress: (Long) -> Unit,
    ) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, "$relativePath/")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Cannot create Download item")
        var complete = false
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("Cannot open Download item")
            val actual = output.use { copyBytes(input, it, progress) }
            if (actual != expected) throw IOException("OBB size changed: $name")
            complete = resolver.update(uri, ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }, null, null) == 1
            if (!complete) throw IOException("Cannot publish Download item")
        } finally {
            if (!complete) runCatching { resolver.delete(uri, null, null) }
        }
    }
}
