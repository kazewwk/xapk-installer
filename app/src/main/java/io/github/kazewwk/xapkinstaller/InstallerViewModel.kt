package io.github.kazewwk.xapkinstaller

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kazewwk.xapkinstaller.core.archive.ArchiveException
import io.github.kazewwk.xapkinstaller.core.archive.LoadedPackage
import io.github.kazewwk.xapkinstaller.core.archive.PackageLoader
import io.github.kazewwk.xapkinstaller.core.device.Check
import io.github.kazewwk.xapkinstaller.core.device.InstalledApp
import io.github.kazewwk.xapkinstaller.core.device.InstalledAppInspector
import io.github.kazewwk.xapkinstaller.core.device.deviceSpec
import io.github.kazewwk.xapkinstaller.core.device.preflight
import io.github.kazewwk.xapkinstaller.core.install.InstallEvent
import io.github.kazewwk.xapkinstaller.core.install.InstallEvents
import io.github.kazewwk.xapkinstaller.core.install.InstallSession
import io.github.kazewwk.xapkinstaller.core.install.InstallStatus
import io.github.kazewwk.xapkinstaller.core.install.LocalPreferences
import io.github.kazewwk.xapkinstaller.core.install.ObbCopier
import io.github.kazewwk.xapkinstaller.core.install.RecentInstall
import io.github.kazewwk.xapkinstaller.core.split.SplitSelector
import io.github.kazewwk.xapkinstaller.core.split.SplitType
import io.github.kazewwk.xapkinstaller.ui.Action
import io.github.kazewwk.xapkinstaller.ui.DetailData
import io.github.kazewwk.xapkinstaller.ui.Diagnostics
import io.github.kazewwk.xapkinstaller.ui.InstallData
import io.github.kazewwk.xapkinstaller.ui.InstallStep
import io.github.kazewwk.xapkinstaller.ui.ObbAccess
import io.github.kazewwk.xapkinstaller.ui.ObbResult
import io.github.kazewwk.xapkinstaller.ui.RecentItem
import io.github.kazewwk.xapkinstaller.ui.ResultData
import io.github.kazewwk.xapkinstaller.ui.Screen
import io.github.kazewwk.xapkinstaller.ui.TransferProgress
import io.github.kazewwk.xapkinstaller.ui.UiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed interface Effect {
    data class ConfirmInstall(val intent: Intent) : Effect
    data class Uninstall(val packageName: String) : Effect
    data class ObbPermission(val access: ObbAccess) : Effect
    data class ToastMessage(val resource: Int) : Effect
    data object Browse : Effect
    data object InstallPermission : Effect
    data object OpenPackage : Effect
    data object StorageSettings : Effect
}

class InstallerViewModel(private val app: Application) : AndroidViewModel(app) {
    private val inspector = InstalledAppInspector(app.packageManager)
    private val loader = PackageLoader(app, inspector)
    private val installer = InstallSession(app)
    private val obbCopier = ObbCopier(app)
    private val preferences = LocalPreferences(app)
    private val cache = File(app.cacheDir, "session")

    private val mutableState = MutableStateFlow(UiState(canInstall = canInstall(), dynamicColors = preferences.dynamicColors))
    val state = mutableState.asStateFlow()
    private val mutableEffect = MutableStateFlow<Effect?>(null)
    val effect = mutableEffect.asStateFlow()

    private var initialIntentHandled = false
    private var request: LoadRequest? = null
    private var loaded: LoadedPackage? = null
    private var installed: InstalledApp = InstalledApp.Unavailable
    private var readJob: Job? = null
    private var installJob: Job? = null
    private var activeSession: Int? = null
    private var obbPermission: CompletableDeferred<Boolean>? = null
    private var cancelRequested = false
    private var cacheCleanup = viewModelScope.launch(Dispatchers.IO) {
        runCatching { installer.abandonStaleSessions() }
        cache.deleteRecursively()
    }

