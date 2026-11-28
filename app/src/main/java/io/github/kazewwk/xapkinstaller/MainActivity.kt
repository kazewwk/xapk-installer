package io.github.kazewwk.xapkinstaller

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.kazewwk.xapkinstaller.ui.InstallerApp
import io.github.kazewwk.xapkinstaller.ui.ObbAccess
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: InstallerViewModel by viewModels()

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.open(uri)
    }
    private val uninstall = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.onUninstallResult(it.resultCode == RESULT_OK)
    }
    private val legacyObb = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        model.completeObbPermission(model.hasLegacyStorage())
    }
    private val manageObb = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.completeObbPermission(Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model.acceptInitialIntent(installationUri(intent))
        setContent {
            InstallerApp(model.state.collectAsStateWithLifecycle().value, onAction = model::act)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.effect.collect { effect ->
                    if (effect != null && model.takeEffect(effect)) handle(effect)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        installationUri(intent)?.let { model.open(it) }
    }

    override fun onResume() {
        super.onResume()
        model.onResume()
    }

    private fun installationUri(intent: Intent): Uri? {
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.data ?: intent.clipData?.let { clip ->
                    if (clip.itemCount > 0) clip.getItemAt(0).uri else null
                }
            else -> null
        }
        return uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT || it.scheme == ContentResolver.SCHEME_FILE }
    }

    @Suppress("DEPRECATION")
    private fun handle(effect: Effect) {
        try {
            when (effect) {
                Effect.Browse -> picker.launch(arrayOf("*/*"))
                Effect.InstallPermission -> startActivity(if (Build.VERSION.SDK_INT >= 26) {
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, ownPackageUri())
                } else Intent(Settings.ACTION_SECURITY_SETTINGS))
                is Effect.ConfirmInstall -> startActivity(effect.intent)
                is Effect.Uninstall -> uninstall.launch(
                    Intent(Intent.ACTION_UNINSTALL_PACKAGE, "package:${effect.packageName}".toUri())
                        .putExtra(Intent.EXTRA_RETURN_RESULT, true),
                )
                is Effect.ObbPermission -> when (effect.access) {
                    ObbAccess.LEGACY_STORAGE -> legacyObb.launch(arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    ))
                    ObbAccess.ALL_FILES -> if (Build.VERSION.SDK_INT >= 30) {
                        try {
                            manageObb.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, ownPackageUri()))
                        } catch (_: ActivityNotFoundException) {
                            manageObb.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                    } else model.completeObbPermission(false)
                }
                Effect.OpenPackage -> {
                    val launch = model.openTargetIntent() ?: throw ActivityNotFoundException()
                    startActivity(launch)
                }
                Effect.StorageSettings -> {
                    val fallback = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                    if (Build.VERSION.SDK_INT >= 25) {
                        try {
                            startActivity(Intent(StorageManager.ACTION_MANAGE_STORAGE))
                        } catch (_: ActivityNotFoundException) {
                            startActivity(fallback)
                        }
                    } else startActivity(fallback)
                }
                is Effect.ToastMessage -> Toast.makeText(this, effect.resource, Toast.LENGTH_SHORT).show()
            }
        } catch (failure: ActivityNotFoundException) {
            model.onEffectFailed(effect, failure)
        } catch (failure: SecurityException) {
            model.onEffectFailed(effect, failure)
        }
    }

    private fun ownPackageUri() = "package:$packageName".toUri()
}
