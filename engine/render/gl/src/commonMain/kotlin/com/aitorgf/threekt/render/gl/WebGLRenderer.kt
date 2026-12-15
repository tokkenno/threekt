@file:OptIn(RendererApi::class)

package com.aitorgf.threekt.render.gl

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.cameras.ArrayCamera
import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.cameras.CubeCamera
import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.core.*
import com.aitorgf.threekt.lights.webgpu.IESSpotLight
import com.aitorgf.threekt.lights.webgpu.ProjectorLight
import com.aitorgf.threekt.materials.*
import com.aitorgf.threekt.math.*
import com.aitorgf.threekt.objects.*
import com.aitorgf.threekt.render.gl.materials.RawShaderMaterial
import com.aitorgf.threekt.render.gl.materials.ShaderMaterial
import com.aitorgf.threekt.render.gl.shaders.ShaderLib
import com.aitorgf.threekt.render.gl.textures.CubeRenderTargetTexture
import com.aitorgf.threekt.render.gl.textures.DFGLUTData
import com.aitorgf.threekt.render.gl.textures.FramebufferTexture
import com.aitorgf.threekt.render.gl.textures.RectAreaLightTexturesLib
import com.aitorgf.threekt.render.gl.webgl.*
import com.aitorgf.threekt.renderers.Renderer
import com.aitorgf.threekt.renderers.RendererApi
import com.aitorgf.threekt.scenes.Fog
import com.aitorgf.threekt.scenes.FogExp2
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.scenes.SceneFog
import com.aitorgf.threekt.textures.*
import kotlin.js.JsExport
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws meshes and lines into the drawing buffer of a WebGL2-compatible [context], such as
 * `WebGL2Context` for a browser canvas or `GLES30Context` on the JVM. Three.js takes a parameters object
 * with a canvas instead. [MeshBasicMaterial] and [LineBasicMaterial] are unlit and support a color
 * texture, vertex colors, and position morph targets, [PointsMaterial] draws sized points,
 * [SpriteMaterial] draws camera-facing sprites, [MeshNormalMaterial] shows normals, and
 * [MeshPhongMaterial] and [MeshLambertMaterial] are lit by ambient, hemisphere, directional, spot and
 * point lights. [MeshStandardMaterial] also supports rectangular lights and prefiltered environments.
 * Built-in lit materials can receive shadows. [RawShaderMaterial] uses its own shaders.
 * [InstancedMesh]es and [InstancedBufferGeometry] are drawn with instanced draw calls, and [BatchedMesh]es
 * with one `WEBGL_multi_draw` call, or one draw per instance where the extension is missing, as on the JVM;
 * [ShaderMaterial]s cannot draw batched meshes. Opaque objects are
 * drawn before transparent ones, which are blended back to front.
 */
@JsExport
class WebGLRenderer(context: GLContext) : Renderer {
    internal val gl = context
    private val environments = WebGLEnvironments(this)
    private val environmentRotationMatrix = Matrix4()
    private val environmentRotation = Matrix3()
    private val identityMatrix3 = Matrix3()
    private var cubeLinearOutput: Boolean? = null
    private val linearOutput get() = cubeLinearOutput ?: (renderTarget != null)

    /** Tone mapping for the drawing buffer. Offscreen passes retain their original color range. */
    var toneMapping = ToneMapping.None

    /** Exposure multiplier applied in linear space by the selected tone mapping curve. */
    var toneMappingExposure = 1.0

    /** Limits and optional features of this renderer's WebGL2 context. */
    val capabilities = WebGLCapabilities(gl)

    private val renderTargets = WebGLRenderTargets(gl)
    private val textures = WebGLTextures(gl, capabilities, renderTargets)
    private val attributes = WebGLAttributes(gl)
    private val uniformsGroups = WebGLUniformsGroups(gl)
    private val geometries = WebGLGeometries(attributes)
    private val uniforms = WebGLUniforms(gl, textures)
    private val morphtargets = WebGLMorphtargets(gl, uniforms)
    private val lights = WebGLLights()
    private val clipping = WebGLClipping(gl)
    private val state = WebGLState(gl).also { it.reset() }

    /** World-space clipping planes applied to built-in materials. */
    var clippingPlanes: Array<Plane> = emptyArray()

    /** Enables the additional clipping planes assigned to individual built-in materials. */
    var localClippingEnabled: Boolean = false
    /** Controls shadow rendering for directional, spot and point lights. */
    val shadowMap = WebGLShadowMap()
    private val vsm = WebGLVSM(gl, textures, renderTargets)
    private val shadowMaterial = MeshDepthMaterial()
    private val shadowMatrix = Matrix4()
    private val shadowViewWorld = Matrix4()
    private var shadowPass = false

    private val programs = mutableMapOf<ProgramKey, WebGLProgram>()
    private val programUsers = mutableMapOf<ProgramKey, Int>()
    private val materialPrograms = mutableMapOf<Material, MutableSet<ProgramKey>>()
    private val materialListeners = mutableMapOf<Material, (DispatchedEvent) -> Unit>()

    /** Number of cached linked shader programs. */
    val programCount: Int get() = programs.size

    private var renderTarget: WebGLRenderTarget? = null
    private var renderTargetLayer = 0

