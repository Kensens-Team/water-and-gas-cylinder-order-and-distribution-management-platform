import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localSettings = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
val releaseApiUrl = providers.gradleProperty("gradApiUrl").orNull
val apiUrl = releaseApiUrl ?: localSettings.getProperty("gradApiUrl")
val devKey = localSettings.getProperty("gradDevAccessKey").orEmpty()
require(devKey.isEmpty() || devKey.matches(Regex("[a-f0-9]{64}")))
require(apiUrl == null || apiUrl.matches(Regex("https://[a-zA-Z0-9._:/-]+")))

val mapsKey = providers.gradleProperty("gradMapsAndroidKey").orNull
    ?: localSettings.getProperty("gradMapsAndroidKey").orEmpty()
require(mapsKey.matches(Regex("[a-zA-Z0-9_-]*")))

android {
    namespace = "com.keremboylu.waterdeliveryplatform"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.keremboylu.waterdeliveryplatform"
        manifestPlaceholders["mapsAndroidKey"] = mapsKey
        buildConfigField("boolean", "HAS_MAPS_KEY", mapsKey.isNotBlank().toString())
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            buildConfigField("String", "GRAD_DEV_ACCESS_KEY", "\"${devKey}\"")
            buildConfigField("String", "GRAD_API_URL", "\"${apiUrl ?: "http://127.0.0.1:5087"}\"")
        }
        release {
            buildConfigField("String", "GRAD_DEV_ACCESS_KEY", "\"\"")
            buildConfigField("String", "GRAD_API_URL", "\"${releaseApiUrl.orEmpty()}\"")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("com.google.maps.android:maps-compose:6.12.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
