import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val macmediaVersionName = (project.findProperty("MACMEDIA_VERSION_NAME") as String?)?.takeIf { it.isNotBlank() } ?: "0.1.0-mvp"
val macmediaVersionCode = (project.findProperty("MACMEDIA_VERSION_CODE") as String?)?.toIntOrNull() ?: 1
val ksPath = System.getenv("MACMEDIA_KEYSTORE_PATH")
val ksPassword = System.getenv("MACMEDIA_KEYSTORE_PASSWORD")
val keyAliasEnv = System.getenv("MACMEDIA_KEY_ALIAS")
val keyPasswordEnv = System.getenv("MACMEDIA_KEY_PASSWORD")
val hasReleaseSigning = !ksPath.isNullOrBlank() && File(ksPath).exists() &&
    !ksPassword.isNullOrBlank() && !keyAliasEnv.isNullOrBlank() && !keyPasswordEnv.isNullOrBlank()

android {
    namespace = "io.macmedia.wear"
    compileSdk = 36

    defaultConfig {
        // MUST match :app applicationId for Wearable Data Layer communication.
        applicationId = "io.macmedia.app"
        minSdk = 30
        targetSdk = 36
        versionCode = macmediaVersionCode
        versionName = macmediaVersionName
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = File(ksPath!!)
                storePassword = ksPassword
                keyAlias = keyAliasEnv
                keyPassword = keyPasswordEnv
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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
}

dependencies {
    implementation(project(":shared-protocol"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.fragment)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material.icons)

    implementation(libs.androidx.wear.compose.material)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear)
    implementation(libs.androidx.wear.ongoing)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.play.services.wearable)
}
