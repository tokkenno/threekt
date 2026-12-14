package com.aitorgf.threekt.modifiers

import kotlin.js.Promise

@JsModule("./meshopt/simplifier.mjs")
private external val meshopt: dynamic

/** Initializes the packaged meshoptimizer WebAssembly backend and returns a ready modifier. */
@JsExport
fun preloadSimplifyModifier(onLoad: (SimplifyModifier) -> Unit, onError: (String) -> Unit) {
    if (meshopt.supported != true) {
        onError("WebAssembly mesh simplification is unavailable.")
        return
    }
    val ready: Promise<dynamic> = meshopt.ready
    ready.then<Unit>({
        onLoad(SimplifyModifier(MeshoptSimplifier { indices, positions, attributes, weights, target ->
            val source: dynamic = js("new Uint32Array(indices.buffer, indices.byteOffset, indices.length)")
            val simplified = if (weights.isEmpty()) meshopt.simplify(source, positions, 3, target, 1)
            else meshopt.simplifyWithAttributes(source, positions, 3, attributes, weights.size, weights.toTypedArray(), null, target, 1)
            js("Int32Array.from(simplified[0])").unsafeCast<IntArray>()
        }))
    }, { error ->
        onError(error.message ?: "Meshopt simplifier initialization failed.")
    })
}
