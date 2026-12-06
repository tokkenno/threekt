plugins {
    id("threekt.multiplatform-library")
}

kotlin {
    js {
        outputModuleName = "threekt-loaders-fonts"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":engine:core"))
            api(project(":engine:geometry"))
            implementation(project(":engine:serializers:json"))
        }
    }
}
