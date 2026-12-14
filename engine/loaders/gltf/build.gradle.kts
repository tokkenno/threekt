plugins {
    id("threekt.multiplatform-library")
}

kotlin {
    js {
        outputModuleName = "threekt-loaders-gltf"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":engine:core"))
            api(project(":engine:animation"))
            implementation(project(":engine:serializers:json"))
            implementation(project(":engine:textures"))
            api(project(":engine:loaders:textures"))
        }
    }
}
