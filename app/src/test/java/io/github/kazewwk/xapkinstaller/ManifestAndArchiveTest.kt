package io.github.kazewwk.xapkinstaller

import io.github.kazewwk.xapkinstaller.core.archive.ApkManifestFallback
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ManifestAndArchiveTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun manifestV1ContainsMetadataAndExpansion() {
        val manifest = requireNotNull(XapkManifest.parse("""
            {
                "package_name": "com.example.game",
                "name": "Game",
                "version_code": "42",
                "version_name": "1.2",
                "min_sdk_version": "26",
                "target_sdk_version": 34,
                "expansions": [{
                    "file": "data.obb",
                    "install_path": "Android/obb/com.example.game/main.42.com.example.game.obb"
                }]
            }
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

    @Test fun manifestV2ContainsSplitIds() {
        val manifest = requireNotNull(XapkManifest.parse("""
            {"split_apks":[{"file":"nested/core.apk","id":"base"},{"file":"zh.apk","id":"config.zh_CN"}]}
        """.trimIndent()))
        assertEquals(listOf("base", "config.zh_CN"), manifest.splits.map { it.id })
        assertEquals("nested/core.apk", manifest.splits.first().file)
    }

    @Test fun missingAndMalformedFieldsCanFallBackIndependently() {
        val manifest = requireNotNull(XapkManifest.parse("""
            {"name":"Label","version_code":"broken","min_sdk_version":null,
             "target_sdk_version":[],"split_apks":[{},{"file":"layout.apk"}],"expansions":false}
        """.trimIndent()))
        assertEquals("Label", manifest.name)
        assertNull(manifest.packageName)
        assertNull(manifest.versionCode)
        assertNull(manifest.versionName)
        assertNull(manifest.minSdk)
        assertNull(manifest.targetSdk)
        assertNull(manifest.splits.single().id)
        assertTrue(manifest.expansions.isEmpty())
    }

    @Test fun invalidJsonHasNoMetadata() {
        assertNull(XapkManifest.parse("{"))
        assertNull(XapkManifest.parse("[]"))
        assertNull(XapkManifest.parse(""))
    }

    @Test fun syntheticXapkSelectsBaseArm64ClosestDensityZhAndEn() {
        val ids = listOf(
            "base", "config.arm64_v8a", "config.armeabi_v7a", "config.xhdpi", "config.xxhdpi",
            "config.xxxhdpi", "config.zh_CN", "config.en", "config.fr",
        )
        val paths = ids.associateWith { id -> if (id == "base") "payload.apk" else "splits/$id.apk" }
        val declared = ids.joinToString { id -> """{"file":"${paths.getValue(id)}","id":"$id"}""" }
        val manifest = """{"package_name":"com.example.game","split_apks":[$declared]}"""
        val archive = zip(
            *paths.map { (id, path) -> path to "apk for $id" }.toTypedArray(),
            "manifest.json" to manifest,
            "icon.png" to "fixture icon",
            "Android/obb/com.example.game/main.42.com.example.game.obb" to "test data",
        )
        val baseFile = temporary.newFile()
        val index = ArchiveReader.inspect({ archive.inputStream() }, baseFile, "game.xapk", null, archive.size.toLong())
        assertEquals(PackageFormat.XAPK, index.format)
        assertEquals(12, index.entries.size)
        assertEquals("payload.apk", index.base.path)
        assertEquals("apk for base", baseFile.readText())
        assertArrayEquals("fixture icon".toByteArray(), index.icon)
        val expansion = index.obbEntries("com.example.game").single()
        assertEquals("main.42.com.example.game.obb", expansion.filename)
        assertEquals(9L, expansion.entry.size)
        val splits = SplitClassifier.classify(index)
        val spec = DeviceSpec(listOf("arm64-v8a", "armeabi-v7a"), 440, listOf("zh-CN", "ja"), 34)
        val selected = SplitSelector.recommended(splits, spec)
        val chosenIds = splits.filter { it.entry.path in selected }.map { it.id }
        assertEquals(listOf("base", "config.arm64_v8a", "config.xxhdpi", "config.zh_CN", "config.en"), chosenIds)
        assertTrue(!SplitSelector.abiMismatch(splits, selected, spec))
    }

    @Test fun lateManifestOverridesBaseApkFilename() {
        val archive = zip(
            "payload.apk" to "manifest base",
            "base.apk" to "filename base",
            "manifest.json" to """{"split_apks":[{"file":"payload.apk","id":"base"}]}""",
        )
        val file = temporary.newFile()
        val index = ArchiveReader.inspect({ archive.inputStream() }, file, "game.xapk", null, null)
        assertEquals("payload.apk", index.base.path)
        assertEquals("manifest base", file.readText())
    }

    @Test fun archiveUsesBaseApkThenPackageNameThenUniquePlainApk() {
        fun base(vararg files: Pair<String, String>): String {
            val archive = zip(*files)
            val file = temporary.newFile()
            return ArchiveReader.inspect({ archive.inputStream() }, file, "bundle.zip", null, null).base.path
        }
        val manifest = "manifest.json" to """{"package_name":"com.example.game"}"""
        assertEquals("base.apk", base(manifest, "com.example.game.apk" to "pkg", "base.apk" to "base"))
        assertEquals("com.example.game.apk", base("other.apk" to "other", "com.example.game.apk" to "pkg", manifest))
        assertEquals("single.apk", base("single.apk" to "base", "splits/split_config.en.apk" to "lang"))
    }

    @Test fun bundletoolSetUsesMastersAndFileQualifiers() {
        val archive = zip(
            "splits/base-master.apk" to "base",
            "splits/base-arm64_v8a.apk" to "arm64",
            "splits/camera-master.apk" to "feature",
            "splits/camera-zh.apk" to "feature language",
            "standalones/standalone.apk" to "standalone",
            "toc.pb" to "table",
        )
        val index = ArchiveReader.inspect({ archive.inputStream() }, temporary.newFile(), "bundle.apks", null, null)
        assertEquals("splits/base-master.apk", index.base.path)
        assertEquals(listOf("base", "config.arm64_v8a", "camera", "camera.config.zh"), SplitClassifier.classify(index).map { it.id })
    }

    @Test fun copyOnlyRequestedEntriesAndRejectMissingOnSecondPass() {
        val archive = zip("base.apk" to "base", "split_config.en.apk" to "language")
        val found = mutableListOf<Pair<String, String>>()
        ArchiveReader.visit({ archive.inputStream() }, setOf("split_config.en.apk")) { path, _, input ->
            found += path to input.readBytes().decodeToString()
        }
        assertEquals(listOf("split_config.en.apk" to "language"), found)
        assertThrows(ArchiveException::class.java) {
            ArchiveReader.visit({ archive.inputStream() }, setOf("missing.apk")) { _, _, _ -> }
        }
    }

    @Test fun readsHigherSdkWhenPackageManagerRefusesMetadata() {
        // Binary AndroidManifest.xml produced by aapt2 from an APK targeting and requiring API 37.
        val bytes = requireNotNull(javaClass.getResourceAsStream("/higher-sdk-android-manifest.axml"))
            .use { it.readBytes() }
        val apk = temporary.newFile("future.apk")
        ZipOutputStream(apk.outputStream()).use {
            it.putNextEntry(ZipEntry("AndroidManifest.xml"))
            it.write(bytes)
            it.closeEntry()
        }
        val manifest = requireNotNull(ApkManifestFallback.read(apk))
        assertEquals("io.example.futureapp", manifest.packageName)
        assertEquals("Future app", manifest.label)
        assertEquals(37, manifest.minSdk)
        assertEquals(37, manifest.targetSdk)
        assertEquals(51L, manifest.versionCode)
        assertEquals("5.1", manifest.versionName)
    }

    @Test fun encryptedApkmHasDedicatedError() {
        val problem = assertThrows(ArchiveException::class.java) {
            ArchiveReader.inspect({ "private".byteInputStream() }, temporary.newFile(), "app.apkm", null, null)
        }
        assertEquals(ReadProblem.ENCRYPTED_APKM, problem.problem)
    }

    @Test fun oneShotSourceIsCachedBeforeFirstRead() {
        val archive = zip("base.apk" to "base")
        var opens = 0
        val input = PackageInput({
            if (opens++ != 0) throw IOException("One-shot content provider")
            archive.inputStream()
        }, temporary.root, archive.size.toLong())
        assertArrayEquals(archive, input.openForInspection {}.use { it.readBytes() })
        assertArrayEquals(archive, input.open().use { it.readBytes() })
        assertEquals(2, opens)
    }

    @Test fun declaredExpansionUsesTargetNameAndRejectsForeignPaths() {
        val archive = zip(
            "manifest.json" to """{"expansions":[
                {"file":"data.obb","install_path":"/Android/obb/com.example.game/main.1.com.example.game.obb"},
                {"file":"other.obb","install_path":"Android/obb/com.other/other.obb"}
            ]}""",
            "base.apk" to "base", "data.obb" to "data", "other.obb" to "wrong target",
        )
        val index = ArchiveReader.inspect({ archive.inputStream() }, temporary.newFile(), "game.xapk", null, null)
        assertEquals(
            listOf("main.1.com.example.game.obb"),
            index.obbEntries("com.example.game").map { it.filename },
        )
    }

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val result = ByteArrayOutputStream()
        ZipOutputStream(result).use { archive ->
            files.forEach { (path, text) ->
                archive.putNextEntry(ZipEntry(path))
                archive.write(text.toByteArray())
                archive.closeEntry()
            }
        }
        return result.toByteArray()
    }
}