    init {
        refreshRecent()
    }

    fun acceptInitialIntent(uri: Uri?) {
        if (initialIntentHandled) return
        initialIntentHandled = true
        if (uri != null) open(uri)
    }

    fun open(uri: Uri, selection: Set<String>? = null) {
        if (installJob?.isActive == true) {
            emit(Effect.ToastMessage(R.string.install_in_progress))
            return
        }
        readJob?.cancel()
        releaseLoaded()
        val loadRequest = LoadRequest(uri, selection)
        request = loadRequest
        setScreen(Screen.Reading(uri.lastPathSegment.orEmpty().substringAfterLast('/')))
        val startAfter = cacheCleanup
        readJob = viewModelScope.launch {
            startAfter.join()
            val folder = File(cache, UUID.randomUUID().toString())
            var retained = false
            try {
                val info = withContext(Dispatchers.IO) { loader.sourceInfo(uri) }
                setScreen(Screen.Reading(info.filename, TransferProgress(total = info.size)))
                val archive = withContext(Dispatchers.IO) {
                    val coroutine = currentCoroutineContext()
                    var lastUpdate = -100_000_000L
                    loader.load(uri, info, folder) { bytes ->
                        coroutine.ensureActive()
                        val now = System.nanoTime()
                        if (now - lastUpdate >= 50_000_000L || bytes == info.size) {
                            mutableState.update { state ->
                                if (request !== loadRequest || state.screen !is Screen.Reading) state
                                else state.copy(screen = Screen.Reading(info.filename, TransferProgress(bytes, info.size)))
                            }
                            lastUpdate = now
                        }
                    }
                }
                installed = withContext(Dispatchers.IO) { inspector.inspect(archive.header.packageName) }
                loaded = archive
                val chosen = selection?.intersect(archive.splits.map { it.entry.path }.toSet())
                    ?.plus(archive.splits.first { it.type == SplitType.BASE }.entry.path)
                    ?: SplitSelector.recommended(archive.splits, deviceSpec(app))
                showDetails(archive, chosen)
                retained = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                setScreen(Screen.Result(ResultData(
                    status = InstallStatus.FAILURE,
                    readError = true,
                    readProblem = (failure as? ArchiveException)?.problem,
                    diagnostics = Diagnostics(null, failure.message, emptyList(), deviceSpec(app)),
                )))
            } finally {
                if (!retained) {
                    if (loaded?.baseFile?.parentFile == folder) loaded = null
                    withContext(NonCancellable + Dispatchers.IO) { folder.deleteRecursively() }
                }
            }
        }
    }

    fun onResume() {
        mutableState.update { it.copy(canInstall = canInstall()) }
        val details = (state.value.screen as? Screen.PackageDetail)?.data ?: return
        val archive = loaded ?: return
        viewModelScope.launch {
            val current = withContext(Dispatchers.IO) { inspector.inspect(archive.header.packageName) }
            val shown = (state.value.screen as? Screen.PackageDetail)?.data
            if (loaded === archive && shown != null && details.header == shown.header) {
                installed = current
                showDetails(archive, shown.selected)
            }
        }
    }

    fun onUninstallResult(success: Boolean) {
        if (success && state.value.screen is Screen.Result) retry()
        else onResume()
    }

    fun completeObbPermission(granted: Boolean) {
        obbPermission?.complete(granted)
    }

    fun hasLegacyStorage(): Boolean =
        app.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun openTargetIntent(): Intent? {
        val screen = state.value.screen as? Screen.Result ?: return null
        val packageName = screen.data.header?.packageName ?: return null
        return launchIntent(packageName)
    }

    fun takeEffect(effect: Effect): Boolean = mutableEffect.compareAndSet(effect, null)

