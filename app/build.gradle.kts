import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val skipScreenshots = providers.gradleProperty("screenshots").orNull == "skip"

val signingPath = providers.environmentVariable("SIGNING_KEYSTORE_PATH").orNull
val signingStorePassword = providers.environmentVariable("SIGNING_STORE_PASSWORD").orNull
val signingAlias = providers.environmentVariable("SIGNING_KEY_ALIAS").orNull
val signingKeyPassword = providers.environmentVariable("SIGNING_KEY_PASSWORD").orNull
val hasReleaseSigning = listOf(
    signingPath, signingStorePassword, signingAlias, signingKeyPassword,
).all { !it.isNullOrBlank() }

android {
    namespace = "io.github.kazewwk.xapkinstaller"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.kazewwk.xapkinstaller"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    if (hasReleaseSigning) {
        signingConfigs.create("release") {
            storeFile = file(requireNotNull(signingPath))
            storeType = "PKCS12"
            storePassword = signingStorePassword
            keyAlias = signingAlias
            keyPassword = signingKeyPassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    lint {
        // Package visibility is required for preflight, and the app is distributed through GitHub.
        warning += "QueryAllPackagesPermission"
    }

    sourceSets.getByName("androidTest").assets.directories.add(
        layout.buildDirectory.dir("generated/installFixtures").get().asFile.path,
    )

    testOptions {
        unitTests.isIncludeAndroidResources = !skipScreenshots
    }
}

kotlin {
    jvmToolchain(17)
}

if (skipScreenshots) {
    tasks.withType<KotlinCompile>().configureEach {
        if (name.endsWith("UnitTestKotlin")) {
            exclude("**/InstallerScreenshotTest.kt")
        }
    }
}

tasks.withType<Test>().configureEach {
    if (skipScreenshots) {
        filter.excludeTestsMatching("*.InstallerScreenshotTest")
        return@configureEach
    }
    maxHeapSize = "2g"
    val screenshots = rootProject.layout.projectDirectory.dir("docs/screenshots")
    systemProperty("xapk.screenshots.dir", screenshots.asFile)
    // Google's Maven Central mirror: runners often get 429 from repo.maven.apache.org.
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
    if (providers.gradleProperty("recordScreenshots").orNull == "true") {
        systemProperty("roborazzi.test.record", "true")
        outputs.dir(screenshots)
    } else {
        systemProperty("roborazzi.test.verify", "true")
        inputs.files(screenshots.asFileTree.matching { include("*.png") })
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    if (!skipScreenshots) {
        debugImplementation(libs.compose.ui.test.manifest)
        testImplementation(platform(libs.compose.bom))
        testImplementation(libs.compose.ui.test)
        testImplementation(libs.robolectric)
        testImplementation(libs.roborazzi)
        testImplementation(libs.roborazzi.compose)
    }
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.uiautomator)
}
