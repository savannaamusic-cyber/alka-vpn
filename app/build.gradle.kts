plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.alka.vpn"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.alka.vpn"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "3.3.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // ABI selection lives in splits below (abiFilters conflicts with splits).
    }

    // Per-ABI APKs (Arti + hev + libv2ray are large) plus a universal APK.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    // Release signing: ALKANG's own upload key (unique to this app, never
    // shared with any other application). The keystore and password come
    // only from environment variables (CI secrets); nothing is committed.
    signingConfigs {
        val keystorePath = System.getenv("ALKANG_KEYSTORE_PATH")
        if (!keystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ALKANG_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ALKANG_KEY_ALIAS")
                keyPassword = System.getenv("ALKANG_KEYSTORE_PASSWORD")
                storeType = "PKCS12"
                // Explicit signature schemes (Google Play / Android):
                // v1 (JAR), v2/v3 (Android 7+/9+), v4 (incremental installs).
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }

    buildTypes {
        release {
            if (signingConfigs.findByName("release") != null) {
                signingConfig = signingConfigs.getByName("release")
            } else if (System.getenv("CI") == "true") {
                // Never produce an unsigned (or debug-signed) release in CI:
                // a per-runner debug key breaks updates on user devices.
                throw GradleException(
                    "ALKANG release signing keystore not provided in CI. " +
                    "Set ALKANG_KEYSTORE_PATH/ALKANG_KEYSTORE_PASSWORD/ALKANG_KEY_ALIAS."
                )
            }
            isMinifyEnabled = true
            isShrinkResources = true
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
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // Arti: official Tor client (Rust) for Android, via Guardian Project maven.
    // hev-socks5-tunnel native lib is built in CI into src/main/jniLibs.
    implementation("org.torproject:arti-mobile:1.7.0.1")
    // Xray-core via AndroidLibXrayLite; AAR downloaded in CI into app/libs
    // (pinned release, see .github/workflows/android.yml). For local builds,
    // download libv2ray.aar from the same release into app/libs/.
    implementation(files("libs/libv2ray.aar"))
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // QR scan (camera) + QR decode/encode from images and share links.
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