    /** Selects a render target or array [layer]. Null selects the canvas drawing buffer. */
    fun setRenderTarget(target: WebGLRenderTarget?, layer: Int = 0) {
        require(if (target is WebGLArrayRenderTarget) layer in 0 until target.depth else layer == 0)
        if (target == null) gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, null)
        else renderTargets.bind(target, layer)
        renderTarget = target
        renderTargetLayer = layer
        updateScissor()
    }

    fun getRenderTarget(): WebGLRenderTarget? = renderTarget

    /** Returns the selected layer of the active target, or zero for a two-dimensional target. */
    fun getActiveLayer(): Int = renderTargetLayer

    /** Reads a bottom-left-origin RGBA rectangle from a floating-point color attachment. */
    fun readRenderTargetPixels(target: WebGLRenderTarget, x: Int, y: Int, width: Int, height: Int, buffer: FloatArray) {
        require(target.type == RenderTargetType.Float)
        require(width > 0 && height > 0 && x in 0..target.width - width && y in 0..target.height - height)
        require(width.toLong() * height * 4 <= buffer.size)
        val previous = gl.getParameterHandle(GL.READ_FRAMEBUFFER_BINDING)
        try {
            gl.bindFramebuffer(GL.READ_FRAMEBUFFER, renderTargets.get(target).framebuffer)
            gl.readPixelsFloat(x, y, width, height, buffer)
        } finally {
            gl.bindFramebuffer(GL.READ_FRAMEBUFFER, previous)
        }
    }

    /** Copies a rectangle from the active drawing framebuffer into [texture]. */
    fun copyFramebufferToTexture(texture: FramebufferTexture, x: Int, y: Int) {
        val target = renderTarget
        require(x in 0..(target?.width ?: gl.drawingBufferWidth) - texture.width)
        require(y in 0..(target?.height ?: gl.drawingBufferHeight) - texture.height)
        val previous = gl.getParameterHandle(GL.READ_FRAMEBUFFER_BINDING)
        try {
            gl.bindFramebuffer(GL.READ_FRAMEBUFFER, target?.let(renderTargets::get)?.framebuffer)
            textures.bind(texture, 0)
            gl.copyTexSubImage2D(x, y, texture.width, texture.height)
        } finally {
            gl.bindFramebuffer(GL.READ_FRAMEBUFFER, previous)
        }
    }

    /** Uploads the pixels of [source] into level zero of [destination] at a bottom-left offset. */
    fun copyTextureToTexture(source: DataTexture, destination: Texture, x: Int, y: Int) {
        require(x >= 0 && y >= 0 && destination !is RenderTargetTexture)
        textures.bind(destination, 0)
        textures.uploadSubData(source, x, y)
        if (destination.generateMipmaps) gl.generateMipmap(GL.TEXTURE_2D)
    }
    /**
     * Copies an entire [source] volume into a subregion of [destination].
     * Coordinates are integer texel offsets, corresponding to Three.js's texture-copy destination.
     * The destination array stays current so storage can be recreated after disposal.
     */
    fun copyTextureToTexture3D(source: Data3DTexture, destination: Data3DTexture, x: Int, y: Int, z: Int) {
        require(source !== destination && source.format == destination.format)
        require(x in 0..destination.width - source.width && y in 0..destination.height - source.height &&
            z in 0..destination.depth - source.depth)
        textures.bind(destination, 0)
        val components = source.format.components
        for (slice in 0 until source.depth) for (row in 0 until source.height) {
            val start = (slice * source.height + row) * source.width * components
            val offset = (((z + slice) * destination.height + y + row) * destination.width + x) * components
            source.data.copyInto(destination.data, offset, start, start + source.width * components)
        }
        gl.texSubImage3DBytes(x, y, z, source.width, source.height, source.depth, WebGLUtils.convert(source.format), source.data)
    }

    /** Copies raw ETC2 blocks from one array texture layer to another, updating only that GPU layer. */
    fun copyCompressedTextureLayer(source: CompressedArrayTexture, sourceLayer: Int, destination: CompressedArrayTexture, layer: Int) {
        require(source.width == destination.width && source.height == destination.height)
        require(sourceLayer in 0 until source.depth && layer in 0 until destination.depth)
        val size = source.layerSize
        val blocks = source.data.copyOfRange(sourceLayer * size, (sourceLayer + 1) * size)
        textures.bind(destination, 0)
        blocks.copyInto(destination.data, layer * size)
        gl.compressedTexSubImage3D(GL.COMPRESSED_RGBA8_ETC2_EAC, source.width, source.height, layer, blocks)
    }

    private val updatedSkeletons = mutableSetOf<Skeleton>()
    private val enabledAttributes = mutableSetOf<Int>()
    /** Resolution multiplier of the opaque refraction pass. */
    var transmissionResolutionScale = 1.0
        set(value) {
            require(value.isFinite() && value > 0.0)
            field = value
        }

    private val transmissionTarget by lazy {
        val format = if (gl.hasExtension("EXT_color_buffer_float") || gl.hasExtension("EXT_color_buffer_half_float")) {
            RenderTargetType.HalfFloat
        } else RenderTargetType.UnsignedByte
        createTransmissionTarget(format)
    }
    private val transmissionBackfacesTarget by lazy { createTransmissionTarget(transmissionTarget.type) }
    private var transmissionSource: WebGLRenderTarget? = null

    private fun createTransmissionTarget(format: RenderTargetType) = WebGLRenderTarget(type = format).apply {
        mipmapped = true
        texture.minFilter = TextureFilter.LinearMipmapLinear
    }

    private val reportedUnsupportedObjects = mutableSetOf<String>()
    private val renderList = WebGLRenderList(::checkObjectSupport)

    /**
     * Whether [render] clears the color and depth buffers before drawing. Turn it off to draw several
     * scenes on top of each other, clearing manually with [clear] or [clearDepth]. A scene background
     * color still clears the color, as in Three.js.
     */
    var autoClear = true

    /**
     * Whether [render] also clears the stencil buffer when [autoClear] is set, as Three.js
     * `autoClearStencil`. The stencil buffer exists only when the context requested one.
     */
    var autoClearStencil = true

    private val clearColor = Color(0.0, 0.0, 0.0)
    private var clearAlpha = 1.0
    private val outputColor = Color()

    private var pixelRatio = 1.0
    private var viewport: IntArray? = null
    private var scissorTest = false
    private var scissor: IntArray? = null
    private val scissorPixels = IntArray(4)
    /** Height in CSS pixels from [setSize], or null before the first call. */
    private var height: Int? = null
    private val viewProjection = Matrix4()
    private val projection = Matrix4()
    private val projScreenMatrix = Matrix4()
    private val frustum = Frustum()
    private val cameraPosition = Vector3()

    /** Sets the drawing-buffer dimensions from CSS pixels and the supplied [pixelRatio]. */
    fun setSize(width: Int, height: Int, pixelRatio: Double = 1.0) {
        require(width > 0 && height > 0 && pixelRatio.isFinite() && pixelRatio > 0.0)
        this.pixelRatio = pixelRatio
        this.height = height
        val pixelWidth = (width * pixelRatio).roundToInt().coerceAtLeast(1)
        val pixelHeight = (height * pixelRatio).roundToInt().coerceAtLeast(1)
        if (gl.drawingBufferWidth != pixelWidth || gl.drawingBufferHeight != pixelHeight) {
            gl.resizeDrawingBuffer(pixelWidth, pixelHeight)
        }
        updateScissor()
    }

    /** Sets the viewport for a single camera in CSS pixels from the lower-left corner. */
    fun setViewport(x: Int, y: Int, width: Int, height: Int) {
        require(width >= 0 && height >= 0)
        val bounds = viewport ?: IntArray(4).also { viewport = it }
        bounds[0] = x
        bounds[1] = y
        bounds[2] = width
        bounds[3] = height
    }

    /** Restores the full drawing buffer viewport for a single camera. */
    fun resetViewport() {
        viewport = null
    }

    /** Sets the scissor rectangle in CSS pixels, measured from the lower-left corner. */
    fun setScissor(x: Int, y: Int, width: Int, height: Int) {
        require(width >= 0 && height >= 0)
        val bounds = scissor ?: IntArray(4).also { scissor = it }
        bounds[0] = x
        bounds[1] = y
        bounds[2] = width
        bounds[3] = height
        updateScissor()
    }

    /** Limits drawing and clearing to the scissor rectangle when [enabled]. */
    fun setScissorTest(enabled: Boolean) {
        scissorTest = enabled
        if (enabled) {
            updateScissor()
            gl.enable(GL.SCISSOR_TEST)
        } else {
            gl.disable(GL.SCISSOR_TEST)
        }
    }

    private fun updateScissor() {
        val target = renderTarget
        if (target != null) {
            gl.scissor(0, 0, target.width, target.height)
            return
        }
        val bounds = scissor
        if (bounds == null) {
            if (!scissorTest) return
            scissorPixels[0] = 0
            scissorPixels[1] = 0
            scissorPixels[2] = gl.drawingBufferWidth
            scissorPixels[3] = gl.drawingBufferHeight
        } else {
            for (i in bounds.indices) scissorPixels[i] = (bounds[i] * pixelRatio).roundToInt()
        }
        gl.scissor(scissorPixels[0], scissorPixels[1], scissorPixels[2], scissorPixels[3])
    }

    /**
     * Sets the color and [alpha] used to clear views of scenes without a [Scene.background]. [color] is in
     * the working color space. The default is opaque black, as in Three.js without the `alpha` option.
     */
    fun setClearColor(color: Color, alpha: Double = 1.0) {
        clearColor.copy(color)
        clearAlpha = alpha
    }

    /** Copies the clear color into [target] and returns it. */
    fun getClearColor(target: Color): Color = target.copy(clearColor)

    /** Returns the alpha used with the clear color. */
    fun getClearAlpha(): Double = clearAlpha

    /**
     * Updates [scene] and draws its meshes into the drawing buffer using [camera].
     * An [ArrayCamera] draws each subcamera in its own viewport.
     */
    override fun render(scene: Scene, camera: Camera) {
        uniformsGroups.beginRender()
        updatedSkeletons.clear()
        // Update the scene graph, and the camera when it is not part of it, as Three.js does.
        if (scene.matrixWorldAutoUpdate) scene.updateMatrixWorld()
        if (camera.parent == null && camera.matrixWorldAutoUpdate) camera.updateMatrixWorld()
        val target = renderTarget
        if (target != null) {
            renderTargets.bind(target, renderTargetLayer)
            updateScissor()
            renderView(scene, camera, 0, 0, target.width, target.height)
            renderTargets.resolve(target)
        } else if (camera is ArrayCamera) {
            renderArray(scene, camera)
        } else {
            val bounds = viewport
            if (bounds == null) {
                renderView(scene, camera, 0, 0, gl.drawingBufferWidth, gl.drawingBufferHeight)
            } else {
                renderView(
                    scene, camera, (bounds[0] * pixelRatio).roundToInt(), (bounds[1] * pixelRatio).roundToInt(),
                    (bounds[2] * pixelRatio).roundToInt(), (bounds[3] * pixelRatio).roundToInt(),
                )
            }
        }
    }

    /** Renders all six views into [target] and restores the previous drawing framebuffer and viewport. */
    fun renderCube(scene: Scene, camera: CubeCamera, target: WebGLCubeRenderTarget, level: Int = 0) {
        require(level in 0 until target.levels)
        val resolution = target.size shr level
        require(target.gl === gl) { "The cube render target belongs to a different WebGL context." }
        uniformsGroups.beginRender()
        updatedSkeletons.clear()
        val framebuffer = gl.getParameterHandle(GL.DRAW_FRAMEBUFFER_BINDING)
        val viewport = gl.getParameterInts(GL.VIEWPORT, IntArray(4))
        if (scene.matrixWorldAutoUpdate) scene.updateMatrixWorld()
        camera.coordinateSystem = CoordinateSystem.WebGL
        val scissorEnabled = gl.getParameterInt(GL.SCISSOR_TEST) != 0
        if (scissorEnabled) gl.disable(GL.SCISSOR_TEST)
        val previousOutput = cubeLinearOutput
        cubeLinearOutput = target.halfFloat
        try {
            camera.update { face, faceCamera ->
                target.bindFace(face, level)
                renderView(scene, faceCamera, 0, 0, resolution, resolution, scissorActive = false)
            }
        } finally {
            gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, framebuffer)
            cubeLinearOutput = previousOutput
            if (scissorEnabled) gl.enable(GL.SCISSOR_TEST)
            gl.viewport(viewport[0], viewport[1], viewport[2], viewport[3])
        }
    }

    private fun renderArray(scene: Scene, camera: ArrayCamera) {
        clear(scene, colorOnly = true)
        gl.enable(GL.SCISSOR_TEST)
        try {
            for ((subcamera, viewport) in camera.views) {
                val (x, y, width, height) = viewport
                subcamera.updateWorldMatrix(updateParents = true, updateChildren = false)
                if (scissorTest) {
                    val left = maxOf(x, scissorPixels[0])
                    val bottom = maxOf(y, scissorPixels[1])
                    val right = minOf(x + width, scissorPixels[0] + scissorPixels[2])
                    val top = minOf(y + height, scissorPixels[1] + scissorPixels[3])
                    gl.scissor(left, bottom, maxOf(0, right - left), maxOf(0, top - bottom))
                } else {
                    gl.scissor(x, y, width, height)
                }
                renderView(scene, subcamera, x, y, width, height, scissorActive = true)
            }
        } finally {
            setScissorTest(scissorTest)
        }
    }

    /**
     * Clears the [color], [depth] and [stencil] buffers of the current viewport to the clear color, a depth
     * of one and a stencil value of zero. Clearing the stencil buffer writes all of its bits.
     */
    fun clear(color: Boolean = true, depth: Boolean = true, stencil: Boolean = true) {
        renderTarget?.let {
            renderTargets.bind(it, renderTargetLayer)
            updateScissor()
        }
        var mask = 0
        if (color) {
            if (!linearOutput) outputColor.copyLinearToSRGB(clearColor) else outputColor.copy(clearColor)
            gl.clearColor(outputColor.r, outputColor.g, outputColor.b, clearAlpha)
            state.colorBuffer.setMask(true)
            mask = mask or GL.COLOR_BUFFER_BIT
        }
        if (depth) {
            gl.depthMask(true)
            gl.clearDepth(1.0)
            mask = mask or GL.DEPTH_BUFFER_BIT
        }
        if (stencil) {
            state.stencilBuffer.setClear(0)
            state.stencilBuffer.setMask(-1)
            mask = mask or GL.STENCIL_BUFFER_BIT
        }
        if (mask != 0) gl.clear(mask)
    }

    /** Clears only the depth buffer, so the next scene draws over the current image. */
    fun clearDepth() = clear(color = false, depth = true, stencil = false)

    /** Clears only the stencil buffer, as `clear(false, false, true)`. */
    fun clearStencil() = clear(color = false, depth = false, stencil = true)

    /** Clears to the scene background, or to the clear color when the scene has none. */
    private fun clear(
        scene: Scene, colorOnly: Boolean = false, reversedDepth: Boolean = false, stencil: Boolean = false,
    ) {
        // A previous material may have turned color writes off, as Three.js `WebGLBackground` assumes.
        state.colorBuffer.setMask(true)
        val background = scene.background
        // Colors are stored in linear working space, while the drawing buffer holds sRGB values.
        if (background != null) {
            if (!linearOutput) outputColor.copyLinearToSRGB(background) else outputColor.copy(background)
            gl.clearColor(outputColor.r, outputColor.g, outputColor.b, 1.0)
        } else {
            if (!linearOutput) outputColor.copyLinearToSRGB(clearColor) else outputColor.copy(clearColor)
            gl.clearColor(outputColor.r, outputColor.g, outputColor.b, clearAlpha)
        }
        if (colorOnly) {
            gl.clear(GL.COLOR_BUFFER_BIT)
        } else {
            gl.depthMask(true)
            gl.clearDepth(if (reversedDepth) 0.0 else 1.0)
            var mask = GL.COLOR_BUFFER_BIT or GL.DEPTH_BUFFER_BIT
            if (stencil) {
                state.stencilBuffer.setClear(0)
                state.stencilBuffer.setMask(-1)
                mask = mask or GL.STENCIL_BUFFER_BIT
            }
            gl.clear(mask)
        }
    }

    private fun checkObjectSupport(obj: Object3D) {
        val message = when (obj) {
            is ProjectorLight -> "ProjectorLight custom aspect is unsupported. Rendering as SpotLight."
            is IESSpotLight -> "IESSpotLight attenuation is unsupported. Rendering as SpotLight."
            is ClippingGroup -> "ClippingGroup is unsupported. Rendering its descendants without group clipping."
            else -> return
        }
        if (reportedUnsupportedObjects.add(message)) {
            Logger.e(tag = "engine:render:gl/WebGLRenderer") { message }
        }
    }

    private fun renderView(
        scene: Scene, camera: Camera, x: Int, y: Int, width: Int, height: Int,
        scissorActive: Boolean = scissorTest,
    ) {
        // WebGL clips depth to [-1, 1]; remap projections that target [0, 1] or reversed depth.
        projection.copy(camera.projectionMatrix)
        if (camera.coordinateSystem == CoordinateSystem.WebGPU || camera.reversedDepth) {
            val elements = projection.elements
            for (column in 0 until 16 step 4) {
                elements[column + 2] = 2.0 * elements[column + 2] - elements[column + 3]
            }
        }
        viewProjection.multiplyMatrices(projection, camera.matrixWorldInverse)
        projScreenMatrix.multiplyMatrices(camera.projectionMatrix, camera.matrixWorldInverse)
        frustum.setFromProjectionMatrix(projScreenMatrix, camera.coordinateSystem, camera.reversedDepth)
        renderList.build(scene, camera, viewProjection, frustum)
        val overrideMaterial = scene.overrideMaterial
        if (shadowMap.enabled || shadowMap.views.isNotEmpty()) renderShadows(scene, camera, scissorActive)
        cameraPosition.setFromMatrixPosition(camera.matrixWorld)
        gl.viewport(x, y, width, height)
        if (autoClear) {
            clear(scene, reversedDepth = camera.reversedDepth, stencil = autoClearStencil)
        } else if (scene.background != null) {
            clear(scene, colorOnly = true)
        }
        gl.depthFunc(if (camera.reversedDepth) GL.GEQUAL else GL.LEQUAL)

        lights.setup(renderList.lights, shadowMap)
        lights.setupView(renderList.lights, camera.matrixWorldInverse)
        if (overrideMaterial == null && renderList.transmissive.isNotEmpty() && width > 0 && height > 0) {
            renderTransmission(scene, camera, width, height)
        }
        for (item in renderList.opaque) {
            renderObject(item.obj, item.geometry, overrideMaterial ?: item.material, scene, camera, item.group)
        }
        for (item in renderList.transmissive) {
            renderObject(item.obj, item.geometry, overrideMaterial ?: item.material, scene, camera, item.group)
        }
        for (item in renderList.transparent) {
            renderObject(item.obj, item.geometry, overrideMaterial ?: item.material, scene, camera, item.group)
        }
        gl.disable(GL.BLEND)
        gl.disable(GL.SAMPLE_ALPHA_TO_COVERAGE)
        gl.disable(GL.STENCIL_TEST)
        gl.disable(GL.POLYGON_OFFSET_FILL)
        gl.depthMask(true)
        state.colorBuffer.setMask(true)
    }

    private fun renderTransmission(scene: Scene, camera: Camera, width: Int, height: Int) {
        val target = transmissionTarget
        val limit = gl.getParameterInt(GL.MAX_TEXTURE_SIZE)
        target.setSize(
            (width * transmissionResolutionScale).toInt().coerceIn(1, limit),
            (height * transmissionResolutionScale).toInt().coerceIn(1, limit),
        )
        val binding = renderTargets.get(target)
        val previousOutput = cubeLinearOutput
        withEnvironmentPass {
            cubeLinearOutput = true
            try {
                gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, binding.framebuffer)
                gl.disable(GL.SCISSOR_TEST)
                gl.viewport(0, 0, target.width, target.height)
                clear(scene, reversedDepth = camera.reversedDepth)
                if (scene.background == null && clearAlpha < 1.0) {
                    gl.clearColor(1.0, 1.0, 1.0, 0.5)
                    gl.clear(GL.COLOR_BUFFER_BIT)
                }
                for (item in renderList.opaque) {
                    renderObject(item.obj, item.geometry, item.material, scene, camera, item.group)
                }
                updateTransmissionMips(target)
                transmissionSource = target
                val doubleSided = renderList.transmissive.filter { it.material.side == Side.Double }
                if (doubleSided.isNotEmpty()) renderTransmissionBackfaces(scene, camera, target, doubleSided)
            } finally {
                cubeLinearOutput = previousOutput
            }
        }
    }

    private fun updateTransmissionMips(target: WebGLRenderTarget) {
        textures.bind(target.texture, 0)
        gl.generateMipmap(GL.TEXTURE_2D)
    }

    private fun renderTransmissionBackfaces(
        scene: Scene, camera: Camera, opaque: WebGLRenderTarget, items: List<WebGLRenderList.RenderItem>,
    ) {
        // Three.js resolves a multisampled target between passes. A second target provides the
        // same separation between the sampled texture and the framebuffer without multisampling.
        val target = transmissionBackfacesTarget
        target.setSize(opaque.width, opaque.height)
        val readFramebuffer = gl.getParameterHandle(GL.READ_FRAMEBUFFER_BINDING)
        gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, renderTargets.get(target).framebuffer)
        try {
            gl.bindFramebuffer(GL.READ_FRAMEBUFFER, renderTargets.get(opaque).framebuffer)
            gl.blitFramebuffer(target.width, target.height, GL.COLOR_BUFFER_BIT or GL.DEPTH_BUFFER_BIT)
        } finally {
            gl.bindFramebuffer(GL.READ_FRAMEBUFFER, readFramebuffer)
        }
        for (item in items) {
            item.material.side = Side.Back
            try {
                renderObject(item.obj, item.geometry, item.material, scene, camera, item.group)
            } finally {
                item.material.side = Side.Double
            }
        }
        updateTransmissionMips(target)
        transmissionSource = target
    }

    private fun renderShadows(scene: Scene, camera: Camera, scissorActive: Boolean) {
        val framebuffer = gl.getParameterHandle(GL.DRAW_FRAMEBUFFER_BINDING)
        shadowPass = true
        try {
            shadowMap.render(scene, camera, renderList.lights, gl.getParameterInt(GL.MAX_TEXTURE_SIZE), begin = { target ->
                gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, renderTargets.get(target).framebuffer)
                if (scissorActive) gl.disable(GL.SCISSOR_TEST)
                gl.depthMask(true)
                gl.clearDepth(1.0)
                gl.clear(GL.DEPTH_BUFFER_BIT)
                gl.depthFunc(GL.LEQUAL)
            }, finish = { target, views ->
                if (shadowMap.type == ShadowMapType.VSM) {
                    state.colorBuffer.setMask(true)
                    vsm.render(target, views)
                }
            }) { view, shadowCamera, casters ->
                gl.viewport(view.x, view.y, view.width, view.height)
                for (item in casters.opaque) renderShadowObject(item, scene, camera, shadowCamera)
                for (item in casters.transmissive) renderShadowObject(item, scene, camera, shadowCamera)
                for (item in casters.transparent) renderShadowObject(item, scene, camera, shadowCamera)
            }
        } finally {
            shadowPass = false
            shadowMaterial.map = null
            shadowMaterial.alphaMap = null
            shadowMaterial.displacementMap = null
            shadowMaterial.clippingPlanes = null
            gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, framebuffer)
            if (scissorActive) gl.enable(GL.SCISSOR_TEST)
        }
        shadowViewWorld.copy(camera.matrixWorldInverse).invert()
    }

    /**
     * Draws [item] into the shadow map of [shadowCamera], between its [Object3D.onBeforeShadow] and
     * [Object3D.onAfterShadow] callbacks, as Three.js `WebGLShadowMap` does; [viewCamera] is the camera of
     * the frame.
     */
    private fun renderShadowObject(item: WebGLRenderList.RenderItem, scene: Scene, viewCamera: Camera, camera: Camera) {
        val obj = item.obj
        val variance = shadowMap.type == ShadowMapType.VSM
        if (!obj.castShadow && !(variance && obj.receiveShadow)) return
        val source = item.material
        shadowMaterial.side = source.shadowSide ?: if (variance) source.side else when (source.side) {
            Side.Front -> Side.Back
            Side.Back -> Side.Front
            Side.Double -> Side.Double
        }
        shadowMaterial.wireframe = source.wireframe
        shadowMaterial.alphaTest = source.alphaTest
        shadowMaterial.opacity = source.opacity
        shadowMaterial.vertexColors = source.vertexColors && source.alphaTest > 0
        shadowMaterial.clippingPlanes = source.clippingPlanes.takeIf { source.clipShadows }
        shadowMaterial.clipIntersection = source.clipIntersection
        val surface = materialSurface(source)
        shadowMaterial.alphaMap = surface.alphaMap
        shadowMaterial.displacementMap = surface.displacementMap
        shadowMaterial.displacementScale = surface.displacementScale
        shadowMaterial.displacementBias = surface.displacementBias
        shadowMaterial.map = if (source.alphaTest <= 0) null else when (source) {
            is MeshMatcapMaterial -> source.map
            is MeshToonMaterial -> source.map
            is MeshBasicMaterial -> source.map
            is MeshLambertMaterial -> source.map
            is MeshPhongMaterial -> source.map
            is MeshStandardMaterial -> source.map
            is LineBasicMaterial -> source.map
            is PointsMaterial -> source.map
            else -> null
        }
        // Camera uniforms read this object's matrices directly, so instancing and morph targets
        // follow the same depth geometry as the color pass.
        obj.modelViewMatrix.multiplyMatrices(camera.matrixWorldInverse, obj.matrixWorld)
        obj.onBeforeShadow(this, obj, viewCamera, camera, item.geometry, shadowMaterial, item.group)
        renderBufferDirect(obj, item.geometry, shadowMaterial, scene, camera, item.group)
        obj.onAfterShadow(this, obj, viewCamera, camera, item.geometry, shadowMaterial, item.group)
    }

    /**
     * Draws one object between its [Object3D.onBeforeRender] and [Object3D.onAfterRender] callbacks, after
     * setting its [Object3D.modelViewMatrix] and [Object3D.normalMatrix] for [camera], as Three.js does.
     */
    private fun renderObject(
        obj: Object3D, geometry: BufferGeometry, material: Material, scene: Scene, camera: Camera,
        group: BufferGeometry.Group? = null,
    ) {
        obj.onBeforeRender(this, scene, camera, geometry, material, group)
        obj.modelViewMatrix.multiplyMatrices(camera.matrixWorldInverse, obj.matrixWorld)
        obj.normalMatrix.getNormalMatrix(obj.modelViewMatrix)
        renderBufferDirect(obj, geometry, material, scene, camera, group)
        obj.onAfterRender(this, scene, camera, geometry, material, group)
    }

    /** Draws one object, as `renderBufferDirect` does in Three.js. */
    private fun renderBufferDirect(
        obj: Object3D, geometry: BufferGeometry, material: Material, scene: Scene, camera: Camera,
        group: BufferGeometry.Group? = null,
    ) {
        geometries.get(geometry)
        val position = geometry.getAttribute("position")
        val wireframe = obj is Mesh && material.wireframe
        val index = if (wireframe) geometries.getWireframeAttribute(geometry) else geometry.index
        val rangeFactor = if (wireframe) 2 else 1
        // Clamp the draw range to the available indices or vertices, as Three.js does.
        val drawRange = geometry.drawRange
        var drawStart = drawRange.start.toLong() * rangeFactor
        var drawEnd = drawStart + drawRange.count.toLong() * rangeFactor
        if (group != null) {
            // Intersect the draw range with the group, as Three.js does for multi-material meshes.
            drawStart = maxOf(drawStart, group.start.toLong() * rangeFactor)
            drawEnd = minOf(drawEnd, (group.start.toLong() + group.count) * rangeFactor)
        }
        if (index != null) {
            drawStart = maxOf(drawStart, 0)
            drawEnd = minOf(drawEnd, index.count.toLong())
        } else if (position != null) {
            drawStart = maxOf(drawStart, 0)
            drawEnd = minOf(drawEnd, position.count.toLong())
        }
        val drawCount = drawEnd - drawStart
        // A negative count draws nothing; an unbounded one cannot be drawn without attributes or indices.
        if (drawCount < 0 || drawCount >= Int.MAX_VALUE) return

        val instanceCount = when {
            obj is InstancedMesh -> obj.count
            geometry is InstancedBufferGeometry -> minOf(geometry.instanceCount, maxInstanceCount(geometry))
            else -> -1
        }
        if (instanceCount == 0) return

        val morphTargetInfluences = when (obj) {
            is Mesh -> obj.morphTargetInfluences
            is Line -> obj.morphTargetInfluences
            is Points -> obj.morphTargetInfluences
            else -> null
        }
        val morphTargetsCount = if (morphTargetInfluences != null) geometry.morphAttributes["position"]?.size ?: 0 else 0
        val fog = scene.fog.takeUnless { shadowPass }
        val legacyEnvironment = legacyEnvironment(material)
        val legacyCube = legacyEnvironment?.texture?.let(environments::get)
        val environment = if (material is MeshStandardMaterial) {
            (material.envMap ?: scene.environment)?.let(environments::get)
        } else null
        val program = getProgram(material, obj, geometry, morphTargetsCount, fog, environment != null, legacyEnvironment)
        gl.useProgram(program.handle)
        if (material is ShaderMaterial) uniformsGroups.bind(program, material.uniformsGroups)
        setMaterialState(material, obj.matrixWorld.determinantAffine() < 0.0, camera.reversedDepth && !shadowPass)

        uniforms.reset()
        setBuiltInUniforms(program, obj, camera)
        if (obj is SkinnedMesh) {
            val boneTexture = program.uniforms["boneTexture"]
            val skeleton = obj.skeleton
            if (boneTexture != null && skeleton != null) {
                if (skeleton.boneTexture == null) skeleton.computeBoneTexture()
                if (updatedSkeletons.add(skeleton)) skeleton.update()
                uniforms.setMatrix4(program.uniforms["bindMatrix"], obj.bindMatrix)
                uniforms.setMatrix4(program.uniforms["bindMatrixInverse"], obj.bindMatrixInverse)
                uniforms.set(boneTexture, checkNotNull(skeleton.boneTexture))
            }
        }
        if (obj is BatchedMesh) {
            program.uniforms["batchingTexture"]?.let { uniforms.set(it, obj.matricesTexture) }
            program.uniforms["batchingIdTexture"]?.let { uniforms.set(it, obj.indirectTexture) }
            val colorsTexture = obj.colorsTexture
            if (colorsTexture != null) program.uniforms["batchingColorTexture"]?.let { uniforms.set(it, colorsTexture) }
        }
        if (material !is ShaderMaterial) {
            program.uniforms["clippingPlanes"]?.let {
                clipping.setState(it.location, if (shadowPass) emptyArray() else clippingPlanes, material.clippingPlanes.takeIf { localClippingEnabled }, camera)
            }
        }
        when (material) {
            is MeshBasicMaterial -> setBasicUniforms(program, geometry, material.color, material.opacity, material.map)
            is LineBasicMaterial -> setBasicUniforms(program, geometry, material.color, material.opacity, material.map)
            is PointsMaterial -> setPointsUniforms(program, material)
            is MeshStandardMaterial -> setStandardUniforms(program, geometry, material, scene, environment)
            is MeshPhongMaterial -> setPhongUniforms(program, geometry, material)
            is ShadowMaterial -> {
                setBasicUniforms(program, geometry, material.color, material.opacity, null)
                setLightUniforms(program)
            }
            is MeshMatcapMaterial, is MeshToonMaterial, is MeshDepthMaterial, is MeshDistanceMaterial ->
                setSurfaceMaterialUniforms(program, geometry, material)
            is MeshLambertMaterial -> setLambertUniforms(program, geometry, material)
            is MeshNormalMaterial -> setSurfaceMaterialUniforms(program, geometry, material)
            is SpriteMaterial -> setSpriteUniforms(program, geometry, obj as Sprite, material)
            is ShaderMaterial -> for (name in material.uniforms.names) {
                val info = program.uniforms[name] ?: continue
                uniforms.set(info, material.uniforms.get(name)!!.value)
            }
        }
        if (material is MeshBasicMaterial || material is MeshStandardMaterial || material is MeshPhongMaterial ||
            material is MeshLambertMaterial
        ) {
            setSurfaceMaterialUniforms(program, geometry, material)
        }
        if (useToneMapping(material)) {
            program.uniforms["toneMappingExposure"]?.let { gl.uniform1f(it.location, toneMappingExposure) }
        }
        if (legacyEnvironment != null && legacyCube != null) setLegacyEnvironmentUniforms(program, legacyEnvironment, legacyCube)
        if (!shadowPass) setShadowUniforms(program)
        if (material is LineDashedMaterial) {
            program.uniforms["scale"]?.let { gl.uniform1f(it.location, material.scale) }
            program.uniforms["dashSize"]?.let { gl.uniform1f(it.location, material.dashSize) }
            program.uniforms["totalSize"]?.let { gl.uniform1f(it.location, material.dashSize + material.gapSize) }
        }
        if (material !is ShaderMaterial) program.uniforms["alphaTest"]?.let { gl.uniform1f(it.location, material.alphaTest) }
        if (fog != null) {
            program.uniforms["fogColor"]?.let {
                if (!linearOutput) outputColor.copyLinearToSRGB(fog.color) else outputColor.copy(fog.color)
                gl.uniform3f(it.location, outputColor.r, outputColor.g, outputColor.b)
            }
            when (fog) {
                is Fog -> {
                    program.uniforms["fogNear"]?.let { gl.uniform1f(it.location, fog.near) }
                    program.uniforms["fogFar"]?.let { gl.uniform1f(it.location, fog.far) }
                }
                is FogExp2 -> program.uniforms["fogDensity"]?.let { gl.uniform1f(it.location, fog.density) }
            }
        }
        if (obj is InstancedMesh) {
            val texture = obj.morphTexture
            if (texture != null) program.uniforms["morphTexture"]?.let { uniforms.set(it, texture) }
        }
        if (morphTargetsCount > 0) morphtargets.update(morphTargetInfluences!!, geometry, program)
        bindAttributes(program, obj, geometry)

        val mode = when (obj) {
            is LineSegments -> GL.LINES
            is LineLoop -> GL.LINE_LOOP
            is Line -> GL.LINE_STRIP
            is Points -> GL.POINTS
            else -> if (wireframe) GL.LINES else GL.TRIANGLES
        }
        if (wireframe) {
            val width = when (material) {
                is MeshBasicMaterial -> material.wireframeLinewidth
                is MeshNormalMaterial -> material.wireframeLinewidth
                is MeshStandardMaterial -> material.wireframeLinewidth
                is MeshPhongMaterial -> material.wireframeLinewidth
                is MeshLambertMaterial -> material.wireframeLinewidth
                is MeshDepthMaterial -> material.wireframeLinewidth
                is MeshMatcapMaterial -> material.wireframeLinewidth
                is MeshToonMaterial -> material.wireframeLinewidth
                else -> 1.0
            }
            gl.lineWidth(width * pixelRatio)
        }
        if (obj is Line && material is LineBasicMaterial) gl.lineWidth(material.linewidth * pixelRatio)
        if (obj is BatchedMesh) {
            renderMultiDraw(obj, program, mode, index)
        } else if (index == null) {
            if (instanceCount < 0) gl.drawArrays(mode, drawStart.toInt(), drawCount.toInt())
            else gl.drawArraysInstanced(mode, drawStart.toInt(), drawCount.toInt(), instanceCount)
        } else {
            attributes.update(index, GL.ELEMENT_ARRAY_BUFFER)
            val indexBuffer = attributes.get(index)!!
            val offset = drawStart.toInt() * indexBuffer.bytesPerElement
            if (instanceCount < 0) gl.drawElements(mode, drawCount.toInt(), indexBuffer.type, offset)
            else gl.drawElementsInstanced(mode, drawCount.toInt(), indexBuffer.type, offset, instanceCount)
        }
    }

    /**
     * Draws the ranges that [BatchedMesh.onBeforeRender] or [BatchedMesh.onBeforeShadow] listed, in one
     * `WEBGL_multi_draw` call, or one draw each with `_gl_DrawID` set to its position, as Three.js does.
     */
    private fun renderMultiDraw(obj: BatchedMesh, program: WebGLProgram, mode: Int, index: BufferAttribute?) {
        val starts = obj.multiDrawStarts
        val counts = obj.multiDrawCounts
        val drawCount = obj.multiDrawCount
        if (drawCount == 0) return
        val indexBuffer = index?.let {
            attributes.update(it, GL.ELEMENT_ARRAY_BUFFER)
            attributes.get(it)!!
        }
        if (capabilities.multiDraw) {
            if (indexBuffer == null) gl.multiDrawArrays(mode, starts, counts, drawCount)
            else gl.multiDrawElements(mode, counts, indexBuffer.type, starts, drawCount)
        } else {
            val drawId = program.uniforms["_gl_DrawID"]
            for (i in 0 until drawCount) {
                drawId?.let { gl.uniform1i(it.location, i) }
                if (indexBuffer == null) gl.drawArrays(mode, starts[i], counts[i])
                else gl.drawElements(mode, counts[i], indexBuffer.type, starts[i])
            }
        }
    }

    /**
     * Returns how many instances the instanced attributes of [geometry] can supply, as the
     * `_maxInstanceCount` that Three.js `WebGLBindingStates` records, or [Int.MAX_VALUE] without any.
     */
    private fun maxInstanceCount(geometry: BufferGeometry): Int {
        var result = Int.MAX_VALUE
        for (name in geometry.attributeNames) {
            val attribute = geometry.getAttribute(name) ?: continue
            val meshPerAttribute = meshPerAttribute(attribute) ?: continue
            result = minOf(result, (meshPerAttribute.toLong() * attribute.count).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        }
        return result
    }

    /** Returns the instance divisor of [attribute], or null when it advances per vertex. */
    private fun meshPerAttribute(attribute: BufferAttribute): Int? = when (attribute) {
        is InstancedBufferAttribute -> attribute.meshPerAttribute
        is InterleavedBufferAttribute -> (attribute.data as? InstancedInterleavedBuffer)?.meshPerAttribute

        else -> null
    }

    /**
     * Returns the compiled program for [material], compiling it on first use. Built-in materials get
     * `#version 300 es` and the defines for their features, as Three.js `WebGLPrograms` does; raw shaders
     * get only the version line, when the material sets one. Programs are cached by their final source.
     */
    private fun getProgram(
        material: Material, obj: Object3D, geometry: BufferGeometry, morphTargetsCount: Int, fog: SceneFog?,
        useEnvironment: Boolean, legacyEnvironment: LegacyEnvironment?,
    ): WebGLProgram {
        val instancing = obj is InstancedMesh
        val instancingColor = obj is InstancedMesh && obj.instanceColor != null
        val batching = obj is BatchedMesh
        val batchingColor = obj is BatchedMesh && obj.colorsTexture != null
        val instancingDefines = buildList {
            if (instancing) add("#define USE_INSTANCING")
            if (instancingColor) add("#define USE_INSTANCING_COLOR")
            if (obj is InstancedMesh && obj.morphTexture != null && morphTargetsCount > 0) add("#define USE_INSTANCING_MORPH")
            if (batching) add("#define USE_BATCHING")
            if (batchingColor) add("#define USE_BATCHING_COLOR")
            if (obj is SkinnedMesh && obj.skeleton != null &&
                geometry.hasAttribute("skinIndex") && geometry.hasAttribute("skinWeight")
            ) add("#define USE_SKINNING")
        }
        val shadowViews = if (obj.receiveShadow) shadowMap.views.size else 0
        val lightDefines = buildList {
            add("#define NUM_DIR_LIGHTS ${lights.directional.size}")
            add("#define NUM_POINT_LIGHTS ${lights.point.size}")
            add("#define NUM_SPOT_LIGHTS ${lights.spot.size}")
            add("#define NUM_HEMI_LIGHTS ${lights.hemisphere.size}")
            if (lights.numLightProbes > 0) add("#define USE_LIGHT_PROBES")
            add("#define NUM_SHADOW_VIEWS $shadowViews")
            if (shadowViews > 0) {
                when (shadowMap.renderedType) {
                    ShadowMapType.Basic -> Unit
                    ShadowMapType.PCSS -> add("#define SHADOWMAP_TYPE_PCSS")
                    ShadowMapType.PCF -> add("#define SHADOWMAP_TYPE_PCF")
                    ShadowMapType.VSM -> add("#define SHADOWMAP_TYPE_VSM")
                }
            }
        }
        val spotMapDefines = if (lights.spotLightMap.isEmpty()) emptyList() else listOf(
            "#define NUM_SPOT_LIGHT_MAPS ${lights.spotLightMap.size}",
            // GLSL ES requires constant sampler indices, even when the map index is uniform.
            "#define SAMPLE_SPOT_LIGHT_MAP(index, uv) (" +
                lights.spotLightMap.indices.joinToString(" : ") { "(index) == $it ? texture(spotLightMap[$it], (uv)).rgb" } +
                " : vec3(1.0))",
        )
        fun sideDefines(flatShading: Boolean) = buildList {
            if (flatShading) add("#define FLAT_SHADED")
            if (material.side == Side.Double) add("#define DOUBLE_SIDED")
            if (material.side == Side.Back) add("#define FLIP_SIDED")
        }
        val envDefines = if (legacyEnvironment == null) emptyList() else buildList {
            add("#define USE_LEGACY_ENVMAP")
            add("#define ENVMAP_COMBINE ${legacyEnvironment.combine.ordinal}")
            val mapping = legacyEnvironment.texture.mapping
            if (mapping == TextureMapping.CubeRefraction || mapping == TextureMapping.EquirectangularRefraction) {
                add("#define ENVMAP_REFRACTION")
            }
        }
        val source = when (material) {
            is MeshBasicMaterial -> {
                val maps = surfaceDefines(material)
                val vertex = if (maps.isEmpty() && envDefines.isEmpty()) ShaderLib.basicVertex else ShaderLib.phongVertex
                builtInSource(
                    vertex, ShaderLib.basicFragment, material, material.map, geometry, morphTargetsCount,
                    fog.takeIf { material.fog }, instancingDefines + sideDefines(false) + maps + envDefines,
                )
            }
            is LineBasicMaterial -> builtInSource(
                ShaderLib.basicVertex, ShaderLib.basicFragment, material, material.map, geometry, morphTargetsCount,
                fog.takeIf { material.fog },
            )
            is PointsMaterial -> builtInSource(
                ShaderLib.pointsVertex, ShaderLib.pointsFragment, material, material.map, geometry, morphTargetsCount,
                fog.takeIf { material.fog },
                buildList {
                    if (material.sizeAttenuation) add("#define USE_SIZEATTENUATION")
                    if (material.alphaMap != null) add("#define USE_ALPHAMAP")
                },
            )
            is MeshStandardMaterial -> builtInSource(
                ShaderLib.phongVertex, ShaderLib.phongFragment, material, material.map, geometry, morphTargetsCount,
                fog.takeIf { material.fog },
                instancingDefines + lightDefines + spotMapDefines + sideDefines(material.flatShading) + surfaceDefines(material) + buildList {
                    add("#define STANDARD")
                    if (useEnvironment) add("#define ENVMAP_TYPE_PMREM")
                    add("#define NUM_RECT_AREA_LIGHTS ${lights.rectArea.size}")

                    if (material is MeshPhysicalMaterial) {
                        if (material.clearcoat > 0.0) {
                            add("#define USE_CLEARCOAT")
                            if (material.clearcoatMap != null) add("#define USE_CLEARCOATMAP")
                            if (material.clearcoatRoughnessMap != null) add("#define USE_CLEARCOAT_ROUGHNESSMAP")
                            if (material.clearcoatNormalMap != null) add("#define USE_CLEARCOAT_NORMALMAP")
                        }
                        if (material.specularColorMap != null) add("#define USE_SPECULAR_COLORMAP")
                        if (material.specularIntensityMap != null) add("#define USE_SPECULAR_INTENSITYMAP")
                        if (material.sheen > 0.0) {
                            add("#define USE_SHEEN")
                            if (material.sheenColorMap != null) add("#define USE_SHEEN_COLORMAP")
                            if (material.sheenRoughnessMap != null) add("#define USE_SHEEN_ROUGHNESSMAP")
                        }
                        if (material.diffuseRoughness > 0.0) {
                            add("#define USE_DIFFUSE_ROUGHNESS")
                            if (material.diffuseRoughnessMap != null) add("#define USE_DIFFUSE_ROUGHNESSMAP")
                        }
                        if (material.retroreflectivity > 0.0) add("#define USE_RETROREFLECTION")
                        if (material.transmission > 0.0) {
                            add("#define USE_TRANSMISSION")
                            if (material.dispersion > 0.0) add("#define USE_DISPERSION")
                            if (material.transmissionMap != null) add("#define USE_TRANSMISSIONMAP")
                            if (material.thicknessMap != null) add("#define USE_THICKNESSMAP")
                        }
                        if (material.iridescence > 0.0) {
                            add("#define USE_IRIDESCENCE")
                            if (material.iridescenceMap != null) add("#define USE_IRIDESCENCEMAP")
                            if (material.iridescenceThicknessMap != null) add("#define USE_IRIDESCENCE_THICKNESSMAP")
                        }
                        if (material.anisotropy > 0.0) {
                            add("#define USE_ANISOTROPY")
                            if (geometry.hasAttribute("tangent")) add("#define USE_TANGENT")
                            if (material.anisotropyMap != null) add("#define USE_ANISOTROPYMAP")
                        }
                    }
                    if (material.roughnessMap != null) add("#define USE_ROUGHNESSMAP")
                    if (material.metalnessMap != null) add("#define USE_METALNESSMAP")
                },
            )
            is MeshPhongMaterial -> builtInSource(
                ShaderLib.phongVertex, ShaderLib.phongFragment, material, material.map, geometry, morphTargetsCount,
                fog.takeIf { material.fog },
                instancingDefines + lightDefines + spotMapDefines + sideDefines(material.flatShading) + surfaceDefines(material) + envDefines + "#define USE_SPECULAR",
            )
            is MeshToonMaterial -> builtInSource(
                ShaderLib.phongVertex, ShaderLib.phongFragment, material, material.map, geometry, morphTargetsCount,
                fog.takeIf { material.fog },
                instancingDefines + lightDefines + spotMapDefines + sideDefines(false) + surfaceDefines(material) + "#define TOON",
            )
            is MeshMatcapMaterial -> builtInSource(
                ShaderLib.phongVertex, ShaderLib.matcapFragment, material, material.map, geometry, morphTargetsCount,
                fog.takeIf { material.fog }, instancingDefines + sideDefines(material.flatShading) + surfaceDefines(material),
            )
            is MeshDepthMaterial -> builtInSource(
                ShaderLib.phongVertex, ShaderLib.depthFragment, material, material.map, geometry, morphTargetsCount,
                null, instancingDefines + surfaceDefines(material) + "#define DEPTH_PACKING ${material.depthPacking.ordinal}",
            )
            is MeshDistanceMaterial -> builtInSource(
                ShaderLib.phongVertex, ShaderLib.depthFragment, material, material.map, geometry, morphTargetsCount,
                null, instancingDefines + surfaceDefines(material) + "#define DISTANCE",
            )
            is MeshLambertMaterial -> builtInSource(
                ShaderLib.phongVertex, ShaderLib.phongFragment, material, material.map, geometry, morphTargetsCount,
                fog.takeIf { material.fog }, instancingDefines + lightDefines + spotMapDefines + sideDefines(material.flatShading) + surfaceDefines(material) + envDefines,
            )
            is ShadowMaterial -> builtInSource(
                ShaderLib.phongVertex, ShaderLib.shadowFragment, material, null, geometry, morphTargetsCount,
                fog.takeIf { material.fog }, instancingDefines + lightDefines + sideDefines(false),
            )
            is MeshNormalMaterial -> builtInSource(
                ShaderLib.phongVertex, ShaderLib.normalFragment, material, null, geometry, morphTargetsCount,
                null, instancingDefines + sideDefines(material.flatShading) + surfaceDefines(material),
            )
            is SpriteMaterial -> builtInSource(
                ShaderLib.spriteVertex, ShaderLib.spriteFragment, material, material.map, geometry, 0,
                fog.takeIf { material.fog },
                surfaceDefines(material) +
                    if (material.sizeAttenuation) listOf("#define USE_SIZEATTENUATION") else emptyList(),
            )
            is RawShaderMaterial -> ProgramKey(
                material.glslVersion?.let { "#version ${it.version}\n" } ?: "", material.vertexShader, material.fragmentShader,
            )
            is ShaderMaterial -> WebGLProgram.shaderMaterialSource(
                material, instancing, instancingColor, toneMappingFunction(material),
                material.clipCullDistance && capabilities.clipCullDistance,
            ).let { (vertex, fragment) -> ProgramKey("", vertex, fragment) }
            else -> throw IllegalArgumentException("WebGLRenderer cannot draw ${material::class.simpleName}.")
        }
        val key = if (batching && capabilities.multiDraw && ("#define USE_BATCHING\n" in source.prefix || "#define USE_BATCHING\n" in source.vertex)) {
            // gl_DrawID comes from the extension, which only the vertex shader enables, as Three.js does.
            ProgramKey(source.prefix, source.vertex, source.fragment, multiDraw = true)
        } else source
        val program = programs.getOrPut(key) { WebGLProgram(gl, key.vertexSource(), key.fragmentSource()) }
        val materialKeys = materialPrograms.getOrPut(material) {
            val listener: (DispatchedEvent) -> Unit = { releaseMaterial(material) }
            materialListeners[material] = listener
            material.addEventListener("dispose", listener)
            mutableSetOf()
        }
        if (materialKeys.add(key)) programUsers[key] = (programUsers[key] ?: 0) + 1
        return program
    }

    private fun releaseMaterial(material: Material) {
        materialListeners.remove(material)?.let { material.removeEventListener("dispose", it) }
        for (key in materialPrograms.remove(material).orEmpty()) {
            val remaining = programUsers.getValue(key) - 1
            if (remaining == 0) {
                programUsers.remove(key)
                programs.remove(key)?.dispose()
            } else programUsers[key] = remaining
        }
    }

    private fun useToneMapping(material: Material): Boolean =
        toneMapping != ToneMapping.None && material.toneMapped && renderTarget == null &&
            cubeLinearOutput == null && !shadowPass && material !is RawShaderMaterial &&
            material !is MeshDepthMaterial && material !is MeshDistanceMaterial && material !is MeshNormalMaterial

    private fun toneMappingFunction(material: Material): String? =
        if (useToneMapping(material)) toneMapping.name + "ToneMapping" else null

    /** Prepends `#version 300 es` and the defines of the material's features, as Three.js `WebGLProgram` does. */
    private fun builtInSource(
        vertexShader: String, fragmentShader: String, material: Material, map: Texture?, geometry: BufferGeometry,
        morphTargetsCount: Int, fog: SceneFog?, extraDefines: List<String> = emptyList(),
    ): ProgramKey {
        val defines = buildList {
            addAll(extraDefines)
            if (linearOutput) add("#define LINEAR_OUTPUT")
            toneMappingFunction(material)?.let {
                add("#define TONE_MAPPING")
                add("#define TONE_MAPPING_FUNCTION $it")
            }
            val localCount = if (localClippingEnabled) material.clippingPlanes?.size ?: 0 else 0
            val globalCount = if (shadowPass) 0 else clippingPlanes.size
            val planeCount = globalCount + localCount
            val unionCount = if (material.clipIntersection) globalCount else planeCount
            if (planeCount > 0) {
                add("#define USE_CLIPPING")
                add("#define NUM_CLIPPING_PLANES $planeCount")
                add("#define UNION_CLIPPING_PLANES $unionCount")
            }
            if (material.transparent == false && material.blending == Blending.Normal) add("#define OPAQUE")
            if (fog != null) add("#define USE_FOG")
            if (fog is FogExp2) add("#define FOG_EXP2")
            if (material.alphaTest > 0.0) add("#define USE_ALPHATEST")
            if (material.premultipliedAlpha) add("#define PREMULTIPLIED_ALPHA")
            if (map != null) add("#define USE_MAP")
            if (material is LineDashedMaterial) add("#define USE_DASH")
            if (material.vertexColors && geometry.hasAttribute("color")) add("#define USE_COLOR")
            if (morphTargetsCount > 0) {
                add("#define USE_MORPHTARGETS")
                add("#define MORPHTARGETS_COUNT $morphTargetsCount")
                val morphNormals = !geometry.morphAttributes["normal"].isNullOrEmpty()
                if (morphNormals) add("#define USE_MORPHNORMALS")
                add("#define MORPHTARGETS_TEXTURE_STRIDE ${if (morphNormals) 2 else 1}")
            }
        }
        val prefix = (listOf("#version 300 es") + defines).joinToString("\n", postfix = "\n")
        return ProgramKey(prefix, vertexShader, fragmentShader)
    }

    /**
     * Applies culling, blending, depth, stencil and polygon-offset settings. [mirrored] flips the winding of
     * front faces, and [reversedDepth] negates the polygon offset for a reversed depth buffer.
     */
    private fun setMaterialState(material: Material, mirrored: Boolean, reversedDepth: Boolean) {
        if (capabilities.clipCullDistance) {
            if (material is ShaderMaterial && material.clipCullDistance && material !is RawShaderMaterial) {
                gl.enable(GL.CLIP_DISTANCE0)
            } else {
                gl.disable(GL.CLIP_DISTANCE0)
            }
        }
        if (material.alphaToCoverage) gl.enable(GL.SAMPLE_ALPHA_TO_COVERAGE)
        else gl.disable(GL.SAMPLE_ALPHA_TO_COVERAGE)
        if (material.side == Side.Double) {
            gl.disable(GL.CULL_FACE)
        } else {
            gl.enable(GL.CULL_FACE)
            gl.cullFace(if (material.side == Side.Front) GL.BACK else GL.FRONT)
        }
        gl.frontFace(if (mirrored) GL.CW else GL.CCW)

        val blending = if (material.blending == Blending.Normal && !material.transparent) Blending.None else material.blending
        if (blending == Blending.Custom) {
            gl.enable(GL.BLEND)
            gl.blendEquation(WebGLUtils.convert(material.blendEquation))
            gl.blendFunc(WebGLUtils.convert(material.blendSrc), WebGLUtils.convert(material.blendDst))
        } else {
            setBlending(blending, material.premultipliedAlpha)
        }

        if (material.depthTest) gl.enable(GL.DEPTH_TEST) else gl.disable(GL.DEPTH_TEST)
        gl.depthMask(material.depthWrite)
        state.setMaterial(material, reversedDepth)
    }

    /** Applies [blending] as Three.js `WebGLState.setBlending` does for the built-in modes. */
    private fun setBlending(blending: Blending, premultipliedAlpha: Boolean) {
        if (blending == Blending.None) {
            gl.disable(GL.BLEND)
            return
        }
        gl.enable(GL.BLEND)
        gl.blendEquation(GL.FUNC_ADD)
        if (premultipliedAlpha) {
            when (blending) {
                Blending.Normal -> gl.blendFuncSeparate(GL.ONE, GL.ONE_MINUS_SRC_ALPHA, GL.ONE, GL.ONE_MINUS_SRC_ALPHA)
                Blending.Additive -> gl.blendFunc(GL.ONE, GL.ONE)
                Blending.Subtractive -> gl.blendFuncSeparate(GL.ZERO, GL.ONE_MINUS_SRC_COLOR, GL.ZERO, GL.ONE)
                Blending.Multiply -> gl.blendFuncSeparate(GL.DST_COLOR, GL.ONE_MINUS_SRC_ALPHA, GL.ZERO, GL.ONE)
                Blending.None, Blending.Custom -> Unit
            }
        } else {
            when (blending) {
                Blending.Normal -> gl.blendFuncSeparate(GL.SRC_ALPHA, GL.ONE_MINUS_SRC_ALPHA, GL.ONE, GL.ONE_MINUS_SRC_ALPHA)
                Blending.Additive -> gl.blendFuncSeparate(GL.SRC_ALPHA, GL.ONE, GL.ONE, GL.ONE)
                Blending.Subtractive, Blending.Multiply -> throw IllegalArgumentException(
                    "$blending blending requires material.premultipliedAlpha = true.",
                )
                Blending.None, Blending.Custom -> Unit
            }
        }
    }

    /** Sets the camera and object matrices that the program declares. */
    private fun setBuiltInUniforms(program: WebGLProgram, obj: Object3D, camera: Camera) {
        val programUniforms = program.uniforms
        uniforms.setMatrix4(programUniforms["modelMatrix"], obj.matrixWorld)
        uniforms.setMatrix4(programUniforms["modelViewMatrix"], obj.modelViewMatrix)
        uniforms.setMatrix4(programUniforms["projectionMatrix"], if (shadowPass) camera.projectionMatrix else projection)
        uniforms.setMatrix4(programUniforms["viewMatrix"], camera.matrixWorldInverse)
        programUniforms["normalMatrix"]?.let { uniforms.setMatrix3(it, obj.normalMatrix) }
        programUniforms["isOrthographic"]?.let { gl.uniform1i(it.location, if (camera is OrthographicCamera) 1 else 0) }
        programUniforms["cameraPosition"]?.let { gl.uniform3f(it.location, cameraPosition.x, cameraPosition.y, cameraPosition.z) }
    }

    /** Sets the metallic-roughness parameters and dielectric Fresnel reflectance. */
    private fun setStandardUniforms(
        program: WebGLProgram, geometry: BufferGeometry, material: MeshStandardMaterial, scene: Scene, environment: CubeRenderTargetTexture?,
    ) {
        setBasicUniforms(program, geometry, material.color, material.opacity, material.map)
        val programUniforms = program.uniforms
        programUniforms["roughness"]?.let { gl.uniform1f(it.location, material.roughness) }
        programUniforms["metalness"]?.let { gl.uniform1f(it.location, material.metalness) }
        setMaterialMap(program, geometry, "roughnessMap", material.roughnessMap)
        setMaterialMap(program, geometry, "metalnessMap", material.metalnessMap)
        val emissive = material.emissive
        val intensity = material.emissiveIntensity
        programUniforms["emissive"]?.let { gl.uniform3f(it.location, emissive.r * intensity, emissive.g * intensity, emissive.b * intensity) }
        val physical = material as? MeshPhysicalMaterial
        if (physical != null) {
            setPhysicalUniforms(program, geometry, physical)
            programUniforms["clearcoat"]?.let { gl.uniform1f(it.location, physical.clearcoat) }
            programUniforms["clearcoatRoughness"]?.let { gl.uniform1f(it.location, physical.clearcoatRoughness) }
        }
        val ior = physical?.ior ?: 1.5
        val reflectance = (ior - 1) / (ior + 1)
        programUniforms["dielectricF0"]?.let { gl.uniform1f(it.location, reflectance * reflectance) }
        programUniforms["dielectricIntensity"]?.let { gl.uniform1f(it.location, physical?.specularIntensity ?: 1.0) }
        val tint = physical?.specularColor
        programUniforms["dielectricTint"]?.let {
            gl.uniform3f(it.location, tint?.r ?: 1.0, tint?.g ?: 1.0, tint?.b ?: 1.0)
        }
        if (environment != null) {
            val location = programUniforms.getValue("envMap").location
            val unit = uniforms.allocateTextureUnit()
            check(environment.target.gl === gl) { "The environment belongs to a different WebGL context." }
            gl.activeTexture(GL.TEXTURE0 + unit)
            environment.target.bind()
            gl.uniform1i(location, unit)
            val rotation = if (material.envMap == null) scene.environmentRotation else material.envMapRotation
            val envIntensity = if (material.envMap == null) scene.environmentIntensity else material.envMapIntensity
            environmentRotation.setFromMatrix4(environmentRotationMatrix.makeRotationFromEuler(rotation)).invert()
            uniforms.setMatrix3(programUniforms["envMapRotation"], environmentRotation)
            programUniforms["envMapIntensity"]?.let { gl.uniform1f(it.location, envIntensity) }
            programUniforms["envMapMaxLod"]?.let { gl.uniform1f(it.location, environment.maxLod.toDouble()) }
        }
        programUniforms["dfgLUT"]?.let { uniforms.set(it, DFGLUTData.texture) }
        programUniforms["ltc_1"]?.let { uniforms.set(it, RectAreaLightTexturesLib.ltc1) }
        programUniforms["ltc_2"]?.let { uniforms.set(it, RectAreaLightTexturesLib.ltc2) }
        for ((index, light) in lights.rectArea.withIndex()) {
            val prefix = "rectAreaLights[$index]"
            programUniforms["$prefix.position"]?.let { uniforms.set(it, light.position) }
            programUniforms["$prefix.color"]?.let { uniforms.set(it, light.color) }
            programUniforms["$prefix.halfWidth"]?.let { uniforms.set(it, light.halfWidth) }
            programUniforms["$prefix.halfHeight"]?.let { uniforms.set(it, light.halfHeight) }
        }
        setLightUniforms(program)
    }

    private fun setPhysicalUniforms(program: WebGLProgram, geometry: BufferGeometry, material: MeshPhysicalMaterial) {
        val parameters = program.uniforms
        fun scalar(name: String, value: Double) {
            parameters[name]?.let { gl.uniform1f(it.location, value) }
        }
        scalar("transmission", material.transmission)
        scalar("thickness", material.thickness)
        scalar("transmissionIor", material.ior)
        scalar("dispersion", material.dispersion)
        scalar("sheenRoughness", material.sheenRoughness)
        scalar("diffuseRoughness", material.diffuseRoughness)
        scalar("retroreflectivity", material.retroreflectivity)
        parameters["sheenColor"]?.let {
            val color = material.sheenColor
            gl.uniform3f(it.location, color.r * material.sheen, color.g * material.sheen, color.b * material.sheen)
        }
        parameters["clearcoatNormalScale"]?.let { uniforms.set(it, material.clearcoatNormalScale) }
        setMaterialMap(program, geometry, "clearcoatMap", material.clearcoatMap.takeIf { material.clearcoat > 0 })
        setMaterialMap(program, geometry, "clearcoatRoughnessMap", material.clearcoatRoughnessMap.takeIf { material.clearcoat > 0 })
        setMaterialMap(program, geometry, "clearcoatNormalMap", material.clearcoatNormalMap.takeIf { material.clearcoat > 0 })
        setMaterialMap(program, geometry, "specularColorMap", material.specularColorMap)
        setMaterialMap(program, geometry, "specularIntensityMap", material.specularIntensityMap)
        setMaterialMap(program, geometry, "sheenColorMap", material.sheenColorMap.takeIf { material.sheen > 0 })
        setMaterialMap(program, geometry, "sheenRoughnessMap", material.sheenRoughnessMap.takeIf { material.sheen > 0 })
        setMaterialMap(program, geometry, "diffuseRoughnessMap", material.diffuseRoughnessMap.takeIf { material.diffuseRoughness > 0 })
        scalar("attenuationDistance", material.attenuationDistance)
        parameters["attenuationColor"]?.let { uniforms.set(it, material.attenuationColor) }
        parameters["transmissionSamplerMap"]?.let { uniforms.set(it, (transmissionSource ?: transmissionTarget).texture) }
        scalar("iridescence", material.iridescence)
        scalar("iridescenceIOR", material.iridescenceIOR)
        scalar("iridescenceThicknessMinimum", material.iridescenceThicknessMinimum)
        scalar("iridescenceThicknessMaximum", material.iridescenceThicknessMaximum)
        parameters["anisotropyVector"]?.let {
            gl.uniform2f(
                it.location,
                material.anisotropy * cos(material.anisotropyRotation),
                material.anisotropy * sin(material.anisotropyRotation),
            )
        }
        setMaterialMap(program, geometry, "transmissionMap", material.transmissionMap.takeIf { material.transmission > 0 })
        setMaterialMap(program, geometry, "thicknessMap", material.thicknessMap.takeIf { material.transmission > 0 })
        setMaterialMap(program, geometry, "iridescenceMap", material.iridescenceMap.takeIf { material.iridescence > 0 })
        setMaterialMap(program, geometry, "iridescenceThicknessMap", material.iridescenceThicknessMap.takeIf { material.iridescence > 0 })
        setMaterialMap(program, geometry, "anisotropyMap", material.anisotropyMap.takeIf { material.anisotropy > 0 })
    }

    /**
     * Sets the uniforms of the Phong shaders, as Three.js `refreshUniformsPhong` does, and the light
     * uniforms of the current view.
     */
    private fun setPhongUniforms(program: WebGLProgram, geometry: BufferGeometry, material: MeshPhongMaterial) {
        setBasicUniforms(program, geometry, material.color, material.opacity, material.map)
        val programUniforms = program.uniforms
        val specular = material.specular
        // Without directional lights the compiler removes the specular uniforms.
        programUniforms["specular"]?.let { gl.uniform3f(it.location, specular.r, specular.g, specular.b) }
        programUniforms["shininess"]?.let { gl.uniform1f(it.location, maxOf(material.shininess, 1e-4)) }
        val emissive = material.emissive
        val intensity = material.emissiveIntensity
        programUniforms["emissive"]?.let { gl.uniform3f(it.location, emissive.r * intensity, emissive.g * intensity, emissive.b * intensity) }
        setLightUniforms(program)
    }

    /** Sets the uniforms of the Lambert shaders, as Three.js `refreshUniformsLambert` does, and the lights. */
    private fun setLambertUniforms(program: WebGLProgram, geometry: BufferGeometry, material: MeshLambertMaterial) {
        setBasicUniforms(program, geometry, material.color, material.opacity, material.map)
        setEmissiveUniform(program, material.emissive, material.emissiveIntensity)
        setLightUniforms(program)
    }

    private fun setEmissiveUniform(program: WebGLProgram, emissive: Color, intensity: Double) {
        program.uniforms["emissive"]?.let { gl.uniform3f(it.location, emissive.r * intensity, emissive.g * intensity, emissive.b * intensity) }
    }

    /** Sets the sprite color, map, rotation and center, as Three.js `refreshUniformsSprites` does. */
    private fun setSpriteUniforms(program: WebGLProgram, geometry: BufferGeometry, sprite: Sprite, material: SpriteMaterial) {
        setBasicUniforms(program, geometry, material.color, material.opacity, material.map)
        program.uniforms["rotation"]?.let { gl.uniform1f(it.location, material.rotation) }
        program.uniforms["center"]?.let { gl.uniform2f(it.location, sprite.center.x, sprite.center.y) }
        setMaterialMap(program, geometry, "alphaMap", material.alphaMap)
    }

    private fun setShadowUniforms(program: WebGLProgram) {
        val atlas = program.uniforms["shadowAtlas"] ?: return
        val target = shadowMap.target
        uniforms.set(atlas, if (shadowMap.renderedType == ShadowMapType.VSM) target.texture else checkNotNull(target.depthTexture))
        for ((index, view) in shadowMap.views.withIndex()) {
            val prefix = "shadowViews[$index]"
            uniforms.setMatrix4(program.uniforms["$prefix.matrix"], shadowMatrix.multiplyMatrices(view.matrix, shadowViewWorld))
            program.uniforms["$prefix.viewport"]?.let {
                gl.uniform4f(it.location, view.x.toDouble(), view.y.toDouble(), view.width.toDouble(), view.height.toDouble())
            }
            program.uniforms["$prefix.params"]?.let {
                gl.uniform4f(it.location, view.shadow.bias, view.shadow.normalBias, view.shadow.radius, view.shadow.intensity)
            }
        }
    }

    /** Sets the ambient, directional, point and hemisphere light uniforms of the current view. */
    private val lightProbeValues = FloatArray(27)

    private fun setLightUniforms(program: WebGLProgram) {
        val programUniforms = program.uniforms
        programUniforms["lightProbe"]?.let { uniform ->
            lights.probe.coefficients.forEachIndexed { index, coefficient ->
                lightProbeValues[index * 3] = coefficient.x.toFloat()
                lightProbeValues[index * 3 + 1] = coefficient.y.toFloat()
                lightProbeValues[index * 3 + 2] = coefficient.z.toFloat()
            }
            gl.uniform3fv(uniform.location, lightProbeValues)
        }
        val ambient = lights.ambient
        programUniforms["ambientLightColor"]?.let { gl.uniform3f(it.location, ambient.r, ambient.g, ambient.b) }
        for ((index, light) in lights.point.withIndex()) {
            programUniforms["pointLights[$index].position"]?.let {
                gl.uniform3f(it.location, light.position.x, light.position.y, light.position.z)
            }
            programUniforms["pointLights[$index].color"]?.let { gl.uniform3f(it.location, light.color.r, light.color.g, light.color.b) }
            programUniforms["pointLights[$index].distance"]?.let { gl.uniform1f(it.location, light.distance) }
            programUniforms["pointLights[$index].decay"]?.let { gl.uniform1f(it.location, light.decay) }
            programUniforms["pointLights[$index].shadowIndex"]?.let { gl.uniform1i(it.location, light.shadowIndex) }
        }
        programUniforms["spotLightMap"]?.let { uniforms.set(it, lights.spotLightMap) }
        programUniforms["spotLightMatrix"]?.let { gl.uniformMatrix4fv(it.location, false, lights.spotLightMatrix) }
        programUniforms["spotLightNormalBias"]?.let { gl.uniform1fv(it.location, lights.spotLightNormalBias) }
        for ((index, light) in lights.spot.withIndex()) {
            val prefix = "spotLights[$index]"
            programUniforms["$prefix.position"]?.let {
                gl.uniform3f(it.location, light.position.x, light.position.y, light.position.z)
            }
            programUniforms["$prefix.direction"]?.let {
                gl.uniform3f(it.location, light.direction.x, light.direction.y, light.direction.z)
            }
            programUniforms["$prefix.color"]?.let { gl.uniform3f(it.location, light.color.r, light.color.g, light.color.b) }
            programUniforms["$prefix.distance"]?.let { gl.uniform1f(it.location, light.distance) }
            programUniforms["$prefix.decay"]?.let { gl.uniform1f(it.location, light.decay) }
            programUniforms["$prefix.shadowIndex"]?.let { gl.uniform1i(it.location, light.shadowIndex) }
            programUniforms["$prefix.mapIndex"]?.let { gl.uniform1i(it.location, light.mapIndex) }
            programUniforms["$prefix.coneCos"]?.let { gl.uniform1f(it.location, light.coneCos) }
            programUniforms["$prefix.penumbraCos"]?.let { gl.uniform1f(it.location, light.penumbraCos) }
        }
        for ((index, light) in lights.directional.withIndex()) {
            programUniforms["directionalLights[$index].shadowIndex"]?.let { gl.uniform1i(it.location, light.shadowIndex) }
            programUniforms["directionalLights[$index].direction"]?.let {
                gl.uniform3f(it.location, light.direction.x, light.direction.y, light.direction.z)
            }
            programUniforms["directionalLights[$index].color"]?.let {
                gl.uniform3f(it.location, light.color.r, light.color.g, light.color.b)
            }
        }
        for ((index, light) in lights.hemisphere.withIndex()) {
            programUniforms["hemisphereLights[$index].direction"]?.let {
                gl.uniform3f(it.location, light.direction.x, light.direction.y, light.direction.z)
            }
            programUniforms["hemisphereLights[$index].skyColor"]?.let {
                gl.uniform3f(it.location, light.skyColor.r, light.skyColor.g, light.skyColor.b)
            }
            programUniforms["hemisphereLights[$index].groundColor"]?.let {
                gl.uniform3f(it.location, light.groundColor.r, light.groundColor.g, light.groundColor.b)
            }
        }
    }

    /** Sets the uniforms of the points shaders, as Three.js `refreshUniformsPoints` does. */
    private fun setPointsUniforms(program: WebGLProgram, material: PointsMaterial) {
        val programUniforms = program.uniforms
        val color = material.color
        programUniforms["diffuse"]?.let { gl.uniform3f(it.location, color.r, color.g, color.b) }
        programUniforms["opacity"]?.let { gl.uniform1f(it.location, material.opacity) }
        programUniforms["size"]?.let { gl.uniform1f(it.location, material.size * pixelRatio) }
        programUniforms["scale"]?.let {
            val cssHeight = height?.toDouble() ?: (gl.drawingBufferHeight / pixelRatio)
            gl.uniform1f(it.location, cssHeight * 0.5)
        }
        val map = material.map
        if (map != null) {
            if (map.matrixAutoUpdate) map.updateMatrix()
            uniforms.setMatrix3(programUniforms["uvTransform"], map.matrix)
            programUniforms["map"]?.let { uniforms.set(it, map) }
        } else {
            uniforms.setMatrix3(programUniforms["uvTransform"], identityMatrix3)
        }
        material.alphaMap?.let { alphaMap -> programUniforms["alphaMap"]?.let { uniforms.set(it, alphaMap) } }
    }

    // Built-in uniforms are optional: drivers remove the ones a variant does not use, for example
    // `opacity` when OPAQUE forces full alpha.

    private class LegacyEnvironment(
        val texture: Texture, val rotation: Euler, val intensity: Double,
        val combine: CombineOperation, val reflectivity: Double, val refractionRatio: Double,
    )

    private fun legacyEnvironment(material: Material): LegacyEnvironment? = when (material) {
        is MeshBasicMaterial -> material.envMap?.let {
            LegacyEnvironment(it, material.envMapRotation, material.envMapIntensity, material.combine, material.reflectivity, material.refractionRatio)
        }
        is MeshPhongMaterial -> material.envMap?.let {
            LegacyEnvironment(it, material.envMapRotation, material.envMapIntensity, material.combine, material.reflectivity, material.refractionRatio)
        }
        is MeshLambertMaterial -> material.envMap?.let {
            LegacyEnvironment(it, material.envMapRotation, material.envMapIntensity, material.combine, material.reflectivity, material.refractionRatio)
        }
        else -> null
    }

    private fun setLegacyEnvironmentUniforms(program: WebGLProgram, environment: LegacyEnvironment, cube: CubeRenderTargetTexture) {
        val location = program.uniforms["envMap"]?.location ?: return
        check(cube.target.gl === gl) { "The environment belongs to a different WebGL context." }
        val unit = uniforms.allocateTextureUnit()
        gl.activeTexture(GL.TEXTURE0 + unit)
        cube.target.bind()
        gl.uniform1i(location, unit)
        environmentRotation.setFromMatrix4(environmentRotationMatrix.makeRotationFromEuler(environment.rotation)).invert()
        uniforms.setMatrix3(program.uniforms["envMapRotation"], environmentRotation)
        program.uniforms["envMapIntensity"]?.let { gl.uniform1f(it.location, environment.intensity) }
        program.uniforms["reflectivity"]?.let { gl.uniform1f(it.location, environment.reflectivity) }
        program.uniforms["refractionRatio"]?.let { gl.uniform1f(it.location, environment.refractionRatio) }
    }

    private fun surfaceDefines(material: Material): List<String> = buildList {
        val surface = materialSurface(material)
        for ((name, _) in surface.maps) add("#define USE_${name.uppercase()}")
        if (surface.normalMapType == NormalMapType.ObjectSpace) add("#define OBJECTSPACE_NORMALMAP")
        val compressedNormal = (surface.normalMap as? CompressedTexture)?.format
        if (compressedNormal == CompressedTextureFormat.Bc5 || compressedNormal == CompressedTextureFormat.EacRg) {
            add("#define NORMALMAP_RG")
        }
        if (material is MeshToonMaterial && material.gradientMap != null) add("#define USE_GRADIENTMAP")
        if (material is MeshMatcapMaterial && material.matcap != null) add("#define USE_MATCAP")
    }

    private class MaterialSurface(
        val normalMap: Texture? = null,
        val normalMapType: NormalMapType = NormalMapType.TangentSpace,
        val normalScale: Vector2? = null,
        val bumpMap: Texture? = null,
        val bumpScale: Double = 1.0,
        val displacementMap: Texture? = null,
        val displacementScale: Double = 1.0,
        val displacementBias: Double = 0.0,
        val alphaMap: Texture? = null,
        val emissiveMap: Texture? = null,
        val lightMap: Texture? = null,
        val lightMapIntensity: Double = 1.0,
        val aoMap: Texture? = null,
        val aoMapIntensity: Double = 1.0,
        val specularMap: Texture? = null,
    ) {
        val maps = listOfNotNull(
            normalMap?.let { "normalMap" to it },
            bumpMap?.takeIf { normalMap == null }?.let { "bumpMap" to it },
            displacementMap?.let { "displacementMap" to it },
            alphaMap?.let { "alphaMap" to it },
            emissiveMap?.let { "emissiveMap" to it },
            lightMap?.let { "lightMap" to it },
            aoMap?.let { "aoMap" to it },
            specularMap?.let { "specularMap" to it },
        )
    }

    private fun materialSurface(material: Material): MaterialSurface = when (material) {
        is MeshStandardMaterial -> MaterialSurface(
            material.normalMap, material.normalMapType, material.normalScale, material.bumpMap, material.bumpScale,
            material.displacementMap, material.displacementScale, material.displacementBias, material.alphaMap,
            material.emissiveMap, material.lightMap, material.lightMapIntensity, material.aoMap, material.aoMapIntensity,
        )
        is MeshPhongMaterial -> MaterialSurface(
            material.normalMap, material.normalMapType, material.normalScale, material.bumpMap, material.bumpScale,
            material.displacementMap, material.displacementScale, material.displacementBias, material.alphaMap,
            material.emissiveMap, material.lightMap, material.lightMapIntensity, material.aoMap, material.aoMapIntensity,
            material.specularMap,
        )
        is MeshLambertMaterial -> MaterialSurface(
            material.normalMap, material.normalMapType, material.normalScale, material.bumpMap, material.bumpScale,
            material.displacementMap, material.displacementScale, material.displacementBias, material.alphaMap,
            material.emissiveMap, material.lightMap, material.lightMapIntensity, material.aoMap, material.aoMapIntensity,
            material.specularMap,
        )
        is MeshToonMaterial -> MaterialSurface(
            material.normalMap, material.normalMapType, material.normalScale, material.bumpMap, material.bumpScale,
            material.displacementMap, material.displacementScale, material.displacementBias, material.alphaMap,
            material.emissiveMap, material.lightMap, material.lightMapIntensity, material.aoMap, material.aoMapIntensity,
        )
        is MeshNormalMaterial -> MaterialSurface(
            material.normalMap, material.normalMapType, material.normalScale, material.bumpMap, material.bumpScale,
            material.displacementMap, material.displacementScale, material.displacementBias,
        )
        is MeshMatcapMaterial -> MaterialSurface(
            material.normalMap, material.normalMapType, material.normalScale, material.bumpMap, material.bumpScale,
            material.displacementMap, material.displacementScale, material.displacementBias, material.alphaMap,
        )
        is MeshBasicMaterial -> MaterialSurface(
            alphaMap = material.alphaMap, lightMap = material.lightMap, lightMapIntensity = material.lightMapIntensity,
            aoMap = material.aoMap, aoMapIntensity = material.aoMapIntensity, specularMap = material.specularMap,
        )
        is SpriteMaterial -> MaterialSurface(alphaMap = material.alphaMap)
        is MeshDepthMaterial -> MaterialSurface(
            displacementMap = material.displacementMap, displacementScale = material.displacementScale,
            displacementBias = material.displacementBias, alphaMap = material.alphaMap,
        )
        is MeshDistanceMaterial -> MaterialSurface(
            displacementMap = material.displacementMap, displacementScale = material.displacementScale,
            displacementBias = material.displacementBias, alphaMap = material.alphaMap,
        )
        else -> MaterialSurface()
    }

    private fun setSurfaceMaterialUniforms(program: WebGLProgram, geometry: BufferGeometry, material: Material) {
        fun set(name: String, value: Any?) {
            if (value != null) program.uniforms[name]?.let { uniforms.set(it, value) }
        }
        when (material) {
            is MeshToonMaterial -> {
                setBasicUniforms(program, geometry, material.color, material.opacity, material.map)
                setEmissiveUniform(program, material.emissive, material.emissiveIntensity)
                setLightUniforms(program)
                set("gradientMap", material.gradientMap)
            }
            is MeshMatcapMaterial -> {
                setBasicUniforms(program, geometry, material.color, material.opacity, material.map)
                set("matcap", material.matcap)
            }
            is MeshNormalMaterial -> set("opacity", material.opacity)
            is MeshDepthMaterial -> {
                set("opacity", material.opacity)
                setMaterialMap(program, geometry, "map", material.map)
            }
            is MeshDistanceMaterial -> {
                set("referencePosition", material.referencePosition)
                set("nearDistance", material.nearDistance)
                set("farDistance", material.farDistance)
                setMaterialMap(program, geometry, "map", material.map)
            }
        }
        val surface = materialSurface(material)
        set("displacementScale", surface.displacementScale)
        set("displacementBias", surface.displacementBias)
        set("normalScale", surface.normalScale)
        set("bumpScale", surface.bumpScale)
        set("aoMapIntensity", surface.aoMapIntensity)
        set("lightMapIntensity", surface.lightMapIntensity)
        for ((name, texture) in surface.maps) setMaterialMap(program, geometry, name, texture)
    }

    /** Sets the uniforms of the basic shaders: color, opacity, and map with its UV transform. */
    private fun setBasicUniforms(program: WebGLProgram, geometry: BufferGeometry, color: Color, opacity: Double, map: Texture?) {
        val programUniforms = program.uniforms
        programUniforms["diffuse"]?.let { gl.uniform3f(it.location, color.r, color.g, color.b) }
        programUniforms["opacity"]?.let { gl.uniform1f(it.location, opacity) }
        setMaterialMap(program, geometry, "map", map)
    }

    private fun setMaterialMap(program: WebGLProgram, geometry: BufferGeometry, name: String, map: Texture?) {
        if (map == null) return
        val uv = requireNotNull(geometry.getAttribute("uv")) { "The $name texture requires UV coordinates." }
        require(uv.itemSize == 2 && uv.count == geometry.getAttribute("position")?.count) {
            "Each vertex must have two UV components."
        }
        if (map.matrixAutoUpdate) map.updateMatrix()
        uniforms.setMatrix3(program.uniforms["${name}Transform"], map.matrix)
        program.uniforms[name]?.let { uniforms.set(it, map) }
    }

    /**
     * Points each active attribute of [program] at the geometry attribute with the same name, or at the
     * instance matrices and colors of an [InstancedMesh], as Three.js `WebGLBindingStates` does. Instanced
     * attributes advance once per `meshPerAttribute` instances. Matrix attributes span consecutive
     * locations, one per column. Attributes the geometry lacks are disabled and read as `(0, 0, 0, 1)`.
     */
    private fun bindAttributes(program: WebGLProgram, obj: Object3D, geometry: BufferGeometry) {
        val used = mutableSetOf<Int>()
        for ((name, location) in program.attributes) {
            val attribute = when {
                name == "instanceMatrix" && obj is InstancedMesh -> obj.instanceMatrix
                name == "instanceColor" && obj is InstancedMesh -> obj.instanceColor
                else -> geometry.getAttribute(name)
            } ?: continue
            val locationSize = program.attributeLocationSizes[name] ?: 1
            val interleaved = attribute as? InterleavedBufferAttribute
            val storage = interleaved?.data?.storage ?: attribute
            val divisor = meshPerAttribute(attribute) ?: 0
            attributes.update(storage, GL.ARRAY_BUFFER)
            val buffer = attributes.get(storage)!!
            val type = buffer.type
            val elementSize = buffer.bytesPerElement
            if (locationSize == 1) {
                require(attribute.itemSize in 1..4) { "Attribute '$name' must have one to four components." }
                val stride = (interleaved?.data?.stride ?: 0) * elementSize
                val offset = (interleaved?.offset ?: 0) * elementSize
                gl.enableVertexAttribArray(location)
                if (type != GL.FLOAT && type != GL.HALF_FLOAT && attribute.gpuType == GpuType.Int) {
                    gl.vertexAttribIPointer(location, attribute.itemSize, type, stride, offset)
                } else {
                    gl.vertexAttribPointer(location, attribute.itemSize, type, attribute.normalized, stride, offset)
                }
                gl.vertexAttribDivisor(location, divisor)
                used.add(location)
            } else {
                // A matrix attribute is read one column per location, as in Three.js.
                val columnSize = attribute.itemSize / locationSize
                val stride = (interleaved?.data?.stride ?: attribute.itemSize) * elementSize
                val baseOffset = (interleaved?.offset ?: 0) * elementSize
                for (column in 0 until locationSize) {
                    gl.enableVertexAttribArray(location + column)
                    gl.vertexAttribPointer(
                        location + column, columnSize, type, attribute.normalized, stride,
                        baseOffset + column * columnSize * elementSize,
                    )
                    gl.vertexAttribDivisor(location + column, divisor)
                    used.add(location + column)
                }
            }
        }
        for (location in enabledAttributes - used) {
            gl.disableVertexAttribArray(location)
            gl.vertexAttribDivisor(location, 0)
        }
        enabledAttributes.clear()
        enabledAttributes.addAll(used)
    }

    internal fun bindEnvironmentSource(texture: Texture) = textures.bind(texture, 0)

    /** Runs an offscreen convolution without changing the caller's framebuffer or viewport. */
    internal fun withEnvironmentPass(block: () -> Unit) {
        val framebuffer = gl.getParameterHandle(GL.DRAW_FRAMEBUFFER_BINDING)
        val bounds = gl.getParameterInts(GL.VIEWPORT, IntArray(4))
        val capabilities = intArrayOf(GL.SCISSOR_TEST, GL.CULL_FACE, GL.DEPTH_TEST, GL.BLEND, GL.SAMPLE_ALPHA_TO_COVERAGE)
        val enabled = capabilities.map { gl.getParameterInt(it) != 0 }
        // The pass may start between draws, after a material that masked color or used the stencil
        // buffer or polygon offset; the next draw applies its own material state again.
        state.colorBuffer.setMask(true)
        gl.disable(GL.STENCIL_TEST)
        gl.disable(GL.POLYGON_OFFSET_FILL)
        try {
            block()
        } finally {
            gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, framebuffer)
            gl.viewport(bounds[0], bounds[1], bounds[2], bounds[3])
            for ((index, capability) in capabilities.withIndex()) {
                if (enabled[index]) gl.enable(capability) else gl.disable(capability)
            }
        }
    }

    /** Releases the shader programs, buffers, and textures owned by this renderer. */
    override fun dispose() {
        for (location in enabledAttributes) gl.disableVertexAttribArray(location)
        enabledAttributes.clear()
        gl.useProgram(null)
        environments.dispose()
        textures.dispose()
        geometries.dispose()
        attributes.dispose()
        uniformsGroups.dispose()
        morphtargets.dispose()
        materialPrograms.keys.toList().forEach(::releaseMaterial)
        setRenderTarget(null)
        vsm.dispose()
        renderTargets.dispose()
    }
}

