plugins {
    id("threekt.multiplatform-library")
}

kotlin {
    js {
        outputModuleName = "threekt-exporters"
    }
    sourceSets {
        commonTest.dependencies {
            implementation(project(":engine:geometry"))
            implementation(project(":engine:loaders:wavefront"))
            implementation(project(":engine:loaders:stl"))
        }
        commonMain.dependencies {
            api(project(":engine:core"))
        }
    }
}
