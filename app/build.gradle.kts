plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.ktlint)
}

// versionCode is derived from the one version source, so an upgrade is always accepted by Android:
// 1.2.3 -> 10203. A pre-release suffix ("-rc1") does not change the code.
val appVersionName: String = providers.gradleProperty("appVersionName").get()
val appVersionCode: Int =
    appVersionName
        .substringBefore('-')
        .split('.')
        .map(String::toInt)
        .let { (major, minor, patch) -> major * 10_000 + minor * 100 + patch }

// The release keystore reaches the build as a file path and a password in the environment; a
// debug build signs with the SDK's debug key and needs neither.
val releaseKeystoreFile: Provider<String> = providers.environmentVariable("RELEASE_KEYSTORE_FILE")
val releaseKeystorePassword: Provider<String> = providers.environmentVariable("RELEASE_KEYSTORE_PASSWORD")

// The Firebase project configuration is not in the repository. A build that has it (CI injects it for a
// release) delivers notifications through Google's push service where Google Play services exist; a build
// without it compiles and runs with the helper-app path only.
val firebaseConfigured = file("google-services.json").exists()
if (firebaseConfigured) {
    pluginManager.apply(
        libs.plugins.google.services
            .get()
            .pluginId,
    )
}

android {
    namespace = "com.frederikberg.mailverdict"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "com.frederikberg.mailverdict"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystoreFile.isPresent && releaseKeystorePassword.isPresent) {
            create("release") {
                storeFile = file(releaseKeystoreFile.get())
                storePassword = releaseKeystorePassword.get()
                keyAlias = "release"
                keyPassword = releaseKeystorePassword.get()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    jvmToolchain(21)
}

// An unsigned release APK installs nowhere and Google Play refuses an unsigned bundle, so a release
// build without the keystore fails instead of producing one.
val requireReleaseSigning =
    tasks.register("requireReleaseSigning") {
        val present = releaseKeystoreFile.isPresent && releaseKeystorePassword.isPresent
        val message = "A release build needs RELEASE_KEYSTORE_FILE and RELEASE_KEYSTORE_PASSWORD in the environment."
        doLast { check(present) { message } }
    }
tasks.matching { it.name == "packageRelease" || it.name == "bundleRelease" }.configureEach {
    dependsOn(requireReleaseSigning)
}

// Unit tests run on the JVM, where Robolectric brings the desktop build of the same classes.
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude(group = "org.conscrypt", module = "conscrypt-android")
}

dependencies {
    implementation(project(":kit"))

    constraints {
        // Google's libraries bring one too old for the results of other screens to arrive in.
        implementation(libs.androidx.fragment)
    }

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.browser)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.timber)
    implementation(libs.unifiedpush.connector)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.play.services.base)
    // The post-quantum half of what seals the phone's secret on its way to the server.
    implementation(libs.conscrypt.android)
    implementation(libs.zxing.core)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.play.services.code.scanner)

    debugImplementation(libs.nanohttpd)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
}
