import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val releaseStorePath: String? = localProps.getProperty("release.storeFile")
val hasReleaseSigning = releaseStorePath != null && file(releaseStorePath).exists()

android {
    namespace = "cn.paperfly.workbench"
    compileSdk = 36

    defaultConfig {
        applicationId = "cn.paperfly.workbench"
        minSdk = 30
        targetSdk = 34
        versionCode = 114
        versionName = "1.1.2"
        buildConfigField("String", "UPDATE_ORIGIN", "\"\"")
    }

    buildFeatures {
        aidl = true
        buildConfig = true
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStorePath!!)
                storePassword = localProps.getProperty("release.storePassword")
                keyAlias = localProps.getProperty("release.keyAlias")
                keyPassword = localProps.getProperty("release.keyPassword")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
    }
    lint {
        // AGP 8.7.3 bundles a lint built on an older Kotlin Analysis API. Kotlin 2.3.20 changed
        // KaCallableMemberCall into an interface, so AndroidX detectors shipped in the 2026
        // Compose/lifecycle AARs die with IncompatibleClassChangeError and fail lintVitalAnalyzeRelease.
        disable += setOf("NullSafeMutableLiveData", "RememberInComposition", "FrequentlyChangingValue", "AutoboxingStateCreation")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":wireless-adb"))
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.84")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation(platform("androidx.compose:compose-bom:2026.03.01"))
    implementation("io.github.kyant0:backdrop:1.0.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.savedstate:savedstate-ktx:1.2.1")
    testImplementation("junit:junit:4.13.2")
    // JVM implementation of Android's org.json API, only for persistence/migration tests.
    testImplementation("org.json:json:20240303")
}
