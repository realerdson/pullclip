import java.util.Properties

// AGP 9 compiles Kotlin itself (built-in Kotlin), so there is no kotlin-android plugin here.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.pullclip.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.pullclip.app"
        minSdk = 29 // Scoped storage + MediaStore RELATIVE_PATH/IS_PENDING without legacy branches
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.1"
        // Where new versions are published ("owner/name" on GitHub), for the update check.
        // Empty: the app doesn't check. Set in gradle.properties.
        buildConfigField("String", "UPDATE_REPO", "\"${providers.gradleProperty("pullclip.updateRepo").getOrElse("")}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // LAME, built from source (src/main/cpp), for the MP3 audio format.
    ndkVersion = "30.0.16248370"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "4.1.2"
        }
    }

    // Release signing. The upload key and its passwords live outside the project
    // (default ~/.android/pullclip/keystore.properties; override with PULLCLIP_SIGNING_PROPERTIES)
    // so they never end up in the source tree. Without the file the release build is unsigned.
    val signingProps = (System.getenv("PULLCLIP_SIGNING_PROPERTIES")
        ?: "${System.getProperty("user.home")}/.android/pullclip/keystore.properties")
        .let(::file)
        .takeIf { it.isFile }
        ?.let { f -> Properties().apply { f.inputStream().use(::load) } }

    signingConfigs {
        if (signingProps != null) {
            create("release") {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // yt-dlp runs on Python, shipped as native libraries for each processor type. One APK per type
    // keeps each download small: phones use arm64-v8a, emulators x86_64.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = false
        }
    }

    packaging {
        // The Python runtime is started from the app's native library folder, so the libraries
        // must be extracted on install (android:extractNativeLibs="true").
        jniLibs.useLegacyPackaging = true
        // youtubedl-android ships Python's standard library as a zip named like a library: not
        // something llvm-strip can (or should) touch.
        jniLibs.keepDebugSymbols += "**/libpython.zip.so"
    }

    // Lists the app's languages (from the values-xx folders) so Android 13+ offers them under
    // Settings → Apps → PullClip → Language. The default folder is English: see resources.properties.
    androidResources {
        generateLocaleConfig = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // MigrationTestHelper reads the exported schemas from the test APK's assets.
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
}

ksp {
    // Keeps each Room schema version in git so migrations can be written and tested.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.work.runtime.ktx)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.session)
    implementation(libs.retrofit)
    implementation(libs.okhttp)
    implementation(libs.youtubedl.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.video)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // On-device tests: the download worker against a local server, and Compose components.
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.work.testing)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
