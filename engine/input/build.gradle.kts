plugins {
    id("threekt.multiplatform-library")
}

kotlin {
    js {
        outputModuleName = "threekt-input"
    }
    sourceSets {
        // GlfwInputSurface compiles against GLFW; applications that use it bring lwjgl-glfw and its natives.
        jvmMain.dependencies {
            compileOnly(libs.lwjgl.glfw)
        }
        jvmTest.dependencies {
            implementation(libs.lwjgl.glfw)
        }
    }
}
