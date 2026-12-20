// Logbook rules in plain Kotlin: hash chain, corrections, locking, reports, GPS distance.
// No Android APIs are used here, so everything is covered by fast JVM unit tests.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.rangam.fahrtenbuch.core"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation(libs.junit)
}
