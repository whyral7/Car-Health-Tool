plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.carhealth.obd"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.carhealth.obd"
        minSdk = 26
        targetSdk = 36
        versionCode = 9
        versionName = "0.6.1"
    }

    // Signing details come from the environment, so no key ever sits in this public repository.
    val keystore = System.getenv("CAR_HEALTH_KEYSTORE")
    if (keystore != null) {
        signingConfigs.create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("CAR_HEALTH_KEYSTORE_PASSWORD")
            keyAlias = "carhealth"
            keyPassword = System.getenv("CAR_HEALTH_KEYSTORE_PASSWORD")
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true; buildConfig = true }

    // "direct" is the APK to install by hand. "play" adds the dashboard, which Android Auto shows only from the Play Store.
    flavorDimensions += "store"
    productFlavors {
        create("direct") { dimension = "store"; isDefault = true }
        create("play") { dimension = "store" }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                it.maxHeapSize = "2g"
                it.maxParallelForks = 2
            }
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.09.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("androidx.media:media:1.7.0")
    "playImplementation"("androidx.car.app:app:1.7.0")
    "playImplementation"("androidx.car.app:app-projected:1.7.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("org.robolectric:robolectric:4.16")
    "testPlayImplementation"("androidx.car.app:app-testing:1.7.0")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
