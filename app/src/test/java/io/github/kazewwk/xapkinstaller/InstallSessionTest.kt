package io.github.kazewwk.xapkinstaller

import io.github.kazewwk.xapkinstaller.core.install.InstallPhase
import io.github.kazewwk.xapkinstaller.core.install.InstallRecord
import io.github.kazewwk.xapkinstaller.core.install.StagedApk
import io.github.kazewwk.xapkinstaller.core.install.knownTotalSize
import io.github.kazewwk.xapkinstaller.core.install.stageApks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException

class InstallSessionTest {
    @Test fun setsTotalSizeOnlyWhenAllLengthsAreKnown() {
        assertEquals(42L, knownTotalSize(listOf(23L, 19L)))
        assertNull(knownTotalSize(listOf(23L, -1L)))
    }

    @Test fun eachStreamUsesDeclaredSizeAndClosesAfterFsyncBeforeCommit() {
        val events = mutableListOf<String>()
        val files = listOf(
            StagedApk("base.apk", 4) { "base".byteInputStream() },
            StagedApk("split_1.apk", 5) { "split".byteInputStream() },
        )
        stageApks(files, { name, size ->
            events.add("open $name $size")
            RecordingOutput(name, events)
        }, { stream ->
            val recording = stream as RecordingOutput
            events.add("fsync ${recording.name} ${recording.toString(Charsets.UTF_8.name())}")
        }, checkActive = {}, progress = {})
        events.add("commit")
        assertEquals(listOf(
            "open base.apk 4", "fsync base.apk base", "close base.apk",
            "open split_1.apk 5", "fsync split_1.apk split", "close split_1.apk", "commit",
        ), events)
    }

    @Test fun closesStreamWhenAnEntryLengthDiffers() {
        val events = mutableListOf<String>()
        assertThrows(IOException::class.java) {
            stageApks(listOf(StagedApk("base.apk", 5) { "base".byteInputStream() }), { name, size ->
                events.add("open $name $size")
                RecordingOutput(name, events)
            }, { events.add("fsync") }, checkActive = {}, progress = {})
        }
        assertEquals(listOf("open base.apk 5", "close base.apk"), events)
    }

    @Test fun callbackPreservesTerminalStatusAgainstALatePendingCallback() {
        val ready = InstallRecord(
            66, InstallPhase.READY_TO_COMMIT, "cache", "example.apk", null,
            "Example", "com.example.game", 42, "1.0", "APK", false, mapOf("example.apk" to "base"),
        )
        val pending = ready.withCallback(-1, null, "confirm")
        assertEquals(InstallPhase.PENDING_USER, pending.phase)
        assertEquals("confirm", pending.confirmationUri)
        val terminal = pending.withCallback(0, null, null)
        assertEquals(InstallPhase.TERMINAL, terminal.phase)
        assertEquals(0, terminal.statusCode)
        assertNull(terminal.confirmationUri)
        assertEquals(terminal, terminal.withCallback(-1, null, "late"))
    }

    private class RecordingOutput(val name: String, private val events: MutableList<String>) : ByteArrayOutputStream() {
        override fun close() { events.add("close $name") }
    }
}
