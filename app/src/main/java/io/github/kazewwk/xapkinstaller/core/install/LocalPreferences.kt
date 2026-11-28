package io.github.kazewwk.xapkinstaller.core.install

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class RecentInstall(
    val packageName: String,
    val name: String,
    val version: String,
    val timestamp: Long,
    val success: Boolean,
)

class LocalPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("installer", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    var dynamicColors: Boolean
        get() = preferences.getBoolean("dynamic_colors", true)
        set(enabled) = preferences.edit { putBoolean("dynamic_colors", enabled) }

    fun recent(): List<RecentInstall> = runCatching {
        json.decodeFromString<List<RecentInstall>>(preferences.getString("recent", null) ?: "[]")
    }.getOrDefault(emptyList()).take(10)

    fun add(entry: RecentInstall) {
        val updated = (listOf(entry) + recent()).take(10)
        preferences.edit { putString("recent", json.encodeToString(updated)) }
    }
}
