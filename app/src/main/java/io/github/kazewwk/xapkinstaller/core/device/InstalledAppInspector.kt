package io.github.kazewwk.xapkinstaller.core.device

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

class InstalledAppInspector(private val manager: PackageManager) {
    fun inspect(packageName: String): InstalledApp = try {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            manager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(signingFlags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(packageName, signingFlags)
        }
        InstalledApp.Present(info.version(), info.signers())
    } catch (_: PackageManager.NameNotFoundException) {
        InstalledApp.Absent
    } catch (_: RuntimeException) {
        InstalledApp.Unavailable
    }

    fun archiveInfo(file: File): PackageInfo? = if (Build.VERSION.SDK_INT >= 33) {
        manager.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(signingFlags.toLong()))
    } else {
        @Suppress("DEPRECATION")
        manager.getPackageArchiveInfo(file.path, signingFlags)
    }

    private val signingFlags: Int
        get() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
}

fun PackageInfo.version() = AppVersion(
    if (Build.VERSION.SDK_INT >= 28) longVersionCode else {
        @Suppress("DEPRECATION")
        versionCode.toLong() and 0xffffffffL
    },
    versionName,
)

fun PackageInfo.signers(): SigningIdentity {
    if (Build.VERSION.SDK_INT >= 28) {
        val info = signingInfo ?: return SigningIdentity(emptySet(), emptySet())
        return SigningIdentity(
            info.apkContentsSigners.orEmpty().map { digest(it.toByteArray()) }.toSet(),
            info.signingCertificateHistory.orEmpty().map { digest(it.toByteArray()) }.toSet(),
        )
    }
    @Suppress("DEPRECATION")
    val current = signatures.orEmpty().map { digest(it.toByteArray()) }.toSet()
    return SigningIdentity(current, emptySet())
}

private fun digest(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

fun deviceSpec(context: Context): DeviceSpec {
    val config = context.resources.configuration
    return DeviceSpec(
        abis = Build.SUPPORTED_ABIS.toList(),
        densityDpi = config.densityDpi,
        languages = List(config.locales.size()) { config.locales[it].toLanguageTag() },
        sdk = Build.VERSION.SDK_INT,
    )
}