    fun onEffectFailed(effect: Effect, failure: Exception) {
        when (effect) {
            is Effect.ConfirmInstall -> InstallEvents.publish(InstallEvent(
                sessionId = activeSession ?: return,
                code = PackageInstaller.STATUS_FAILURE,
                message = failure.message,
                confirmation = null,
            ))
            is Effect.ObbPermission -> completeObbPermission(false)
            else -> emit(Effect.ToastMessage(R.string.cannot_open_activity))
        }
    }

    fun act(action: Action) {
        when (action) {
            Action.Browse -> emit(Effect.Browse)
            Action.InstallPermission -> emit(Effect.InstallPermission)
            Action.ClearCache -> clearCache()
            Action.ShowSettings -> setScreen(Screen.Settings)
            Action.ShowAbout -> setScreen(Screen.About)
            Action.Finish -> home()
            Action.Install -> beginInstall()
            Action.Cancel -> cancelInstall()
            Action.Retry -> retry()
            Action.Uninstall -> uninstall()
            Action.OpenPackage -> emit(Effect.OpenPackage)
            Action.StorageSettings -> emit(Effect.StorageSettings)
            Action.GrantObbAccess -> {
                (state.value.screen as? Screen.Installing)?.data?.obbAccess?.let {
                    emit(Effect.ObbPermission(it))
                }
            }
            Action.SkipObbAccess -> completeObbPermission(false)
            Action.RestoreSplits -> loaded?.let { showDetails(it, SplitSelector.recommended(it.splits, deviceSpec(app))) }
            is Action.ToggleSplit -> toggleSplit(action.path)
            is Action.SetDynamicColors -> {
                preferences.dynamicColors = action.enabled
                mutableState.update { it.copy(dynamicColors = action.enabled) }
            }
        }
    }

