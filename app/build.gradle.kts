plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The app version. Bump it (and add a section to CHANGES.md) for every release:
// a push to main with a version that has no GitHub release yet publishes one.
val appVersion = "1.7.1"

// Goes up by exactly 1 with every release (the Agora store requires it). 1.3.0 was 10300.
val appVersionCode = 10317

android {
    namespace = "com.polemarxos.musicdownloader"
    compileSdk = 36

    defaultConfig {
        // From 1.6.0 the app is com.polemarxos.mediadownloader. `-Plegacy` builds the same app with the old package
        // name: released as MusicDownloader-*.apk, it moves phones on old versions to the new app (see Migration.kt).
        applicationId = if (project.hasProperty("legacy")) "com.polemarxos.musicdownloader" else "com.polemarxos.mediadownloader"
        minSdk = 24
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersion
    }

    signingConfigs {
        create("release") {
            // CI can supply its own key through secrets (see README); otherwise the key in keystore/ is used,
            // so every build is signed with the same key and updates install over the old version.
            val ksFile = System.getenv("SIGNING_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
            storeFile = if (ksFile != null) file(ksFile) else rootProject.file("keystore/release.jks")
            storePassword = System.getenv("SIGNING_STORE_PASSWORD")?.takeIf { it.isNotBlank() } ?: "musicdownloader"
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "musicdownloader"
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: "musicdownloader"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    // yt-dlp's bundled Python must be extracted to disk to run.
    packaging {
        jniLibs.useLegacyPackaging = true
        // No 32-bit x86 phones to speak of; keeps the universal APK smaller.
        jniLibs.excludes += "lib/x86/**"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.core:core-ktx:1.16.0")

    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")

    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-exoplayer-hls:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // Store screenshots (run with -Pscreenshots, see README)
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.81.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.81.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// The screenshot test is slow (it renders the real screens with Robolectric): only with -Pscreenshots.
tasks.withType<Test>().configureEach {
    if (!project.hasProperty("screenshots")) { exclude("**/StoreScreenshots*"); exclude("**/LayoutCheck*") } else systemProperty("roborazzi.test.record", "true")
    System.getenv("YTDLP_DIR")?.let { environment("YTDLP_DIR", it) }
            System.getenv("LIVE_YT")?.let { environment("LIVE_YT", it) }
            systemProperty("screenshots.dir", rootProject.file("store/screenshots").absolutePath)
}
