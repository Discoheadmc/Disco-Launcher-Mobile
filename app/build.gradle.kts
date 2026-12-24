plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.discocock.launcher"
    compileSdk = 35
    ndkVersion = "27.1.12297006"

    defaultConfig {
        applicationId = "com.discocock.launcher"
        minSdk = 26
        // targetSdk 34: the game runtime is loaded in-process (dlopen of libjli/libjvm
        // from internal storage, same approach as Zalith Launcher 2 at targetSdk 34),
        // so it no longer depends on the targetSdk 28 exec() exemption. Only the
        // diagnostic probeExec and legacy GameLauncher still exec bin/java from app
        // storage and are blocked by W^X on Android 10+.
        targetSdk = 34
        versionCode = 7
        versionName = "0.6.0"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // GPL-3.0 game runtime native layer (derived from Zalith Launcher 2 / PojavLauncher â€” see NOTICE).
    externalNativeBuild {
        ndkBuild {
            path = file("src/main/jni/Android.mk")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
        prefab = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
            pickFirsts += listOf("**/libbytehook.so")
            // Executable helpers for child JRE processes (must stay runnable, not stripped).
            keepDebugSymbols += listOf(
                "**/libdiscojava*.so",
                "**/libdiscojspawn*.so",
            )
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.3")

    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // tar.xz extraction for JRE runtime packages (Pojav openjdk builds).
    implementation("org.apache.commons:commons-compress:1.26.2")
    implementation("org.tukaani:xz:1.9")

    // Async image loading (Modrinth store icons).
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Native hooking library used by the runtime's exit hook (prefab package for ndkBuild).
    implementation("com.bytedance:bytehook:1.0.10")

    // GPL-3.0 runtime natives (Zalith Launcher 2 `libs/`, see NOTICE):
    // LWJGL Android fork natives (packaged as APK assets), SDL and OpenAL jni libs.
    implementation(files("libs/lwjgl-3.3.3-natives-release.aar"))
    implementation(files("libs/lwjgl-3.4.1-natives-release.aar"))
    implementation(files("libs/spirv-cross-natives.aar"))
    implementation(files("libs/SDL-release.aar"))
    implementation(files("libs/openal-soft-release.aar"))
    // Alternative OpenGL renderers (selectable in Settings): Krypton NG-GL4ES,
    // MobileGlues and the SimpleFPEWrapper plugin layer it relies on.
    implementation(files("libs/NG-GL4ES-release.aar"))
    implementation(files("libs/MobileGlues-release.aar"))
    implementation(files("libs/SimpleFPEWrapper-release.aar"))

    debugImplementation("androidx.compose.ui:ui-tooling")
}
