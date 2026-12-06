package com.aitorgf.threekt.loaders.threemf

import com.aitorgf.threekt.objects.Group
import kotlin.js.JsExport

/**
 * Loads the meshes, materials, textures, assemblies and beam lattices of a 3MF archive.
 *
 * Like other Threekt loaders, this loader accepts bytes and leaves fetching to the application.
 * It keeps the file's Z-up coordinate system. On JavaScript, embedded textures update in place
 * when the browser finishes decoding them. Lattices use instanced cylinders and spheres in
 * place of the upstream merged geometry. Extension handlers receive XML text and typed mesh data
 * in place of a DOM element and an untyped object. The scene keeps object names. Materials have no name
 * property in Threekt. Volumetric and implicit resources are not rendered.
 */
@JsExport
class ThreeMFLoader {
    private val extensions = mutableListOf<ThreeMFExtension>()

    /** A snapshot of the registered extensions, in registration order. */
    val availableExtensions: Array<ThreeMFExtension> get() = extensions.toTypedArray()

    /** Registers an extension to run before geometry is built for a model declaring its namespace. */
    fun addExtension(extension: ThreeMFExtension) {
        extensions.add(extension)
    }

    /** Parses a ZIP or ZIP64 3MF archive and returns the build items as a [Group]. */
    fun parse(data: ByteArray): Group = ThreeMFDocument(ThreeMFArchive(data), availableExtensions).build()
}
