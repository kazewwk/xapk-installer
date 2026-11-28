package io.github.kazewwk.xapkinstaller.ui

import android.graphics.Bitmap
import io.github.kazewwk.xapkinstaller.core.archive.PackageHeader
import io.github.kazewwk.xapkinstaller.core.archive.ReadProblem
import io.github.kazewwk.xapkinstaller.core.device.DeviceSpec
import io.github.kazewwk.xapkinstaller.core.device.Preflight
import io.github.kazewwk.xapkinstaller.core.install.InstallStatus
import io.github.kazewwk.xapkinstaller.core.install.RecentInstall
import io.github.kazewwk.xapkinstaller.core.split.SplitApk

data class UiState(
    val screen: Screen = Screen.Home(),
    val canInstall: Boolean = true,
    val dynamicColors: Boolean = true,
)

sealed interface Screen {
    data class Home(val recent: List<RecentItem> = emptyList()) : Screen
    data class Reading(val filename: String, val progress: TransferProgress = TransferProgress()) : Screen
    data class PackageDetail(val data: DetailData) : Screen
    data class Installing(val data: InstallData) : Screen
    data class Result(val data: ResultData) : Screen
    data object Settings : Screen
    data object About : Screen
}

data class RecentItem(val entry: RecentInstall, val icon: Bitmap? = null)

data class DetailData(
    val header: PackageHeader,
    val fileBytes: Long?,
    val minSdk: Int,
    val targetSdk: Int,
    val device: DeviceSpec,
    val splits: List<SplitApk>,
    val selected: Set<String>,
    val obbBytes: Long,
    val preflight: Preflight,
) {
    val selectedBytes: Long get() = splits.filter { it.entry.path in selected }.sumOf { it.entry.size }
}

data class TransferProgress(val copied: Long = 0, val total: Long? = null) {
    val fraction: Float? = total?.takeIf { it > 0 }?.let { (copied.toFloat() / it).coerceIn(0f, 1f) }
}

enum class InstallStep { PREPARING, WRITING, CONFIRMING, COPYING_OBB, COMPLETE }

enum class ObbAccess { LEGACY_STORAGE, ALL_FILES }

data class InstallData(
    val header: PackageHeader,
    val step: InstallStep,
    val progress: TransferProgress = TransferProgress(),
    val obbAccess: ObbAccess? = null,
    val awaitingUser: Boolean = false,
)

sealed interface ObbResult {
    data class Downloads(val path: String) : ObbResult
    data class Uncopied(val target: String) : ObbResult
}

data class Diagnostics(
    val statusCode: Int?,
    val message: String?,
    val splitIds: List<String>,
    val device: DeviceSpec,
)

data class ResultData(
    val status: InstallStatus,
    val header: PackageHeader? = null,
    val readError: Boolean = false,
    val readProblem: ReadProblem? = null,
    val diagnostics: Diagnostics? = null,
    val canOpen: Boolean = false,
    val obbResult: ObbResult? = null,
)

sealed interface Action {
    data object Browse : Action
    data object InstallPermission : Action
    data object ClearCache : Action
    data object ShowSettings : Action
    data object ShowAbout : Action
    data object Finish : Action
    data object Install : Action
    data object ContinueInstall : Action
    data object Cancel : Action
    data object Retry : Action
    data object Uninstall : Action
    data object OpenPackage : Action
    data object StorageSettings : Action
    data object GrantObbAccess : Action
    data object SkipObbAccess : Action
    data object RestoreSplits : Action
    data class ToggleSplit(val path: String) : Action
    data class SetDynamicColors(val enabled: Boolean) : Action
}
