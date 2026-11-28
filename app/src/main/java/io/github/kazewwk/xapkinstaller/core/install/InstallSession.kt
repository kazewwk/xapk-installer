package io.github.kazewwk.xapkinstaller.core.install

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import io.github.kazewwk.xapkinstaller.InstallStatusReceiver
import io.github.kazewwk.xapkinstaller.core.archive.ArchiveReader
import io.github.kazewwk.xapkinstaller.core.archive.LoadedPackage
import io.github.kazewwk.xapkinstaller.core.archive.PackageFormat
import io.github.kazewwk.xapkinstaller.core.archive.copyBytes
import io.github.kazewwk.xapkinstaller.core.split.SplitApk
import io.github.kazewwk.xapkinstaller.core.split.SplitType
import java.io.IOException
import java.io.InputStream

class InstallSession(private val context: Context) {
    private val installer: PackageInstaller get() = context.packageManager.packageInstaller

    fun create(packageName: String, bytes: Long): Int {
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            if (bytes >= 0) setSize(bytes)
            if (Build.VERSION.SDK_INT >= 26) setInstallReason(PackageManager.INSTALL_REASON_USER)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= 33) setPackageSource(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
        }
        return installer.createSession(params)
    }

    fun write(
        sessionId: Int,
        archive: LoadedPackage,
        selected: List<SplitApk>,
        checkActive: () -> Unit,
        progress: (Long) -> Unit,
    ) {
        val byPath = selected.associateBy { it.entry.path }
        val names = selected.mapIndexed { index, split ->
            split.entry.path to if (split.type == SplitType.BASE) "base.apk" else "split_$index.apk"
        }.toMap()
        val total = selected.sumOf { it.entry.size }
        var completed = 0L
        var lastProgress = 0L

        installer.openSession(sessionId).use { session ->
            fun writeEntry(path: String, size: Long, stream: InputStream) {
                val expected = byPath.getValue(path).entry.size
                val length = size.takeIf { it >= 0 } ?: expected.takeIf { it >= 0 } ?: -1L
                session.openWrite(names.getValue(path), 0, length).use { output ->
                    val actual = copyBytes(stream, output) { count ->
                        checkActive()
                        val written = completed + count
                        if (written == total || written - lastProgress >= 256 * 1024) {
                            if (total > 0) session.setStagingProgress((written.toFloat() / total).coerceIn(0f, 1f))
                            progress(written)
                            lastProgress = written
                        }
                    }
                    if (expected >= 0 && actual != expected) throw IOException("APK size changed: $path")
                    session.fsync(output)
                    completed += actual
                    progress(completed)
                }
            }

            checkActive()
            if (archive.header.format == PackageFormat.APK) {
                val base = selected.single().entry
                val input = try {
                    archive.input.open { checkActive() }
                } catch (_: IOException) {
                    archive.baseFile.inputStream()
                }
                input.use { writeEntry(base.path, base.size, it) }
            } else {
                ArchiveReader.visit({ archive.input.open { checkActive() } }, byPath.keys, checkActive, ::writeEntry)
            }
        }
    }

    fun commit(sessionId: Int) {
        val intent = Intent(context, InstallStatusReceiver::class.java)
        val flagMutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val callback = PendingIntent.getBroadcast(
            context, sessionId, intent, PendingIntent.FLAG_UPDATE_CURRENT or flagMutable,
        )
        installer.openSession(sessionId).use { it.commit(callback.intentSender) }
    }

    fun abandon(sessionId: Int) {
        runCatching { installer.abandonSession(sessionId) }
    }

    fun abandonStaleSessions() {
        installer.mySessions.forEach { abandon(it.sessionId) }
    }
}
