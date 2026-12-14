package com.aitorgf.threekt.render.gl.misc

import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Uniform
import com.aitorgf.threekt.core.Uniforms
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.render.gl.RenderTargetType
import com.aitorgf.threekt.render.gl.WebGLRenderTarget
import com.aitorgf.threekt.render.gl.WebGLRenderer
import com.aitorgf.threekt.render.gl.materials.ShaderMaterial
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.Float32DataTexture
import kotlin.js.JsExport

/**
 * Computes dependent RGBA textures using one pair of render targets per variable. Each step reads the
 * previous values of every dependency before making the new values available.
 *
 * Threekt uses Float32 textures, throws on invalid setup, and exposes the primary variable workflow.
 * The compute pass uses a fullscreen triangle and preserves the renderer's selected render target.
 */
@JsExport
class GPUComputationRenderer(private val sizeX: Int, private val sizeY: Int, private val renderer: WebGLRenderer) {
    private val variables = mutableListOf<GPUComputationVariable>()
    private var currentTextureIndex = 0
    private var initialized = false
    private val scene = Scene()
    private val camera = OrthographicCamera()
    private val triangle = BufferGeometry().setAttribute(
        "position", Float32BufferAttribute(floatArrayOf(-1f, -1f, 0f, 3f, -1f, 0f, -1f, 3f, 0f), 3),
    )
    private val initialSource = Uniform(0)
    private val copyMaterial = createShaderMaterial(
        """
        uniform sampler2D initialSource;
        void main() { gl_FragColor = texture2D( initialSource, gl_FragCoord.xy / resolution ); }
        """.trimIndent(),
        Uniforms().set("initialSource", initialSource),
    )
    private val mesh = Mesh(triangle, copyMaterial).also {
        it.frustumCulled = false
        scene.add(it)
    }

    /** Creates the initial RGBA state with zero-filled data. */
    fun createTexture(): Float32DataTexture = Float32DataTexture(FloatArray(sizeX * sizeY * 4), sizeX, sizeY)

    /** Adds a compute pass. Dependency sampler declarations are inserted when [init] runs. */
    fun addVariable(name: String, computeFragmentShader: String, initialValueTexture: Float32DataTexture): GPUComputationVariable {
        check(!initialized)
        require(name.matches(Regex("[a-zA-Z_][a-zA-Z_0-9]*")) && variables.none { it.name == name })
        require(initialValueTexture.width == sizeX && initialValueTexture.height == sizeY)
        return GPUComputationVariable(name, createShaderMaterial(computeFragmentShader), initialValueTexture)
            .also(variables::add)
    }

    /** Selects which previous-step variables the given pass reads by name. */
    fun setVariableDependencies(variable: GPUComputationVariable, dependencies: Array<GPUComputationVariable>) {
        check(!initialized)
        require(variable in variables && dependencies.all { it in variables })
        variable.dependencies = dependencies.copyOf()
    }

    /** Allocates both render targets for each variable and fills them with its initial state. */
    fun init() {
        check(!initialized)
        require(sizeX > 0 && sizeY > 0 && variables.isNotEmpty())
        val previous = renderer.getRenderTarget()
        val previousLayer = renderer.getActiveLayer()
        try {
            for (variable in variables) {
                val declarations = variable.dependencies.joinToString("\n") { dependency ->
                    variable.material.uniforms.set(dependency.name, Uniform(0))
                    "uniform sampler2D ${dependency.name};"
                }
                variable.material.fragmentShader = "$declarations\n${variable.material.fragmentShader}"
                variable.renderTargets = Array(2) { WebGLRenderTarget(sizeX, sizeY, RenderTargetType.Float, false) }
                initialSource.value = variable.initialValueTexture
                for (target in variable.renderTargets) render(copyMaterial, target)
            }
        } catch (error: Throwable) {
            for (variable in variables) variable.renderTargets.forEach(WebGLRenderTarget::dispose)
            throw error
        } finally {
            initialSource.value = 0
            renderer.setRenderTarget(previous, previousLayer)
        }
        initialized = true
    }

    /** Runs a simulation step and makes the new textures available. */
    fun compute() {
        check(initialized)
        val previous = renderer.getRenderTarget()
        val previousLayer = renderer.getActiveLayer()
        val next = 1 - currentTextureIndex
        try {
            for (variable in variables) {
                for (dependency in variable.dependencies) {
                    variable.material.uniforms.get(dependency.name)!!.value =
                        dependency.renderTargets[currentTextureIndex].texture
                }
                render(variable.material, variable.renderTargets[next])
            }
            currentTextureIndex = next
        } finally {
            renderer.setRenderTarget(previous, previousLayer)
        }
    }

    /** Returns the target whose texture contains the most recent state of [variable]. */
    fun getCurrentRenderTarget(variable: GPUComputationVariable): WebGLRenderTarget {
        check(initialized)
        return variable.renderTargets[currentTextureIndex]
    }

    /** Releases all compute resources, including the initial textures owned by the variables. */
    fun dispose() {
        for (variable in variables) {
            variable.renderTargets.forEach(WebGLRenderTarget::dispose)
            variable.material.dispose()
            variable.initialValueTexture.dispose()
        }
        variables.clear()
        initialized = false
        copyMaterial.dispose()
        triangle.dispose()
    }

    private fun createShaderMaterial(fragment: String, uniforms: Uniforms = Uniforms()): ShaderMaterial =
        ShaderMaterial(
            "void main() { gl_Position = vec4( position, 1.0 ); }",
            "#define resolution vec2( $sizeX.0, $sizeY.0 )\n$fragment",
            uniforms,
        ).apply {
            depthTest = false
            depthWrite = false
            toneMapped = false
        }

    private fun render(material: ShaderMaterial, target: WebGLRenderTarget) {
        mesh.material = material
        renderer.setRenderTarget(target)
        renderer.render(scene, camera)
    }
}
