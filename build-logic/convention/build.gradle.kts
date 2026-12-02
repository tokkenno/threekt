plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.kotlin.gradlePlugin)
    implementation(libs.dokka.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("multiplatformLibrary") {
            id = "threekt.multiplatform-library"
            implementationClass = "MultiplatformLibraryConventionPlugin"
        }
    }
}
