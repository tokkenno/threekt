package com.aitorgf.threekt.textures

import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * Creates a texture directly from raw texel data, whose first row is at the bottom. Call [markUpdated]
 * after writing to the data so that renderers upload it again.
 *
 * ```kotlin
 * val data = ByteArray(width * height * 4)
 * val texture = Uint8DataTexture(data, width, height)
 * ```
 *
 * Deviations from Three.js:
 * - Three.js takes any typed array with a `type` constant. Threekt has one subclass per array type, each
 *   with a typed `data` array and a fixed [type]: [Uint8DataTexture], [Float16DataTexture],
 *   [Float32DataTexture], [Int32DataTexture] and [Uint32DataTexture], as [com.aitorgf.threekt.core.BufferAttribute]
 *   does for attributes.
 * - The data, [width], [height] and [format] cannot be replaced, so their sizes always match. The data
 *   holds exactly `width * height * format.components` values; `unpackAlignment` is therefore always 1.
 * - The `image` object is replaced by [width], [height] and the `data` of the subclass.
 *
 * @param width The width of the texture in texels.
 * @param height The height of the texture in texels.
 * @param format The channels of each texel.
 */
@JsExport
abstract class DataTexture(
    val width: Int,
    val height: Int,
    val format: TextureFormat,
) : Texture() {
    /** The type of each component of the data, given by the subclass. */
    abstract val type: TextureDataType

    /** The number of values of the data. */
    abstract val size: Int

    init {
        require(width > 0 && height > 0) { "The texture must have at least one texel." }
        colorSpace = ColorSpace.None
        minFilter = TextureFilter.Nearest
        magFilter = TextureFilter.Nearest
        generateMipmaps = false
        flipY = false
    }

    /** Throws unless the data holds one value per component of each texel. Subclasses call it once. */
    protected fun requireSize() {
        require(width.toLong() * height * format.components == size.toLong()) {
            "A $width × $height ${format.name} texture needs ${width.toLong() * height * format.components} values, not $size."
        }
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("width", width),
        ValueNode("height", height),
        ValueNode("format", format.name),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        require(o.read("width", width) == width && o.read("height", height) == height) {
            "The texture is $width × $height texels."
        }
        require(o.enum("format", format) == format) { "The texture is ${format.name}." }
        markUpdated()
    }
}
