package io.github.kazewwk.xapkinstaller.core.archive

import java.io.File
import java.io.InputStream

internal object PackageInput {
    fun cache(
        directory: File,
        expectedSize: Long?,
        open: () -> InputStream,
        progress: (Long) -> Unit,
        availableBytes: Long = directory.usableSpace,
    ): File {
        checkCacheSpace(expectedSize, availableBytes)
        // PackageManager expects an .apk suffix when this snapshot is a single APK.
        val snapshot = File(directory, "source.apk")
        var complete = false
        try {
            open().use { source ->
                snapshot.outputStream().use { output ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    var written = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        checkCacheSpace(written + count, availableBytes)
                        output.write(buffer, 0, count)
                        written += count
                        progress(written)
                    }
                }
            }
            complete = true
            return snapshot
        } finally {
            if (!complete) snapshot.delete()
        }
    }
}

internal fun checkCacheSpace(size: Long?, available: Long) {
    if (available <= 0 || (size != null && size > available)) {
        throw ArchiveException(ReadProblem.CACHE_SPACE, "Insufficient private cache space")
    }
}
