package io.github.kazewwk.xapkinstaller.core.archive

data class ObbEntry(val entry: ArchiveEntry, val filename: String)

private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)*")

fun ArchiveIndex.obbEntries(packageName: String): List<ObbEntry> {
    if (!packagePattern.matches(packageName)) return emptyList()
    val prefix = "Android/obb/$packageName/"
    val byPath = entries.associateBy(ArchiveEntry::path)

    val declared = manifest?.expansions.orEmpty().mapNotNull { expansion ->
        val entry = byPath[safeArchivePath(expansion.file)] ?: return@mapNotNull null
        val target = expansion.installPath?.trimStart('/')?.let(::safeArchivePath)
        val name = if (expansion.installPath == null) entry.filename else {
            target?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix) ?: return@mapNotNull null
        }
        if (isObbFilename(name)) ObbEntry(entry, name) else null
    }
    val discovered = entries.mapNotNull { entry ->
        if (!entry.path.startsWith(prefix)) return@mapNotNull null
        val name = entry.path.removePrefix(prefix)
        if (isObbFilename(name)) ObbEntry(entry, name) else null
    }
    return (declared + discovered).distinctBy(ObbEntry::filename).distinctBy { it.entry.path }
}

private fun isObbFilename(name: String) =
    safeArchivePath(name) == name && '/' !in name && name.endsWith(".obb", true)
