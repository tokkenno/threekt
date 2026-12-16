rootProject.name = "threekt"

pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(":engine:math")
include(":engine:core")
include(":engine:input")
include(":engine:controls")
include(":engine:exporters")
include(":engine:geometry")
include(":engine:modifiers")
include(":engine:helpers")
include(":engine:loaders:gltf")
include(":engine:loaders:wavefront")
include(":engine:loaders:3mf")
include(":engine:loaders:3ds")
include(":engine:loaders:ply")
include(":engine:loaders:stl")
include(":engine:loaders:pointcloud")
include(":engine:loaders:animation")
include(":engine:loaders:fonts")
include(":engine:loaders:textures")
include(":engine:loaders:pdb")
include(":engine:loaders:gcode")
include(":engine:loaders:vox")
include(":engine:textures")
include(":engine:audio")
include(":engine:animation")
include(":engine:serializers:json")
include(":engine:serializers:cbor")
include(":engine:render:gl")
include(":engine:render:vulkan")
include(":engine:dist:npm")
project(":engine:dist").projectDir = file("engine/.dist")
project(":engine:dist:npm").projectDir = file("engine/.dist/npm")
include(":jvmExamples")