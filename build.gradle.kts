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
    dokka(project(":engine:controls"))
    dokka(project(":engine:exporters"))
    dokka(project(":engine:geometry"))
    dokka(project(":engine:helpers"))
    dokka(project(":engine:loaders"))
    dokka(project(":engine:audio"))
    dokka(project(":engine:animation"))
    dokka(project(":engine:serializers:json"))
    dokka(project(":engine:serializers:cbor"))
    dokka(project(":engine:render:gl"))
}
