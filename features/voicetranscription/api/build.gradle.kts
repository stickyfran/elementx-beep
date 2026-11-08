plugins {
    id("io.element.android-compose-library")
}

android {
    namespace = "io.element.android.features.voicetranscription.api"
}

dependencies {
    implementation(projects.libraries.architecture)
    api(projects.libraries.matrix.api)
    implementation(projects.libraries.designsystem)
    implementation(projects.libraries.compound)
    implementation(projects.libraries.uiStrings)
    implementation(libs.androidx.annotationjvm)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.coroutines.core)
}
