package io.github.kazewwk.xapkinstaller

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kazewwk.xapkinstaller.core.archive.ArchiveException
import io.github.kazewwk.xapkinstaller.core.archive.LoadedPackage
import io.github.kazewwk.xapkinstaller.core.archive.PackageFormat
import io.github.kazewwk.xapkinstaller.core.archive.PackageHeader
import io.github.kazewwk.xapkinstaller.core.archive.PackageLoader
import io.github.kazewwk.xapkinstaller.core.archive.ReadProblem
import io.github.kazewwk.xapkinstaller.core.device.AppVersion
import io.github.kazewwk.xapkinstaller.core.device.InstalledApp
import io.github.kazewwk.xapkinstaller.core.device.InstalledAppInspector
import io.github.kazewwk.xapkinstaller.core.device.Severity
import io.github.kazewwk.xapkinstaller.core.device.deviceSpec
import io.github.kazewwk.xapkinstaller.core.device.preflight
import io.github.kazewwk.xapkinstaller.core.install.InstallEvents
import io.github.kazewwk.xapkinstaller.core.install.InstallJournal
import io.github.kazewwk.xapkinstaller.core.install.InstallPhase
import io.github.kazewwk.xapkinstaller.core.install.InstallRecord
import io.github.kazewwk.xapkinstaller.core.install.InstallSession
import io.github.kazewwk.xapkinstaller.core.install.InstallStatus
import io.github.kazewwk.xapkinstaller.core.install.LocalPreferences
import io.github.kazewwk.xapkinstaller.core.install.ObbCopier
import io.github.kazewwk.xapkinstaller.core.install.RecentInstall
import io.github.kazewwk.xapkinstaller.core.install.knownTotalSize
import io.github.kazewwk.xapkinstaller.core.split.SplitApk
import io.github.kazewwk.xapkinstaller.core.split.SplitSelector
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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID

sealed interface Effect {
    data class ConfirmInstall(val sessionId: Int, val intent: Intent) : Effect
    data class Uninstall(val packageName: String) : Effect
    data class ToastMessage(val resource: Int) : Effect
    data object Browse : Effect
    data object InstallPermission : Effect
    data object ObbPermission : Effect
    data object LeaveInstall : Effect
    data object OpenPackage : Effect
    data object StorageSettings : Effect
}

class InstallerViewModel(private val app: Application) : AndroidViewModel(app) {
    private val inspector = InstalledAppInspector(app.packageManager)
    private val loader = PackageLoader(app, inspector)
    private val installer = InstallSession(app)
    private val journal = InstallJournal(app)
    private val obbCopier = ObbCopier(app)
    private val preferences = LocalPreferences(app)
    private val cache = File(app.cacheDir, "session")

    private val mutableState = MutableStateFlow(UiState(canInstall = canInstall(), dynamicColors = preferences.dynamicColors))
    val state = mutableState.asStateFlow()
    private val mutableEffect = MutableStateFlow<Effect?>(null)
    val effect = mutableEffect.asStateFlow()

    private var loaded: LoadedPackage? = null
    private var readJob: Job? = null
    private var installJob: Job? = null
    private var cacheCleanup: Job? = null
    private var obbPermission: CompletableDeferred<Boolean>? = null
    private var activityResumed = false
    private var cancelRequested = false

    private val initialization = viewModelScope.launch {
        val record = withContext(Dispatchers.IO) {
            val saved = journal.read()
            runCatching { installer.abandonOrphans(saved?.sessionId) }
            val keep = saved?.takeUnless { it.phase == InstallPhase.COMPLETE }?.cacheId
            cache.listFiles()?.filter { it.name != keep }?.forEach { it.deleteRecursively() }
            saved
        }
        when (record?.phase) {
            null -> refreshRecent()
            InstallPhase.COMPLETE -> showResult(record)
            else -> launchInstall(record)
        }
    }

