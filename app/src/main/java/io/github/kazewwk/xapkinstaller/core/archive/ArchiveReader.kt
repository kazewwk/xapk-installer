package io.github.kazewwk.xapkinstaller.core.archive

import io.github.kazewwk.xapkinstaller.core.manifest.XapkManifest
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream

enum class PackageFormat { XAPK, APKS, APKM, ZIP, APK }

data class ArchiveEntry(val path: String, val size: Long) {
    val filename: String get() = path.substringAfterLast('/')
}

data class ArchiveIndex(
    val format: PackageFormat,
    val entries: List<ArchiveEntry>,
    val base: ArchiveEntry,
    val manifest: XapkManifest? = null,
    val icon: ByteArray? = null,
) {
    val apks: List<ArchiveEntry>
        get() = if (format == PackageFormat.APK) listOf(base) else entries.filter { it.isApk() }
}

enum class ReadProblem { ENCRYPTED_APKM, INVALID_ARCHIVE, MISSING_BASE, PERMISSION, CACHE_SPACE }

class ArchiveException(val problem: ReadProblem, message: String) : IOException(message)

object ArchiveReader {
    private const val MANIFEST_LIMIT = 1024 * 1024
    private const val ICON_LIMIT = 4 * 1024 * 1024
    private const val APK_MIME = "application/vnd.android.package-archive"

    fun inspect(
        open: () -> InputStream,
        baseFile: File,
        filename: String,
        mime: String?,
        totalBytes: Long?,
        progress: (Long) -> Unit = {},
    ): ArchiveIndex {
        val hint = PackageFormat.entries.firstOrNull {
            it.name.equals(filename.substringAfterLast('.', ""), ignoreCase = true)
        } ?: when (mime) {
            APK_MIME -> PackageFormat.APK
            "application/vnd.apkm" -> PackageFormat.APKM
            "application/xapk-package-archive" -> PackageFormat.XAPK
            else -> null
        }

        val entries = linkedMapOf<String, ArchiveEntry>()
        var manifest: XapkManifest? = null
        var icon: ByteArray? = null
        var stagedBase: String? = null
        var apkFormat = false
        var bytesRead = 0L

        open().buffered().use { source ->
            source.mark(4)
            val magic = source.readNBytesCompat(4)
            source.reset()
            if (!isZip(magic)) {
                val problem = if (hint == PackageFormat.APKM) {
                    ReadProblem.ENCRYPTED_APKM
                } else {
                    ReadProblem.INVALID_ARCHIVE
                }
                throw ArchiveException(problem, "Missing ZIP signature")
            }
            if (hint == PackageFormat.APK) {
                val size = baseFile.outputStream().use { copyBytes(source, it, progress) }
                return singleApk(filename, size)
            }

            val counted = CountingInput(source) {
                bytesRead = it
                progress(it)
            }
            ZipInputStream(counted).use { zip ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) {
                        drain(zip, buffer)
                        continue
                    }
                    val path = safeArchivePath(entry.name)
                        ?: throw ArchiveException(ReadProblem.INVALID_ARCHIVE, "Invalid entry: ${entry.name}")
                    if (path in entries) {
                        throw ArchiveException(ReadProblem.INVALID_ARCHIVE, "Repeated entry: $path")
                    }
                    val stub = ArchiveEntry(path, entry.size)
                    entries[path] = stub
                    when {
                        path.equals("manifest.json", true) ->
                            manifest = readOptional(zip, MANIFEST_LIMIT, buffer)?.let {
                                XapkManifest.parse(it.toString(Charsets.UTF_8))
                            }
                        path.equals("icon.png", true) -> icon = readOptional(zip, ICON_LIMIT, buffer)
                        path == "AndroidManifest.xml" -> {
                            apkFormat = true
                            break
                        }
                        stub.isApk() && findBase(entries.values, manifest)?.path == path -> {
                            baseFile.outputStream().use { copyBytes(zip, it) }
                            stagedBase = path
                        }
                        else -> drain(zip, buffer)
                    }
                    zip.closeEntry()
                    entries[path] = ArchiveEntry(path, entry.size)
                }
            }
        }

        if (apkFormat) {
            val size = open().use { source ->
                baseFile.outputStream().use { copyBytes(source, it, progress) }
            }
            return singleApk(filename, size)
        }

        val base = findBase(entries.values, manifest)
            ?: throw ArchiveException(ReadProblem.MISSING_BASE, "No unambiguous base APK found")
        if (stagedBase != base.path) {
            visit(open, setOf(base.path)) { _, _, stream ->
                baseFile.outputStream().use { copyBytes(stream, it, progress) }
            }
        }
        progress(totalBytes ?: bytesRead)
        val format = hint ?: when {
            "manifest.json" in entries -> PackageFormat.XAPK
            "info.json" in entries -> PackageFormat.APKM
            "toc.pb" in entries || entries.keys.any { it.startsWith("meta.sai_v") } -> PackageFormat.APKS
            else -> PackageFormat.ZIP
        }
        return ArchiveIndex(format, entries.values.toList(), base, manifest, icon)
    }

    fun findBase(entries: Collection<ArchiveEntry>, manifest: XapkManifest?): ArchiveEntry? {
        val apks = entries.filter { it.isApk() }
        val explicit = manifest?.splits?.firstOrNull { it.id.equals("base", true) }
        val declaredPath = explicit?.let { safeArchivePath(it.file) }
        return apks.firstOrNull { it.path == declaredPath }
            ?: apks.filter { it.filename.equals("base.apk", true) }.minByOrNull { it.path.length }
            ?: manifest?.packageName?.let { pkg ->
                apks.firstOrNull { it.filename.equals("$pkg.apk", true) }
            }
            ?: apks.singleOrNull { it.path.equals("splits/base-master.apk", true) }
            ?: apks.singleOrNull {
                !it.filename.startsWith("split", true) && !it.filename.contains("config.", true)
            }
    }

    /** Streams only the requested entries to their consumers; each stream is scoped to its entry. */
    fun visit(
        open: () -> InputStream,
        paths: Set<String>,
        checkActive: () -> Unit = {},
        consume: (String, Long, InputStream) -> Unit,
    ) {
        val remaining = paths.toMutableSet()
        ZipInputStream(open().buffered()).use { zip ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (remaining.isNotEmpty()) {
                checkActive()
                val entry = zip.nextEntry ?: break
                val path = safeArchivePath(entry.name)
                if (!entry.isDirectory && path != null && remaining.remove(path)) {
                    consume(path, entry.size, zip)
                }
                drain(zip, buffer, checkActive)
                zip.closeEntry()
            }
        }
        if (remaining.isNotEmpty()) {
            throw ArchiveException(ReadProblem.INVALID_ARCHIVE, "Missing entries: ${remaining.joinToString()}")
        }
    }

    private fun isZip(magic: ByteArray): Boolean = magic.size == 4 &&
        magic[0] == 0x50.toByte() && magic[1] == 0x4b.toByte() &&
        ((magic[2] == 3.toByte() && magic[3] == 4.toByte()) ||
            (magic[2] == 5.toByte() && magic[3] == 6.toByte()))

    private fun singleApk(filename: String, size: Long): ArchiveIndex {
        val base = ArchiveEntry(filename.substringAfterLast('/'), size)
        return ArchiveIndex(PackageFormat.APK, listOf(base), base)
    }

    private fun readOptional(input: InputStream, limit: Int, buffer: ByteArray): ByteArray? {
        val output = java.io.ByteArrayOutputStream()
        var oversized = false
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > limit) oversized = true
            if (!oversized) output.write(buffer, 0, count)
        }
        return if (oversized) null else output.toByteArray()
    }
}

