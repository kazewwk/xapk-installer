package io.github.kazewwk.xapkinstaller.core.device

data class DeviceSpec(
    val abis: List<String>,
    val densityDpi: Int,
    val languages: List<String>,
    val sdk: Int,
)
