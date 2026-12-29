plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api(project(":contract"))
    api(libs.okhttp)
    api(libs.kotlinx.coroutines.core)
    implementation(libs.jsoup)
    implementation(libs.tink)
    // The same classes as the Android build of the library, which :app brings with its native code.
    compileOnly(libs.conscrypt.jvm)

    testImplementation(libs.junit)
    testImplementation(libs.conscrypt.jvm)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}

// The server's adaptive fixture bodies, vendored with the contract snapshot, are what fixture mode's
// Colours folder shows; packaging the one vendored copy keeps a second from drifting.
tasks.named<ProcessResources>("processResources") {
    from(rootProject.file("contract/src/test/resources/api-contract/appearance-fixtures.json")) {
        into("fixtures")
    }
}
