package io.github.kazewwk.xapkinstaller.test

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.runners.MethodSorters
import org.junit.Test
import java.util.regex.Pattern

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class InstallE2eTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val timeout = InstrumentationRegistry.getArguments().getString("uiTimeoutMs")
        ?.toLongOrNull() ?: 60_000L

    @Before
    fun removePreviousSample() {
        if (packageLine in installedPackages()) {
            assertEquals("Success", device.executeShellCommand("pm uninstall $samplePackage").trim())
        }
        assertFalse("Each test must install a fresh sample", packageLine in installedPackages())
    }

    @Test
    fun installsSingleApkAndStartsSample() = installAndOpen("sample.apk", setOf("base.apk"))

    @Test
    fun installsXapkAndStartsSample() = installAndOpen("sample.xapk", splitFiles)

    @Test
    fun installsApksAndStartsSample() = installAndOpen("sample.apks", splitFiles)

    @Test
    fun resumesAfterLeavingConfirmation() {
        openFixture("sample.xapk")
        confirmationButton()
        device.pressHome()
        device.executeShellCommand(
            "am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
                "-n ${context.packageName}/.MainActivity",
        )
        val resume = checkNotNull(device.wait(Until.findObject(By.res("continue_install").enabled(true)), timeout)) {
            "Returning from Home did not expose the continue_install action"
        }
        resume.click()
        confirmationButton().click()
        verifyInstallation("sample.xapk after Home + continue", splitFiles)
    }

    private fun installAndOpen(filename: String, expectedApks: Set<String>) {
        openFixture(filename)
        confirmationButton().click()
        verifyInstallation(filename, expectedApks)
    }

    private fun openFixture(filename: String) {
        val uri = Uri.parse("content://io.github.kazewwk.xapkinstaller.test.fixtures/$filename")
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage(context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })

        val install = checkNotNull(device.wait(Until.findObject(By.res("primary_action").enabled(true)), timeout)) {
            "$filename did not reach a package detail with an enabled install action"
        }
        install.click()
    }

    private fun confirmationButton() = checkNotNull(device.wait(Until.findObject(
        By.pkg(systemInstaller).res(confirmationResource).enabled(true),
    ), timeout)) { "Android did not show the install confirmation" }

    private fun verifyInstallation(filename: String, expectedApks: Set<String>) {
        assertTrue(
            "$filename did not reach the successful result",
            device.wait(Until.hasObject(By.res("result_title")), timeout),
        )
        val packages = installedPackages()
        assertTrue("$filename is missing from pm list packages: $packages", packageLine in packages)
        val installedApks = device.executeShellCommand("pm path $samplePackage").lineSequence()
            .filter { it.startsWith("package:") }
            .map { it.trim().substringAfterLast('/') }
            .toSet()
        assertEquals("$filename installed an unexpected split set", expectedApks, installedApks)

        val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(samplePackage))
        context.startActivity(launch)
        assertTrue(
            "$filename sample did not open",
            device.wait(Until.hasObject(By.res(samplePackage, "sample_message")), timeout),
        )
        Log.i("InstallerE2E", "$filename: $packageLine (${installedApks.sorted().joinToString()}, sample opened)")
    }

    private fun installedPackages(): List<String> =
        device.executeShellCommand("pm list packages $samplePackage").lines().map(String::trim)

    private companion object {
        const val samplePackage = "io.github.kazewwk.xapkinstaller.sample"
        const val packageLine = "package:$samplePackage"
        val systemInstaller: Pattern = Pattern.compile("""com\.(?:google\.)?android\.(?:packageinstaller|permissioncontroller)""")
        val splitFiles = setOf("base.apk", "split_config.xhdpi.apk", "split_config.zh.apk")
        val confirmationResource: Pattern = Pattern.compile("""[^:]+:id/(?:button1|ok_button|install_button)""")
    }
}
