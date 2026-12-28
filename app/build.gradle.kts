import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val localConfig = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
val cloudUrl = localConfig.getProperty("SUPABASE_URL", "").trim()
val publishable = localConfig.getProperty("SUPABASE_PUBLISHABLE_KEY", "").trim()
require((cloudUrl.isEmpty() && publishable.isEmpty()) ||
    (cloudUrl.matches(Regex("https://[a-z0-9]{20}[.]supabase[.]co/?")) &&
        publishable.matches(Regex("sb_publishable_[A-Za-z0-9_-]{20,128}")))) {
    "Provide a hosted Supabase URL and publishable key together, or leave both empty."
}

android {
    namespace = "kz.lexi.app"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt())
    }

    defaultConfig {
        applicationId = "kz.lexi.app"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        buildConfigField("String", "SUPABASE_URL", "\"$cloudUrl\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$publishable\"")
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            if (providers.gradleProperty("lexiIsolatedTests").orNull == "true") {
                applicationIdSuffix = when {
                    providers.gradleProperty("lexiAuthFirstTests").orNull == "ci" -> ".authfirst.ci.instrumentation"
                    providers.gradleProperty("lexiAuthFirstTests").isPresent -> ".authfirst.instrumentation"
                    providers.gradleProperty("lexiPlanTests").isPresent -> ".plan.instrumentation"
                    else -> ".instrumentation"
                }
            }
        }
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.javaTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.javaTarget.get())
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.serialization.core)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.coroutines.core)
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":domain"))
    implementation(project(":data:network"))
    implementation(project(":data:database"))
    implementation(libs.room.runtime)
    implementation(project(":data:repository"))
    implementation(project(":worker"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:auth"))
    implementation(project(":feature:home"))
    implementation(project(":feature:search"))
    implementation(project(":feature:dictionary"))
    implementation(project(":feature:learning"))
    implementation(project(":feature:statistics"))
    implementation(project(":feature:profile"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.leakcanary.android)
}
