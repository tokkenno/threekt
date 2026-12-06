@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.textures

import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/** Creates core textures from encoded images supported by the platform. */
@JsExport
class ImageTextureDecoder private constructor() {
    companion object {
        /**
         * Decodes [data] according to its [mimeType]. On the JVM the returned texture contains the
         * decoded pixels. In the browser it starts with a one-pixel image and updates in place when
         * decoding finishes. Set sampling parameters and color space on the returned texture.
         */
        @JsStatic
        fun decode(data: ByteArray, mimeType: String): Texture = decodeImageTexture(data, mimeType)
    }
}
