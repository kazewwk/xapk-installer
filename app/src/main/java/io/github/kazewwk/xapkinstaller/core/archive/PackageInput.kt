package io.github.kazewwk.xapkinstaller.core.archive

import java.io.File
import java.io.IOException
import java.io.InputStream

class PackageInput(
    private val openSource: () -> InputStream,
    private val directory: File,
    private val size: Long?,
) {
    private var cached: File? = null

    /** Probe repeatability before consuming bytes so a one-shot grant can still be staged. */
    fun openForInspection(progress: (Long) -> Unit): InputStream {
        val first = openSource()
        try {
            if (tryOpen() == null) {
                first.use { stage(it, progress) }
                return open()
            }
            return first
        } catch (failure: Exception) {
            first.close()
            throw failure
        }
    }

    fun open(progress: (Long) -> Unit = {}): InputStream {
        cached?.let { return it.inputStream() }
        return try {
            openSource()
        } catch (failure: IOException) {
            val retry = tryOpen(close = false) ?: throw failure
            retry.use { stage(it, progress) }
            requireNotNull(cached).inputStream()
        }
    }

    private fun tryOpen(close: Boolean = true): InputStream? = try {
        openSource().also { if (close) it.close() }
    } catch (_: IOException) {
        null
    }

    private fun stage(input: InputStream, progress: (Long) -> Unit) {
        val available = directory.usableSpace
        if (available <= 0 || (size != null && size > available)) {
            throw ArchiveException(ReadProblem.CACHE_SPACE, "Insufficient space to cache the input")
        }
        val file = File(directory, "source")
        try {
            file.outputStream().use { output ->
                copyBytes(input, output) { written ->
                    if (written > available) {
                        throw ArchiveException(ReadProblem.CACHE_SPACE, "Insufficient space to cache the input")
                    }
                    progress(written)
                }
            }
            cached = file
        } finally {
            if (cached == null) file.delete()
        }
    }
}
