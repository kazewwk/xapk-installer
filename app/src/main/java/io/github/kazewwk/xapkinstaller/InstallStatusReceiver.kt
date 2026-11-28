package io.github.kazewwk.xapkinstaller

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import androidx.core.content.IntentCompat
import io.github.kazewwk.xapkinstaller.core.install.InstallEvents
import io.github.kazewwk.xapkinstaller.core.install.InstallJournal

class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (sessionId < 0 || !intent.hasExtra(PackageInstaller.EXTRA_STATUS)) return
        val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            ?.toUri(Intent.URI_INTENT_SCHEME)
        val record = runCatching {
            InstallJournal(context).update(sessionId) { it.withCallback(code, message, confirmation) }
        }.onFailure { Log.e("InstallStatusReceiver", "Could not persist the installer callback", it) }.getOrNull()
        if (record != null) InstallEvents.publish(sessionId)
    }
}
