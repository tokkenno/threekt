plugins {
    id("threekt.multiplatform-library")
}

val lwjglNatives = run {
    val os = System.getProperty("os.name").lowercase()
    val arm = System.getProperty("os.arch").let { it == "aarch64" || it.startsWith("arm") }
    when {
        os.contains("win") -> if (arm) "natives-windows-arm64" else "natives-windows"
        os.contains("mac") -> if (arm) "natives-macos-arm64" else "natives-macos"
        else -> if (arm) "natives-linux-arm64" else "natives-linux"
    }
}

kotlin {
    js {
        outputModuleName = "threekt-render-vulkan"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":engine:core"))
        }
        jvmMain.dependencies {
            api(libs.lwjgl)
            api(libs.lwjgl.vulkan)
            implementation(libs.lwjgl.shaderc)
        }
        jvmTest.dependencies {
            implementation(project(":engine:geometry"))
        }
    }
}

// The tests draw with the system Vulkan loader, for example on Mesa's lavapipe, and need the LWJGL natives.
dependencies {
    "jvmTestRuntimeOnly"(variantOf(libs.lwjgl) { classifier(lwjglNatives) })
    "jvmTestRuntimeOnly"(variantOf(libs.lwjgl.shaderc) { classifier(lwjglNatives) })
}

// Prefer Mesa's software rasterizer for reproducible pixels when it is installed. Pass
// -Pthreekt.vulkan.device=<part of a device name> to run the tests on another device.
tasks.named<Test>("jvmTest") {
    systemProperty("threekt.vulkan.device", providers.gradleProperty("threekt.vulkan.device").getOrElse("llvmpipe"))
}