private fun ArchiveEntry.isApk() = filename.endsWith(".apk", ignoreCase = true)

internal fun safeArchivePath(name: String): String? {
    val path = name.replace('\\', '/').removePrefix("./").trimEnd('/')
    if (path.any { it.isISOControl() } || path.split('/').any { it.isEmpty() || it == "." || it == ".." }) {
        return null
    }
    return path
}

private const val BUFFER_SIZE = 64 * 1024

internal fun copyBytes(
    input: InputStream,
    output: OutputStream,
    progress: (Long) -> Unit = {},
): Long {
    val buffer = ByteArray(BUFFER_SIZE)
    var total = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        output.write(buffer, 0, count)
        total += count
        progress(total)
    }
    return total
}

private fun drain(input: InputStream, buffer: ByteArray, checkActive: () -> Unit = {}) {
    while (input.read(buffer) >= 0) checkActive()
}

private fun InputStream.readNBytesCompat(length: Int): ByteArray {
    val bytes = ByteArray(length)
    var offset = 0
    while (offset < length) {
        val count = read(bytes, offset, length - offset)
        if (count < 0) break
        offset += count
    }
    return bytes.copyOf(offset)
}

private class CountingInput(input: InputStream, val progress: (Long) -> Unit) : FilterInputStream(input) {
    private var total = 0L

    override fun read(): Int = super.read().also { if (it >= 0) count(1) }

    override fun read(b: ByteArray, off: Int, len: Int): Int =
        super.read(b, off, len).also { if (it > 0) count(it) }

    private fun count(bytes: Int) {
        total += bytes
        progress(total)
    }
}
