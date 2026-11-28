package io.github.kazewwk.xapkinstaller.core.install

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import io.github.kazewwk.xapkinstaller.InstallStatusReceiver
import io.github.kazewwk.xapkinstaller.core.archive.LoadedPackage
import io.github.kazewwk.xapkinstaller.core.archive.PackageFormat
import io.github.kazewwk.xapkinstaller.core.archive.open
import io.github.kazewwk.xapkinstaller.core.split.SplitApk
import io.github.kazewwk.xapkinstaller.core.split.SplitType
import java.util.zip.ZipFile

class InstallSession(private val context: Context) {
    private val installer: PackageInstaller get() = context.packageManager.packageInstaller

    fun create(packageName: String, bytes: Long?): Int {
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            if (bytes != null) setSize(bytes)
            if (Build.VERSION.SDK_INT >= 26) setInstallReason(PackageManager.INSTALL_REASON_USER)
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
        val total = knownTotalSize(selected.map { it.entry.size })
        val zip = if (archive.header.format == PackageFormat.APK) null else ZipFile(archive.snapshot)
        zip.use {
            val files = selected.mapIndexed { index, split ->
                val name = if (split.type == SplitType.BASE) "base.apk" else "split_$index.apk"
                StagedApk(name, split.entry.size) {
                    zip?.open(split.entry) ?: archive.snapshot.inputStream()
                }
            }
            installer.openSession(sessionId).use { session ->
                stageApks(files, { name, size -> session.openWrite(name, 0, size) }, session::fsync, checkActive) {
                    if (total != null && total > 0) session.setStagingProgress((it.toFloat() / total).coerceIn(0f, 1f))
                    progress(it)
                }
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

    fun sessionInfo(sessionId: Int): PackageInstaller.SessionInfo? = installer.getSessionInfo(sessionId)

    fun abandon(sessionId: Int) {
        runCatching { installer.abandonSession(sessionId) }
    }

    fun abandonOrphans(retainedSession: Int?) {
        if (Build.VERSION.SDK_INT < 26) return
        installer.mySessions.filter {
            it.sessionId != retainedSession && !it.isSealed && !it.isActive
        }.forEach { abandon(it.sessionId) }
    }
}
