plugins {
    // Puts the convention plugin, and with it the Kotlin Gradle plugin, on the root build classpath once, so that
    // every subproject loads the same Kotlin plugin classes.
    id("threekt.multiplatform-library") apply false
    // Aggregates the KDoc of every engine module into one HTML site: `./gradlew :dokkaGenerate` writes it to
    // `build/dokka/html`.
    alias(libs.plugins.dokka)
}

dokka {
    moduleName.set("Threekt")
    // The site is published under `api/` of the project page, which the header icon links back to.
    pluginsConfiguration.html {
        homepageLink.set("https://tokkenno.github.io/threekt/")
        footerMessage.set("Threekt API reference · <a href=\"https://tokkenno.github.io/threekt/\">Project page</a>")
    }
}

dependencies {
    dokka(project(":engine:math"))
    dokka(project(":engine:core"))
    dokka(project(":engine:input"))
    dokka(project(":engine:controls"))
    dokka(project(":engine:exporters"))
    dokka(project(":engine:geometry"))
    dokka(project(":engine:modifiers"))
    dokka(project(":engine:helpers"))
    dokka(project(":engine:loaders:gltf"))
    dokka(project(":engine:loaders:wavefront"))
    dokka(project(":engine:loaders:3mf"))
    dokka(project(":engine:loaders:3ds"))
    dokka(project(":engine:loaders:ply"))
    dokka(project(":engine:loaders:stl"))
    dokka(project(":engine:loaders:pointcloud"))
    dokka(project(":engine:loaders:animation"))
    dokka(project(":engine:loaders:fonts"))
    dokka(project(":engine:loaders:textures"))
    dokka(project(":engine:loaders:pdb"))
    dokka(project(":engine:loaders:gcode"))
    dokka(project(":engine:loaders:vox"))
    dokka(project(":engine:textures"))
    dokka(project(":engine:audio"))
    dokka(project(":engine:animation"))
    dokka(project(":engine:serializers:json"))
    dokka(project(":engine:serializers:cbor"))
    dokka(project(":engine:render:gl"))
    dokka(project(":engine:render:vulkan"))
}
