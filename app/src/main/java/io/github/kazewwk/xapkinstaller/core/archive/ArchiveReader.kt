package io.github.kazewwk.xapkinstaller.core.archive

import io.github.kazewwk.xapkinstaller.core.manifest.XapkManifest
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.zip.ZipException
import java.util.zip.ZipFile

enum class PackageFormat { XAPK, APKS, APKM, ZIP, APK }

data class ArchiveEntry(val path: String, val size: Long, internal val zipName: String = path) {
    val filename: String get() = path.substringAfterLast('/')
}

data class ArchiveIndex(
    val format: PackageFormat,
    val entries: List<ArchiveEntry>,
    val base: ArchiveEntry,
    val apks: List<ArchiveEntry>,
    val apkManifests: Map<String, ApkManifest>,
    val manifest: XapkManifest? = null,
    val icon: ByteArray? = null,
)

enum class ReadProblem { ENCRYPTED_APKM, INVALID_ARCHIVE, MISSING_BASE, PERMISSION, CACHE_SPACE, BUNDLETOOL_SET }

class ArchiveException(val problem: ReadProblem, message: String) : IOException(message)

object ArchiveReader {
    private const val MANIFEST_LIMIT = 1024 * 1024
    private const val ICON_LIMIT = 4 * 1024 * 1024

    fun inspect(
        snapshot: File,
        baseFile: File,
        filename: String,
        mime: String?,
        checkActive: () -> Unit = {},
    ): ArchiveIndex {
        val apkmHint = filename.endsWith(".apkm", true) || mime == "application/vnd.apkm"
        try {
            return ZipFile(snapshot).use { zip ->
                if (zip.getEntry("AndroidManifest.xml") != null) {
                    val entry = ArchiveEntry(filename.ifBlank { "base.apk" }, snapshot.length())
                    val manifest = ApkManifest.read(zip) ?: invalid("Cannot read AndroidManifest.xml")
                    if (manifest.splitName != null) missingBase()
                    return@use ArchiveIndex(
                        PackageFormat.APK, listOf(entry), entry, listOf(entry), mapOf(entry.path to manifest),
                    )
                }
                val entries = index(zip)
                if (entries.any { it.filename.equals("toc.pb", ignoreCase = true) }) {
                    throw ArchiveException(ReadProblem.BUNDLETOOL_SET, "Bundletool APK sets are not supported")
                }
                val byName = entries.associateBy { it.path.lowercase() }
                val apkm = apkmHint || "info.json" in byName
                if (apkm && hasEncryptedZipHeader(snapshot)) encryptedApkm()
                val manifest = byName["manifest.json"]?.let { readOptional(zip, it, MANIFEST_LIMIT) }
                    ?.let { XapkManifest.parse(it.toString(Charsets.UTF_8)) }
                val format = when {
                    manifest != null || filename.endsWith(".xapk", true) || mime == "application/xapk-package-archive" ->
                        PackageFormat.XAPK
                    "meta.sai_v1.json" in byName || "meta.sai_v2.json" in byName -> PackageFormat.APKS
                    apkm -> PackageFormat.APKM
                    else -> PackageFormat.ZIP
                }
                val apks = entries.filter { it.filename.endsWith(".apk", true) }
                if (apks.isEmpty()) invalid("Archive contains no APKs")
                val (base, manifests) = inspectApks(zip, apks, baseFile, checkActive)
                val icon = byName["icon.png"]?.let { readOptional(zip, it, ICON_LIMIT) }
                ArchiveIndex(format, entries, base, apks, manifests, manifest, icon)
            }
        } catch (failure: ZipException) {
            if (apkmHint && (failure.message.orEmpty().contains("encrypt", true) || hasEncryptedZipHeader(snapshot))) {
                encryptedApkm()
            }
            invalid(failure.message ?: "Invalid ZIP")
        }
    }

    private fun index(zip: ZipFile): List<ArchiveEntry> {
        val entries = linkedMapOf<String, ArchiveEntry>()
        for (item in zip.entries()) {
            if (item.isDirectory) continue
            val path = safeArchivePath(item.name) ?: invalid("Invalid archive entry: ${item.name}")
            if (entries.put(path, ArchiveEntry(path, item.size, item.name)) != null) {
                invalid("Duplicate archive entry: $path")
            }
        }
        return entries.values.toList()
    }