    private fun showDetails(archive: LoadedPackage, selected: Set<String>) {
        val device = deviceSpec(app)
        val bytes = archive.splits.filter { it.entry.path in selected }.sumOf { it.entry.size }
        val obbBytes = archive.expansions.sumOf { it.entry.size }
        val free = runCatching { StatFs(app.filesDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
        val checks = preflight(
            device, archive.minSdk, SplitSelector.abiMismatch(archive.splits, selected, device),
            installed, archive.header.version, archive.signing, bytes, obbBytes, free,
        )
        setScreen(Screen.PackageDetail(DetailData(
            archive.header, archive.info.size, archive.minSdk, archive.targetSdk,
            device, archive.splits, selected, obbBytes, checks,
        )))
    }

    private fun toggleSplit(path: String) {
        val details = (state.value.screen as? Screen.PackageDetail)?.data ?: return
        val archive = loaded ?: return
        val split = archive.splits.firstOrNull { it.entry.path == path } ?: return
        if (split.type == SplitType.BASE) return
        val selected = details.selected.toMutableSet()
        if (selected.remove(path)) {
            if (split.type == SplitType.FEATURE) archive.splits
                .filter { it.feature.equals(split.id, true) }
                .forEach { selected.remove(it.entry.path) }
        } else {
            selected.add(path)
            if (split.feature != null) archive.splits.firstOrNull {
                it.type == SplitType.FEATURE && it.id.equals(split.feature, true)
            }?.let { selected.add(it.entry.path) }
            if (split.type == SplitType.FEATURE) {
                val recommended = SplitSelector.recommended(archive.splits, details.device)
                archive.splits.filter {
                    it.feature.equals(split.id, true) && it.entry.path in recommended
                }.mapTo(selected) { it.entry.path }
            }
        }
        showDetails(archive, selected)
    }

    private fun beginInstall() {
        if (installJob?.isActive == true) return
        val details = (state.value.screen as? Screen.PackageDetail)?.data ?: return
        val archive = loaded ?: return
        when (details.preflight.primary) {
            Check.MIN_SDK, Check.ABI -> return
            Check.SIGNATURE -> { uninstall(); return }
            else -> Unit
        }
        if (!canInstall()) {
            emit(Effect.InstallPermission)
            return
        }

        request = request?.copy(selection = details.selected)
        val chosen = archive.splits.filter { it.entry.path in details.selected }
        cancelRequested = false
        showStep(archive, InstallStep.PREPARING)
        installJob = viewModelScope.launch {
            var finalResult: ResultData? = null
            var apkInstalled = false
            val diagnostic = Diagnostics(null, null, chosen.map { it.id }, details.device)
            try {
                val total = details.selectedBytes
                withContext(Dispatchers.IO) {
                    activeSession = installer.create(archive.header.packageName, total)
                }
                val session = requireNotNull(activeSession)
                showStep(archive, InstallStep.WRITING, total)
                withContext(Dispatchers.IO) {
                    val coroutine = currentCoroutineContext()
                    installer.write(session, archive, chosen, coroutine::ensureActive, ::advance)
                }

                showStep(archive, InstallStep.CONFIRMING)
                withContext(Dispatchers.IO) { installer.commit(session) }
                val terminal = InstallEvents.events.first { event ->
                    if (event.sessionId != session) return@first false
                    if (event.code == PackageInstaller.STATUS_PENDING_USER_ACTION && event.confirmation != null) {
                        emit(Effect.ConfirmInstall(event.confirmation))
                        false
                    } else true
                }
                val status = InstallStatus.fromCode(terminal.code)
                apkInstalled = status == InstallStatus.SUCCESS
                if (apkInstalled) {
                    val obb = if (archive.expansions.isEmpty()) null else copyObb(archive, details.obbBytes)
                    showStep(archive, InstallStep.COMPLETE)
                    finalResult = success(archive, obb)
                } else {
                    finalResult = ResultData(status, archive.header, diagnostics = diagnostic.copy(
                        statusCode = terminal.code, message = terminal.message,
                    ))
                }
            } catch (cancelled: CancellationException) {
                if (cancelRequested) {
                    finalResult = if (apkInstalled) success(archive, uncopied(archive)) else ResultData(
                        InstallStatus.ABORTED, archive.header, diagnostics = diagnostic,
                    )
                } else throw cancelled
            } catch (failure: Exception) {
                finalResult = if (apkInstalled) success(archive, uncopied(archive)) else ResultData(
                    InstallStatus.FAILURE, archive.header, diagnostics = diagnostic.copy(message = failure.message),
                )
            } finally {
                val session = activeSession
                activeSession = null
                mutableEffect.update { if (it is Effect.ConfirmInstall || it is Effect.ObbPermission) null else it }
                loaded = null
                withContext(NonCancellable + Dispatchers.IO) {
                    if (!apkInstalled && session != null) installer.abandon(session)
                    archive.baseFile.parentFile?.deleteRecursively()
                    finalResult?.takeIf { it.status != InstallStatus.ABORTED }?.let { result ->
                        runCatching {
                            preferences.add(RecentInstall(
                                archive.header.packageName, archive.header.name, archive.header.version.label,
                                System.currentTimeMillis(), result.status == InstallStatus.SUCCESS,
                            ))
                        }
                    }
                }
                finalResult?.let { setScreen(Screen.Result(it)) }
            }
        }
    }

    private suspend fun copyObb(archive: LoadedPackage, bytes: Long): ObbResult? {
        showStep(archive, InstallStep.COPYING_OBB, bytes)
        if (Build.VERSION.SDK_INT < 30 && !hasLegacyStorage()) {
            awaitObbPermission(ObbAccess.LEGACY_STORAGE)
        }
        if (tryCopyObb(archive)) return null
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager() &&
            awaitObbPermission(ObbAccess.ALL_FILES)
        ) {
            showStep(archive, InstallStep.COPYING_OBB, bytes)
            if (tryCopyObb(archive)) return null
        }
        showStep(archive, InstallStep.COPYING_OBB, bytes)
        return try {
            val path = withContext(Dispatchers.IO) {
                val coroutine = currentCoroutineContext()
                obbCopier.copyDownloads(archive, coroutine::ensureActive, ::advance)
            }
            ObbResult.Downloads(path)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            uncopied(archive)
        }
    }

    private suspend fun tryCopyObb(archive: LoadedPackage): Boolean = try {
        withContext(Dispatchers.IO) {
            val coroutine = currentCoroutineContext()
            obbCopier.copyInstalled(archive, coroutine::ensureActive, ::advance)
        }
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    private suspend fun awaitObbPermission(access: ObbAccess): Boolean {
        val response = CompletableDeferred<Boolean>()
        obbPermission = response
        val showing = (state.value.screen as Screen.Installing).data
        setScreen(Screen.Installing(showing.copy(obbAccess = access)))
        return try {
            response.await()
        } finally {
            obbPermission = null
            setScreen(Screen.Installing(showing))
        }
    }

    private fun showStep(archive: LoadedPackage, step: InstallStep, total: Long? = null) {
        setScreen(Screen.Installing(InstallData(archive.header, step, TransferProgress(total = total))))
    }

    private fun advance(bytes: Long) {
        mutableState.update { state ->
            val installing = (state.screen as? Screen.Installing)?.data ?: return@update state
            state.copy(screen = Screen.Installing(installing.copy(progress = installing.progress.copy(copied = bytes))))
        }
    }

    private fun success(archive: LoadedPackage, obb: ObbResult?) = ResultData(
        InstallStatus.SUCCESS,
        header = archive.header,
        canOpen = launchIntent(archive.header.packageName) != null,
        obbResult = obb,
    )

    private fun uncopied(archive: LoadedPackage) =
        ObbResult.Uncopied("Android/obb/${archive.header.packageName}/")

    private fun cancelInstall() {
        cancelRequested = true
        installJob?.cancel()
    }

    private fun retry() {
        request?.let { open(it.uri, it.selection) }
    }

    private fun uninstall() {
        val header = when (val screen = state.value.screen) {
            is Screen.PackageDetail -> screen.data.header
            is Screen.Result -> screen.data.header
            else -> null
        }
        header?.let { emit(Effect.Uninstall(it.packageName)) }
    }

    private fun home() {
        if (installJob?.isActive == true) return
        readJob?.cancel()
        releaseLoaded()
        request = null
        setScreen(Screen.Home())
        refreshRecent()
    }

    private fun releaseLoaded() {
        val directory = loaded?.baseFile?.parentFile
        loaded = null
        if (directory != null) viewModelScope.launch(Dispatchers.IO) { directory.deleteRecursively() }
    }

    private fun refreshRecent() {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                preferences.recent().map { entry ->
                    val icon = runCatching {
                        app.packageManager.getApplicationIcon(entry.packageName).toBitmap(128, 128)
                    }.getOrNull()
                    RecentItem(entry, icon)
                }
            }
            mutableState.update { state -> if (state.screen is Screen.Home) state.copy(screen = Screen.Home(items)) else state }
        }
    }

    private fun clearCache() {
        if (state.value.screen !is Screen.Home) return
        val previous = cacheCleanup
        val reading = readJob
        cacheCleanup = viewModelScope.launch {
            previous.join()
            reading?.join()
            val removed = withContext(Dispatchers.IO) { cache.deleteRecursively() }
            emit(Effect.ToastMessage(if (removed) R.string.cache_cleared else R.string.cache_clear_failed))
        }
    }

    @Suppress("DEPRECATION")
    private fun canInstall(): Boolean = if (Build.VERSION.SDK_INT >= 26) {
        app.packageManager.canRequestPackageInstalls()
    } else {
        Settings.Secure.getInt(app.contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 1
    }

    private fun launchIntent(packageName: String): Intent? =
        runCatching { app.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()

    private fun setScreen(screen: Screen) = mutableState.update { it.copy(screen = screen) }

    private fun emit(effect: Effect) { mutableEffect.value = effect }

    private data class LoadRequest(val uri: Uri, val selection: Set<String>?)
}