    fun open(uri: Uri?, flags: Int) {
        val previousRead = readJob
        readJob = viewModelScope.launch {
            initialization.join()
            if (installJob?.isActive == true) {
                emit(Effect.ToastMessage(R.string.install_in_progress))
                return@launch
            }
            previousRead?.cancelAndJoin()
            cacheCleanup?.join()
            releaseLoaded()
            val folder = File(cache, UUID.randomUUID().toString())
            var retained = false
            try {
                withContext(Dispatchers.IO) { journal.clearCompleted() }
                if (uri == null) throw ArchiveException(ReadProblem.INVALID_ARCHIVE, "Missing installation input")
                setScreen(Screen.Reading(uri.lastPathSegment.orEmpty().substringAfterLast('/')))
                val info = withContext(Dispatchers.IO) { loader.sourceInfo(uri) }
                setScreen(Screen.Reading(info.filename, TransferProgress(total = info.size)))
                val archive = withContext(Dispatchers.IO) {
                    val coroutine = currentCoroutineContext()
                    var lastUpdate = -100_000_000L
                    loader.load(uri, flags, info, folder, progress = { bytes ->
                        coroutine.ensureActive()
                        val now = System.nanoTime()
                        if (now - lastUpdate >= 50_000_000L || bytes == info.size) {
                            setScreen(Screen.Reading(info.filename, TransferProgress(bytes, info.size)))
                            lastUpdate = now
                        }
                    }, checkActive = coroutine::ensureActive)
                }
                val installed = withContext(Dispatchers.IO) { inspector.inspect(archive.header.packageName) }
                loaded = archive
                showDetails(archive, installed)
                retained = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                setScreen(Screen.Result(ResultData(
                    status = InstallStatus.FAILURE,
                    readError = true,
                    readProblem = (failure as? ArchiveException)?.problem ?: ReadProblem.INVALID_ARCHIVE,
                    diagnostics = Diagnostics(null, failure.message, emptyList(), deviceSpec(app)),
                )))
            } finally {
                if (!retained) {
                    if (loaded?.snapshot?.parentFile == folder) loaded = null
                    withContext(NonCancellable + Dispatchers.IO) { folder.deleteRecursively() }
                }
            }
        }
    }

