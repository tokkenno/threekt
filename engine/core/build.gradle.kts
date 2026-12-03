plugins {
    id("threekt.multiplatform-library")
}

kotlin {
    js {
        outputModuleName = "threekt-core"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":engine:math"))
        }
        commonTest.dependencies {
            implementation(project(":engine:geometry"))
        }
    }
}
