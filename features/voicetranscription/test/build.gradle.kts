plugins {
    id("io.element.android-library")
}

android {
    namespace = "io.element.android.features.voicetranscription.test"
}

dependencies {
    implementation(projects.features.voicetranscription.api)
    implementation(libs.coroutines.core)
    implementation(libs.kotlinx.collections.immutable)
}
