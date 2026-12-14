package com.aitorgf.threekt.render.vulkan

import com.aitorgf.threekt.materials.BlendEquation
import com.aitorgf.threekt.materials.BlendFactor
import com.aitorgf.threekt.textures.TextureFilter
import com.aitorgf.threekt.textures.Wrapping

/**
 * The platform side of [VulkanRenderer]: a Vulkan 1.3 device with one color and one depth image that the
 * renderer draws into, and an optional presentation surface. `LwjglVulkanContext` implements it on the JVM.
 * Three.js has no Vulkan renderer; this interface plays the role `GLContext` plays for `WebGLRenderer`, with
 * a narrower, Vulkan-shaped API so that the renderer logic stays in common code.
 *
 * Handles returned as [Any] belong to the context that created them. Every pipeline uses the same layout:
 * set 0 and set 1 each hold one dynamic uniform buffer, written with [writeUniforms], for the view and the
 * draw; set 2 holds [TEXTURE_BINDINGS] combined image samplers: a 2D texture at binding 0, a cube texture at
 * binding 1 and 2D textures at bindings 2 and 3; and [PUSH_CONSTANT_FLOATS] floats of push constants are visible to
 * both stages. Vertex attributes are 32-bit floats and indices 32-bit unsigned integers.
 *
 * Commands are recorded into the current frame, which begins with the first [clear] or [draw]. Its color
 * image starts cleared to transparent black and keeps its contents until [present]. [setRenderTarget] sends
 * clears and draws to a render target instead. Coordinates are in pixels of the current image, counted from
 * its first row. The first row of the frame is its top: the context flips the viewport so that clip space
 * keeps the OpenGL orientation, with +Y up and counter-clockwise front faces. Render targets store their rows
 * from the bottom up, as OpenGL does, so their first row is the bottom of clip space; the context mirrors the
 * front faces there instead, and shaders see the opposite sign of `dFdy` and `gl_PointCoord.y`.
 */
interface VulkanContext {
    /** Width of the color image in pixels. */
    val drawingBufferWidth: Int

    /** Height of the color image in pixels. */
    val drawingBufferHeight: Int

    /** Largest width and height of a two-dimensional image that the device supports. */
    val maxTextureSize: Int

    /** Recreates the color and depth images with the given size in pixels, discarding their contents. */
    fun resizeDrawingBuffer(width: Int, height: Int)

    /**
     * Creates a vertex buffer holding [data]. Buffers are immutable: to change the contents, create a new
     * buffer and [destroyBuffer] the old one, which stays alive until frames that use it finish.
     */
    fun createVertexBuffer(data: FloatArray): Any

    /** Creates an index buffer holding [data] as 32-bit unsigned integers. */
    fun createIndexBuffer(data: IntArray): Any

    /** Releases [buffer] once the frames that use it have finished. */
    fun destroyBuffer(buffer: Any)

    /**
     * Decodes a platform [image], such as a `BufferedImage` on the JVM, into tightly packed RGBA bytes with
     * the first row at the top, or at the bottom when [flipY] is set. Returns null for unsupported sources.
     */
    fun decodeImage(image: Any, flipY: Boolean): DecodedImage?

    /**
     * Creates a [width] × [height] RGBA texture with 8 bits per component from tightly packed [rgba] bytes,
     * decoded from sRGB when [srgb] is set. With [mipmaps] the context generates the full mipmap chain.
     */
    fun createTexture(width: Int, height: Int, rgba: ByteArray, srgb: Boolean, mipmaps: Boolean): Any

    /**
     * Creates a [width] × [height] RGBA texture with half-float components from tightly packed [rgba] values in
     * binary16, with the full mipmap chain when [mipmaps] is set.
     */
    fun createHalfFloatTexture(width: Int, height: Int, rgba: ShortArray, mipmaps: Boolean): Any

    /**
     * Creates a cube texture of six [size] × [size] RGBA half-float faces with [levels] mipmap levels, cleared to
     * transparent black, that [renderCubeFace] draws into and draws sample through binding 1 of set 2.
     */
    fun createCubeTarget(size: Int, levels: Int): Any

    /**
     * Draws one full-screen triangle into a face and level of a cube target, as [pass] describes, and waits for
     * it. Unlike frame draws, the viewport is not flipped, so the first row of the face is the bottom of clip
     * space as in OpenGL.
     */
    fun renderCubeFace(pass: CubeFacePass)

