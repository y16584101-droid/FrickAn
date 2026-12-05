plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.pickle.liquidglasslauncher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.pickle.liquidglasslauncher"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "4.0.0"
        vectorDrawables { useSupportLibrary = true }
    }

    buildTypes {
        debug { isMinifyEnabled = false }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }

    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    // Real-time backdrop blur drawn by the GPU (RenderEffect) instead of a pre-blurred bitmap.
    implementation("dev.chrisbanes.haze:haze:0.7.3")
    // Real spring physics (SpringAnimation / SpringForce) for taps, flings and sliders.
    implementation("androidx.dynamicanimation:dynamicanimation-ktx:1.1.0")
    // Real rigid-body physics: gravity, restitution, friction, collisions for the icon playground.
    implementation("org.jbox2d:jbox2d-library:2.2.1.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
