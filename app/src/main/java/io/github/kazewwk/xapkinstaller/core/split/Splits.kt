package io.github.kazewwk.xapkinstaller.core.split

import io.github.kazewwk.xapkinstaller.core.archive.ArchiveEntry
import io.github.kazewwk.xapkinstaller.core.archive.ArchiveIndex
import io.github.kazewwk.xapkinstaller.core.device.DeviceSpec
import java.util.Locale

enum class SplitType { BASE, FEATURE, ABI, DENSITY, LANGUAGE, UNKNOWN }

data class SplitApk(
    val entry: ArchiveEntry,
    val id: String,
    val type: SplitType,
    val qualifier: String? = null,
    val feature: String? = null,
    val splitTypes: Set<String> = emptySet(),
    val requiredSplitTypes: Set<String> = emptySet(),
    val isSplitRequired: Boolean = false,
)

object SplitClassifier {
    private val abis = mapOf(
        "armeabi" to "armeabi", "armeabi_v7a" to "armeabi-v7a", "arm64_v8a" to "arm64-v8a",
        "x86" to "x86", "x86_64" to "x86_64", "mips" to "mips", "mips64" to "mips64",
        "riscv64" to "riscv64",
    )
    private val densities = setOf("ldpi", "mdpi", "tvdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi", "nodpi")
    private val language = Regex("^[a-z]{2,3}(?:[_-]r?(?:[a-z]{2}|[0-9]{3}))?$")

    fun classify(index: ArchiveIndex): List<SplitApk> = index.apks.map { entry ->
        val manifest = index.apkManifests.getValue(entry.path)
        val classified = classify(entry, manifest.splitName, manifest.configForSplit, manifest.isFeatureSplit)
        classified.copy(
            splitTypes = manifest.splitTypes,
            requiredSplitTypes = manifest.requiredSplitTypes,
            isSplitRequired = manifest.isSplitRequired,
        )
    }

    internal fun classify(
        entry: ArchiveEntry,
        splitName: String?,
        owner: String? = null,
        isFeature: Boolean = false,
    ): SplitApk {
        if (splitName == null) return SplitApk(entry, "base", SplitType.BASE)
        if (isFeature) return SplitApk(entry, splitName, SplitType.FEATURE)
        val config = splitName.substringAfter(".config.", "").takeIf(String::isNotEmpty)
            ?: splitName.takeIf { it.startsWith("config.") }?.removePrefix("config.")
            ?: return SplitApk(entry, splitName, SplitType.FEATURE)
        val feature = owner ?: splitName.substringBefore(".config.", "").takeIf(String::isNotEmpty)
        val key = config.lowercase(Locale.ROOT)
        return when {
            key in abis -> SplitApk(entry, splitName, SplitType.ABI, abis.getValue(key), feature)
            key in densities -> SplitApk(entry, splitName, SplitType.DENSITY, key, feature)
            language.matches(key) -> SplitApk(entry, splitName, SplitType.LANGUAGE, key, feature)
            else -> SplitApk(entry, splitName, SplitType.UNKNOWN, key, feature)
        }
    }
}

object SplitSelector {
    fun recommended(splits: List<SplitApk>, device: DeviceSpec): Set<String> {
        val abiGroups = splits.filter { it.type == SplitType.ABI }.groupBy(SplitApk::feature)
        val compatible = device.abis.filter { abi ->
            abiGroups.values.all { group -> group.any { it.qualifier == abi } }
        }
        fun forAbi(abi: String?): List<SplitApk> =
            splits.filter { it.type != SplitType.ABI || it.qualifier == abi }

        val preferred = compatible.firstOrNull { coversRequirements(forAbi(it)) } ?: compatible.firstOrNull()
        return forAbi(preferred).mapTo(linkedSetOf()) { it.entry.path }
    }

    fun abiMismatch(splits: List<SplitApk>, selected: Set<String>): Boolean {
        val picked = splits.filter { it.entry.path in selected }
        val requiredGroups = splits.filter { it.type == SplitType.ABI }.map(SplitApk::feature).toSet()
        val pickedGroups = picked.filter { it.type == SplitType.ABI }.map(SplitApk::feature).toSet()
        return pickedGroups != requiredGroups || !coversRequirements(picked)
    }

    fun coversRequirements(splits: List<SplitApk>): Boolean {
        val required = splits.flatMap(SplitApk::requiredSplitTypes).toSet()
        val available = splits.flatMap(SplitApk::splitTypes).toSet()
        val needsSplit = splits.any(SplitApk::isSplitRequired)
        return available.containsAll(required) && (!needsSplit || splits.any { it.type != SplitType.BASE })
    }
}
