package io.github.kazewwk.xapkinstaller.core.archive

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.graphics.drawable.toBitmap
import io.github.kazewwk.xapkinstaller.core.device.AppVersion
import io.github.kazewwk.xapkinstaller.core.device.InstalledAppInspector
import io.github.kazewwk.xapkinstaller.core.device.SigningIdentity
import io.github.kazewwk.xapkinstaller.core.device.signers
import io.github.kazewwk.xapkinstaller.core.device.version
import io.github.kazewwk.xapkinstaller.core.split.SplitApk
import io.github.kazewwk.xapkinstaller.core.split.SplitClassifier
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
    val input: PackageInput,
    val baseFile: File,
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
        info: SourceInfo,
        directory: File,
        progress: (Long) -> Unit,
    ): LoadedPackage {
        if (!directory.mkdirs()) throw IOException("Cannot create session cache")
        val input = PackageInput(
            openSource = {
                try {
                    context.contentResolver.openInputStream(uri)
                        ?: throw ArchiveException(ReadProblem.PERMISSION, "File source did not return a stream")
                } catch (failure: SecurityException) {
                    throw ArchiveException(ReadProblem.PERMISSION, failure.message.orEmpty())
                }
            },
            directory = directory,
            size = info.size,
        )
        val baseFile = File(directory, "base.apk")
        var firstOpen = true
        val index = ArchiveReader.inspect(
            open = {
                if (firstOpen) {
                    firstOpen = false
                    input.openForInspection(progress)
                } else input.open(progress)
            },
            baseFile = baseFile,
            filename = info.filename,
            mime = info.mime,
            totalBytes = info.size,
            progress = progress,
        )
        val base = inspector.archiveInfo(baseFile)
        val app = base?.applicationInfo
        val unsupported = if (app == null) ApkManifestFallback.read(baseFile)
            ?.takeIf { it.minSdk > Build.VERSION.SDK_INT } else null
        if (app == null && unsupported == null) {
            throw ArchiveException(ReadProblem.INVALID_ARCHIVE, "Cannot read APK metadata")
        }
        val pkg = base?.packageName ?: unsupported?.packageName
            ?: throw ArchiveException(ReadProblem.INVALID_ARCHIVE, "Cannot read APK metadata")
        val manifest = index.manifest?.takeIf { it.packageName == null || it.packageName == pkg }
        app?.sourceDir = baseFile.path
        app?.publicSourceDir = baseFile.path

        val apkVersion = base?.version() ?: AppVersion(unsupported?.versionCode ?: 0, unsupported?.versionName)
        val icon = index.icon?.let(::decodeIcon) ?: runCatching {
            app?.loadIcon(context.packageManager)?.toBitmap(192, 192)
        }.getOrNull()
        val label = manifest?.name ?: runCatching {
            app?.loadLabel(context.packageManager)?.toString()
        }.getOrNull() ?: unsupported?.label ?: pkg
        val expansions = index.obbEntries(pkg)
        return LoadedPackage(
            header = PackageHeader(
                label, pkg, AppVersion(manifest?.versionCode ?: apkVersion.code, manifest?.versionName ?: apkVersion.name),
                index.format, icon, expansions.isNotEmpty(),
            ),
            minSdk = maxOf(manifest?.minSdk ?: 1, app?.minSdkVersion ?: unsupported?.minSdk ?: 1),
            targetSdk = manifest?.targetSdk ?: app?.targetSdkVersion ?: unsupported?.targetSdk ?: 1,
            signing = base?.signers() ?: SigningIdentity(emptySet(), emptySet()),
            info = info,
            input = input,
            baseFile = baseFile,
            splits = SplitClassifier.classify(index.copy(manifest = manifest)),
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
