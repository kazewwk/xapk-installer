package io.github.kazewwk.xapkinstaller.core.archive

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.graphics.drawable.toBitmap
import io.github.kazewwk.xapkinstaller.core.device.AppVersion
import io.github.kazewwk.xapkinstaller.core.device.InstalledAppInspector
import io.github.kazewwk.xapkinstaller.core.device.SigningIdentity
import io.github.kazewwk.xapkinstaller.core.device.signers
import io.github.kazewwk.xapkinstaller.core.device.version
import io.github.kazewwk.xapkinstaller.core.split.SplitApk
import io.github.kazewwk.xapkinstaller.core.split.SplitClassifier
import io.github.kazewwk.xapkinstaller.core.split.SplitSelector
import java.io.File
import java.io.IOException

data class SourceInfo(val filename: String, val size: Long?, val mime: String?)

data class PackageHeader(
    val name: String,
    val packageName: String,
    val version: AppVersion,
    val format: PackageFormat,
    val icon: Bitmap? = null,
    val hasObb: Boolean = false,
)

data class LoadedPackage(
    val header: PackageHeader,
    val minSdk: Int,
    val targetSdk: Int,
    val signing: SigningIdentity,
    val info: SourceInfo,
    val snapshot: File,
    val splits: List<SplitApk>,
    val expansions: List<ObbEntry>,
)

class PackageLoader(private val context: Context, private val inspector: InstalledAppInspector) {
    fun sourceInfo(uri: Uri): SourceInfo {
        val resolver = context.contentResolver
        var name: String? = null
        val file = if (uri.scheme == ContentResolver.SCHEME_FILE) uri.path?.let(::File) else null
        var size = file?.takeIf(File::isFile)?.length()
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIndex >= 0) name = cursor.getString(nameIndex)
                            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                                size = cursor.getLong(sizeIndex).takeIf { it >= 0 }
                            }
                        }
                    }
            }
        }
        val filename = name?.takeIf(String::isNotBlank) ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        return SourceInfo(filename, size, mime)
    }

    fun load(
        uri: Uri,
        incomingFlags: Int,
        info: SourceInfo,
        directory: File,
        progress: (Long) -> Unit,
        checkActive: () -> Unit,
    ): LoadedPackage {
        if (!directory.mkdirs()) throw IOException("Cannot create install cache")
        val resolver = context.contentResolver
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        val persistable = Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        val grantedHere = uri.scheme == ContentResolver.SCHEME_CONTENT &&
            incomingFlags and (read or persistable) == (read or persistable) &&
            resolver.persistedUriPermissions.none { it.uri == uri && it.isReadPermission } &&
            runCatching { resolver.takePersistableUriPermission(uri, read) }.isSuccess
        try {
            PackageInput.cache(directory, info.size, open = {
                try {
                    resolver.openInputStream(uri)
                        ?: throw ArchiveException(ReadProblem.PERMISSION, "File source did not return a stream")
                } catch (failure: SecurityException) {
                    throw ArchiveException(ReadProblem.PERMISSION, failure.message.orEmpty())
                }
            }, progress = progress)
        } finally {
            if (grantedHere) runCatching { resolver.releasePersistableUriPermission(uri, read) }
        }
        return restore(directory, info.filename, info.mime, checkActive)
    }

    fun restore(directory: File, filename: String, mime: String?, checkActive: () -> Unit): LoadedPackage {
        val snapshot = File(directory, "source.apk")
        val embeddedBase = File(directory, "base.apk")
        val index = ArchiveReader.inspect(snapshot, embeddedBase, filename, mime, checkActive)
        val identity = index.apkManifests.getValue(index.base.path)
        val splits = SplitClassifier.classify(index)
        if (!SplitSelector.coversRequirements(splits)) {
            throw ArchiveException(ReadProblem.INVALID_ARCHIVE, "Archive is missing required APK splits")
        }
        val baseFile = if (index.format == PackageFormat.APK) snapshot else embeddedBase
        val base = inspector.archiveInfo(baseFile)
        val app = base?.applicationInfo
        app?.sourceDir = baseFile.path
        app?.publicSourceDir = baseFile.path
        val pkg = identity.packageName
        val manifest = index.manifest?.takeIf { it.packageName == null || it.packageName == pkg }
        val icon = index.icon?.let(::decodeIcon) ?: runCatching {
            app?.loadIcon(context.packageManager)?.toBitmap(192, 192)
        }.getOrNull()
        val label = manifest?.name ?: runCatching {
            app?.loadLabel(context.packageManager)?.toString()
        }.getOrNull() ?: identity.label ?: pkg
        val expansions = index.obbEntries(pkg)
        return LoadedPackage(
            header = PackageHeader(
                label, pkg, AppVersion(identity.versionCode, base?.version()?.name ?: identity.versionName),
                index.format, icon, expansions.isNotEmpty(),
            ),
            minSdk = app?.minSdkVersion ?: identity.minSdk,
            targetSdk = app?.targetSdkVersion ?: identity.targetSdk,
            signing = base?.signers() ?: SigningIdentity(emptySet(), emptySet()),
            info = SourceInfo(filename, snapshot.length(), mime),
            snapshot = snapshot,
            splits = splits,
            expansions = expansions,
        )
    }

    private fun decodeIcon(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        val maximum = maxOf(options.outWidth, options.outHeight)
        options.inJustDecodeBounds = false
        options.inSampleSize = Integer.highestOneBit((maximum / 192).coerceAtLeast(1))
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
}