    /** Fills every level of [target] after the first by halving the previous level with a linear filter. */
    fun generateCubeMipmaps(target: Any)

    /** Releases [texture] once the frames that use it have finished. */
    fun destroyTexture(texture: Any)

    /**
     * Creates a [width] × [height] render target with a color image of [format] and a depth image, cleared to
     * transparent black and a depth of one. With [sampleDepth], [renderTargetDepthTexture] can be bound in draws.
     */
    fun createRenderTarget(width: Int, height: Int, format: RenderTargetFormat, sampleDepth: Boolean): Any

    /** Returns the color image of render [target] as a texture for [TextureBinding]s. */
    fun renderTargetColorTexture(target: Any): Any

    /** Returns the depth image of render [target] as a texture, or null when it was created without sampling. */
    fun renderTargetDepthTexture(target: Any): Any?

    /** Releases render [target] and its textures once the frames that use them have finished. */
    fun destroyRenderTarget(target: Any)

    /**
     * Sends the next clears and draws to render [target], or to the frame when it is null, and resets the
     * viewport and scissor to the whole image. Pipelines must be created for the [Output] of the target's format.
     * A target that is not current can be sampled by later draws.
     */
    fun setRenderTarget(target: Any?)

    /**
     * Waits for the commands recorded so far and copies a rectangle of the color image of render [target] into
     * [buffer] as RGBA floats, row by row from the bottom, converting 8-bit components to the range 0 to 1.
     */
    fun readRenderTargetPixels(target: Any, x: Int, y: Int, width: Int, height: Int, buffer: FloatArray)

    /** Returns a sampler for [descriptor]. Samplers are cached and live as long as the context. */
    fun getSampler(descriptor: SamplerDescriptor): Any

    /** Compiles the shaders of [descriptor] and creates a graphics pipeline for it. */
    fun createPipeline(descriptor: PipelineDescriptor): Any

    /** Releases [pipeline] once the frames that use it have finished. */
    fun destroyPipeline(pipeline: Any)

    /**
     * Copies the first [count] floats of [data] into the uniform memory of the current frame and returns
     * the slice to pass to [draw]. Slices are valid until [present]. [count] is at most
     * [MAX_UNIFORM_BLOCK_FLOATS].
     */
    fun writeUniforms(data: FloatArray, count: Int): Any

    /** Sets the viewport of the next draws, in pixels of the current image from its first row. */
    fun setViewport(x: Int, y: Int, width: Int, height: Int)

    /** Limits the next draws to a rectangle in pixels of the current image from its first row. */
    fun setScissor(x: Int, y: Int, width: Int, height: Int)

    /**
     * Clears a rectangle in pixels of the current image from its first row: the color to [color], given as
     * RGBA components, when it is not null, and the depth to [depth] when it is not null.
     */
    fun clear(color: FloatArray?, depth: Double?, x: Int, y: Int, width: Int, height: Int)

    /** Records one draw. See [DrawCall] for the parameters. */
    fun draw(call: DrawCall)

    /**
     * Ends the frame: submits its commands and, with a presentation surface, copies the color image to the
     * next swapchain image and presents it. The next frame starts from a cleared color image.
     */
    fun present()

    /**
     * Waits for the commands recorded so far and copies a rectangle of the color image, in framebuffer pixels
     * from the top-left corner, into [buffer] as RGBA bytes, row by row from the top. The frame stays open, so
     * later draws continue on the same image.
     */
    fun readPixels(x: Int, y: Int, width: Int, height: Int, buffer: ByteArray)

    /** Waits for the device and releases every resource of the context. */
    fun dispose()

    /** Pixels decoded by [decodeImage]. */
    class DecodedImage(val width: Int, val height: Int, val rgba: ByteArray)

    /**
     * Filtering and wrapping of a sampler, in the terms of the core texture API. Mipmap filters sample the
     * mipmaps of the texture; [anisotropy] is clamped to what the device supports.
     */
    data class SamplerDescriptor(
        val magFilter: TextureFilter,
        val minFilter: TextureFilter,
        val wrapS: Wrapping,
        val wrapT: Wrapping,
        val anisotropy: Int,
    )

    /** How primitives are assembled from vertices. */
    enum class Topology { TriangleList, LineList, LineStrip, PointList }

