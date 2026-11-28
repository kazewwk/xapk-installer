package io.github.kazewwk.xapkinstaller.core.manifest

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class ManifestSplit(val file: String, val id: String?)
data class ManifestExpansion(val file: String, val installPath: String?)

data class XapkManifest(
    val packageName: String? = null,
    val name: String? = null,
    val versionCode: Long? = null,
    val versionName: String? = null,
    val minSdk: Int? = null,
    val targetSdk: Int? = null,
    val splits: List<ManifestSplit> = emptyList(),
    val expansions: List<ManifestExpansion> = emptyList(),
) {
    companion object {
        fun parse(text: String): XapkManifest? {
            val root = try {
                Json.parseToJsonElement(text) as? JsonObject ?: return null
            } catch (_: SerializationException) {
                return null
            }

            return XapkManifest(
                packageName = root.text("package_name"),
                name = root.text("name"),
                versionCode = root.text("version_code")?.toLongOrNull()?.takeIf { it >= 0 },
                versionName = root.text("version_name"),
                minSdk = root.sdk("min_sdk_version"),
                targetSdk = root.sdk("target_sdk_version"),
                splits = root.objects("split_apks").mapNotNull { split ->
                    split.text("file")?.let { ManifestSplit(it, split.text("id")) }
                },
                expansions = root.objects("expansions").mapNotNull { expansion ->
                    expansion.text("file")?.let { ManifestExpansion(it, expansion.text("install_path")) }
                },
            )
        }
    }
}

private fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)

private fun JsonObject.sdk(key: String): Int? = text(key)?.toIntOrNull()?.takeIf { it > 0 }

private fun JsonObject.objects(key: String): List<JsonObject> =
    (get(key) as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
