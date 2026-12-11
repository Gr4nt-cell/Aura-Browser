import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

// Filter lists for Aura Shields come from the pinned uBlock Origin release (GPLv3,
// https://github.com/gorhill/uBlock), which ships EasyList, EasyPrivacy, Peter Lowe's list and
// uBlock's own lists. Only the list files are bundled, not the extension.
val ublockVersion = "1.77.4"
val ublockSha256 = "5ffd52b863d5a02a639423e90252f7a7f8866c5599e360970f4d1f69dfc4b74a"

/** List file inside the release -> name in assets/filters. */
val filterLists = mapOf(
    "assets/thirdparties/easylist/easylist.txt" to "easylist.txt",
    "assets/thirdparties/easylist/easyprivacy.txt" to "easyprivacy.txt",
    "assets/thirdparties/pgl.yoyo.org/as/serverlist" to "peter-lowe.txt",
    "assets/ublock/filters.min.txt" to "ublock-filters.txt",
    "assets/ublock/privacy.min.txt" to "ublock-privacy.txt",
    "assets/ublock/badware.min.txt" to "ublock-badware.txt",
    "assets/ublock/quick-fixes.min.txt" to "ublock-quick-fixes.txt",
    "assets/ublock/unbreak.min.txt" to "ublock-unbreak.txt",
    "LICENSE.txt" to "LICENSE-uBlock.txt",
)

/** Downloads the pinned uBlock Origin release, checks its SHA-256 and copies its filter lists into generated assets. */
abstract class PrepareFilters : DefaultTask() {
    @get:Input abstract val version: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:Input abstract val lists: MapProperty<String, String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val dest = File(out, "filters").apply { mkdirs() }
        val cache = File(temporaryDir, "uBlock0_${version.get()}.xpi")
        if (!cache.exists()) {
            val url = "https://github.com/gorhill/uBlock/releases/download/${version.get()}/uBlock0_${version.get()}.firefox.signed.xpi"
            URI(url).toURL().openStream().use { input -> cache.outputStream().use { input.copyTo(it) } }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(cache.readBytes()).joinToString("") { "%02x".format(it) }
        if (digest != sha256.get()) {
            cache.delete()
            throw GradleException("uBlock Origin download has SHA-256 $digest, expected ${sha256.get()}")
        }
        ZipFile(cache).use { zip ->
            for ((from, to) in lists.get()) {
                val entry = zip.getEntry(from) ?: throw GradleException("uBlock Origin release has no $from")
                zip.getInputStream(entry).use { input -> File(dest, to).outputStream().use { input.copyTo(it) } }
            }
        }
    }
}

val prepareFilters = tasks.register<PrepareFilters>("prepareFilters") {
    version.set(ublockVersion)
    sha256.set(ublockSha256)
    lists.set(filterLists)
    outputDir.set(layout.buildDirectory.dir("generated/filter-assets"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(prepareFilters, PrepareFilters::outputDir)
    }
}

android {
    namespace = "com.gr4nt.aurabrowser"
    // Compose 1.12 needs API 37.2 to compile against; the app still targets 36.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.gr4nt.aurabrowser"
        minSdk = 26
        targetSdk = 36
        // 2.8 was versionCode 13. 3.x starts at 300 so it installs over every 2.x build.
        versionCode = 303
        versionName = "3.0.0-webview.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val keystorePath: String? = System.getenv("ANDROID_KEYSTORE_PATH")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 removes unused code from Compose, Kotlin and the libraries, and unused resources.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (keystorePath != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
        )
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Engine: Android System WebView, with AndroidX WebKit for profiles and document-start scripts
    implementation("androidx.webkit:webkit:1.14.0")

    // Compose
    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("dev.chrisbanes.haze:haze:1.6.10")

    // DI
    implementation("com.google.dagger:hilt-android:2.61")
    ksp("com.google.dagger:hilt-android-compiler:2.61")

    // Storage
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.1.7")

    // Networking and concurrency
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")

    androidTestImplementation(platform("androidx.compose:compose-bom:2026.08.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
