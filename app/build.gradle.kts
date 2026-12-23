plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("org.jetbrains.kotlin.plugin.serialization") version "1.9.22"
}

// Version = number of commits, the same for a CI build and a local build of one commit, and always growing,
// so an APK built anywhere installs over an older one. CI must check out the full history (fetch-depth: 0).
val commitCount: Int = try {
    providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }
        .standardOutput.asText.get().trim().toInt()
} catch (e: Exception) {
    1 // no git (e.g. a source zip)
}
val ciRun: String? = System.getenv("GITHUB_RUN_NUMBER")

android {
    namespace = "barsikbarbosik.midisquirrel"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "barsikbarbosik.midisquirrel"
        minSdk = 23
        targetSdk = 36
        versionCode = commitCount
        versionName = "1.0.$commitCount" + (if (ciRun != null) " (CI build $ciRun)" else "-local")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // The release APK for Android 5 boxes (USB-host MIDI, see UsbMidiBackend): assembleAndroid5
        create("android5") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true // BuildConfig.VERSION_NAME, shown in Setup
    }
}

androidComponents {
    // only this build goes below the app's minSdk (Android's MIDI service starts at 23)
    beforeVariants(selector().withBuildType("android5")) { it.minSdk = 21 }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation("androidx.compose.runtime:runtime-livedata")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")

    // JVM unit tests (app/src/test): the routing/framing/SysEx logic is plain Kotlin, no Android needed
    testImplementation(libs.junit)
}