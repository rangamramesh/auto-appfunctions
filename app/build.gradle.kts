import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.hilt)
}

// Release signing comes from environment variables (CI) or ~/.gradle/gradle.properties,
// never from this repository.
val signing =
    Properties().apply {
        listOf("FB_KEYSTORE_FILE", "FB_KEYSTORE_PASSWORD", "FB_KEY_ALIAS", "FB_KEY_PASSWORD").forEach { key ->
            (System.getenv(key) ?: providers.gradleProperty(key).orNull)?.let { setProperty(key, it) }
        }
    }

android {
    namespace = "com.rangam.fahrtenbuch"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.rangam.fahrtenbuch"
        // The app runs from Android 8; AppFunctions need Android 16 (API 36).
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "2.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (signing.getProperty("FB_KEYSTORE_FILE") != null) {
            create("release") {
                storeFile = file(signing.getProperty("FB_KEYSTORE_FILE"))
                storePassword = signing.getProperty("FB_KEYSTORE_PASSWORD")
                keyAlias = signing.getProperty("FB_KEY_ALIAS")
                keyPassword = signing.getProperty("FB_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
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
    lint {
        // Not compiled before its first push: run lint once, fix or baseline what it finds
        // (./gradlew :app:updateLintBaseline), then set abortOnError = true.
        abortOnError = false
    }
}

ksp {
    // Keeps Room's schema history in the repo, so database migrations can be tested.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.compose.material.icons.core)

    // Database: an append-only log of trip revisions.
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Dependency injection, set up as in Google's AppFunctions sample.
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // AppFunctions: the library plus its KSP compiler, which generates the service and its XML.
    implementation(libs.androidx.appfunctions)
    ksp(libs.androidx.appfunctions.compiler)

    // Trip detection: activity transitions and GPS.
    implementation(libs.play.services.location)

    // Android Auto: odometer readings through the Car App Library.
    implementation(libs.androidx.car.app)
    implementation(libs.androidx.car.app.projected)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.truth)
    debugImplementation(libs.androidx.ui.tooling)
}
