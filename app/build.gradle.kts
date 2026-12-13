import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.googleservices)
    alias(libs.plugins.firebasecrashlytics)
}

// Single source of truth: gradle.properties (VERSION_NAME / VERSION_CODE).
// CI may override with -PVERSION_NAME / -PVERSION_CODE derived from the git tag (v1.2.0+).
val versionProps =
    Properties().apply {
        rootProject.file("gradle.properties").inputStream().use { load(it) }
    }
val appVersionName: String =
    (project.findProperty("VERSION_NAME") as String?)
        ?: versionProps.getProperty("VERSION_NAME") ?: "1.2.0"
val appVersionCode: Int =
    (
        (project.findProperty("VERSION_CODE") as String?)
            ?: versionProps.getProperty("VERSION_CODE") ?: "120"
    ).toInt()

android {
    namespace = "com.teti.iptv"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.teti.iptv"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing: set TETI_KEYSTORE_FILE, TETI_KEYSTORE_PASSWORD, TETI_KEY_ALIAS and
    // TETI_KEY_PASSWORD (CI fills them from repository secrets). Without them the release
    // APK is signed with the debug key so it still installs; an unsigned APK does not.
    val releaseKeystore = System.getenv("TETI_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("TETI_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("TETI_KEY_ALIAS")
                keyPassword = System.getenv("TETI_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    sourceSets {
        getByName("androidTest") {
            assets.srcDirs("$projectDir/schemas")
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric'in Android imajını da aynadan indir (Maven Central 429 verebiliyor).
            it.systemProperty(
                "robolectric.dependency.repo.url",
                "https://maven-central.storage-download.googleapis.com/maven2",
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.room.paging)
    ksp(libs.room.compiler)

    implementation(libs.paging.runtime)
    implementation(libs.paging.compose)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.exoplayer.rtsp)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.decoder.ffmpeg)
    implementation(libs.media3.ui)

    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Firebase Crashlytics (placeholder google-services.json in repo; CI injects the real one).
    // CrashReporter is a no-op when Firebase is not initialised, so local builds never crash.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics)

    // Google Play Billing (Freemium Pro). No ad SDK by design.
    implementation(libs.billing.ktx)


    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.room.testing)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.room.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Room schema export: writes versioned schema JSON to app/schemas so
// MigrationTestHelper can create historical (v1) databases in tests.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
