package io.github.kazewwk.xapkinstaller

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.kazewwk.xapkinstaller.core.archive.ArchiveEntry
import io.github.kazewwk.xapkinstaller.core.archive.PackageFormat
import io.github.kazewwk.xapkinstaller.core.archive.PackageHeader
import io.github.kazewwk.xapkinstaller.core.archive.ReadProblem
import io.github.kazewwk.xapkinstaller.core.device.AppVersion
import io.github.kazewwk.xapkinstaller.core.device.Check
import io.github.kazewwk.xapkinstaller.core.device.DeviceSpec
import io.github.kazewwk.xapkinstaller.core.device.Preflight
import io.github.kazewwk.xapkinstaller.core.install.InstallStatus
import io.github.kazewwk.xapkinstaller.core.install.RecentInstall
import io.github.kazewwk.xapkinstaller.core.split.SplitClassifier
import io.github.kazewwk.xapkinstaller.core.split.SplitSelector
import io.github.kazewwk.xapkinstaller.ui.DetailData
import io.github.kazewwk.xapkinstaller.ui.Diagnostics
import io.github.kazewwk.xapkinstaller.ui.InstallData
import io.github.kazewwk.xapkinstaller.ui.InstallStep
import io.github.kazewwk.xapkinstaller.ui.InstallerScreen
import io.github.kazewwk.xapkinstaller.ui.ObbResult
import io.github.kazewwk.xapkinstaller.ui.RecentItem
import io.github.kazewwk.xapkinstaller.ui.ResultData
import io.github.kazewwk.xapkinstaller.ui.Screen
import io.github.kazewwk.xapkinstaller.ui.TransferProgress
import io.github.kazewwk.xapkinstaller.ui.UiState
import io.github.kazewwk.xapkinstaller.ui.theme.InstallerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "zh-rCN-w393dp-h851dp-440dpi")
class InstallerScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun homeWithPermissionWarningInLight() = home("home-permission-light", canInstall = false)
    @Test fun homeWithPermissionWarningInDark() = home("home-permission-dark", canInstall = false, dark = true)
    @Test fun homeWithPermissionGrantedInLight() = home("home-ready-light", canInstall = true)
    @Test fun homeWithPermissionGrantedInDark() = home("home-ready-dark", canInstall = true, dark = true)

    @Test fun homeEmptyInLight() {
        content(Screen.Home(emptyList()))
        capture("home-empty-light")
    }

    @Test fun readingInLight() {
        content(Screen.Reading("StarAtlas_2.4.1_apkcombo.com.xapk", TransferProgress(copied = 310 * MB, total = 786 * MB)))
        capture("reading-light")
    }

    @Test fun updateWithObb() {
        content(Screen.PackageDetail(detail(Check.UPDATE)))
        capture("detail-update-obb-light")
    }

    @Test fun updateWithObbInDark() {
        content(Screen.PackageDetail(detail(Check.UPDATE)), dark = true)
        capture("detail-update-obb-dark")
    }

    @Test fun detailExpandedInDark() {
        content(Screen.PackageDetail(detail(Check.UPDATE)), dark = true)
        // A touch would land on the overlaid bottom bar once the row is scrolled to the edge.
        compose.onNode(hasText("拆分 APK") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNode(hasText("xxhdpi · 48 MB"), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        capture("detail-splits-expanded-dark")
    }

    @Test fun architectureBlocked() {
        content(Screen.PackageDetail(detail(Check.ABI)))
        capture("detail-abi-blocked-light")
    }

    @Test fun signatureConflictBeforeInstall() {
        content(Screen.PackageDetail(detail(Check.SIGNATURE)))
        capture("detail-signature-light")
    }

    @Test fun detailWithoutPermission() {
        content(Screen.PackageDetail(detail(Check.NEW_INSTALL)), canInstall = false)
        capture("detail-permission-light")
    }

    @Test fun writingAt45Percent() {
        content(Screen.Installing(InstallData(
            header(), InstallStep.WRITING, TransferProgress(copied = 205 * MB + MB / 5, total = 456 * MB),
        )))
        capture("install-writing-45-light")
    }

    @Test fun waitingForConfirmationInDark() {
        content(Screen.Installing(InstallData(header(), InstallStep.CONFIRMING)), dark = true)
        capture("install-confirm-dark")
    }

    @Test fun confirmationDismissed() {
        content(Screen.Installing(InstallData(header(), InstallStep.CONFIRMING, awaitingUser = true)))
        capture("install-continue-light")
    }

    @Test fun targetSdkTooOld() {
        content(Screen.PackageDetail(detail(Check.TARGET_SDK)))
        capture("detail-target-sdk-light")
    }

    @Test fun successWithObbInDownloads() {
        content(Screen.Result(ResultData(
            InstallStatus.SUCCESS, header(), canOpen = true,
            obbResult = ObbResult.Downloads("Download/XAPK-OBB/io.example.staratlas/"),
        )))
        capture("result-success-light")
    }

    @Test fun conflictWithExpandedDetails() {
        content(Screen.Result(ResultData(
            InstallStatus.CONFLICT, header(),
            diagnostics = Diagnostics(
                5, "INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match",
                listOf("base", "config.arm64_v8a", "config.xxhdpi", "config.zh_CN", "config.en"), device,
            ),
        )))
        compose.onNode(hasText("错误详情") and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        capture("result-signature-conflict-light")
    }

    @Test fun readErrorInDark() {
        content(Screen.Result(ResultData(InstallStatus.FAILURE, readError = true, readProblem = ReadProblem.ENCRYPTED_APKM)), dark = true)
        capture("result-read-error-dark")
    }

    @Test fun aboutInLight() {
        content(Screen.About)
        capture("about-light")
    }

    @Test fun homeAt200PercentFontScale() {
        home("home-font-scale-200-light", canInstall = false, fontScale = 2f)
        compose.onNode(hasText("浏览文件") and hasClickAction()).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("野外笔记"), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    private fun home(name: String, canInstall: Boolean, dark: Boolean = false, fontScale: Float = 1f) {
        val now = System.currentTimeMillis()
        val recent = listOf(
            RecentItem(RecentInstall("io.example.staratlas", "星图阅读器", "2.4.1", now - 12 * 60_000, true), icon()),
            RecentItem(RecentInstall("io.example.fieldnotes", "野外笔记", "1.3.0", now - 2 * 60 * 60_000, false)),
        )
        content(Screen.Home(recent), canInstall, dark, fontScale)
        capture(name)
    }

    private fun content(screen: Screen, canInstall: Boolean = true, dark: Boolean = false, fontScale: Float = 1f) {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                InstallerTheme(dynamicColors = false, darkTheme = dark) {
                    InstallerScreen(UiState(screen, canInstall, dynamicColors = false), onAction = {})
                }
            }
        }
    }

    private fun capture(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val directory = File(requireNotNull(System.getProperty("xapk.screenshots.dir")))
        directory.mkdirs()
        compose.onRoot().captureRoboImage(File(directory, "$name.png").absolutePath)
    }

    private fun detail(check: Check): DetailData {
        val rows = listOf(
            "base" to 368 * MB, "config.arm64_v8a" to 21 * MB, "config.x86_64" to 26 * MB, "config.xxhdpi" to 48 * MB,
            "config.xhdpi" to 31 * MB, "config.zh_CN" to 12 * MB, "config.en" to 7 * MB,
        )
        val splits = rows.map { (id, bytes) -> SplitClassifier.classify(ArchiveEntry("$id.apk", bytes), id.takeUnless { it == "base" }) }
        val spec = if (check == Check.ABI) device.copy(abis = listOf("armeabi-v7a")) else device
        val selected = SplitSelector.recommended(splits, spec)
        val installed = if (check == Check.UPDATE) AppVersion(230, "2.3.0") else null
        return DetailData(
            header(), 786 * MB,
            if (check == Check.TARGET_SDK) 19 else 26, if (check == Check.TARGET_SDK) 22 else 34,
            spec, splits, selected, 284 * MB,
            Preflight(listOf(check), installed, 1196 * MB, 12_500 * MB),
        )
    }

    private fun header() = PackageHeader(
        "星图阅读器", "io.example.staratlas", AppVersion(241, "2.4.1"), PackageFormat.XAPK, icon(), hasObb = true,
    )

    private fun icon(): Bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.rgb(41, 45, 111))
        paint.color = Color.rgb(174, 196, 255)
        paint.strokeWidth = 3f
        paint.style = Paint.Style.STROKE
        canvas.drawOval(32f, 68f, 160f, 124f, paint)
        paint.style = Paint.Style.FILL
        val star = Path().apply {
            moveTo(96f, 43f)
            lineTo(110f, 82f)
            lineTo(149f, 96f)
            lineTo(110f, 110f)
            lineTo(96f, 149f)
            lineTo(82f, 110f)
            lineTo(43f, 96f)
            lineTo(82f, 82f)
            close()
        }
        canvas.drawPath(star, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(96f, 96f, 10f, paint)
        canvas.drawCircle(153f, 56f, 5f, paint)
        canvas.drawCircle(39f, 140f, 4f, paint)
    }

    companion object {
        private const val MB = 1024L * 1024
        private val device = DeviceSpec(listOf("arm64-v8a", "armeabi-v7a"), 440, listOf("zh-CN", "en"), 34)
    }
}