    /** A float attribute with [components] components read at [offset] bytes into each element of its buffer. */
    data class VertexAttribute(val location: Int, val components: Int, val offset: Int)

    /** A vertex buffer of [stride] bytes per element, advanced per vertex or, with [perInstance], per instance. */
    data class VertexBufferLayout(val stride: Int, val perInstance: Boolean, val attributes: List<VertexAttribute>)

    /** Color blending, as `(source · srcFactor) op (destination · dstFactor)` for color and alpha separately. */
    data class Blend(
        val colorOperation: BlendEquation,
        val srcColor: BlendFactor,
        val dstColor: BlendFactor,
        val alphaOperation: BlendEquation,
        val srcAlpha: BlendFactor,
        val dstAlpha: BlendFactor,
    )

    /**
     * Everything that is baked into a pipeline: GLSL 4.50 sources, primitive assembly, vertex input and
     * blending. Cull mode, front face and depth state are dynamic and set per [DrawCall].
     */
    data class PipelineDescriptor(
        val vertexShader: String,
        val fragmentShader: String,
        val topology: Topology,
        val vertexBuffers: List<VertexBufferLayout>,
        val blend: Blend?,
        val colorWrite: Boolean,
        val output: Output = Output.Frame,
    )

    /** The color format of a render target. */
    enum class RenderTargetFormat {
        /** 8-bit unsigned normalized components, the format of the frame. */
        RGBA8,
        RGBA16F,
        RGBA32F,
    }

    /** The images a pipeline draws into. */
    enum class Output {
        /** An 8-bit color image with depth: the frame or an [RenderTargetFormat.RGBA8] render target. */
        Frame,
        /** An [RenderTargetFormat.RGBA16F] render target with depth. */
        HalfFloatTarget,
        /** An [RenderTargetFormat.RGBA32F] render target with depth. */
        FloatTarget,
        /** A face of a cube target, without depth. */
        CubeTarget;

        companion object {
            /** The output of render targets of [format]. */
            fun of(format: RenderTargetFormat): Output = when (format) {
                RenderTargetFormat.RGBA8 -> Frame
                RenderTargetFormat.RGBA16F -> HalfFloatTarget
                RenderTargetFormat.RGBA32F -> FloatTarget
            }
        }
    }

    /** Which faces are discarded. */
    enum class CullMode { None, Front, Back }

    /** Depth comparison of the depth test. */
    enum class DepthCompare { LessOrEqual, GreaterOrEqual }

    /**
     * One draw with [pipeline]: [count] vertices starting at [first], read through [indexBuffer] when it is not
     * null, repeated [instanceCount] times. [vertexBuffers] match the layouts of the pipeline. [viewUniforms]
     * and [drawUniforms] are slices from [writeUniforms]; [textures] fill the bindings of set 2 in order.
     * [frontFaceClockwise] mirrors the winding for objects with a negative determinant.
     */
    class DrawCall(
        val pipeline: Any,
        val vertexBuffers: List<Any>,
        val indexBuffer: Any?,
        val first: Int,
        val count: Int,
        val instanceCount: Int,
        val viewUniforms: Any,
        val drawUniforms: Any,
        val textures: List<TextureBinding>,
        val cullMode: CullMode,
        val frontFaceClockwise: Boolean,
        val depthTest: Boolean,
        val depthWrite: Boolean,
        val depthCompare: DepthCompare,
    )

    /** A texture and the sampler that reads it, for one binding of set 2. */
    data class TextureBinding(val texture: Any, val sampler: Any)

    /**
     * A full-screen pass for [renderCubeFace]: [pipeline], created with [Output.CubeTarget], draws into [face] (in
     * the order +X, −X, +Y, −Y, +Z, −Z) and mipmap [level] of [target], with [constants] as push constants and
     * [textures] in set 2. [target] must not be among the [textures].
     */
    class CubeFacePass(
        val target: Any,
        val face: Int,
        val level: Int,
        val pipeline: Any,
        val constants: FloatArray,
        val textures: List<TextureBinding>,
    )

    companion object {
        /** Largest uniform block, in floats, that [writeUniforms] accepts. */
        const val MAX_UNIFORM_BLOCK_FLOATS = 4096

        /** Number of texture bindings in set 2. */
        const val TEXTURE_BINDINGS = 4

        /** Number of floats of push constants. */
        const val PUSH_CONSTANT_FLOATS = 16
    }
}
