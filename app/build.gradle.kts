plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

@Suppress("UnstableApiUsage")
android {
    namespace = "cv.toolkit"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "cv.toolkit"
        minSdk = 24
        targetSdk = 37
        versionCode = 11
        versionName = "11.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all { test ->
                test.maxHeapSize = "3g"
                // Lets CI / proxies point Robolectric at a Maven Central mirror.
                listOf(
                    "robolectric.dependency.repo.url",
                    "cvtoolkit.screenshots",
                    "cvtoolkit.routes",
                    "cvtoolkit.wait",
                    "cvtoolkit.dark",
                ).forEach { key -> System.getProperty(key)?.let { test.systemProperty(key, it) } }
                test.systemProperty("robolectric.graphicsMode", "NATIVE")
                if (System.getProperty("cvtoolkit.screenshots") != null) {
                    test.systemProperty("roborazzi.test.record", "true")
                    test.outputs.upToDateWhen { false }
                }
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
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
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.material)
    
    // Navigation Compose
    implementation(libs.androidx.navigation.compose)
    
    // Networking
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)

    // Google Mobile Ads SDK
    implementation(libs.play.services.ads)

    // Coil for image loading
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)

    // ZXing for QR code generation
    implementation(libs.zxing.core)

    // ML Kit Barcode Scanning
    implementation(libs.mlkit.barcode.scanning)

    // CameraX for camera preview
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    // Guava for ListenableFuture
    implementation(libs.guava)

    // EXIF metadata support
    implementation(libs.androidx.exifinterface)

    // PDFBox for PDF encryption/password
    implementation(libs.pdfbox.android)

    // WebView asset loader
    implementation(libs.androidx.webkit)

    // GTFS Realtime (protobuf) for transit vehicle positions
    implementation(libs.protobuf.java)
    implementation(libs.gtfs.realtime.bindings)

    testImplementation(libs.junit)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
