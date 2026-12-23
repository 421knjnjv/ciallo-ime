plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.ciallo.ime"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ciallo.ime"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "1.6.2"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    val releaseStore = providers.environmentVariable("CIALLO_RELEASE_KEYSTORE")
    if (releaseStore.isPresent) {
        signingConfigs.create("localRelease") {
            storeFile = file(releaseStore.get())
            storePassword = providers.environmentVariable("CIALLO_RELEASE_PASSWORD").get()
            keyAlias = "ciallo"
            keyPassword = storePassword
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("localRelease")?.let { signingConfig = it }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.datastore.preferences)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    testImplementation(libs.junit)
}
