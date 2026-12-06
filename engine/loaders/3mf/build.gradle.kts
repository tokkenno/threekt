plugins {
    id("threekt.multiplatform-library")
}

kotlin {
    js {
        outputModuleName = "threekt-loaders-3mf"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":engine:core"))
            implementation(project(":engine:geometry"))
            implementation(project(":engine:textures"))
        }
    }
}
