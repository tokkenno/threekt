package com.aitorgf.threekt.loaders.gltf

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import org.khronos.webgl.Float32Array
import org.khronos.webgl.Int32Array
import kotlin.js.Promise

@JsModule("./draco/decoder.mjs")
private external fun createDracoModule(): Promise<dynamic>

private var dracoPromise: Promise<dynamic>? = null
private var dracoModule: dynamic = null

internal actual fun preloadDracoDecoder(onLoad: () -> Unit, onError: (String) -> Unit) {
    val pending = dracoPromise ?: createDracoModule().also { dracoPromise = it }
    pending.then<Unit>({ module ->
        dracoModule = module
        onLoad()
    }, { error ->
        dracoPromise = null
        onError(error.message ?: "DRACOLoader: The decoder could not be initialized.")
    })
}

internal actual fun defaultDracoDecoder(): DracoDecoder {
    val module = dracoModule ?: error("DRACOLoader: Call preload before decoding.")
    return DracoDecoder { data, attributeIds, attributeNames -> decode(module, data, attributeIds, attributeNames) }
}

private fun decode(module: dynamic, data: ByteArray, ids: IntArray, names: Array<String>): BufferGeometry {
    val decoder = js("new module.Decoder()")
    val type = decoder.GetEncodedGeometryType(data)
    val triangles = type == module.TRIANGULAR_MESH
    require(triangles || type == module.POINT_CLOUD) { "DRACOLoader: Unexpected geometry type." }
    val shape = if (triangles) js("new module.Mesh()") else js("new module.PointCloud()")
    try {
        val status = if (triangles) decoder.DecodeArrayToMesh(data, data.size, shape)
        else decoder.DecodeArrayToPointCloud(data, data.size, shape)
        check(status.ok() as Boolean) { "DRACOLoader: Decoding failed: ${status.error_msg()}." }
        val geometry = BufferGeometry()
        if (triangles) {
            val count = (shape.num_faces() as Int) * 3
            val pointer = module._malloc(count * 4) as Int
            try {
                check(decoder.GetTrianglesUInt32Array(shape, count * 4, pointer) as Boolean)
                val view = Int32Array(module.HEAPF32.buffer, pointer, count)
                geometry.setIndex(IntArray(count) { view.asDynamic()[it] as Int })
            } finally {
                module._free(pointer)
            }
        }
        for (index in ids.indices) {
            val id = ids[index]
            val attribute = if (id >= 0) decoder.GetAttributeByUniqueId(shape, id)
            else {
                val semantic = when (id) {
                    -1 -> module.POSITION
                    -2 -> module.NORMAL
                    -3 -> module.COLOR
                    else -> module.TEX_COORD
                }
                val ordinal = decoder.GetAttributeId(shape, semantic) as Int
                if (ordinal < 0) continue
                decoder.GetAttribute(shape, ordinal)
            }
            val itemSize = attribute.num_components() as Int
            val count = (shape.num_points() as Int) * itemSize
            val pointer = module._malloc(count * 4) as Int
            try {
                check(decoder.GetAttributeDataArrayForAllPoints(shape, attribute, module.DT_FLOAT32, count * 4, pointer) as Boolean)
                val view = Float32Array(module.HEAPF32.buffer, pointer, count)
                geometry.setAttribute(names[index], Float32BufferAttribute(FloatArray(count) { view.asDynamic()[it] as Float }, itemSize))
            } finally {
                module._free(pointer)
            }
        }
        geometry.userData["dracoPoints"] = !triangles
        return geometry
    } finally {
        module.destroy(shape)
        module.destroy(decoder)
    }
}
