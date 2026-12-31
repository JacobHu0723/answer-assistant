import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.jacob.answerassistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jacob.answerassistant"
        minSdk = 29
        targetSdk = 35
        versionCode = 5
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Personal sideload channel: release builds share the machine-local debug key so an
            // installed build can update in place. Back up that keystore: a replacement key
            // cannot be installed over this one, and local data would be lost after uninstall.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        // 关于 shows versionName from BuildConfig.
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // MockK attaches its agent in-process; without this, the JVM refuses self-attach
            // and MockK falls back to a helper process that the sandbox blocks.
            all { test -> test.jvmArgs("-Djdk.attach.allowAttachSelf=true") }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.okhttp)
    // R67: backdrop blur lives in the app module only, so the Haze API never leaks into
    // :core:designsystem.
    implementation(libs.haze)

    implementation(project(":core:designsystem"))
    implementation(project(":core:data"))
    implementation(project(":core:ai"))
    implementation(project(":core:session"))
    implementation(project(":core:render"))
    implementation(project(":core:capture"))
    implementation(project(":core:overlay"))
    implementation(project(":core:update"))

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.mockwebserver)
    // Compose UI tests also run on the JVM under Robolectric, so the device is not the only
    // place the stateless screens can be exercised.
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}
