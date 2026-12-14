package com.aitorgf.threekt.render.vulkan

import com.aitorgf.threekt.render.vulkan.VulkanContext.TextureBinding
import com.aitorgf.threekt.render.vulkan.VulkanPMREMShader.Constants
import com.aitorgf.threekt.textures.CubeTexture
import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureFilter
import com.aitorgf.threekt.textures.Wrapping
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Generates prefiltered radiance cube maps with the GGX mip schedule of Three.js `PMREMGenerator`, as the
 * `PMREMGenerator` of the WebGL renderer does. The source is converted to a half-float cube with a full
 * mipmap chain, and each level of the result is convolved with the GGX distribution of its roughness; the
 * roughest levels integrate every texel of a 16 × 16 source level instead of sampling it.
 *
 * Unlike the WebGL renderer, there is no `fromScene`, because the Vulkan renderer cannot draw into render
 * targets yet, and so no blur pass. Results are [VulkanCubeTarget]s, which the caller disposes.
 */
internal class VulkanPMREMGenerator(private val context: VulkanContext, private val textures: VulkanTextures) {
    private val pipelines = mutableMapOf<String, Any>()
    private val constants = FloatArray(Constants.SIZE)

    /** Prefilters a 2:1 panorama, decoded according to its texture color space. */
    fun fromEquirectangular(texture: Texture, size: Int = 256): VulkanCubeTarget = generate(size) { source ->
        val pipeline = pipeline(VulkanPMREMShader.equirectangular)
        drawFaces(source, pipeline, 0) { bindings(textures.binding(texture)) }
    }

    /** Prefilters the six faces of a cube texture, using each face's color space. */
    fun fromCubemap(texture: CubeTexture, size: Int = 256): VulkanCubeTarget = generate(size) { source ->
        val pipeline = pipeline(VulkanPMREMShader.cubemap)
        val images = texture.images
        drawFaces(source, pipeline, 0) { face -> bindings(textures.binding(images[face])) }
    }

    private fun generate(requestedSize: Int, capture: (VulkanCubeTarget) -> Unit): VulkanCubeTarget {
        require(requestedSize >= 32) { "PMREM face size must be at least 32 pixels." }
        val size = 1 shl (31 - requestedSize.countLeadingZeroBits())
        val sourceLevels = 32 - size.countLeadingZeroBits()
        val maxLod = sourceLevels - 4 // The roughest level has 8 × 8 pixels per face.
        val source = VulkanCubeTarget(context.createCubeTarget(size, sourceLevels), size, sourceLevels)
        try {
            val result = VulkanCubeTarget(context.createCubeTarget(size, maxLod + 1), size, maxLod + 1)
            try {
                capture(source)
                context.generateCubeMipmaps(source.texture)
                convolve(source, result, maxLod)
                return result
            } catch (error: Throwable) {
                result.dispose(context)
                throw error
            }
        } finally {
            source.dispose(context)
        }
    }

    private fun convolve(source: VulkanCubeTarget, result: VulkanCubeTarget, maxLod: Int) {
        val ggx = pipeline(VulkanPMREMShader.ggx)
        val integration = pipeline(VulkanPMREMShader.integrate)
        val sourceBindings = bindings(cube = TextureBinding(source.texture, context.getSampler(CUBE_SAMPLER)))
        for (level in 0..maxLod) {
            val roughness = 1.0 - sqrt(1.0 - level.toDouble() / maxLod)
            val integrate = level > 0 && level > maxLod - 3
            constants.fill(0f)
            constants[Constants.ROUGHNESS] = roughness.toFloat()
            if (integrate) {
                constants[Constants.SOURCE_SIZE] = 16f
                constants[Constants.SOURCE_LOD] = log2(source.size / 16.0).toFloat()
            } else {
                val lodBias = if (roughness == 0.0) 0.0 else {
                    log2(source.size.toDouble()) + 0.5 * log2(6.0 / (256.0 * roughness.pow(4))) + 0.5
                }
                constants[Constants.LOD_BIAS] = lodBias.toFloat()
            }
            drawFaces(result, if (integrate) integration else ggx, level) { sourceBindings }
        }
    }

    /** The set-2 bindings of a pass: a two-dimensional source, a cube source and two unused textures. */
    private fun bindings(
        flat: TextureBinding = textures.binding(null),
        cube: TextureBinding = TextureBinding(textures.blackCube, context.getSampler(CUBE_SAMPLER)),
    ): List<TextureBinding> = listOf(flat, cube, textures.binding(null), textures.binding(null))

    private fun pipeline(fragment: String): Any = pipelines.getOrPut(fragment) {
        context.createPipeline(
            VulkanContext.PipelineDescriptor(
                VulkanPMREMShader.vertex, fragment, VulkanContext.Topology.TriangleList, emptyList(), blend = null,
                colorWrite = true, output = VulkanContext.Output.CubeTarget,
            ),
        )
    }

    private fun drawFaces(target: VulkanCubeTarget, pipeline: Any, level: Int, bindings: (Int) -> List<TextureBinding>) {
        for (face in 0 until 6) {
            constants[Constants.FACE] = face.toFloat()
            context.renderCubeFace(VulkanContext.CubeFacePass(target.texture, face, level, pipeline, constants.copyOf(), bindings(face)))
        }
    }

    /** Releases the generator pipelines. Generated cube targets remain valid. */
    fun dispose() {
        pipelines.values.forEach(context::destroyPipeline)
        pipelines.clear()
    }

    companion object {
        /** Trilinear sampling of prefiltered cubes, clamped at the face edges. */
        val CUBE_SAMPLER = VulkanContext.SamplerDescriptor(
            TextureFilter.Linear, TextureFilter.LinearMipmapLinear, Wrapping.ClampToEdge, Wrapping.ClampToEdge, 1,
        )
    }
}
