package io.github.kazewwk.xapkinstaller.core.install

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException

@Serializable
internal enum class InstallPhase { WRITING, READY_TO_COMMIT, COMMITTED, PENDING_USER, TERMINAL, COMPLETE }

@Serializable
internal data class InstallRecord(
    val sessionId: Int,
    val phase: InstallPhase,
    val cacheId: String,
    val filename: String,
    val mime: String?,
    val appName: String,
    val packageName: String,
    val versionCode: Long,
    val versionName: String?,
    val format: String,
    val hasObb: Boolean,
    val selected: Map<String, String>,
    val statusCode: Int? = null,
    val message: String? = null,
    val confirmationUri: String? = null,
    val obbPath: String? = null,
    val obbUncopied: Boolean = false,
) {
    fun withCallback(code: Int, statusMessage: String?, confirmation: String?): InstallRecord {
        if (phase == InstallPhase.WRITING || phase >= InstallPhase.TERMINAL) return this
        if (code == -1) {
            if (confirmation == null) return this
            return copy(phase = InstallPhase.PENDING_USER, confirmationUri = confirmation)
        }
        return copy(
            phase = InstallPhase.TERMINAL, statusCode = code, message = statusMessage,
            confirmationUri = null,
        )
    }
}

internal class InstallJournal(context: Context) {
    private val preferences = context.getSharedPreferences("install_session", Context.MODE_PRIVATE)

    fun read(): InstallRecord? = synchronized(lock) { readStored() }

    fun save(record: InstallRecord) = synchronized(lock) { write(record) }

    fun update(sessionId: Int, change: (InstallRecord) -> InstallRecord): InstallRecord? = synchronized(lock) {
        val old = readStored()?.takeIf { it.sessionId == sessionId } ?: return null
        val next = change(old)
        if (next != old) write(next)
        next
    }

    fun clearCompleted() = synchronized(lock) {
        if (readStored()?.phase == InstallPhase.COMPLETE) {
            if (!preferences.edit().remove(KEY).commit()) throw IOException("Could not clear the install record")
        }
    }

    private fun readStored(): InstallRecord? = preferences.getString(KEY, null)?.let { value ->
        runCatching { json.decodeFromString<InstallRecord>(value) }.getOrNull()
    }

    private fun write(record: InstallRecord) {
        if (!preferences.edit().putString(KEY, json.encodeToString(record)).commit()) {
            throw IOException("Could not save the install record")
        }
    }

    private companion object {
        const val KEY = "record"
        val lock = Any()
        val json = Json { ignoreUnknownKeys = true }
    }
}