/**
 * Identifies a shader program by the [prefix] of version and defines that precedes the [vertex] and [fragment]
 * shaders, without building or hashing the full source on every draw. Built-in programs share their shader
 * templates, which are constant strings, so only the short prefix and the template lengths are hashed and equal
 * templates compare by reference first; Kotlin/JS computes string hashes anew on every call, which made hashing
 * whole sources the main cost of a draw call there. With [multiDraw], the vertex shader enables
 * `GL_ANGLE_multi_draw` for `gl_DrawID`.
 */
private class ProgramKey(val prefix: String, val vertex: String, val fragment: String, val multiDraw: Boolean = false) {
    private val hash = ((prefix.hashCode() * 31 + vertex.length) * 31 + fragment.length) * 2 + if (multiDraw) 1 else 0

    fun vertexSource(): String = if (multiDraw) {
        (prefix + vertex).replaceFirst("#version 300 es\n", "#version 300 es\n#extension GL_ANGLE_multi_draw : require\n")
    } else prefix + vertex

    fun fragmentSource(): String = prefix + fragment

    override fun hashCode() = hash

    override fun equals(other: Any?) = this === other || other is ProgramKey && hash == other.hash &&
        multiDraw == other.multiDraw && prefix == other.prefix && vertex == other.vertex && fragment == other.fragment
}
