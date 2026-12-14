plugins {
    id("threekt.multiplatform-library")
}

kotlin {
    js {
        outputModuleName = "threekt-loaders-3ds"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":engine:core"))
        }
    }
}
