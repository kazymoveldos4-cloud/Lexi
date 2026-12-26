plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "kz.lexi.data.repository"
    compileSdk = libs.versions.compileSdk.get().toInt()
    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.javaTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.javaTarget.get())
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    implementation(project(":domain"))
    implementation(project(":core:model"))
    implementation(project(":data:database"))
    implementation(project(":data:network"))
}
