package io.github.kazewwk.xapkinstaller

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: InstallerViewModel by viewModels()

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val data = result.data
            model.open(data?.data?.takeIf(::isReadableUri), data?.flags ?: 0)
        }
    }
    private val confirmation = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.onConfirmationReturned()
    }
    private val uninstall = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.onUninstallResult(it.resultCode == RESULT_OK)
    }
    private val legacyObb = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        model.completeObbPermission(model.hasLegacyStorage())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) deliverInput(intent)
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
        deliverInput(intent)
    }

    override fun onResume() {
        super.onResume()
        model.onResume()
    }

    override fun onPause() {
        model.onPause()
        super.onPause()
    }

    private fun deliverInput(intent: Intent) {
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.takeIf(::isReadableUri)
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?.takeIf(::isReadableUri) ?: intent.clipData?.let { clip ->
                (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it).uri?.takeIf(::isReadableUri) }
            }
            else -> return
        }
        model.open(uri, intent.flags)
    }

    private fun isReadableUri(uri: Uri) =
        uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_FILE

    @Suppress("DEPRECATION")
    private fun handle(effect: Effect) {
        try {
            when (effect) {
                Effect.Browse -> picker.launch(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                )
                Effect.InstallPermission -> startActivity(if (Build.VERSION.SDK_INT >= 26) {
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, ownPackageUri())
                } else Intent(Settings.ACTION_SECURITY_SETTINGS))
                is Effect.ConfirmInstall -> confirmation.launch(effect.intent)
                is Effect.Uninstall -> uninstall.launch(
                    Intent(Intent.ACTION_UNINSTALL_PACKAGE, "package:${effect.packageName}".toUri())
                        .putExtra(Intent.EXTRA_RETURN_RESULT, true),
                )
                Effect.ObbPermission -> legacyObb.launch(arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ))
                Effect.LeaveInstall -> moveTaskToBack(true)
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
            model.onEffectFailed(effect)
        } catch (failure: SecurityException) {
            model.onEffectFailed(effect)
        }
    }

    private fun ownPackageUri() = "package:$packageName".toUri()
}
