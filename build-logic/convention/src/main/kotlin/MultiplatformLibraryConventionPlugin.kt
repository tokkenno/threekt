import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Shared Kotlin Multiplatform setup for every engine module.
 *
 * Each module compiles to a JVM jar and a Kotlin/JS klib. The JS target is declared as a browser library with
 * ES modules and TypeScript definitions so that the module can be tested on its own, but the npm packages are
 * assembled by `:engine:dist:npm`, which links every module once with per-module granularity.
 *
 * Dokka documents each module from its KDoc under the name of its ES module, for example `threekt-render-gl` for
 * `:engine:render:gl`. The root project aggregates every module into one site with `./gradlew :dokkaGenerate`.
 * A `Module.md` next to the module's build script describes the module on that site, and every declaration links
 * to its source on the `master` branch of the repository set by the `threekt.repositoryUrl` Gradle property.
 */
class MultiplatformLibraryConventionPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("org.jetbrains.dokka")
        val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
        extensions.configure(KotlinMultiplatformExtension::class.java) {
            jvmToolchain(21)
            jvm()
            js {
                browser()
                binaries.library()
                generateTypeScriptDefinitions()
                compilerOptions {
                    target.set("es2015")
                }
            }
            sourceSets.all {
                languageSettings.optIn("kotlin.js.ExperimentalJsExport")
            }
            sourceSets.getByName("commonTest").dependencies {
                implementation(libs.findLibrary("kotlin-test").get())
            }
        }
        extensions.configure(DokkaExtension::class.java) {
            moduleName.set("threekt-" + path.removePrefix(":engine:").replace(':', '-'))
            val repositoryUrl = providers.gradleProperty("threekt.repositoryUrl")
            val modulePath = projectDir.relativeTo(rootDir).invariantSeparatorsPath
            dokkaSourceSets.configureEach {
                includes.from(layout.projectDirectory.file("Module.md").asFile.takeIf { it.exists() } ?: emptyList<Any>())
                sourceLink {
                    localDirectory.set(layout.projectDirectory.dir("src"))
                    remoteUrl(repositoryUrl.map { "$it/blob/master/$modulePath/src" })
                    remoteLineSuffix.set("#L")
                }
            }
        }
    }
}