    fun onResume() {
        activityResumed = true
        mutableState.update { it.copy(canInstall = canInstall()) }
        markAwaitingUser()
        val archive = loaded ?: return
        if (state.value.screen !is Screen.PackageDetail) return
        viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) { inspector.inspect(archive.header.packageName) }
            if (loaded === archive && state.value.screen is Screen.PackageDetail) showDetails(archive, installed)
        }
    }

    fun onPause() {
        activityResumed = false
        mutableEffect.update { if (it is Effect.ConfirmInstall) null else it }
    }

    fun onConfirmationReturned() = markAwaitingUser()

    fun onUninstallResult(success: Boolean) {
        if (success && state.value.screen is Screen.Result) emit(Effect.Browse)
    }

    fun completeObbPermission(granted: Boolean) {
        obbPermission?.complete(granted)
    }

    fun hasLegacyStorage(): Boolean =
        app.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun openTargetIntent(): Intent? {
        val screen = state.value.screen as? Screen.Result ?: return null
        return screen.data.header?.packageName?.let(::launchIntent)
    }

    fun takeEffect(effect: Effect): Boolean {
        if (!mutableEffect.compareAndSet(effect, null)) return false
        if (effect is Effect.ConfirmInstall) {
            val pending = journal.read()
            if (!activityResumed || pending?.sessionId != effect.sessionId || pending.phase != InstallPhase.PENDING_USER) {
                return false
            }
            setAwaitingUser(false)
        }
        return true
    }

    fun onEffectFailed(effect: Effect) {
        when (effect) {
            is Effect.ConfirmInstall -> {
                markAwaitingUser()
                emit(Effect.ToastMessage(R.string.cannot_open_activity))
            }
            Effect.ObbPermission -> completeObbPermission(false)
            else -> emit(Effect.ToastMessage(R.string.cannot_open_activity))
        }
    }

    fun act(action: Action) {
        when (action) {
            Action.Browse, Action.Retry -> emit(Effect.Browse)
            Action.InstallPermission -> emit(Effect.InstallPermission)
            Action.ClearCache -> clearCache()
            Action.ShowSettings -> setScreen(Screen.Settings)
            Action.ShowAbout -> setScreen(Screen.About)
            Action.Finish -> home()
            Action.Install -> beginInstall()
            Action.ContinueInstall -> continueInstall()
            Action.Cancel -> cancelInstall()
            Action.Uninstall -> uninstall()
            Action.OpenPackage -> emit(Effect.OpenPackage)
            Action.StorageSettings -> emit(Effect.StorageSettings)
            Action.GrantObbAccess -> if (obbPermission != null) emit(Effect.ObbPermission)
            Action.SkipObbAccess -> completeObbPermission(false)
            Action.RestoreSplits, is Action.ToggleSplit -> Unit
            is Action.SetDynamicColors -> {
                preferences.dynamicColors = action.enabled
                mutableState.update { it.copy(dynamicColors = action.enabled) }
            }
        }
    }

    private fun showDetails(archive: LoadedPackage, installed: InstalledApp) {
        val device = deviceSpec(app)
        val selected = SplitSelector.recommended(archive.splits, device)
        val bytes = archive.splits.filter { it.entry.path in selected }.sumOf { it.entry.size }
        val obbBytes = archive.expansions.sumOf { it.entry.size }
        val free = runCatching { StatFs(app.filesDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
        val checks = preflight(
            device, archive.minSdk, archive.targetSdk, SplitSelector.abiMismatch(archive.splits, selected),
            installed, archive.header.version, archive.signing, bytes, obbBytes, free,
        )
        setScreen(Screen.PackageDetail(DetailData(
            archive.header, archive.info.size, archive.minSdk, archive.targetSdk,
            device, archive.splits, selected, obbBytes, checks,
        )))
    }

    private fun beginInstall() {
        if (installJob?.isActive == true) return
        val details = (state.value.screen as? Screen.PackageDetail)?.data ?: return
        val archive = loaded ?: return
        if (details.preflight.checks.any { it.severity == Severity.BLOCK }) return
        if (!canInstall()) {
            emit(Effect.InstallPermission)
            return
        }
        val selected = archive.splits.filter { it.entry.path in details.selected }
        launchInstall(null, archive, selected)
    }

    private fun launchInstall(
        saved: InstallRecord?,
        archive: LoadedPackage? = null,
        selected: List<SplitApk> = emptyList(),
    ) {
        val header = archive?.header ?: requireNotNull(saved).header()
        val folder = archive?.snapshot?.parentFile ?: cacheFolder(requireNotNull(saved))
        cancelRequested = false
        loaded = null
        showStep(header, if (saved == null || saved.phase == InstallPhase.WRITING) {
            InstallStep.PREPARING
        } else InstallStep.CONFIRMING)
        installJob = viewModelScope.launch {
            var payload = archive
            try {
                val record = when {
                    saved == null -> writeSession(requireNotNull(payload), selected)
                    saved.phase == InstallPhase.WRITING -> {
                        payload = reopen(saved)
                        val originalSplits = payload.splits.filter { it.entry.path in saved.selected }
                        if (originalSplits.size != saved.selected.size) throw IOException("Cached APK selection is incomplete")
                        withContext(Dispatchers.IO) { installer.abandon(saved.sessionId) }
                        writeSession(payload, originalSplits)
                    }
                    else -> saved
                }
                val submitted = submit(record)
                val terminal = if (submitted.phase >= InstallPhase.TERMINAL) submitted
                else awaitTerminal(submitted, autoOpen = saved == null)
                val obb = if (terminal.statusCode == PackageInstaller.STATUS_SUCCESS && terminal.hasObb) {
                    copyObb(payload ?: reopenOrNull(terminal), header)
                } else null
                complete(terminal, folder, obb, header)
            } catch (cancelled: CancellationException) {
                if (!cancelRequested) throw cancelled
                withContext(NonCancellable) { failLocally(folder, header, InstallStatus.ABORTED, null) }
            } catch (failure: Exception) {
                failLocally(folder, header, InstallStatus.FAILURE, failure.message)
            }
        }
    }

    private suspend fun writeSession(archive: LoadedPackage, selected: List<SplitApk>): InstallRecord {
        val total = knownTotalSize(selected.map { it.entry.size })
        val record = withContext(Dispatchers.IO) {
            val id = installer.create(archive.header.packageName, total)
            try {
                val header = archive.header
                InstallRecord(
                    id, InstallPhase.WRITING, requireNotNull(archive.snapshot.parentFile).name,
                    archive.info.filename, archive.info.mime, header.name, header.packageName, header.version.code,
                    header.version.name, header.format.name, header.hasObb,
                    selected.associate { it.entry.path to it.id },
                ).also(journal::save)
            } catch (failure: Exception) {
                installer.abandon(id)
                throw failure
            }
        }
        showStep(archive.header, InstallStep.WRITING, total)
        withContext(Dispatchers.IO) {
            val coroutine = currentCoroutineContext()
            installer.write(record.sessionId, archive, selected, coroutine::ensureActive, ::advance)
        }
        showStep(archive.header, InstallStep.CONFIRMING)
        return withContext(Dispatchers.IO) {
            requireNotNull(journal.update(record.sessionId) { it.copy(phase = InstallPhase.READY_TO_COMMIT) })
        }
    }

    private suspend fun submit(record: InstallRecord): InstallRecord = withContext(Dispatchers.IO) {
        if (record.phase != InstallPhase.READY_TO_COMMIT) return@withContext record
        val current = journal.read()?.takeIf { it.sessionId == record.sessionId } ?: record
        if (current.phase != InstallPhase.READY_TO_COMMIT) return@withContext current
        val info = installer.sessionInfo(record.sessionId) ?: return@withContext current
        if (Build.VERSION.SDK_INT < 26 || !info.isSealed) {
            try {
                installer.commit(record.sessionId)
            } catch (failure: Exception) {
                if (Build.VERSION.SDK_INT < 26 || installer.sessionInfo(record.sessionId)?.isSealed != true) throw failure
            }
        }
        requireNotNull(journal.update(record.sessionId) {
            if (it.phase == InstallPhase.READY_TO_COMMIT) it.copy(phase = InstallPhase.COMMITTED) else it
        })
    }

    private suspend fun awaitTerminal(record: InstallRecord, autoOpen: Boolean): InstallRecord {
        var mayAutoOpen = autoOpen
        val updates = InstallEvents.events.onStart { emit(record.sessionId) }.mapNotNull { id ->
            journal.read()?.takeIf { id == record.sessionId && it.sessionId == id }
        }.distinctUntilChanged()
        suspend fun waitForCallback() = updates.first { current ->
            if (current.phase == InstallPhase.PENDING_USER) {
                setAwaitingUser(true)
                if (mayAutoOpen && activityResumed) offerConfirmation(current)
                mayAutoOpen = false
            }
            current.phase >= InstallPhase.TERMINAL
        }
        val exists = withContext(Dispatchers.IO) { installer.sessionInfo(record.sessionId) != null }
        if (exists) return waitForCallback()
        // PackageInstaller can remove the session just before delivering its last broadcast.
        return withTimeoutOrNull(3_000) { waitForCallback() }
            ?: throw IOException("The system install session is no longer available")
    }

    private fun continueInstall() {
        val data = (state.value.screen as? Screen.Installing)?.data ?: return
        if (!data.awaitingUser || !activityResumed) return
        journal.read()?.takeIf { it.phase == InstallPhase.PENDING_USER }?.let(::offerConfirmation)
    }

    private fun offerConfirmation(record: InstallRecord) {
        val uri = record.confirmationUri ?: return
        val intent = runCatching { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull()
        if (activityResumed && intent != null) emit(Effect.ConfirmInstall(record.sessionId, intent))
    }

    private fun markAwaitingUser() {
        if (journal.read()?.phase == InstallPhase.PENDING_USER) setAwaitingUser(true)
    }

    private fun setAwaitingUser(awaiting: Boolean) {
        mutableState.update { state ->
            val data = (state.screen as? Screen.Installing)?.data ?: return@update state
            if (data.step != InstallStep.CONFIRMING) state else state.copy(screen = Screen.Installing(data.copy(awaitingUser = awaiting)))
        }
    }

    private suspend fun reopen(record: InstallRecord): LoadedPackage = withContext(Dispatchers.IO) {
        val coroutine = currentCoroutineContext()
        loader.restore(cacheFolder(record), record.filename, record.mime, coroutine::ensureActive)
    }

    private suspend fun reopenOrNull(record: InstallRecord): LoadedPackage? = try {
        reopen(record)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private suspend fun copyObb(archive: LoadedPackage?, header: PackageHeader): ObbResult? {
        val uncopied = ObbResult.Uncopied("Android/obb/${header.packageName}/")
        if (archive == null) return uncopied
        val bytes = archive.expansions.sumOf { it.entry.size }
        showStep(header, InstallStep.COPYING_OBB, bytes)
        val mayWrite = Build.VERSION.SDK_INT >= 30 || hasLegacyStorage() || awaitObbPermission()
        if (mayWrite) {
            try {
                withContext(Dispatchers.IO) {
                    val coroutine = currentCoroutineContext()
                    obbCopier.copyInstalled(archive, coroutine::ensureActive, ::advance)
                }
                return null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showStep(header, InstallStep.COPYING_OBB, bytes)
            }
        }
        return try {
            val path = withContext(Dispatchers.IO) {
                val coroutine = currentCoroutineContext()
                obbCopier.copyDownloads(archive, coroutine::ensureActive, ::advance)
            }
            ObbResult.Downloads(path)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            uncopied
        }
    }

    private suspend fun awaitObbPermission(): Boolean {
        val response = CompletableDeferred<Boolean>()
        obbPermission = response
        val showing = (state.value.screen as Screen.Installing).data
        setScreen(Screen.Installing(showing.copy(obbAccess = ObbAccess.LEGACY_STORAGE)))
        return try {
            response.await()
        } finally {
            obbPermission = null
            setScreen(Screen.Installing(showing))
        }
    }

    private suspend fun complete(record: InstallRecord, folder: File, obb: ObbResult?, header: PackageHeader) {
        val finished = record.copy(
            phase = InstallPhase.COMPLETE, confirmationUri = null,
            obbPath = (obb as? ObbResult.Downloads)?.path, obbUncopied = obb is ObbResult.Uncopied,
        )
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching { journal.save(finished) }.onFailure {
                Log.e("InstallerViewModel", "Could not save the completed install", it)
            }
            folder.deleteRecursively()
            if (finished.statusCode != PackageInstaller.STATUS_FAILURE_ABORTED) runCatching {
                preferences.add(RecentInstall(
                    finished.packageName, finished.appName, AppVersion(finished.versionCode, finished.versionName).label,
                    System.currentTimeMillis(), finished.statusCode == PackageInstaller.STATUS_SUCCESS,
                ))
            }
        }
        mutableEffect.update { if (it is Effect.ConfirmInstall || it == Effect.ObbPermission) null else it }
        showResult(finished, header)
    }

    private suspend fun failLocally(folder: File, header: PackageHeader, status: InstallStatus, message: String?) {
        val record = journal.read()?.takeIf { it.cacheId == folder.name }
        val code = if (status == InstallStatus.ABORTED) PackageInstaller.STATUS_FAILURE_ABORTED
        else PackageInstaller.STATUS_FAILURE
        if (record != null) {
            if (record.phase == InstallPhase.WRITING || record.phase == InstallPhase.READY_TO_COMMIT) {
                withContext(Dispatchers.IO) {
                    val info = installer.sessionInfo(record.sessionId)
                    if (record.phase == InstallPhase.WRITING ||
                        (Build.VERSION.SDK_INT >= 26 && info?.isSealed == false)
                    ) installer.abandon(record.sessionId)
                }
            }
            val finalCode = record.statusCode ?: code
            val result = record.copy(statusCode = finalCode, message = record.message ?: message)
            val obb = if (finalCode == PackageInstaller.STATUS_SUCCESS && record.hasObb) {
                ObbResult.Uncopied("Android/obb/${record.packageName}/")
            } else null
            complete(result, folder, obb, header)
        } else {
            withContext(Dispatchers.IO) { folder.deleteRecursively() }
            setScreen(Screen.Result(ResultData(status, header, diagnostics = Diagnostics(code, message, emptyList(), deviceSpec(app)))))
        }
    }

    private fun showResult(record: InstallRecord, header: PackageHeader = record.header()) {
        val status = InstallStatus.fromCode(record.statusCode ?: PackageInstaller.STATUS_FAILURE)
        val obb = record.obbPath?.let { ObbResult.Downloads(it) }
            ?: if (record.obbUncopied) ObbResult.Uncopied("Android/obb/${record.packageName}/") else null
        setScreen(Screen.Result(ResultData(
            status = status,
            header = header,
            diagnostics = Diagnostics(record.statusCode, record.message, record.selected.values.toList(), deviceSpec(app)),
            canOpen = status == InstallStatus.SUCCESS && launchIntent(record.packageName) != null,
            obbResult = obb,
        )))
    }

    private fun InstallRecord.header() = PackageHeader(
        appName, packageName, AppVersion(versionCode, versionName), PackageFormat.valueOf(format), hasObb = hasObb,
    )

    private fun cacheFolder(record: InstallRecord): File = File(cache, UUID.fromString(record.cacheId).toString())

    private fun showStep(header: PackageHeader, step: InstallStep, total: Long? = null) =
        setScreen(Screen.Installing(InstallData(header, step, TransferProgress(total = total))))

    private fun advance(bytes: Long) {
        mutableState.update { state ->
            val installing = (state.screen as? Screen.Installing)?.data ?: return@update state
            state.copy(screen = Screen.Installing(installing.copy(progress = installing.progress.copy(copied = bytes))))
        }
    }

    private fun cancelInstall() {
        val data = (state.value.screen as? Screen.Installing)?.data ?: return
        if (data.step == InstallStep.WRITING) {
            cancelRequested = true
            installJob?.cancel()
        } else {
            emit(Effect.LeaveInstall)
        }
    }

    private fun uninstall() {
        val data = (state.value.screen as? Screen.Result)?.data ?: return
        if (data.status == InstallStatus.CONFLICT) data.header?.let { emit(Effect.Uninstall(it.packageName)) }
    }

    private fun home() {
        if (state.value.screen is Screen.Installing) {
            emit(Effect.LeaveInstall)
            return
        }
        readJob?.cancel()
        releaseLoaded()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { journal.clearCompleted() }
            setScreen(Screen.Home())
            refreshRecent()
        }
    }

    override fun onCleared() {
        loaded?.snapshot?.parentFile?.deleteRecursively()
        super.onCleared()
    }

    private fun releaseLoaded() {
        val directory = loaded?.snapshot?.parentFile
        loaded = null
        if (directory != null) viewModelScope.launch(Dispatchers.IO) { directory.deleteRecursively() }
    }

    private fun refreshRecent() {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                preferences.recent().map { entry ->
                    val icon = runCatching { app.packageManager.getApplicationIcon(entry.packageName).toBitmap(128, 128) }.getOrNull()
                    RecentItem(entry, icon)
                }
            }
            mutableState.update { state -> if (state.screen is Screen.Home) state.copy(screen = Screen.Home(items)) else state }
        }
    }

    private fun clearCache() {
        if (state.value.screen !is Screen.Home || installJob?.isActive == true) return
        val previous = cacheCleanup
        val reading = readJob
        cacheCleanup = viewModelScope.launch {
            initialization.join()
            previous?.join()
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
}
