plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// WN-181: the Play build is signed with the upload key; Play App Signing re-signs it for users. Everything comes from
// outside the repository: the user's ~/.gradle/gradle.properties (windUploadStoreFile, windUploadStorePassword,
// windUploadKeyAlias, windUploadKeyPassword) or the same as environment variables (WIND_UPLOAD_STORE_FILE, …).
// The GitHub/F-Droid build keeps its own signing: Gradle leaves its release unsigned, as before (WN-162, WN-66).
val playBuild = rootProject.extra["windStore"] == "play"
fun upload(name: String, env: String): String? =
    providers.gradleProperty(name).orElse(providers.environmentVariable(env)).orNull?.takeIf { it.isNotBlank() }
val uploadStoreFile = upload("windUploadStoreFile", "WIND_UPLOAD_STORE_FILE")

android {
    namespace = "io.github.prejas3.windconnect"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.prejas3.windconnect"
        minSdk = 29
        targetSdk = 36
        versionCode = 113
        versionName = "0.91.0"
        @Suppress("UNCHECKED_CAST")
        ndk { abiFilters += rootProject.extra["windAbis"] as List<String> }

        testInstrumentationRunner = "io.github.prejas3.windconnect.LocaleTestRunner"
    }

    // WN-63: English (values) and Polish (values-pl) only; libraries' other languages would mix into the UI.
    androidResources { localeFilters += listOf("en", "pl") }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // WN-124: the Play build's manifest removes the restricted permissions; the features
    // follow from what the APK declares (PermissionsDeclared.kt, WindCore), not from a flag.
    if (rootProject.extra["windStore"] == "play") {
        sourceSets.getByName("debug").manifest.srcFile("src/play/AndroidManifest.xml")
        sourceSets.getByName("release").manifest.srcFile("src/play/AndroidManifest.xml")
    }

    signingConfigs {
        if (playBuild && uploadStoreFile != null) {
            create("playUpload") {
                storeFile = file(uploadStoreFile)
                storePassword = upload("windUploadStorePassword", "WIND_UPLOAD_STORE_PASSWORD")
                keyAlias = upload("windUploadKeyAlias", "WIND_UPLOAD_KEY_ALIAS") ?: "upload"
                keyPassword = upload("windUploadKeyPassword", "WIND_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (playBuild) signingConfig = signingConfigs.findByName("playUpload")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(project(":wind-core"))
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("com.google.zxing:core:3.5.4")
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.glance:glance-material3:1.2.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")

    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.04.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    // WN-64: Google's Accessibility Test Framework behind Compose's tryPerformAccessibilityChecks.
    androidTestImplementation("com.google.android.apps.common.testing.accessibility.framework:accessibility-test-framework:4.1.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// WN-124: a Play APK is named app-play-*.apk and built in app/build-play, so it is never mistaken
// for the full one and the two builds never overwrite each other's outputs.
if (rootProject.extra["windStore"] == "play") {
    base.archivesName.set("app-play")
    layout.buildDirectory.set(layout.projectDirectory.dir("build-play"))
}

// WN-181: a Play release without the upload key would be an unsigned bundle Play refuses; say so before building it.
gradle.taskGraph.whenReady {
    val releasePackaging = allTasks.any { t ->
        t.project == project && t.name.contains("Release") &&
            (t.name.startsWith("bundle") || t.name.startsWith("assemble") || t.name.startsWith("package"))
    }
    if (playBuild && releasePackaging && uploadStoreFile == null) {
        throw GradleException(
            "The Play release needs the upload key: set windUploadStoreFile, windUploadStorePassword, " +
                "windUploadKeyAlias and windUploadKeyPassword in ~/.gradle/gradle.properties (or WIND_UPLOAD_* " +
                "environment variables). See apps/android/README.md, \"Google Play release\"."
        )
    }
}
