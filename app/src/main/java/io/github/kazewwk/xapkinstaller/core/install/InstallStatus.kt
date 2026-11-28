package io.github.kazewwk.xapkinstaller.core.install

enum class InstallStatus {
    SUCCESS, ABORTED, BLOCKED, CONFLICT, INCOMPATIBLE, INVALID, STORAGE, TIMEOUT, FAILURE;

    companion object {
        fun fromCode(code: Int): InstallStatus = when (code) {
            0 -> SUCCESS
            2 -> BLOCKED
            3 -> ABORTED
            4 -> INVALID
            5 -> CONFLICT
            6 -> STORAGE
            7 -> INCOMPATIBLE
            8 -> TIMEOUT
            else -> FAILURE
        }
    }
}
