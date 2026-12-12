import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "app.esc.hell"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "app.esc.hell"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "3.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets["main"].java.srcDir(rootProject.file("shared/link"))

    // Release key lives next to the project, outside version control (keystore.properties + release.jks).
    // Keep a backup: without it, installed copies can never be updated.
    val keyProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (keyProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }

    // Record esc as a Play Store install: some banking apps refuse to start while an accessibility
    // service from any other installer is on. Only adb can set this; see README "Build & Install".
    installation {
        installOptions += listOf("-i", "com.android.vending")
    }

    buildTypes {
        debug {
            // Debug builds never switch off USB debugging (so the device stays testable).
            buildConfigField("boolean", "HARDEN_ADB", "false")
        }
        release {
            buildConfigField("boolean", "HARDEN_ADB", "true")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            // Robolectric (screenshot tests) needs the merged resources.
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.savedstate.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.annotation)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.ui.test.junit4)
}

// Screenshot tests (app/src/test/.../screenshots) are opt-in: they start Robolectric and take a while.
// They run only for the Roborazzi tasks, e.g. `./gradlew recordRoborazziDebug`; PNGs land in
// app/build/outputs/roborazzi. Plain `./gradlew testDebugUnitTest` skips them.
val wantsScreenshots = gradle.startParameter.taskNames.any { it.contains("Roborazzi", ignoreCase = true) }
tasks.withType<Test>().configureEach {
    if (!wantsScreenshots) exclude("**/screenshots/**")
}

// esc carries esc lock (the device admin, a separate app: see shared/link/.../LockProtocol.kt) in
// its assets, built with the same build type, so setup can install it with one tap.
abstract class CopyLockApk : DefaultTask() {
    @get:InputFiles
    abstract val apks: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        val apk = apks.asFileTree.matching { include("*.apk") }.singleFile
        apk.copyTo(File(out, "esc-lock.apk"), overwrite = true)
    }
}

androidComponents {
    onVariants { variant ->
        val type = variant.buildType ?: return@onVariants
        val cap = type.replaceFirstChar { it.uppercase() }
        val copyLock = tasks.register<CopyLockApk>("copyLockApk$cap") {
            dependsOn(":lock:assemble$cap")
            apks.from(project(":lock").layout.buildDirectory.dir("outputs/apk/$type"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(copyLock, CopyLockApk::outputDir)
    }
}
