plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "sk.tiktoklive.reader2026"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "sk.vasek.citajnahlas"
        minSdk = 26
        targetSdk = 35
        versionCode = 17
        versionName = "6.3.0"
        // Piper/ONNX native knižnice sú len arm64; na inom zariadení by hlas padal.
        ndk { abiFilters += "arm64-v8a" }
    }

    // Signing key is not included in the public source. Use your own keystore.

    lint { checkReleaseBuilds = false }

    buildTypes {
        getByName("debug") {
            // Rovnaký podpis ako release, aby sa dalo inštalovať cez starú verziu.
        }
        release {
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
        // Knižnica TikTokLiveJava je kompilovaná pre Javu 16 a používa novšie
        // Java API; bez desugaringu môže na telefóne padnúť NoSuchMethodError.
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/license.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/notice.txt",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties"
            )
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.navigation.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.credentials.lib)
    implementation(libs.work.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    // TikTokLiveJava prepísaná pre Android (java.net.http -> sk.vasek.http)
    implementation(files("libs/tiktok-client-android.jar", "libs/tiktok-api-android.jar", "libs/DepenDance-Full.jar", "libs/Injector.jar", "libs/Decorator.jar"))
    implementation(libs.gson)
    implementation(libs.protobuf.java)
    implementation(libs.java.websocket)
    implementation(libs.slf4j.api)
    implementation(libs.okhttp)
    coreLibraryDesugaring(libs.desugar)
}

tasks.withType<Test> {
    jvmArgs("-Djava.net.preferIPv4Stack=true")
}
