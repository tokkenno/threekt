package com.aitorgf.threekt.loaders.textures

import com.aitorgf.threekt.textures.CompressedMipmap
import kotlin.js.Promise

@JsModule("./basis/decoder.mjs")
private external fun createDecoder(): Promise<dynamic>

private var pending: Promise<dynamic>? = null
private var decoder: KTX2Transcoder? = null

/** Loads the packaged Basis Universal decoder once and invokes [onLoad] when ready. */
@JsExport
fun preloadBasisTranscoder(onLoad: () -> Unit, onError: (String) -> Unit) {
    val request = pending ?: createDecoder().also { pending = it }
    request.then<Unit>({ module ->
        decoder = KTX2Transcoder { data -> decode(module, data) }
        onLoad()
    }, { error ->
        pending = null
        onError(error.message ?: "Basis Universal initialization failed.")
    })
}

internal actual fun defaultKTX2Transcoder(): KTX2Transcoder? = decoder

private fun decode(module: dynamic, data: ByteArray): Array<CompressedMipmap> {
    val file: dynamic = js("new module.KTX2File(new Uint8Array(data.buffer, data.byteOffset, data.byteLength))")
    try {
        check(succeeded(file.isValid()) && succeeded(file.startTranscoding())) { "KTX2Loader: Basis initialization failed." }
        val count = file.getLevels() as Int
        val width = file.getWidth() as Int
        val height = file.getHeight() as Int
        return Array(count) { level ->
            val format = 13 // Basis cTFRGBA32.
            val size = file.getImageTranscodedSizeInBytes(level, 0, 0, format) as Int
            val pixels = ByteArray(size)
            val bytes: dynamic = js("new Uint8Array(pixels.buffer, pixels.byteOffset, pixels.byteLength)")
            check(succeeded(file.transcodeImage(bytes, level, 0, 0, format, 0, -1, -1))) {
                "KTX2Loader: Basis transcoding failed."
            }
            CompressedMipmap(pixels, mipDimension(width, level), mipDimension(height, level))
        }
    } finally {
        file.close()
        file.delete()
    }
}

private fun succeeded(value: Any?): Boolean = when (value) {
    is Boolean -> value
    is Number -> value.toInt() != 0
    else -> false
}
