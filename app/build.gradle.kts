plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release builds set OF_BUILD_NUMBER (the commit count) and OF_COMMIT; local builds have 0 and "".
val buildNumber = providers.environmentVariable("OF_BUILD_NUMBER").orNull?.toIntOrNull() ?: 0
val buildCommit = providers.environmentVariable("OF_COMMIT").orNull ?: ""
// Release signing: the keystore OF_KEYSTORE names (kept in the git-ignored keys\); without it, the debug key.
val releaseKeystore = providers.environmentVariable("OF_KEYSTORE").orNull
// Phase 01 control experiment (scripts\build.ps1 -NoDirectBoot): the home activity without direct-boot awareness.
val directBootAware = (project.findProperty("ofDirectBoot")?.toString() != "false").toString()

android {
    namespace = "dev.oneform.launcher"
    // Compose 1.13 and core 1.19 need compileSdk 37.1+. Only the compile SDK: targetSdk stays 36 (PLAN section 2).
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "dev.oneform.launcher"
        minSdk = 29
        targetSdk = 36
        versionCode = if (buildNumber > 0) buildNumber else 1
        versionName = "1.0.0-rc5"
        buildConfigField("int", "BUILD_NUMBER", "$buildNumber")
        buildConfigField("String", "COMMIT", "\"$buildCommit\"")
        manifestPlaceholders["directBootAware"] = directBootAware
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = providers.environmentVariable("OF_KEYSTORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("OF_KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("OF_KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
        }
        // The test app (same id and debug key as debug, so it installs over it, debug commands included) built like a
        // release: R8, not debuggable. Smoothness and memory are judged with it. scripts\build.ps1 -Config staging
        create("staging") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-staging"
            proguardFiles("proguard-staging.pro")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    sourceSets.getByName("staging") {   // the debug commands (Kotlin: the kotlin set; the java set is not compiled by it)
        kotlin.directories += "src/debug/java"
        res.directories += "src/debug/res"
        manifest.srcFile("src/debug/AndroidManifest.xml")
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
        unitTests.isReturnDefaultValues = true
    }

    lint {
        // Android 16/17 paths are written to the documented behaviour; NewApi must stay an error (PLAN section 10).
        error += "NewApi"
    }
}

dependencies {
    implementation(libs.core)
    implementation(libs.recyclerview)
    implementation(libs.dynamicanimation)
    implementation(libs.coroutines.android)
    implementation(libs.profileinstaller)   // the baseline profile, installed by OneFormApp after the unlock

    // Settings and onboarding only: none of this is loaded on the home screen's start path.
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)   // Android's org.json is a stub in JVM tests
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.uiautomator)
}
