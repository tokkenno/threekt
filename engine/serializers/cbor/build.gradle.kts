plugins {
    id("threekt.multiplatform-library")
}

kotlin {
    js {
        outputModuleName = "threekt-serializers-cbor"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":engine:core"))
            implementation(libs.kotlinx.serialization.cbor)
        }
        commonTest.dependencies {
            implementation(project(":engine:geometry"))
        }
    }
}
