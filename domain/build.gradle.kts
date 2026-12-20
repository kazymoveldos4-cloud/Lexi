plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.toVersion(libs.versions.javaTarget.get())
    targetCompatibility = sourceCompatibility
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget(libs.versions.javaTarget.get()))
    }
}

dependencies {
    api(project(":core:common"))
    api(libs.coroutines.core)
    testImplementation(libs.junit)
    api(project(":core:model"))
}
