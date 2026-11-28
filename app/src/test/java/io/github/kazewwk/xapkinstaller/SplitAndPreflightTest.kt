package io.github.kazewwk.xapkinstaller

import io.github.kazewwk.xapkinstaller.core.archive.ArchiveEntry
import io.github.kazewwk.xapkinstaller.core.device.AppVersion
import io.github.kazewwk.xapkinstaller.core.device.Check
import io.github.kazewwk.xapkinstaller.core.device.DeviceSpec
import io.github.kazewwk.xapkinstaller.core.device.InstalledApp
import io.github.kazewwk.xapkinstaller.core.device.Severity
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

    @Test fun classifiesOnlyFromTheApkManifestAndKeepsFeatureIdentity() {
        val entry = ArchiveEntry("split_config.x86.apk", 1)
        val declared = SplitClassifier.classify(entry, "config.arm64_v8a")
        assertEquals(SplitType.ABI, declared.type)
        assertEquals("arm64-v8a", declared.qualifier)
        assertEquals(SplitType.BASE, SplitClassifier.classify(entry, null).type)
        assertEquals(SplitType.FEATURE, SplitClassifier.classify(entry, "camera.config.x86", isFeature = true).type)
        assertEquals(SplitType.LANGUAGE, split("config.zh_CN").type)
        assertEquals(SplitType.UNKNOWN, split("config.unexpected").type)
        assertEquals("camera", split("camera.config.xxhdpi").feature)
    }

    @Test fun keepsAllDensityLanguageFeatureAndUnknownConfigurations() {
        val ids = listOf(
            "base", "config.arm64_v8a", "config.x86_64", "config.mdpi", "config.xxhdpi", "config.nodpi",
            "config.zh_CN", "config.en", "config.fr", "camera", "camera.config.zh_CN", "config.unexpected",
        )
        val apks = ids.map(::split)
        assertEquals(ids.toSet() - "config.x86_64", recommendedIds(apks, arm))
        val intel = arm.copy(abis = listOf("x86_64", "x86"), densityDpi = 160, languages = listOf("ja"))
        assertEquals(ids.toSet() - "config.arm64_v8a", recommendedIds(apks, intel))
    }

    @Test fun choosesOneAbiAcrossBaseAndEveryFeature() {
        val apks = listOf(
            "base", "config.arm64_v8a", "config.armeabi_v7a", "camera", "camera.config.armeabi_v7a",
        ).map(::split)
        assertEquals(
            setOf("base", "config.armeabi_v7a", "camera", "camera.config.armeabi_v7a"),
            recommendedIds(apks, arm),
        )
        assertFalse(SplitSelector.abiMismatch(apks, SplitSelector.recommended(apks, arm)))
        val arm64Only = arm.copy(abis = listOf("arm64-v8a"))
        assertTrue(SplitSelector.abiMismatch(apks, SplitSelector.recommended(apks, arm64Only)))
    }

    @Test fun choosesAnAbiThatCoversRequiredSplitTypes() {
        val base = split("base").copy(requiredSplitTypes = setOf("base__abi"), isSplitRequired = true)
        val arm64 = split("config.arm64_v8a")
        val armv7 = split("config.armeabi_v7a").copy(splitTypes = setOf("base__abi"))
        val apks = listOf(base, arm64, armv7)
        assertFalse(SplitSelector.coversRequirements(listOf(base)))
        assertFalse(SplitSelector.coversRequirements(listOf(base, arm64)))
        assertTrue(SplitSelector.coversRequirements(apks))
        assertEquals(setOf("base", "config.armeabi_v7a"), recommendedIds(apks, arm))
    }

    @Test fun splitRequiredNeedsAtLeastOneOtherInstalledApk() {
        val base = split("base").copy(isSplitRequired = true)
        assertFalse(SplitSelector.coversRequirements(listOf(base)))
        assertTrue(SplitSelector.coversRequirements(listOf(base, split("config.fr"))))
    }

    @Test fun mapsAllAndroidInstallStatusesAndUnknownCode() {
        val expected = listOf(
            InstallStatus.SUCCESS, InstallStatus.FAILURE, InstallStatus.BLOCKED, InstallStatus.ABORTED,
            InstallStatus.INVALID, InstallStatus.CONFLICT, InstallStatus.STORAGE, InstallStatus.INCOMPATIBLE,
            InstallStatus.TIMEOUT,
        )
        expected.forEachIndexed { code, status -> assertEquals(status, InstallStatus.fromCode(code)) }
        assertEquals(InstallStatus.FAILURE, InstallStatus.fromCode(-77))
    }

    @Test fun comparesLongVersionCodes() {
        val modern = Int.MAX_VALUE.toLong() + 54
        assertEquals(VersionRelation.UPGRADE, compareVersions(modern, Int.MAX_VALUE.toLong()))
        assertEquals(VersionRelation.SAME, compareVersions(modern, modern))
        assertEquals(VersionRelation.DOWNGRADE, compareVersions(2, modern))
    }

    @Test fun signatureMismatchWarnsAndKeepsSystemInstallAvailable() {
        val previous = InstalledApp.Present(AppVersion(1, "1.0"), signer("old"))
        val report = preflight(arm, 24, 34, false, previous, AppVersion(2, "2.0"), signer("new"), 100, 25, 200)
        assertEquals(listOf(Check.SIGNATURE, Check.SPACE, Check.UPDATE), report.checks)
        assertEquals(Severity.WARNING, report.primary.severity)
        assertEquals(225L, report.requiredBytes)
    }

    @Test fun targetSdkThresholdChangesAtAndroid14And15() {
        val expected = listOf(
            Triple(33, 22, false), Triple(34, 22, true), Triple(34, 23, false),
            Triple(35, 23, true), Triple(35, 24, false), Triple(36, 23, true),
        )
        expected.forEach { (sdk, target, blocked) ->
            val report = preflight(
                arm.copy(sdk = sdk), 1, target, false, InstalledApp.Absent, AppVersion(1, "1"),
                signer("new"), 1, 0, 10,
            )
            assertEquals("device=$sdk target=$target", blocked, Check.TARGET_SDK in report.checks)
        }
        assertEquals(Severity.BLOCK, Check.TARGET_SDK.severity)
    }

    @Test fun ordersMinTargetAbiAndSignatureChecksBeforeWarningsAndInfo() {
        val previous = InstalledApp.Present(AppVersion(1, "1.0"), signer("old"))
        val report = preflight(arm, 35, 22, true, previous, AppVersion(2, "2.0"), signer("new"), 100, 25, 200)
        assertEquals(
            listOf(Check.MIN_SDK, Check.TARGET_SDK, Check.ABI, Check.SIGNATURE, Check.SPACE, Check.UPDATE),
            report.checks,
        )
    }

    @Test fun recognizesSignerLineageAndWarnsForDowngrade() {
        val previous = InstalledApp.Present(AppVersion(2, "2.0"), signer("old"))
        val report = preflight(
            arm, 24, 34, false, previous, AppVersion(1, "1.0"), SigningIdentity(setOf("new"), setOf("old", "new")),
            100, 25, 225,
        )
        assertEquals(listOf(Check.DOWNGRADE), report.checks)
    }

    private fun signer(cert: String) = SigningIdentity(setOf(cert), setOf(cert))

    private fun split(id: String): SplitApk = SplitClassifier.classify(ArchiveEntry("$id.apk", 1), id.takeUnless { it == "base" })

    private fun recommendedIds(apks: List<SplitApk>, device: DeviceSpec): Set<String> {
        val paths = SplitSelector.recommended(apks, device)
        return apks.filter { it.entry.path in paths }.map { it.id }.toSet()
    }
}
