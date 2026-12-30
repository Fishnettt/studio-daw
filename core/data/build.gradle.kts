plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.studio.data"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // moshi-kotlin pulls kotlin-reflect 1.8.21, which cannot read Kotlin 2.0
    // metadata; align it with the project's Kotlin version explicitly.
    implementation(libs.kotlin.reflect)
    implementation(libs.moshi)
    implementation(libs.moshi.kotlin)
    testImplementation(libs.junit)
    // Pure-Java LAME port used for MP3 export on Android.
    implementation("de.sciss:jump3r:1.0.5")
}
