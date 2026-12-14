package com.aitorgf.threekt.loaders.gltf

import kotlin.js.Promise

@JsModule("./meshopt/decoder.mjs")
@JsName("MeshoptDecoder")
private external val meshoptModule: dynamic

/** Initializes the packaged browser decoder and supplies it to [GLTFLoader.setMeshoptDecoder]. */
@JsExport
fun preloadMeshoptDecoder(onLoad: (com.aitorgf.threekt.loaders.gltf.MeshoptDecoder) -> Unit, onError: (String) -> Unit) {
    val ready = meshoptModule.ready.unsafeCast<Promise<dynamic>>()
    ready.then<Unit>({
        onLoad(com.aitorgf.threekt.loaders.gltf.MeshoptDecoder { input, count, stride, mode, filter ->
            val output = ByteArray(count * stride)
            val source: dynamic = js("new Uint8Array(input.buffer, input.byteOffset, input.byteLength)")
            val destination: dynamic = js("new Uint8Array(output.buffer, output.byteOffset, output.byteLength)")
            meshoptModule.decodeGltfBuffer(destination, count, stride, source, mode, filter)
            output
        })
    }, { error -> onError(error.message ?: "Meshopt initialization failed.") })
}
