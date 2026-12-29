plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The release workflow passes the tag, such as v1.1.0. Android only updates to a higher version code.
val releaseVersion = providers.environmentVariable("CREWCAST_RELEASE_VERSION").orNull
    ?.removePrefix("v")?.takeIf { it.isNotBlank() } ?: "1.1.0"
val releaseCode = Regex("""^(\d+)\.(\d{1,2})\.(\d{1,2})(-.+)?$""").matchEntire(releaseVersion)
    ?.destructured?.let { (major, minor, patch) -> major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt() }
    ?: error("CREWCAST_RELEASE_VERSION must look like 1.2.3 or v1.2.3-rc1, not $releaseVersion")

// Kept outside the repository. Without it, release builds come out unsigned.
val keystore = providers.environmentVariable("CREWCAST_TV_KEYSTORE").orNull?.takeIf { it.isNotBlank() }

android {
    namespace = "com.solocrew.crewcast.tv"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.solocrew.crewcast.tv"
        minSdk = 24
        // 37 adds a runtime permission for local network access; raise this together with that prompt.
        targetSdk = 36
        versionCode = releaseCode
        versionName = releaseVersion
    }

    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("CREWCAST_TV_KEYSTORE_PASSWORD").get()
                keyAlias = "crewcast"
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.tv.material)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.coroutines.android)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.test.junit4)
    debugImplementation(libs.compose.test.manifest)
}
