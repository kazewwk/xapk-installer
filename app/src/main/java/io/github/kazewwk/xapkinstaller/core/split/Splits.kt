package io.github.kazewwk.xapkinstaller.core.split

import io.github.kazewwk.xapkinstaller.core.archive.ArchiveEntry
import io.github.kazewwk.xapkinstaller.core.archive.ArchiveIndex
import io.github.kazewwk.xapkinstaller.core.archive.safeArchivePath
import io.github.kazewwk.xapkinstaller.core.device.DeviceSpec
import java.util.Locale

enum class SplitType { BASE, FEATURE, ABI, DENSITY, LANGUAGE, UNKNOWN }

data class SplitApk(
    val entry: ArchiveEntry,
    val id: String,
    val type: SplitType,
    val qualifier: String? = null,
    val feature: String? = null,
)

object SplitClassifier {
    private val abis = setOf("armeabi_v7a", "arm64_v8a", "x86", "x86_64", "armeabi", "mips", "mips64")
    internal val densities = mapOf(
        "ldpi" to 120, "mdpi" to 160, "tvdpi" to 213, "hdpi" to 240,
        "xhdpi" to 320, "xxhdpi" to 480, "xxxhdpi" to 640,
    )
    private val language = Regex("^([a-z]{2,3})(?:[_-]r?(?:[a-z]{2}|[0-9]{3}))?$")

    fun classify(index: ArchiveIndex): List<SplitApk> {
        val declared = index.manifest?.splits.orEmpty().mapNotNull { split ->
            val path = safeArchivePath(split.file)
            val id = split.id
            if (path == null || id == null) null else path to id
        }.toMap()
        val bundletool = index.base.path == "splits/base-master.apk"
        val apks = if (bundletool) {
            // When a device-independent set also includes standalones, only its split set belongs in this session.
            index.apks.filter { it.path.startsWith("splits/") }
        } else index.apks
        return apks.map { entry ->
            val id = declared[entry.path] ?: if (bundletool) bundletoolId(entry.filename) else null
            classify(entry, id, entry.path == index.base.path)
        }
    }

    fun classify(entry: ArchiveEntry, declaredId: String? = null, base: Boolean = false): SplitApk {
        val stem = entry.filename.substringBeforeLast('.')
        val id = declaredId ?: stem.removePrefix("split_")
        val key = id.lowercase(Locale.ROOT)
        if (base) return SplitApk(entry, "base", SplitType.BASE)

        val marker = key.indexOf(".config.")
        val feature = if (marker > 0) key.substring(0, marker) else null
        val config = when {
            key.startsWith("config.") -> key.removePrefix("config.")
            feature != null -> key.substring(marker + ".config.".length)
            else -> return SplitApk(entry, id, SplitType.FEATURE)
        }
        return when {
            config in abis -> SplitApk(entry, id, SplitType.ABI, config.replace("arm64_v8a", "arm64-v8a").replace("armeabi_v7a", "armeabi-v7a"), feature)
            config in densities || config == "nodpi" -> SplitApk(entry, id, SplitType.DENSITY, config, feature)
            language.matches(config) ->
                SplitApk(entry, id, SplitType.LANGUAGE, language.matchEntire(config)?.groupValues?.get(1), feature)
            else -> SplitApk(entry, id, SplitType.UNKNOWN, config, feature)
        }
    }

    private fun bundletoolId(filename: String): String {
        val stem = filename.substringBeforeLast('.')
        if (stem.endsWith("-master")) return stem.removeSuffix("-master")
        val module = stem.substringBefore('-')
        val config = stem.substringAfter('-', "")
        if (config.isEmpty()) return stem
        return if (module == "base") "config.$config" else "$module.config.$config"
    }
}

object SplitSelector {
    fun recommended(splits: List<SplitApk>, device: DeviceSpec): Set<String> {
        val preferredAbi = matchingAbi(splits, device)
        val languages = device.languages.map { it.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT) }
            .toSet() + "en"
        val selected = linkedSetOf<String>()
        for (group in splits.groupBy(SplitApk::feature).values) {
            group.filter { it.type in alwaysSelected }.mapTo(selected) { it.entry.path }
            group.firstOrNull { it.type == SplitType.ABI && it.qualifier == preferredAbi }
                ?.let { selected.add(it.entry.path) }

            val densities = group.filter { it.type == SplitType.DENSITY }
            val dpi = densities.filter { it.qualifier in SplitClassifier.densities }
                .sortedBy { SplitClassifier.densities[it.qualifier] }
            val closest = dpi.firstOrNull { requireNotNull(SplitClassifier.densities[it.qualifier]) >= device.densityDpi }
                ?: dpi.lastOrNull()
            closest?.let { selected.add(it.entry.path) }
            densities.filter { it.qualifier == "nodpi" }.mapTo(selected) { it.entry.path }

            val languageSplits = group.filter { it.type == SplitType.LANGUAGE }
            languageSplits.filter { it.qualifier in languages }.ifEmpty { languageSplits }
                .mapTo(selected) { it.entry.path }
        }
        return selected
    }

    fun abiMismatch(splits: List<SplitApk>, selected: Set<String>, device: DeviceSpec): Boolean {
        val active = splits.filter { split ->
            split.feature == null || splits.any {
                it.type == SplitType.FEATURE && it.id.equals(split.feature, true) && it.entry.path in selected
            }
        }
        val requiredGroups = active.filter { it.type == SplitType.ABI }.map { it.feature }.toSet()
        val selectedAbis = active.filter { it.type == SplitType.ABI && it.entry.path in selected }
        return requiredGroups.isNotEmpty() && device.abis.none { abi ->
            selectedAbis.filter { it.qualifier == abi }.map { it.feature }.toSet().containsAll(requiredGroups)
        }
    }

    private fun matchingAbi(splits: List<SplitApk>, device: DeviceSpec): String? {
        val groups = splits.filter { it.type == SplitType.ABI }.groupBy(SplitApk::feature).values
        return device.abis.firstOrNull { abi -> groups.all { group -> group.any { it.qualifier == abi } } }
    }

    private val alwaysSelected = setOf(SplitType.BASE, SplitType.FEATURE, SplitType.UNKNOWN)
}
