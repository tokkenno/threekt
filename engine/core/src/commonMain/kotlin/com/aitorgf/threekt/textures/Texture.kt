package com.aitorgf.threekt.textures

import com.aitorgf.threekt.core.EventDispatcher
import com.aitorgf.threekt.math.Matrix3
import com.aitorgf.threekt.math.Vector2
import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.Serializable
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport
import kotlin.math.abs
import kotlin.math.floor

/**
 * Texture data whose source is supplied by a platform implementation, together with the sampling and
 * UV-transform settings that renderers apply when the texture is drawn.
 */
@JsExport
abstract class Texture : EventDispatcher(), Serializable {
    /** Releases renderer resources. Using this object again recreates them. */
    fun dispose() = dispatchEvent("dispose")

    /**
     * Platform image that holds the pixels, such as an `HTMLImageElement` or canvas in the browser, or
     * null when the texture has no source yet.
     */
    open val image: Any? get() = null

    /** Incremented by [markUpdated] so that renderers know to upload the pixels again. */
    var version = 0
        private set

    /**
     * Marks the source pixels as changed so that they are uploaded before the next draw. Replaces the
     * Three.js `needsUpdate = true` setter.
     */
    fun markUpdated() {
        version++
    }

    /**
     * Color space of the source pixels. Threekt defaults to [ColorSpace.SRGB] for existing image
     * textures, and [ColorSpace.None] matches the Three.js default for untagged data. Call
     * [markUpdated] if the color space changes after the first draw.
     */
    var colorSpace = ColorSpace.SRGB

    /** How the texture is sampled when used as an environment. */
    var mapping = TextureMapping.UV

    /** Minification filter, including mipmap filters. Changes apply on the next draw. */
    var minFilter = TextureFilter.LinearMipmapLinear

    /** Magnification filter. Accepts [TextureFilter.Nearest] or [TextureFilter.Linear]. */
    var magFilter = TextureFilter.Linear
        set(value) {
            require(value == TextureFilter.Nearest || value == TextureFilter.Linear)
            field = value
        }

    /**
     * Whether the image is flipped vertically on upload so that its first row is at `v = 1`, as in
     * Three.js. Call [markUpdated] after changing it.
     */
    var flipY = true

    /** Whether to generate mipmaps when [mipmaps] is empty. Call [markUpdated] after changing it. */
    var generateMipmaps = true

    /**
     * Optional platform images for explicit mipmap levels, starting with level zero. Each level
     * halves the previous dimensions down to a minimum of one. When present these replace [image]
     * and automatic generation. The renderer retains the array and uploads changes after [markUpdated].
     */
    var mipmaps: Array<Any> = emptyArray()

    /** Horizontal (U) wrapping mode. Renderers apply changes on the next draw. */
    var wrapS = Wrapping.ClampToEdge
    /** Vertical (V) wrapping mode. Renderers apply changes on the next draw. */
    var wrapT = Wrapping.ClampToEdge

    /**
     * Number of samples taken along the axis through the pixel with the highest texel density. Values
     * above the renderer's maximum are clamped when the texture is drawn; `1` disables anisotropic
     * filtering.
     */
    var anisotropy = 1

    /** UV offset added after [repeat] and [rotation]. A value of `1` shifts the image by its full size. */
    val offset = Vector2(0.0, 0.0)
    /** Number of times the image repeats along U and V. Use [Wrapping.Repeat] to tile it. */
    val repeat = Vector2(1.0, 1.0)
    /** Pivot of [rotation] in UV space, where `(0.5, 0.5)` is the center of the image. */
    val center = Vector2(0.0, 0.0)
    /** Counterclockwise rotation of the image around [center], in radians. */
    var rotation = 0.0

    /**
     * Whether [updateMatrix] rebuilds [matrix] from [offset], [repeat], [rotation], and [center].
     * Disable it to set [matrix] directly, for example with [Matrix3.setUvTransform].
     */
    var matrixAutoUpdate = true
    /** UV transform applied to the geometry's texture coordinates. */
    val matrix = Matrix3()

    /** Rebuilds [matrix] from the offset, repeat, rotation, and center settings. */
    fun updateMatrix() {
        matrix.setUvTransform(offset.x, offset.y, repeat.x, repeat.y, rotation, center.x, center.y)
    }

    /** Applies the UV matrix and wrapping, then converts to the top-left origin of the source image. */
    fun transformUv(uv: Vector2): Vector2 {
        if (matrixAutoUpdate) updateMatrix()
        uv.applyMatrix3(matrix)
        uv.x = wrapCoordinate(uv.x, wrapS)
        uv.y = 1.0 - wrapCoordinate(uv.y, wrapT)
        return uv
    }

    private fun wrapCoordinate(value: Double, wrapping: Wrapping): Double {
        if (value in 0.0..1.0) return value
        return when (wrapping) {
            Wrapping.ClampToEdge -> value.coerceIn(0.0, 1.0)
            Wrapping.Repeat -> value - floor(value)
            Wrapping.MirroredRepeat -> if (abs(floor(value) % 2.0) == 1.0) 1.0 - (value - floor(value)) else value - floor(value)
        }
    }

    override fun serialize(): ObjectNode = ObjectNode(
        this::class.simpleName ?: "Texture",
        listOf(
            ValueNode("colorSpace", colorSpace.name),
            ValueNode("mapping", mapping.name),
            ValueNode("wrapS", wrapS.name),
            ValueNode("wrapT", wrapT.name),
            ValueNode("minFilter", minFilter.name),
            ValueNode("magFilter", magFilter.name),
            ValueNode("anisotropy", anisotropy),
            ValueNode("flipY", flipY),
            ValueNode("generateMipmaps", generateMipmaps),
            ValueNode("offset", doubleArrayOf(offset.x, offset.y)),
            ValueNode("repeat", doubleArrayOf(repeat.x, repeat.y)),
            ValueNode("center", doubleArrayOf(center.x, center.y)),
            ValueNode("rotation", rotation),
            ValueNode("matrixAutoUpdate", matrixAutoUpdate),
        ),
    )

    override fun deserialize(node: SerializedNode) {
        val o = ObjectNode.of(node)
        colorSpace = o.enum("colorSpace", colorSpace)
        mapping = o.enum("mapping", mapping)
        wrapS = o.enum("wrapS", wrapS)
        wrapT = o.enum("wrapT", wrapT)
        minFilter = o.enum("minFilter", minFilter)
        magFilter = o.enum("magFilter", magFilter)
        anisotropy = o.read("anisotropy", anisotropy)
        flipY = o.read("flipY", flipY)
        generateMipmaps = o.read("generateMipmaps", generateMipmaps)
        o.doubles("offset")?.let { offset.set(it[0], it[1]) }
        o.doubles("repeat")?.let { repeat.set(it[0], it[1]) }
        o.doubles("center")?.let { center.set(it[0], it[1]) }
        rotation = o.read("rotation", rotation)
        matrixAutoUpdate = o.read("matrixAutoUpdate", matrixAutoUpdate)
        markUpdated()
    }
}
