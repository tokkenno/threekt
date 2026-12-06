plugins {
    id("threekt.multiplatform-library")
}

kotlin {
    js {
        outputModuleName = "threekt-textures"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":engine:core"))
        }
    }
}
