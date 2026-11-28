package io.github.kazewwk.xapkinstaller.core.install

import io.github.kazewwk.xapkinstaller.core.archive.copyBytes
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

internal data class StagedApk(val name: String, val size: Long, val open: () -> InputStream)

internal fun knownTotalSize(sizes: Iterable<Long>): Long? {
    var total = 0L
    for (size in sizes) {
        if (size < 0 || size > Long.MAX_VALUE - total) return null
        total += size
    }
    return total
}

internal fun stageApks(
    files: List<StagedApk>,
    openWrite: (String, Long) -> OutputStream,
    fsync: (OutputStream) -> Unit,
    checkActive: () -> Unit,
    progress: (Long) -> Unit,
) {
    var staged = 0L
    var lastProgress = 0L
    for (file in files) {
        checkActive()
        file.open().use { input ->
            openWrite(file.name, file.size).use { output ->
                val written = copyBytes(input, output) { count ->
                    checkActive()
                    if (staged + count - lastProgress >= 256 * 1024) {
                        lastProgress = staged + count
                        progress(lastProgress)
                    }
                }
                if (file.size >= 0 && written != file.size) throw IOException("APK length changed: ${file.name}")
                fsync(output)
                staged += written
            }
        }
        lastProgress = staged
        progress(staged)
    }
}
