package io.github.kazewwk.xapkinstaller

import io.github.kazewwk.xapkinstaller.core.archive.ArchiveEntry
import io.github.kazewwk.xapkinstaller.core.device.AppVersion
import io.github.kazewwk.xapkinstaller.core.device.Check
import io.github.kazewwk.xapkinstaller.core.device.DeviceSpec
import io.github.kazewwk.xapkinstaller.core.device.InstalledApp
import io.github.kazewwk.xapkinstaller.core.device.SigningIdentity
import io.github.kazewwk.xapkinstaller.core.device.VersionRelation
import io.github.kazewwk.xapkinstaller.core.device.compareVersions
import io.github.kazewwk.xapkinstaller.core.device.preflight
import io.github.kazewwk.xapkinstaller.core.install.InstallStatus
import io.github.kazewwk.xapkinstaller.core.split.SplitApk
import io.github.kazewwk.xapkinstaller.core.split.SplitClassifier
import io.github.kazewwk.xapkinstaller.core.split.SplitSelector
import io.github.kazewwk.xapkinstaller.core.split.SplitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitAndPreflightTest {
    private val arm = DeviceSpec(listOf("arm64-v8a", "armeabi-v7a"), 440, listOf("zh-CN"), 34)

    @Test fun classifiesManifestIdsAndSplitFilenames() {
        val declared = SplitClassifier.classify(ArchiveEntry("alias.apk", 1), "config.arm64_v8a")
        val filename = split("split_config.arm64_v8a")
        assertEquals(SplitType.ABI, declared.type)
        assertEquals("arm64-v8a", declared.qualifier)
        assertEquals(declared.id, filename.id)
        assertEquals(declared.type, filename.type)
        assertEquals(SplitType.LANGUAGE, split("config.zh_CN").type)
        assertEquals("zh", split("config.zh_CN").qualifier)
        assertEquals("pt", split("config.pt_BR").qualifier)
        assertEquals(SplitType.UNKNOWN, split("config.unexpected").type)
    }

    @Test fun classifiesFeatureAndItsConfigs() {
        assertEquals(SplitType.FEATURE, split("camera").type)
        val feature = split("camera.config.xhdpi")
        assertEquals(SplitType.DENSITY, feature.type)
        assertEquals("xhdpi", feature.qualifier)
        assertEquals("camera", feature.feature)
        assertEquals(SplitType.ABI, split("camera.config.arm64_v8a").type)
    }

    @Test fun choosesOneArchitectureByDeviceOrder() {
        val apks = listOf("base", "config.arm64_v8a", "config.armeabi_v7a", "config.x86", "config.x86_64").map(::split)
        assertEquals(setOf("base", "config.arm64_v8a"), recommend(apks, arm))
        assertEquals(setOf("base", "config.armeabi_v7a"), recommend(apks, arm.copy(abis = listOf("armeabi-v7a", "armeabi"))))
        assertEquals(setOf("base", "config.x86_64"), recommend(apks, arm.copy(abis = listOf("x86_64", "x86"))))
    }

    @Test fun incompatibleArchitectureBlocksAndMatchingFallbackIsAllowed() {
        val apks = listOf("base", "config.armeabi_v7a").map(::split)
        assertEquals(setOf("base", "config.armeabi_v7a"), recommend(apks, arm))
        val intel = arm.copy(abis = listOf("x86_64", "x86"))
        val selected = SplitSelector.recommended(apks, intel)
        assertTrue(SplitSelector.abiMismatch(apks, selected, intel))
        assertFalse(SplitSelector.abiMismatch(listOf(split("base")), setOf("base.apk"), intel))
    }

    @Test fun choosesClosestDensityAtOrAboveDeviceAndKeepsNodpi() {
        val apks = listOf("base", "config.hdpi", "config.xhdpi", "config.xxhdpi", "config.xxxhdpi", "config.nodpi").map(::split)
        assertEquals(setOf("base", "config.xxhdpi", "config.nodpi"), recommend(apks, arm))
        assertEquals(setOf("base", "config.xxxhdpi", "config.nodpi"), recommend(apks, arm.copy(densityDpi = 720)))
        assertEquals(setOf("base", "config.nodpi"), recommend(listOf(split("base"), split("config.nodpi")), arm))
    }

    @Test fun choosesDeviceLanguagesPlusEnglishAndAllWhenThereIsNoMatch() {
        val apks = listOf("base", "config.zh_CN", "config.zh_TW", "config.en", "config.fr", "config.es").map(::split)
        val selected = recommend(apks, arm.copy(languages = listOf("zh-CN", "fr-CA")))
        assertEquals(setOf("base", "config.zh_CN", "config.zh_TW", "config.en", "config.fr"), selected)
        assertEquals(
            setOf("base", "config.zh_CN", "config.zh_TW", "config.fr", "config.es"),
            recommend(apks.filter { it.qualifier != "en" }, arm.copy(languages = listOf("ja"))),
        )
    }

    @Test fun choosesCompatibleFeatureConfigsAndUnknowns() {
        val apks = listOf(
            "base", "config.arm64_v8a", "camera", "camera.config.arm64_v8a", "camera.config.armeabi_v7a",
            "camera.config.xxhdpi", "camera.config.zh_CN", "config.unexpected",
        ).map(::split)
        assertEquals(
            setOf("base", "config.arm64_v8a", "camera", "camera.config.arm64_v8a", "camera.config.xxhdpi",
                "camera.config.zh_CN", "config.unexpected"),
            recommend(apks, arm),
        )
        assertFalse(SplitSelector.abiMismatch(apks, setOf("base.apk", "config.arm64_v8a.apk"), arm))
    }

    @Test fun mapsAllInstallerStatusesAndUnknownCode() {
        val statuses = mapOf(
            0 to InstallStatus.SUCCESS, 1 to InstallStatus.FAILURE, 2 to InstallStatus.BLOCKED,
            3 to InstallStatus.ABORTED, 4 to InstallStatus.INVALID, 5 to InstallStatus.CONFLICT,
            6 to InstallStatus.STORAGE, 7 to InstallStatus.INCOMPATIBLE, 8 to InstallStatus.TIMEOUT,
            -77 to InstallStatus.FAILURE,
        )
        statuses.forEach { (code, status) -> assertEquals(status, InstallStatus.fromCode(code)) }
    }

    @Test fun comparesLongVersionCodes() {
        val modern = Int.MAX_VALUE.toLong() + 54
        assertEquals(VersionRelation.UPGRADE, compareVersions(modern, Int.MAX_VALUE.toLong()))
        assertEquals(VersionRelation.SAME, compareVersions(modern, modern))
        assertEquals(VersionRelation.DOWNGRADE, compareVersions(2, modern))
    }

    @Test fun preflightOrdersBlockingWarningsAndUpdate() {
        val previous = InstalledApp.Present(AppVersion(1, "1.0"), signer("old"))
        val report = preflight(arm, 35, true, previous, AppVersion(2, "2.0"), signer("new"), 100, 25, 200)
        assertEquals(listOf(Check.MIN_SDK, Check.ABI, Check.SIGNATURE, Check.SPACE, Check.UPDATE), report.checks)
        assertEquals(225L, report.requiredBytes)
    }

    @Test fun preflightAcceptsSignerLineageAndWarnsForDowngrade() {
        val previous = InstalledApp.Present(AppVersion(2, "2.0"), signer("old"))
        val report = preflight(
            arm, 24, false, previous, AppVersion(1, "1.0"), SigningIdentity(setOf("new"), setOf("old", "new")),
            100, 25, 225,
        )
        assertEquals(listOf(Check.DOWNGRADE), report.checks)
    }

    private fun signer(cert: String) = SigningIdentity(setOf(cert), setOf(cert))

    private fun split(id: String): SplitApk = SplitClassifier.classify(ArchiveEntry("$id.apk", 1), base = id == "base")

    private fun recommend(apks: List<SplitApk>, device: DeviceSpec): Set<String> {
        val paths = SplitSelector.recommended(apks, device)
        return apks.filter { it.entry.path in paths }.map { it.id }.toSet()
    }
}
