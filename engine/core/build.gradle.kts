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
            api(libs.kermit)
        }
        commonTest.dependencies {
            implementation(project(":engine:geometry"))
        }
    }
}