    private fun inspectApks(
        zip: ZipFile,
        apks: List<ArchiveEntry>,
        baseFile: File,
        checkActive: () -> Unit,
    ): Pair<ArchiveEntry, Map<String, ApkManifest>> {
        val directory = requireNotNull(baseFile.parentFile)
        val scratch = File.createTempFile("inspect-", ".apk", directory)
        val manifests = linkedMapOf<String, ApkManifest>()
        var base: ArchiveEntry? = null
        try {
            for (entry in apks) {
                checkActive()
                checkCacheSpace(entry.size, directory.usableSpace)
                zip.open(entry).use { input ->
                    scratch.outputStream().use { output -> copyBytes(input, output) { checkActive() } }
                }
                val manifest = ApkManifest.read(scratch) ?: invalid("Cannot read APK manifest: ${entry.path}")
                manifests[entry.path] = manifest
                if (manifest.splitName == null) {
                    if (base != null) invalid("Archive contains more than one base APK")
                    if (!scratch.renameTo(baseFile)) throw IOException("Cannot stage the base APK")
                    base = entry
                }
            }
            val root = base ?: missingBase()
            val identity = manifests.getValue(root.path)
            val names = mutableSetOf<String>()
            for (apk in manifests.values) {
                if (apk.packageName != identity.packageName || apk.versionCode != identity.versionCode) {
                    invalid("APK package or version does not match the base APK")
                }
                val name = apk.splitName ?: continue
                if (!names.add(name)) invalid("Duplicate APK split: $name")
            }
            if (manifests.values.any { it.configForSplit != null && it.configForSplit !in names }) {
                invalid("APK configuration refers to a missing split")
            }
            return root to manifests
        } finally {
            scratch.delete()
        }
    }

    fun visit(snapshot: File, entries: List<ArchiveEntry>, consume: (ArchiveEntry, InputStream) -> Unit) {
        ZipFile(snapshot).use { zip ->
            for (entry in entries) zip.open(entry).use { consume(entry, it) }
        }
    }

    private fun readOptional(zip: ZipFile, entry: ArchiveEntry, limit: Int): ByteArray? {
        if (entry.size !in 0..limit.toLong()) return null
        return zip.open(entry).use { input ->
            ByteArray(entry.size.toInt()).also { DataInputStream(input).readFully(it) }
        }
    }

    private fun hasEncryptedZipHeader(snapshot: File): Boolean = runCatching {
        RandomAccessFile(snapshot, "r").use { file ->
            if (file.length() < 30 || file.readInt() != 0x504b0304) return false
            file.seek(6)
            file.readUnsignedByte() and 1 != 0
        }
    }.getOrDefault(false)

    private fun invalid(message: String): Nothing = throw ArchiveException(ReadProblem.INVALID_ARCHIVE, message)
    private fun missingBase(): Nothing = throw ArchiveException(ReadProblem.MISSING_BASE, "Archive contains no base APK")
    private fun encryptedApkm(): Nothing = throw ArchiveException(ReadProblem.ENCRYPTED_APKM, "Encrypted APKM ZIP")
}

internal fun ZipFile.open(entry: ArchiveEntry): InputStream =
    getEntry(entry.zipName)?.let(::getInputStream)
        ?: throw ArchiveException(ReadProblem.INVALID_ARCHIVE, "Missing ZIP entry: ${entry.path}")

internal fun safeArchivePath(name: String): String? {
    val path = name.replace('\\', '/').removePrefix("./").trimEnd('/')
    if (path.any { it.isISOControl() } || path.split('/').any { it.isEmpty() || it == "." || it == ".." }) {
        return null
    }
    return path
}

internal const val COPY_BUFFER_SIZE = 64 * 1024

internal fun copyBytes(
    input: InputStream,
    output: OutputStream,
    progress: (Long) -> Unit = {},
): Long {
    val buffer = ByteArray(COPY_BUFFER_SIZE)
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
