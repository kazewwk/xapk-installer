package io.github.kazewwk.xapkinstaller.core.device

data class SigningIdentity(val current: Set<String>, val lineage: Set<String>)

data class AppVersion(val code: Long, val name: String?) {
    val label: String get() = name?.takeIf(String::isNotBlank) ?: code.toString()
}

sealed interface InstalledApp {
    data object Absent : InstalledApp
    data object Unavailable : InstalledApp
    data class Present(val version: AppVersion, val signing: SigningIdentity) : InstalledApp
}

enum class VersionRelation { UPGRADE, SAME, DOWNGRADE }

fun compareVersions(incoming: Long, installed: Long): VersionRelation = when {
    incoming > installed -> VersionRelation.UPGRADE
    incoming < installed -> VersionRelation.DOWNGRADE
    else -> VersionRelation.SAME
}

enum class Severity { BLOCK, WARNING, INFO }

enum class Check(val severity: Severity) {
    MIN_SDK(Severity.BLOCK),
    TARGET_SDK(Severity.BLOCK),
    ABI(Severity.BLOCK),
    SIGNATURE(Severity.WARNING),
    DOWNGRADE(Severity.WARNING),
    SPACE(Severity.WARNING),
    UPDATE(Severity.INFO),
    REINSTALL(Severity.INFO),
    NEW_INSTALL(Severity.INFO),
    INSTALL_STATE_UNKNOWN(Severity.INFO),
}

data class Preflight(
    val checks: List<Check>,
    val installed: AppVersion?,
    val requiredBytes: Long,
    val freeBytes: Long,
) {
    val primary: Check get() = checks.first()
}

fun preflight(
    device: DeviceSpec,
    minSdk: Int,
    targetSdk: Int,
    abiMismatch: Boolean,
    installed: InstalledApp,
    incomingVersion: AppVersion,
    incomingSigning: SigningIdentity,
    apkBytes: Long,
    obbBytes: Long,
    freeBytes: Long,
): Preflight {
    val previous = installed as? InstalledApp.Present
    val required = apkBytes * 2 + obbBytes
    val relationship = when (previous?.let { compareVersions(incomingVersion.code, it.version.code) }) {
        VersionRelation.UPGRADE -> Check.UPDATE
        VersionRelation.SAME -> Check.REINSTALL
        VersionRelation.DOWNGRADE -> Check.DOWNGRADE
        null -> if (installed == InstalledApp.Absent) Check.NEW_INSTALL else Check.INSTALL_STATE_UNKNOWN
    }
    val checks = buildList {
        if (minSdk > device.sdk) add(Check.MIN_SDK)
        val minimumTarget = when {
            device.sdk >= 35 -> 24
            device.sdk == 34 -> 23
            else -> 0
        }
        if (targetSdk < minimumTarget) add(Check.TARGET_SDK)
        if (abiMismatch) add(Check.ABI)
        if (previous != null && signerMismatch(incomingSigning, previous.signing)) add(Check.SIGNATURE)
        if (relationship == Check.DOWNGRADE) add(relationship)
        if (required > freeBytes) add(Check.SPACE)
        if (relationship != Check.DOWNGRADE) add(relationship)
    }
    return Preflight(checks, previous?.version, required, freeBytes)
}

private fun signerMismatch(incoming: SigningIdentity, installed: SigningIdentity): Boolean {
    if (incoming.current.isEmpty() || installed.current.isEmpty() || incoming.current == installed.current) {
        return false
    }
    val rotation = incoming.current.size == 1 && installed.current.size == 1 &&
        incoming.lineage.containsAll(installed.current)
    return !rotation
}
