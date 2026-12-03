plugins {
    id("threekt.multiplatform-library")
}

// The math module has no dependencies: every other engine module builds on it through the core.
kotlin {
    js {
        outputModuleName = "threekt-math"
    }
}
