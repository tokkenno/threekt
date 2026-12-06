plugins {
    id("threekt.multiplatform-library")
}

kotlin {
    js {
        outputModuleName = "threekt-loaders-animation"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":engine:core"))
            api(project(":engine:animation"))
        }
    }
}
