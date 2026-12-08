import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
}

// Release signing: android/keystore.properties (never committed) or environment variables.
// Keys: storeFile, storePassword, keyAlias, keyPassword. See docs/BUILD_AND_RELEASE.md.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String): String? = keystoreProps.getProperty(key) ?: System.getenv(env)
val releaseStoreFile = signingValue("storeFile", "SP_KEYSTORE_FILE")

android {
    namespace = "com.example.speechpractice"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.speechpractice.myapp" // Play package name, as created in Play Console on 6 Dec 2026: fixed for good. iOS uses uk.speechpractice.app. The namespace above is only the Kotlin code package.
        minSdk = 29 // Android 10 (TEC-02)
        targetSdk = 36 // Google Play target API rule from 31 Aug 2026
        // Each store upload needs a higher versionCode: pass -PversionCode=N.
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = "1.0.0"
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingValue("storePassword", "SP_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "SP_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "SP_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (releaseStoreFile != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    // Pictures, recordings and sound effects live once in content/assets and are packaged as assets/media/...
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("mediaAssets"))
    androidResources { noCompress += listOf("webp", "m4a", "wav") }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    // Approved third-party packages (TEC-13): AndroidX (including CameraX), Jetpack Compose, Google Play Billing and ZXing only. No analytics, ads or tracking.
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("com.android.billingclient:billing:8.3.0") // purchases; talks to Google Play only. Play rejects uploads below 8.0.0.
    // Setup codes (Update Brief 4, 1.1): QR codes are made and read on the device. Neither library uses the network.
    implementation("com.google.zxing:core:3.5.4") // makes and reads QR codes (pure Java, Apache 2.0)
    implementation("androidx.camera:camera-camera2:1.6.2") // the camera, only while a code is being scanned; no picture is kept
    implementation("androidx.camera:camera-lifecycle:1.6.2")
    implementation("androidx.camera:camera-view:1.6.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation(kotlin("test"))
}

val copyMedia by tasks.registering(Copy::class) {
    from(rootProject.file("../content/assets")) { include("images/**", "audio/**", "sfx/**", "art.json") }
    into(layout.buildDirectory.dir("mediaAssets/media"))
}
tasks.named("preBuild") { dependsOn(copyMedia) }
