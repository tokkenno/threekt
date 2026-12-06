package com.aitorgf.threekt.loaders.gltf

import com.aitorgf.threekt.core.BufferGeometry
import kotlin.js.JsExport

/**
 * Decodes Draco meshes and point clouds. The browser's [preload] initializes the bundled
 * WebAssembly decoder. JVM applications supply a [DracoDecoder] when constructing the loader.
 *
 * The adapter API uses byte arrays and explicit attribute names rather than the upstream worker
 * configuration object. Decoding runs synchronously once the decoder is ready.
 */
@JsExport
class DRACOLoader(private val decoder: DracoDecoder? = null) {
    /** Initializes the default decoder asynchronously and calls [onLoad] when ready. */
    fun preload(onLoad: () -> Unit, onError: (String) -> Unit) {
        if (decoder != null) onLoad() else preloadDracoDecoder(onLoad, onError)
    }

    /** Reads a standalone Draco mesh or point cloud using default Draco attribute semantics. */
    fun parse(data: ByteArray): BufferGeometry = decodeGeometry(data, intArrayOf(-1, -2, -3, -4),
        arrayOf("position", "normal", "color", "uv"))

    /** Reads geometry using unique Draco attribute IDs, as required by glTF. */
    fun decodeGeometry(data: ByteArray, attributeIds: IntArray, attributeNames: Array<String>): BufferGeometry {
        require(attributeIds.size == attributeNames.size)
        return (decoder ?: defaultDracoDecoder()).decode(data, attributeIds, attributeNames)
    }
}

internal expect fun preloadDracoDecoder(onLoad: () -> Unit, onError: (String) -> Unit)
internal expect fun defaultDracoDecoder(): DracoDecoder
