package io.github.kazewwk.xapkinstaller

import io.github.kazewwk.xapkinstaller.core.archive.ApkManifest
import io.github.kazewwk.xapkinstaller.core.archive.ArchiveException
import io.github.kazewwk.xapkinstaller.core.archive.ArchiveReader
import io.github.kazewwk.xapkinstaller.core.archive.PackageFormat
import io.github.kazewwk.xapkinstaller.core.archive.PackageInput
import io.github.kazewwk.xapkinstaller.core.archive.ReadProblem
import io.github.kazewwk.xapkinstaller.core.archive.obbEntries
import io.github.kazewwk.xapkinstaller.core.device.DeviceSpec
import io.github.kazewwk.xapkinstaller.core.manifest.XapkManifest
import io.github.kazewwk.xapkinstaller.core.split.SplitClassifier
import io.github.kazewwk.xapkinstaller.core.split.SplitSelector
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ManifestAndArchiveTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun parsesV1WithBothNumberRepresentationsAndObbFields() {
        val manifest = requireNotNull(XapkManifest.parse("""
            {"package_name":"com.example.game","name":"Game","version_code":"42","version_name":"1.2",
             "min_sdk_version":26,"target_sdk_version":"34","expansions":[
               {"file":"data.obb","install_path":"Android/obb/com.example.game/main.42.com.example.game.obb"}
             ]}
        """.trimIndent()))
        assertEquals("com.example.game", manifest.packageName)
        assertEquals("Game", manifest.name)
        assertEquals(42L, manifest.versionCode)
        assertEquals("1.2", manifest.versionName)
        assertEquals(26, manifest.minSdk)
        assertEquals(34, manifest.targetSdk)
        assertTrue(manifest.splits.isEmpty())
        assertEquals("data.obb", manifest.expansions.single().file)
        assertEquals("Android/obb/com.example.game/main.42.com.example.game.obb", manifest.expansions.single().installPath)
    }

    @Test fun parsesV2AndFallsBackForMissingOrInvalidFields() {
        val manifest = requireNotNull(XapkManifest.parse("""
            {"version_code":2,"min_sdk_version":"24","target_sdk_version":[],
             "split_apks":[{},{"file":"nested/core.apk","id":"base"},{"file":"locale.apk"}],"expansions":false}
        """.trimIndent()))
        assertNull(manifest.packageName)
        assertEquals(2L, manifest.versionCode)
        assertEquals(24, manifest.minSdk)
        assertNull(manifest.targetSdk)
        assertEquals(listOf("base", null), manifest.splits.map { it.id })
        assertTrue(manifest.expansions.isEmpty())
        assertNull(XapkManifest.parse("{"))
        assertNull(XapkManifest.parse("[]"))
    }

    @Test fun snapshotOpensInputOnceAndReportedBytesMatchFixedBufferCopy() {
        val bytes = ByteArray(150_000) { it.toByte() }
        val progress = mutableListOf<Long>()
        var opens = 0
        val file = PackageInput.cache(temporary.newFolder(), bytes.size.toLong(), {
            if (++opens != 1) throw IOException("The provider supports one open")
            bytes.inputStream()
        }, progress::add, availableBytes = 160_000)
        assertEquals(1, opens)
        assertEquals(listOf(65_536L, 131_072L, 150_000L), progress)
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test fun checksSpaceBeforeOpenAndRemovesPartialSnapshot() {
        val directory = temporary.newFolder()
        var opened = false
        val insufficient = assertThrows(ArchiveException::class.java) {
            PackageInput.cache(directory, 120, {
                opened = true
                ByteArray(120).inputStream()
            }, {}, availableBytes = 100)
        }
        assertFalse(opened)
        assertEquals(ReadProblem.CACHE_SPACE, insufficient.problem)
        val unknown = assertThrows(ArchiveException::class.java) {
            PackageInput.cache(directory, null, { ByteArray(101).inputStream() }, {}, availableBytes = 100)
        }
        assertEquals(ReadProblem.CACHE_SPACE, unknown.problem)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun cleansSnapshotWhenContentProviderFailsDuringCopy() {
        val directory = temporary.newFolder()
        val interrupted = object : InputStream() {
            override fun read() = throw IOException("Provider stopped delivering data")
        }
        assertThrows(IOException::class.java) {
            PackageInput.cache(directory, null, { interrupted }, {}, availableBytes = 50_000)
        }
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun syntheticXapkReadsCanonicalApkIdentityAndRetainsAllNonAbiSplits() {
        val directory = temporary.newFolder()
        val source = FileFixture(directory, zip(
            "claimed_base.apk" to apk("config.arm64_v8a"),
            "payload.apk" to apk(),
            "old_arm.apk" to apk("config.armeabi_v7a"),
            "lowdpi.apk" to apk("config.xhdpi"),
            "highdpi.apk" to apk("config.xxhdpi"),
            "chinese.apk" to apk("config.zh_CN"),
            "french.apk" to apk("config.fr"),
            "manifest.json" to """{"package_name":"spoof","version_code":999,
                 "split_apks":[{"file":"claimed_base.apk","id":"base"},{"file":"payload.apk","id":"anything"}]}
            """.trimIndent().toByteArray(),
        ))
        val index = ArchiveReader.inspect(source.snapshot, source.base, "game.xapk", null)
        assertEquals(PackageFormat.XAPK, index.format)
        assertEquals("payload.apk", index.base.path)
        assertEquals("com.example.game", index.apkManifests.getValue(index.base.path).packageName)
        assertEquals(42L, index.apkManifests.getValue(index.base.path).versionCode)
        assertArrayEquals(apk(), source.base.readBytes())
        val splits = SplitClassifier.classify(index)
        val selected = SplitSelector.recommended(splits, DeviceSpec(listOf("arm64-v8a", "armeabi-v7a"), 440, listOf("zh-CN"), 34))
        assertEquals(
            setOf("base", "config.arm64_v8a", "config.xhdpi", "config.xxhdpi", "config.zh_CN", "config.fr"),
            splits.filter { it.entry.path in selected }.map { it.id }.toSet(),
        )
        var reopenedBytes = 0
        ArchiveReader.visit(source.snapshot, listOf(index.base)) { _, input -> reopenedBytes = input.readBytes().size }
        assertEquals(source.base.length().toInt(), reopenedBytes)
    }

    @Test fun acceptsSingleApkXapkV1SaiApksAndPlaintextApkm() {
        for (record in listOf("meta.sai_v1.json", "meta.sai_v2.json")) {
            assertEquals(PackageFormat.APKS, inspect("sample.apks", zip(record to "{}".toByteArray(), "base.apk" to apk())).format)
        }
        assertEquals(PackageFormat.APK, inspect("unknown.bin", apk()).format)
        assertEquals(PackageFormat.XAPK, inspect("sample.xapk", zip(
            "manifest.json" to """{"package_name":"com.example.game","version_code":"42"}""".toByteArray(),
            "game.apk" to apk(),
        )).format)
        assertEquals(PackageFormat.APKM, inspect("sample.apkm", zip("info.json" to "{}".toByteArray(), "base.apk" to apk())).format)
        assertEquals(PackageFormat.ZIP, inspect("sample.zip", zip("payload.apk" to apk())).format)
    }

    @Test fun refusesBundletoolEvenWhenItContainsOnlyOneApkVariant() {
        val problem = assertThrows(ArchiveException::class.java) {
            inspect("sample.apks", zip("toc.pb" to byteArrayOf(1), "splits/base-master.apk" to apk()))
        }
        assertEquals(ReadProblem.BUNDLETOOL_SET, problem.problem)
    }

    @Test fun rejectsMissingOrAmbiguousBaseAndMixedIdentities() {
        assertEquals(ReadProblem.MISSING_BASE, assertThrows(ArchiveException::class.java) {
            inspect("missing.zip", zip("config.apk" to apk("config.zh")))
        }.problem)
        for (extra in listOf(
            apk(), apk("config.zh", packageName = "com.example.other"), apk("config.zh", versionCode = 43),
        )) {
            assertEquals(ReadProblem.INVALID_ARCHIVE, assertThrows(ArchiveException::class.java) {
                inspect("mixed.zip", zip("base.apk" to apk(), "extra.apk" to extra))
            }.problem)
        }
    }

    @Test fun rejectsDuplicateSplitIdentitiesAndConfigWithMissingOwner() {
        assertThrows(ArchiveException::class.java) {
            inspect("duplicates.zip", zip("base.apk" to apk(), "a.apk" to apk("config.zh"), "b.apk" to apk("config.zh")))
        }
        assertThrows(ArchiveException::class.java) {
            inspect("missing-module.zip", zip("base.apk" to apk(), "c.apk" to apk("camera.config.zh", configForSplit = "camera")))
        }
    }

    @Test fun requiresAnEncryptionMarkerToReportEncryptedApkm() {
        val unknown = assertThrows(ArchiveException::class.java) { inspect("sample.apkm", "private".toByteArray()) }
        assertEquals(ReadProblem.INVALID_ARCHIVE, unknown.problem)
        val encrypted = zip("base.apk" to apk()).apply { this[6] = (this[6].toInt() or 1).toByte() }
        val recognized = assertThrows(ArchiveException::class.java) { inspect("sample.apkm", encrypted) }
        assertEquals(ReadProblem.ENCRYPTED_APKM, recognized.problem)
    }

    @Test fun readsSplitDeclarationsFromActualBinaryManifestAttributes() {
        val base = apk(requiredSplitTypes = " base__density , base__lang ", isSplitRequired = true)
        val split = apk("config.zh", splitTypes = "base__lang")
        val archive = inspect("split.zip", zip("pkg.apk" to base, "x.apk" to split))
        val root = archive.apkManifests.getValue(archive.base.path)
        assertEquals(setOf("base__density", "base__lang"), root.requiredSplitTypes)
        assertTrue(root.isSplitRequired)
        assertEquals(setOf("base__lang"), archive.apkManifests.getValue("x.apk").splitTypes)
        assertFalse(SplitSelector.coversRequirements(SplitClassifier.classify(archive)))
    }

    @Test fun extractsOnlyObbEntriesForTheActualApkPackage() {
        val archive = inspect("data.xapk", zip(
            "base.apk" to apk(),
            "manifest.json" to """{"expansions":[
               {"file":"data.obb","install_path":"/Android/obb/com.example.game/main.42.com.example.game.obb"},
               {"file":"foreign.obb","install_path":"Android/obb/com.other/foreign.obb"}]}
            """.trimIndent().toByteArray(),
            "./data.obb" to "hello".toByteArray(),
            "foreign.obb" to "other".toByteArray(),
        ))
        assertEquals("main.42.com.example.game.obb", archive.obbEntries("com.example.game").single().filename)
        assertEquals(5L, archive.obbEntries("com.example.game").single().entry.size)
    }

    @Test fun readsRealAapt2ManifestCompiledForNewerSdk() {
        val bytes = requireNotNull(javaClass.getResourceAsStream("/higher-sdk-android-manifest.axml")).use { it.readBytes() }
        val manifest = requireNotNull(ApkManifest.parse(bytes))
        assertEquals("io.example.futureapp", manifest.packageName)
        assertEquals("Future app", manifest.label)
        assertEquals(37, manifest.minSdk)
        assertEquals(37, manifest.targetSdk)
        assertEquals(51L, manifest.versionCode)
        assertEquals("5.1", manifest.versionName)
    }

    private fun inspect(filename: String, data: ByteArray) = FileFixture(temporary.newFolder(), data).let {
        ArchiveReader.inspect(it.snapshot, it.base, filename, null)
    }

    private class FileFixture(directory: java.io.File, data: ByteArray) {
        val snapshot = directory.resolve("source.apk").apply { writeBytes(data) }
        val base = directory.resolve("base.apk")
    }

    private fun apk(
        split: String? = null,
        packageName: String = "com.example.game",
        versionCode: Int = 42,
        configForSplit: String? = null,
        requiredSplitTypes: String? = null,
        splitTypes: String? = null,
        isSplitRequired: Boolean = false,
    ): ByteArray {
        val attributes = buildMap {
            put("package", packageName)
            put("android:versionCode", versionCode.toString())
            put("android:versionName", "1.0")
            if (split != null) put("split", split)
            if (configForSplit != null) put("configForSplit", configForSplit)
            if (requiredSplitTypes != null) put("android:requiredSplitTypes", requiredSplitTypes)
            if (splitTypes != null) put("android:splitTypes", splitTypes)
            if (isSplitRequired) put("android:isSplitRequired", "true")
        }
        return zip("AndroidManifest.xml" to androidManifest(attributes))
    }

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray {
        val result = ByteArrayOutputStream()
        ZipOutputStream(result).use { archive ->
            files.forEach { (path, bytes) ->
                archive.putNextEntry(ZipEntry(path).apply { time = 0L })
                archive.write(bytes)
                archive.closeEntry()
            }
        }
        return result.toByteArray()
    }
}
