package com.aitorgf.threekt.render.vulkan

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.cameras.ArrayCamera
import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.core.*
import com.aitorgf.threekt.materials.*
import com.aitorgf.threekt.math.*
import com.aitorgf.threekt.objects.*
import com.aitorgf.threekt.render.vulkan.VulkanContext.*
import com.aitorgf.threekt.render.vulkan.VulkanShaderLib.Draw
import com.aitorgf.threekt.render.vulkan.VulkanShaderLib.View
import com.aitorgf.threekt.renderers.Renderer
import com.aitorgf.threekt.scenes.Fog
import com.aitorgf.threekt.scenes.FogExp2
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureMapping
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Draws meshes, lines and points with Vulkan into the color image of a [VulkanContext], such as
 * `LwjglVulkanContext` on the JVM. Three.js has no Vulkan renderer: this class follows the API and drawing
 * order of `WebGLRenderer` so that applications can switch between them, and shares its scene traversal,
 * sorting and lighting model.
 *
 * [MeshBasicMaterial], [LineBasicMaterial] and [PointsMaterial] are unlit and support a color texture, vertex
 * colors and fog; [MeshLambertMaterial], [MeshPhongMaterial] and [MeshStandardMaterial] are lit by ambient,
 * hemisphere, directional, point and spot lights; [MeshNormalMaterial] shows normals. Standard materials use the
 * metallic-roughness model of the WebGL renderer, including the index of refraction and dielectric specular
 * intensity and color of [MeshPhysicalMaterial], but without its other layers or texture maps other than `map`.
 * Standard materials are also lit by their `envMap` or the [Scene.environment], prefiltered once per texture
 * version as the WebGL renderer does with `PMREMGenerator`; [MeshBasicMaterial], [MeshLambertMaterial] and
 * [MeshPhongMaterial] reflect or refract their `envMap`. Environments can be 2:1 panoramas, including
 * half-float and float HDR data textures, or [com.aitorgf.threekt.textures.CubeTexture]s. [InstancedMesh]es are drawn with one instanced
 * draw call, and multi-material meshes with one draw per group. Opaque objects are drawn before transparent
 * ones, which are blended back to front. [setRenderTarget] draws into a [VulkanRenderTarget] instead of the
 * color image of the context, with linear output as in the WebGL renderer. With [shadowMap] enabled, meshes
 * that cast shadows are drawn into a depth atlas for each directional, spot and point light that casts them,
 * and lit materials and [ShadowMaterial] on meshes that receive shadows sample it with the basic, PCF, PCSS or
 * VSM filters of the WebGL renderer. [MeshDepthMaterial] draws depth with basic packing. Other materials and
 * objects, morph targets,
 * skinning and tone mapping are not supported yet; the renderer logs an error once per
 * unsupported feature and skips what it cannot draw.
 *
 * Unlike the WebGL renderer, drawing does not reach the screen until the application calls
 * [VulkanContext.present] at the end of the frame, as it would swap the buffers of a GL context.
 */
class VulkanRenderer(context: VulkanContext) : Renderer {
    /** The context this renderer draws into. */
    val context: VulkanContext = context

    private val attributes = VulkanAttributes(context)
    private val renderTargets = VulkanRenderTargets(context)
    private val textures = VulkanTextures(context, renderTargets)
    private val environments = VulkanEnvironments(context, textures)
    private val vsm = VulkanVSM(context, textures, renderTargets)
    private val lights = VulkanLights()
    private val renderList = VulkanRenderList(::checkObjectSupport)
    private val pipelines = mutableMapOf<PipelineKey, Any>()
    private val derivedIndices = mutableMapOf<Pair<BufferGeometry, DerivedIndexKind>, DerivedIndex>()
    private val geometryListeners = mutableMapOf<BufferGeometry, (DispatchedEvent) -> Unit>()
    private val reported = mutableSetOf<String>()

    /** Controls shadow rendering for directional, spot and point lights, as `WebGLRenderer.shadowMap`. */
    val shadowMap = VulkanShadowMap()

    private val shadowMaterial = MeshDepthMaterial().apply { colorWrite = false }
    private val shadowMatrix = Matrix4()
    private val shadowViewWorld = Matrix4()

    /** Whether draws go to the shadow atlas, as depth only. */
    private var shadowPass = false

    /** Number of graphics pipelines created for the material variants drawn so far. */
    val pipelineCount: Int get() = pipelines.size

    /**
     * Whether [render] clears the color and depth buffers before drawing. Turn it off to draw several scenes
     * on top of each other, clearing manually with [clear] or [clearDepth]. A scene background color still
     * clears the color, as in Three.js.
     */
    var autoClear = true

    private val clearColor = Color(0.0, 0.0, 0.0)
    private var clearAlpha = 1.0
    private val outputColor = Color()

    private var pixelRatio = 1.0
    private var viewport: IntArray? = null
    private var scissorTest = false
    private var scissor: IntArray? = null

    /** Height from [setSize] in logical pixels, or null before the first call. */
    private var height: Int? = null

    private var renderTarget: VulkanRenderTarget? = null

    /** Render targets hold linear colors; only the frame is encoded as sRGB, as in the WebGL renderer. */
    private val linearOutput get() = renderTarget != null

    /**
     * Selects the render target that [render] and [clear] draw into, or the color image of the context when
     * [target] is null. While a target is selected, the viewport and scissor cover the whole target.
     */
    fun setRenderTarget(target: VulkanRenderTarget?) {
        renderTarget = target
        bindRenderTarget()
    }

    /** Returns the render target selected with [setRenderTarget], or null for the color image of the context. */
    fun getRenderTarget(): VulkanRenderTarget? = renderTarget

    /**
     * Reads a rectangle of the color attachment of [target], from its lower-left corner, into [buffer] as RGBA
     * floats, row by row from the bottom, as `readRenderTargetPixels` does in the WebGL renderer. Unlike the
     * WebGL renderer, which requires a float target, unsigned-byte components are converted to the range 0 to 1
     * and half floats are widened.
     */
    fun readRenderTargetPixels(target: VulkanRenderTarget, x: Int, y: Int, width: Int, height: Int, buffer: FloatArray) {
        require(width > 0 && height > 0 && x in 0..target.width - width && y in 0..target.height - height)
        require(width.toLong() * height * 4 <= buffer.size)
        context.readRenderTargetPixels(renderTargets.get(target), x, y, width, height, buffer)
    }

    /** Points the context at the selected target, whose images are recreated after a resize. */
    private fun bindRenderTarget() {
        context.setRenderTarget(renderTarget?.let(renderTargets::get))
    }

    private val projection = Matrix4()
    private val projScreenMatrix = Matrix4()
    private val frustum = Frustum()
    private val cameraPosition = Vector3()
    private val identityMatrix3 = Matrix3()
    private val environmentRotationMatrix = Matrix4()
    private val environmentRotation = Matrix3()
    private val viewData = FloatArray(View.SIZE)
    private val drawData = FloatArray(Draw.SIZE)
    private val clearValue = FloatArray(4)

    /**
     * Resizes the color image to [width] × [height] logical pixels times [pixelRatio], as `setSize` with
     * `setPixelRatio` does in Three.js.
     */
    fun setSize(width: Int, height: Int, pixelRatio: Double = 1.0) {
        require(width > 0 && height > 0 && pixelRatio.isFinite() && pixelRatio > 0.0)
        this.pixelRatio = pixelRatio
        this.height = height
        val pixelWidth = (width * pixelRatio).roundToInt().coerceAtLeast(1)
        val pixelHeight = (height * pixelRatio).roundToInt().coerceAtLeast(1)
        if (context.drawingBufferWidth != pixelWidth || context.drawingBufferHeight != pixelHeight) {
            context.resizeDrawingBuffer(pixelWidth, pixelHeight)
        }
    }

    /** Returns the ratio between pixels of the color image and logical pixels. */
    fun getPixelRatio(): Double = pixelRatio

    /** Sets the viewport in logical pixels from the lower-left corner, as in Three.js. */
    fun setViewport(x: Int, y: Int, width: Int, height: Int) {
        require(width >= 0 && height >= 0)
        viewport = intArrayOf(x, y, width, height)
    }

    /** Restores the viewport that covers the whole color image. */
    fun resetViewport() {
        viewport = null
    }

    /** Sets the scissor rectangle in logical pixels from the lower-left corner, as in Three.js. */
    fun setScissor(x: Int, y: Int, width: Int, height: Int) {
        require(width >= 0 && height >= 0)
        scissor = intArrayOf(x, y, width, height)
    }

    /** Limits drawing and clearing to the scissor rectangle when [enabled]. */
    fun setScissorTest(enabled: Boolean) {
        scissorTest = enabled
    }

    /**
     * Sets the color and [alpha] used to clear views of scenes without a [Scene.background]. [color] is in the
     * working color space. The default is opaque black, as in Three.js without the `alpha` option.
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
     * Clears the [color] and [depth] buffers to the clear color and a depth of one. As in WebGL, clearing
     * ignores the viewport and covers the whole color image, or the scissor rectangle when the scissor test is
     * enabled. The color image has no stencil buffer yet, so [stencil] is ignored.
     */
    @Suppress("UNUSED_PARAMETER")
    fun clear(color: Boolean = true, depth: Boolean = true, stencil: Boolean = true) {
        if (renderTarget != null) bindRenderTarget()
        clearRegion(if (color) encodeClearColor(clearColor, clearAlpha) else null, if (depth) 1.0 else null)
    }

    /** Clears only the depth buffer, so the next scene draws over the current image. */
    fun clearDepth() = clear(color = false, depth = true, stencil = false)

    /**
     * Updates [scene] and draws the objects that [camera] sees into the viewport. Call
     * [VulkanContext.present] once the frame is complete.
     */
    override fun render(scene: Scene, camera: Camera) {
        // Update the scene graph, and the camera when it is not part of it, as Three.js does.
        if (scene.matrixWorldAutoUpdate) scene.updateMatrixWorld()
        if (camera.parent == null && camera.matrixWorldAutoUpdate) camera.updateMatrixWorld()
        if (camera is ArrayCamera) report("ArrayCamera views", "Rendering with the array camera itself.")
        val target = renderTarget
        val bounds = viewport
        if (target != null) {
            bindRenderTarget()
            renderView(scene, camera, 0, 0, target.width, target.height)
        } else if (bounds == null) {
            renderView(scene, camera, 0, 0, context.drawingBufferWidth, context.drawingBufferHeight)
        } else {
            renderView(
                scene, camera, (bounds[0] * pixelRatio).roundToInt(), (bounds[1] * pixelRatio).roundToInt(),
                (bounds[2] * pixelRatio).roundToInt(), (bounds[3] * pixelRatio).roundToInt(),
            )
        }
    }

    /** Draws the view of [camera] into the viewport ([x], [y], [width], [height]), in pixels from the lower-left corner. */
    private fun renderView(scene: Scene, camera: Camera, x: Int, y: Int, width: Int, height: Int) {
        projScreenMatrix.multiplyMatrices(camera.projectionMatrix, camera.matrixWorldInverse)
        frustum.setFromProjectionMatrix(projScreenMatrix, camera.coordinateSystem, camera.reversedDepth)
        renderList.build(scene, camera, projScreenMatrix, frustum)
        if (shadowMap.enabled || shadowMap.views.isNotEmpty()) renderShadows(scene, camera)

        context.setViewport(x, imageRow(y, height), width, height)
        applyScissor()
        val background = scene.background
        val backgroundValue = if (background != null) encodeClearColor(background, 1.0) else encodeClearColor(clearColor, clearAlpha)
        if (autoClear) {
            clearRegion(backgroundValue, if (camera.reversedDepth) 0.0 else 1.0)
        } else if (background != null) {
            clearRegion(backgroundValue, null)
        }

        writeCameraUniforms(camera, intoTarget = renderTarget != null)
        lights.write(renderList.lights, camera.matrixWorldInverse, viewData, shadowMap::indexOf)
        // Shadow matrices take view-space positions of this camera to the clip space of each shadow camera.
        shadowViewWorld.copy(camera.matrixWorldInverse).invert()
        for ((index, view) in shadowMap.views.withIndex()) {
            val offset = View.SHADOW_VIEWS + index * View.SHADOW_VIEW_SIZE
            writeMatrix4(viewData, offset, shadowMatrix.multiplyMatrices(view.matrix, shadowViewWorld))
            writeVector(viewData, offset + 16, view.x.toDouble(), view.y.toDouble(), view.width.toDouble(), view.height.toDouble())
            val shadow = view.shadow
            writeVector(viewData, offset + 20, shadow.bias, shadow.normalBias, shadow.radius, shadow.intensity)
        }
        val fog = scene.fog
        if (fog != null) {
            // The fog is blended after the sRGB encoding, so its color is encoded too, as in the WebGL renderer.
            if (linearOutput) outputColor.copy(fog.color) else outputColor.copyLinearToSRGB(fog.color)
            writeVector(viewData, View.FOG_COLOR, outputColor.r, outputColor.g, outputColor.b, 0.0)
            when (fog) {
                is Fog -> writeVector(viewData, View.FOG_PARAMETERS, fog.near, fog.far, 0.0, 0.0)
                is FogExp2 -> writeVector(viewData, View.FOG_PARAMETERS, 0.0, 0.0, fog.density, 0.0)
            }
        }
        val viewUniforms = context.writeUniforms(viewData, View.SIZE)

        val overrideMaterial = scene.overrideMaterial
        for (item in renderList.opaque) {
            renderObject(item.obj, item.geometry, overrideMaterial ?: item.material, scene, camera, item.group, viewUniforms)
        }
        for (item in renderList.transparent) {
            renderObject(item.obj, item.geometry, overrideMaterial ?: item.material, scene, camera, item.group, viewUniforms)
        }
    }

    /**
     * Writes the projection, view matrix and position of [camera] into the view block. Vulkan clips depth to
     * [0, 1], so projections that target the [-1, 1] range of WebGL are remapped; the depth written is then the
     * window depth of the WebGL renderer.
     */
    private fun writeCameraUniforms(camera: Camera, intoTarget: Boolean) {
        projection.copy(camera.projectionMatrix)
        if (camera.coordinateSystem == CoordinateSystem.WebGL) {
            val elements = projection.elements
            for (column in 0 until 16 step 4) {
                elements[column + 2] = 0.5 * elements[column + 2] + 0.5 * elements[column + 3]
            }
        }
        cameraPosition.setFromMatrixPosition(camera.matrixWorld)
        writeMatrix4(viewData, View.PROJECTION_MATRIX, projection)
        writeMatrix4(viewData, View.VIEW_MATRIX, camera.matrixWorldInverse)
        viewData[View.CAMERA_POSITION] = cameraPosition.x.toFloat()
        viewData[View.CAMERA_POSITION + 1] = cameraPosition.y.toFloat()
        viewData[View.CAMERA_POSITION + 2] = cameraPosition.z.toFloat()
        viewData[View.CAMERA_POSITION + 3] = if (camera is OrthographicCamera) 1f else 0f
        viewData[View.RENDER_PARAMETERS] = if (intoTarget) 1f else -1f
    }

    /**
     * Draws the depth of shadow casters into the atlas of [shadowMap], as `WebGLShadowMap.render` does with the
     * WebGL renderer, and selects the target of the frame again. Only meshes cast shadows here. VSM also draws
     * the meshes that receive shadows, with their own side, and then filters the depth moments.
     */
    private fun renderShadows(scene: Scene, camera: Camera) {
        shadowPass = true
        try {
            shadowMap.render(scene, camera, renderList.lights, context.maxTextureSize, begin = { atlas ->
                context.setRenderTarget(renderTargets.get(atlas))
                context.clear(null, 1.0, 0, 0, atlas.width, atlas.height)
            }, finish = { atlas, views ->
                if (shadowMap.type == ShadowMapType.VSM) vsm.render(atlas, views)
            }) { view, shadowCamera, casters ->
                context.setViewport(view.x, view.y, view.width, view.height)
                context.setScissor(0, 0, shadowMap.target.width, shadowMap.target.height)
                writeCameraUniforms(shadowCamera, intoTarget = true)
                val viewUniforms = context.writeUniforms(viewData, View.SIZE)
                for (item in casters.opaque) renderShadowObject(item, scene, camera, shadowCamera, viewUniforms)
                for (item in casters.transparent) renderShadowObject(item, scene, camera, shadowCamera, viewUniforms)
            }
        } finally {
            shadowPass = false
            shadowMaterial.map = null
            bindRenderTarget()
        }
    }

    /**
     * Draws the depth of [item] into the shadow map of [camera] with a depth material that copies the sides,
     * alpha test and map of the object's material, between its [Object3D.onBeforeShadow] and
     * [Object3D.onAfterShadow] callbacks, as Three.js `WebGLShadowMap` does; [viewCamera] is the camera of the
     * frame.
     */
    private fun renderShadowObject(item: VulkanRenderList.RenderItem, scene: Scene, viewCamera: Camera, camera: Camera, viewUniforms: Any) {
        val obj = item.obj
        val variance = shadowMap.type == ShadowMapType.VSM
        if (!obj.castShadow && !(variance && obj.receiveShadow) || obj !is Mesh) return
        val source = item.material
        val surface = surfaceOf(source) ?: return
        shadowMaterial.side = source.shadowSide ?: if (variance) source.side else when (source.side) {
            Side.Front -> Side.Back
            Side.Back -> Side.Front
            Side.Double -> Side.Double
        }
        shadowMaterial.wireframe = source.wireframe
        shadowMaterial.alphaTest = source.alphaTest
        shadowMaterial.opacity = source.opacity
        shadowMaterial.map = if (source.alphaTest <= 0) null else surface.map(source)
        obj.modelViewMatrix.multiplyMatrices(camera.matrixWorldInverse, obj.matrixWorld)
        obj.normalMatrix.getNormalMatrix(obj.modelViewMatrix)
        obj.onBeforeShadow(this, obj, viewCamera, camera, item.geometry, shadowMaterial, item.group)
        renderBufferDirect(obj, item.geometry, shadowMaterial, scene, camera, item.group, viewUniforms)
        obj.onAfterShadow(this, obj, viewCamera, camera, item.geometry, shadowMaterial, item.group)
    }

    private fun renderObject(
        obj: Object3D, geometry: BufferGeometry, material: Material, scene: Scene, camera: Camera,
        group: BufferGeometry.Group?, viewUniforms: Any,
    ) {
        obj.onBeforeRender(this, scene, camera, geometry, material, group)
        obj.modelViewMatrix.multiplyMatrices(camera.matrixWorldInverse, obj.matrixWorld)
        obj.normalMatrix.getNormalMatrix(obj.modelViewMatrix)
        renderBufferDirect(obj, geometry, material, scene, camera, group, viewUniforms)
        obj.onAfterRender(this, scene, camera, geometry, material, group)
    }

    /** Draws one object, as `renderBufferDirect` does in Three.js. */
    private fun renderBufferDirect(
        obj: Object3D, geometry: BufferGeometry, material: Material, scene: Scene, camera: Camera,
        group: BufferGeometry.Group?, viewUniforms: Any,
    ) {
        val surface = surfaceOf(material) ?: run {
            report(material::class.simpleName ?: "Material", "Objects that use it are not drawn.")
            return
        }
        if (!material.colorWrite && !material.depthWrite) return
        val position = geometry.getAttribute("position") ?: return
        trackGeometry(geometry)
        checkGeometrySupport(obj, geometry, material)

        val wireframe = obj is Mesh && material.wireframe
        val topology = when (obj) {
            is Points -> Topology.PointList
            is LineSegments -> Topology.LineList
            is Line -> Topology.LineStrip
            else -> if (wireframe) Topology.LineList else Topology.TriangleList
        }
        if ((surface.points) != (topology == Topology.PointList)) {
            report("${material::class.simpleName} on ${obj::class.simpleName}", "Objects that combine them are not drawn.")
            return
        }

        // Clamp the draw range to the available indices or vertices, as Three.js does.
        val index = geometry.index
        val drawRange = geometry.drawRange
        var drawStart = drawRange.start.toLong()
        var drawEnd = drawStart + drawRange.count.toLong()
        if (group != null) {
            drawStart = maxOf(drawStart, group.start.toLong())
            drawEnd = minOf(drawEnd, group.start.toLong() + group.count)
        }
        drawStart = maxOf(drawStart, 0)
        drawEnd = minOf(drawEnd, (index ?: position).count.toLong())
        if (drawEnd - drawStart <= 0) return
        var first = drawStart.toInt()
        var count = (drawEnd - drawStart).toInt()

        var indexBuffer: Any? = index?.let(attributes::indexBuffer)
        if (wireframe) {
            indexBuffer = derivedIndex(geometry, DerivedIndexKind.Wireframe, first, count)
            first = 0
            count = count / 3 * 6
        } else if (obj is LineLoop) {
            indexBuffer = derivedIndex(geometry, DerivedIndexKind.LineLoop, first, count)
            first = 0
            count += 1
        }
        if (count == 0) return

        val instanceCount = if (obj is InstancedMesh) obj.count else 1
        if (instanceCount <= 0) return

        // Vertex buffers and the defines of the shader variant.
        val defines = mutableListOf<String>()
        val layouts = mutableListOf<VertexBufferLayout>()
        val buffers = mutableListOf<Any>()
        fun bind(attribute: BufferAttribute, location: Int, perInstance: Boolean = false) {
            val columns = if (attribute.itemSize == 16) 4 else 1
            val components = if (columns == 4) 4 else attribute.itemSize.coerceIn(1, 4)
            layouts += VertexBufferLayout(
                attribute.itemSize * 4, perInstance,
                List(columns) { VertexAttribute(location + it, components, it * components * 4) },
            )
            buffers += attributes.vertexBuffer(attribute)
        }
        bind(position, VulkanShaderLib.LOCATION_POSITION)
        // Environments: prefiltered image-based light for standard materials, reflections for the others.
        val legacyEnvironment = legacyEnvironment(material)
        val standardEnvironment = if (material is MeshStandardMaterial) material.envMap ?: scene.environment else null
        val environment = (standardEnvironment ?: legacyEnvironment?.texture)?.let(environments::get)
        val normal = geometry.getAttribute("normal")
        if ((surface.normals || legacyEnvironment != null) && normal != null && !surface.flatShading(material)) {
            bind(normal, VulkanShaderLib.LOCATION_NORMAL)
            defines += "USE_NORMAL"
        }
        var map = surface.map(material)
        if (map is VulkanRenderTargetTexture && map.target === renderTarget) {
            report("Sampling the render target being drawn", "The map is ignored.")
            map = null
        }
        val uv = geometry.getAttribute("uv")
        if (map != null) {
            if (surface.points) {
                defines += "USE_MAP"
            } else if (uv != null && uv.itemSize == 2) {
                bind(uv, VulkanShaderLib.LOCATION_UV)
                defines += "USE_MAP"
                defines += "USE_UV"
            } else {
                report("Maps without two-component UV coordinates", "The map is ignored.")
            }
        }
        val color = geometry.getAttribute("color")
        if (material.vertexColors && color != null && surface.vertexColors) {
            bind(color, VulkanShaderLib.LOCATION_COLOR)
            defines += "USE_COLOR"
        }
        if (obj is InstancedMesh) {
            bind(obj.instanceMatrix, VulkanShaderLib.LOCATION_INSTANCE_MATRIX, perInstance = true)
            defines += "USE_INSTANCING"
            obj.instanceColor?.let {
                bind(it, VulkanShaderLib.LOCATION_INSTANCE_COLOR, perInstance = true)
                defines += "USE_INSTANCING_COLOR"
            }
        }
        if (surface.points) defines += "USE_POINTS"
        if ((material as? PointsMaterial)?.sizeAttenuation == true) defines += "USE_SIZEATTENUATION"
        when (material) {
            is MeshNormalMaterial -> defines += "MATERIAL_NORMAL"
            is MeshDepthMaterial -> {
                defines += "DEPTH_ONLY"
                if (material.depthPacking != DepthPacking.Basic) report("MeshDepthMaterial.depthPacking ${material.depthPacking}", "Using basic packing.")
                if (material.alphaMap != null || material.displacementMap != null) {
                    report("MeshDepthMaterial alphaMap and displacementMap", "The maps are ignored.")
                }
            }
            is ShadowMaterial -> defines += "SHADOW_MATERIAL"
            is MeshPhongMaterial -> defines += listOf("USE_LIGHTS", "USE_SPECULAR")
            is MeshStandardMaterial -> {
                defines += listOf("USE_LIGHTS", "STANDARD")
                if (environment != null) defines += "ENVMAP_TYPE_PMREM"
                checkStandardSupport(material)
            }
            is MeshLambertMaterial -> defines += "USE_LIGHTS"
        }
        if (legacyEnvironment != null && environment != null) {
            defines += "USE_LEGACY_ENVMAP"
            defines += "ENVMAP_COMBINE ${legacyEnvironment.combine.ordinal}"
            val mapping = legacyEnvironment.texture.mapping
            if (mapping == TextureMapping.CubeRefraction || mapping == TextureMapping.EquirectangularRefraction) {
                defines += "ENVMAP_REFRACTION"
            }
        }
        if (surface.flatShading(material)) defines += "FLAT_SHADED"
        when (material.side) {
            Side.Double -> defines += "DOUBLE_SIDED"
            Side.Back -> defines += "FLIP_SIDED"
            Side.Front -> Unit
        }
        // Shadows received from the atlas, drawn earlier in this view.
        val receivesShadows = !shadowPass && obj.receiveShadow && shadowMap.views.isNotEmpty() &&
            (material is MeshLambertMaterial || material is MeshPhongMaterial || material is MeshStandardMaterial || material is ShadowMaterial)
        if (receivesShadows) {
            defines += "USE_SHADOWMAP"
            when (shadowMap.renderedType) {
                ShadowMapType.PCF -> defines += "SHADOWMAP_TYPE_PCF"
                ShadowMapType.VSM -> defines += "SHADOWMAP_TYPE_VSM"
                ShadowMapType.PCSS -> defines += "SHADOWMAP_TYPE_PCSS"
                ShadowMapType.Basic -> Unit
            }
        }
        val fog = scene.fog.takeUnless { shadowPass }
        if (fog != null && surface.fog(material)) {
            defines += "USE_FOG"
            if (fog is FogExp2) defines += "FOG_EXP2"
        }
        if (material.alphaTest > 0.0) defines += "USE_ALPHATEST"
        if (!material.transparent && material.blending == Blending.Normal && !material.alphaToCoverage) defines += "OPAQUE"
        if (material.premultipliedAlpha) defines += "PREMULTIPLIED_ALPHA"
        if (linearOutput) defines += "LINEAR_OUTPUT"
        if (material.alphaToCoverage) report("alphaToCoverage", "Materials blend without it.")

        val output = (if (shadowPass) shadowMap.target else renderTarget)
            ?.let { VulkanContext.Output.of(VulkanRenderTargets.formatOf(it)) } ?: VulkanContext.Output.Frame
        val key = PipelineKey(defines, topology, layouts, blendOf(material), material.colorWrite, output)
        val pipeline = pipelines.getOrPut(key) {
            context.createPipeline(
                VulkanContext.PipelineDescriptor(
                    VulkanShaderLib.assemble(VulkanShaderLib.vertex, defines),
                    VulkanShaderLib.assemble(VulkanShaderLib.fragment, defines),
                    topology, layouts, key.blend, key.colorWrite, output,
                ),
            )
        }

        writeDrawUniforms(obj, material, surface, map)
        writeEnvironmentUniforms(material, scene, legacyEnvironment, environment)
        val drawUniforms = context.writeUniforms(drawData, Draw.SIZE)
        val mapBinding = textures.binding(if ("USE_MAP" in defines) map else null)
        val environmentBinding = VulkanContext.TextureBinding(
            environment?.texture ?: textures.blackCube, context.getSampler(VulkanPMREMGenerator.CUBE_SAMPLER),
        )
        val dfgBinding = textures.binding(if (environment != null && material is MeshStandardMaterial) VulkanDFGLUT.texture else null)
        context.draw(
            VulkanContext.DrawCall(
                pipeline = pipeline,
                vertexBuffers = buffers,
                indexBuffer = indexBuffer,
                first = first,
                count = count,
                instanceCount = instanceCount,
                viewUniforms = viewUniforms,
                drawUniforms = drawUniforms,
                textures = listOf(
                    mapBinding, environmentBinding, dfgBinding,
                    textures.binding(
                        when {
                            !receivesShadows -> null
                            shadowMap.renderedType == ShadowMapType.VSM -> shadowMap.target.texture
                            else -> shadowMap.target.depthTexture
                        },
                    ),
                ),
                cullMode = when (material.side) {
                    Side.Front -> CullMode.Back
                    Side.Back -> CullMode.Front
                    Side.Double -> CullMode.None
                },
                frontFaceClockwise = obj.matrixWorld.determinantAffine() < 0.0,
                // A target without a depth buffer passes every fragment, as a framebuffer without one does in WebGL.
                depthTest = material.depthTest && (shadowPass || renderTarget?.depthBuffer != false),
                depthWrite = material.depthWrite && (shadowPass || renderTarget?.depthBuffer != false),
                depthCompare = if (camera.reversedDepth) DepthCompare.GreaterOrEqual else DepthCompare.LessOrEqual,
            ),
        )
    }

    private fun writeDrawUniforms(obj: Object3D, material: Material, surface: Surface, map: Texture?) {
        val data = drawData
        writeMatrix4(data, Draw.MODEL_MATRIX, obj.matrixWorld)
        writeMatrix4(data, Draw.MODEL_VIEW_MATRIX, obj.modelViewMatrix)
        writeMatrix3(data, Draw.NORMAL_MATRIX, obj.normalMatrix)
        if (map != null) {
            if (map.matrixAutoUpdate) map.updateMatrix()
            writeMatrix3(data, Draw.MAP_TRANSFORM, map.matrix)
        } else {
            writeMatrix3(data, Draw.MAP_TRANSFORM, identityMatrix3)
        }
        val color = surface.color(material)
        writeVector(data, Draw.DIFFUSE, color?.r ?: 1.0, color?.g ?: 1.0, color?.b ?: 1.0, material.opacity)
        when (material) {
            is MeshLambertMaterial -> material.emissive.let { e ->
                val intensity = material.emissiveIntensity
                writeVector(data, Draw.EMISSIVE, e.r * intensity, e.g * intensity, e.b * intensity, 0.0)
            }
            is MeshPhongMaterial -> {
                val e = material.emissive
                val intensity = material.emissiveIntensity
                writeVector(data, Draw.EMISSIVE, e.r * intensity, e.g * intensity, e.b * intensity, 0.0)
                val s = material.specular
                writeVector(data, Draw.SPECULAR, s.r, s.g, s.b, max(material.shininess, 1e-4))
            }
            is MeshStandardMaterial -> {
                val e = material.emissive
                val intensity = material.emissiveIntensity
                writeVector(data, Draw.EMISSIVE, e.r * intensity, e.g * intensity, e.b * intensity, 0.0)
                // Dielectric Fresnel reflectance from the index of refraction, as the WebGL renderer computes it.
                val physical = material as? MeshPhysicalMaterial
                val ior = physical?.ior ?: 1.5
                val reflectance = (ior - 1) / (ior + 1)
                writeVector(
                    data, Draw.PHYSICAL, material.roughness, material.metalness, reflectance * reflectance,
                    physical?.specularIntensity ?: 1.0,
                )
                val tint = physical?.specularColor
                writeVector(data, Draw.DIELECTRIC_TINT, tint?.r ?: 1.0, tint?.g ?: 1.0, tint?.b ?: 1.0, 0.0)
            }
            else -> writeVector(data, Draw.EMISSIVE, 0.0, 0.0, 0.0, 0.0)
        }
        if (material is PointsMaterial) {
            val cssHeight = height?.toDouble() ?: (context.drawingBufferHeight / pixelRatio)
            writeVector(data, Draw.PARAMETERS, material.alphaTest, material.size * pixelRatio, cssHeight * 0.5, 0.0)
        } else {
            writeVector(data, Draw.PARAMETERS, material.alphaTest, 1.0, 1.0, 0.0)
        }
    }

    /**
     * Writes the rotation, intensity and roughest level of [environment], with the reflectivity and refraction
     * ratio of a [legacy] environment. Standard materials without their own `envMap` use the rotation and
     * intensity of the [Scene.environment], as in the WebGL renderer.
     */
    private fun writeEnvironmentUniforms(material: Material, scene: Scene, legacy: LegacyEnvironment?, environment: VulkanCubeTarget?) {
        if (environment == null) {
            writeMatrix3(drawData, Draw.ENV_MAP_ROTATION, identityMatrix3)
            writeVector(drawData, Draw.ENVIRONMENT, 0.0, 0.0, 0.0, 0.0)
            return
        }
        val standard = material as? MeshStandardMaterial
        val rotation = when {
            standard == null -> legacy!!.rotation
            standard.envMap == null -> scene.environmentRotation
            else -> standard.envMapRotation
        }
        val intensity = when {
            standard == null -> legacy!!.intensity
            standard.envMap == null -> scene.environmentIntensity
            else -> standard.envMapIntensity
        }
        environmentRotation.setFromMatrix4(environmentRotationMatrix.makeRotationFromEuler(rotation)).invert()
        writeMatrix3(drawData, Draw.ENV_MAP_ROTATION, environmentRotation)
        writeVector(
            drawData, Draw.ENVIRONMENT, intensity, environment.maxLod.toDouble(), legacy?.reflectivity ?: 0.0,
            legacy?.refractionRatio ?: 0.0,
        )
    }

    /** The environment of a basic, Lambert or Phong material, which it reflects or refracts. */
    private class LegacyEnvironment(
        val texture: Texture,
        val rotation: Euler,
        val intensity: Double,
        val combine: CombineOperation,
        val reflectivity: Double,
        val refractionRatio: Double,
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

    /** Blending of [material], as `WebGLState.setBlending` does for the built-in modes. */
    private fun blendOf(material: Material): Blend? {
        val blending = if (material.blending == Blending.Normal && !material.transparent) Blending.None else material.blending
        val add = BlendEquation.Add
        return when (blending) {
            Blending.None -> null
            Blending.Custom -> Blend(
                material.blendEquation, material.blendSrc, material.blendDst,
                material.blendEquation, material.blendSrc, material.blendDst,
            )
            else -> if (material.premultipliedAlpha) when (blending) {
                Blending.Normal -> Blend(add, BlendFactor.One, BlendFactor.OneMinusSrcAlpha, add, BlendFactor.One, BlendFactor.OneMinusSrcAlpha)
                Blending.Additive -> Blend(add, BlendFactor.One, BlendFactor.One, add, BlendFactor.One, BlendFactor.One)
                Blending.Subtractive -> Blend(add, BlendFactor.Zero, BlendFactor.OneMinusSrcColor, add, BlendFactor.Zero, BlendFactor.One)
                else -> Blend(add, BlendFactor.DstColor, BlendFactor.OneMinusSrcAlpha, add, BlendFactor.Zero, BlendFactor.One)
            } else when (blending) {
                Blending.Normal -> Blend(add, BlendFactor.SrcAlpha, BlendFactor.OneMinusSrcAlpha, add, BlendFactor.One, BlendFactor.OneMinusSrcAlpha)
                Blending.Additive -> Blend(add, BlendFactor.SrcAlpha, BlendFactor.One, add, BlendFactor.One, BlendFactor.One)
                else -> throw IllegalArgumentException("$blending blending requires material.premultipliedAlpha = true.")
            }
        }
    }

    /**
     * Returns an index buffer that draws [count] vertices or indices from [start] as the lines of a
     * [DerivedIndexKind]: the edges of each triangle for wireframes, as `WebGLGeometries.getWireframeAttribute`
     * does, or the vertices followed by the first one for line loops, which Vulkan cannot draw directly.
     * Buffers are cached until the geometry's index or position changes.
     */
    private fun derivedIndex(geometry: BufferGeometry, kind: DerivedIndexKind, start: Int, count: Int): Any {
        val index = geometry.index
        val source = index ?: geometry.getAttribute("position")!!
        val key = geometry to kind
        val cached = derivedIndices[key]
        if (cached != null && cached.source === source && cached.version == source.version &&
            cached.start == start && cached.count == count
        ) {
            return cached.buffer
        }
        cached?.let { context.destroyBuffer(it.buffer) }
        fun vertex(i: Int) = index?.getX(i)?.toInt() ?: i
        val indices = when (kind) {
            DerivedIndexKind.Wireframe -> {
                val triangles = count / 3
                IntArray(triangles * 6).also { result ->
                    for (t in 0 until triangles) {
                        val a = vertex(start + t * 3)
                        val b = vertex(start + t * 3 + 1)
                        val c = vertex(start + t * 3 + 2)
                        val o = t * 6
                        result[o] = a; result[o + 1] = b
                        result[o + 2] = b; result[o + 3] = c
                        result[o + 4] = c; result[o + 5] = a
                    }
                }
            }
            DerivedIndexKind.LineLoop -> IntArray(count + 1) { vertex(start + if (it == count) 0 else it) }
        }
        val buffer = context.createIndexBuffer(indices)
        derivedIndices[key] = DerivedIndex(buffer, source, source.version, start, count)
        return buffer
    }

    /** Releases the buffers of [geometry] when it is disposed, as `WebGLGeometries` does. */
    private fun trackGeometry(geometry: BufferGeometry) {
        if (geometry in geometryListeners) return
        val listener: (DispatchedEvent) -> Unit = { releaseGeometry(geometry) }
        geometry.addEventListener("dispose", listener)
        geometryListeners[geometry] = listener
    }

    private fun releaseGeometry(geometry: BufferGeometry) {
        geometryListeners.remove(geometry)?.let { geometry.removeEventListener("dispose", it) }
        geometry.index?.let(attributes::remove)
        for (name in geometry.attributeNames) geometry.getAttribute(name)?.let(attributes::remove)
        for (kind in DerivedIndexKind.entries) derivedIndices.remove(geometry to kind)?.let { context.destroyBuffer(it.buffer) }
    }

    private fun checkGeometrySupport(obj: Object3D, geometry: BufferGeometry, material: Material) {
        if (obj is SkinnedMesh) report("SkinnedMesh skinning", "Drawing the bind pose.")
        if (geometry.morphAttributes.isNotEmpty()) report("Morph targets", "Drawing the base geometry.")
        if (geometry is InstancedBufferGeometry) report("InstancedBufferGeometry", "Drawing one instance.")
        if (material is LineDashedMaterial) report("LineDashedMaterial dashes", "Drawing solid lines.")
    }

    /** Reports the parts of a standard or physical [material] that the Vulkan shaders do not implement yet. */
    private fun checkStandardSupport(material: MeshStandardMaterial) {
        val maps = listOf(
            "roughnessMap" to material.roughnessMap, "metalnessMap" to material.metalnessMap,
            "normalMap" to material.normalMap, "bumpMap" to material.bumpMap, "emissiveMap" to material.emissiveMap,
            "alphaMap" to material.alphaMap, "aoMap" to material.aoMap, "lightMap" to material.lightMap,
            "displacementMap" to material.displacementMap,
        )
        for ((name, map) in maps) if (map != null) report("MeshStandardMaterial.$name", "The map is ignored.")
        if (material !is MeshPhysicalMaterial) return
        val features = listOf(
            "clearcoat" to (material.clearcoat > 0.0), "transmission" to (material.transmission > 0.0),
            "sheen" to (material.sheen > 0.0), "iridescence" to (material.iridescence > 0.0),
            "anisotropy" to (material.anisotropy > 0.0), "dispersion" to (material.dispersion > 0.0),
            "diffuseRoughness" to (material.diffuseRoughness > 0.0), "retroreflectivity" to (material.retroreflectivity > 0.0),
            "specularIntensityMap" to (material.specularIntensityMap != null), "specularColorMap" to (material.specularColorMap != null),
        )
        for ((name, used) in features) if (used) report("MeshPhysicalMaterial.$name", "The material is shaded without it.")
    }

    private fun checkObjectSupport(obj: Object3D) {
        when (obj) {
            is Sprite -> report("Sprite", "Sprites are not drawn.")
            is BatchedMesh -> report("BatchedMesh", "Batched meshes are not drawn.")
        }
    }

    private fun report(feature: String, consequence: String) {
        if (reported.add(feature)) {
            Logger.e(tag = TAG) { "VulkanRenderer: $feature is not supported yet. $consequence" }
        }
    }

    /** Returns the first image row of a rectangle at [y] from the bottom, as the context counts rows. */
    private fun imageRow(y: Int, height: Int): Int = if (renderTarget != null) y else context.drawingBufferHeight - y - height

    private fun applyScissor() {
        val target = renderTarget
        val bounds = scissor
        if (target != null) {
            context.setScissor(0, 0, target.width, target.height)
        } else if (scissorTest && bounds != null) {
            val x = (bounds[0] * pixelRatio).roundToInt()
            val y = (bounds[1] * pixelRatio).roundToInt()
            val width = (bounds[2] * pixelRatio).roundToInt()
            val height = (bounds[3] * pixelRatio).roundToInt()
            context.setScissor(x, context.drawingBufferHeight - y - height, width, height)
        } else {
            context.setScissor(0, 0, context.drawingBufferWidth, context.drawingBufferHeight)
        }
    }

    private fun clearRegion(color: FloatArray?, depth: Double?) {
        if (color == null && depth == null) return
        val target = renderTarget
        val bounds = scissor
        if (target != null) {
            context.clear(color, depth, 0, 0, target.width, target.height)
        } else if (scissorTest && bounds != null) {
            val x = (bounds[0] * pixelRatio).roundToInt()
            val y = (bounds[1] * pixelRatio).roundToInt()
            val width = (bounds[2] * pixelRatio).roundToInt()
            val height = (bounds[3] * pixelRatio).roundToInt()
            context.clear(color, depth, x, context.drawingBufferHeight - y - height, width, height)
        } else {
            context.clear(color, depth, 0, 0, context.drawingBufferWidth, context.drawingBufferHeight)
        }
    }

    /** Colors are stored in linear working space, while the color image of the context holds sRGB values. */
    private fun encodeClearColor(color: Color, alpha: Double): FloatArray {
        if (linearOutput) outputColor.copy(color) else outputColor.copyLinearToSRGB(color)
        clearValue[0] = outputColor.r.toFloat()
        clearValue[1] = outputColor.g.toFloat()
        clearValue[2] = outputColor.b.toFloat()
        clearValue[3] = alpha.toFloat()
        return clearValue
    }

    /** Releases every pipeline, buffer and texture created by the renderer. The context stays usable. */
    override fun dispose() {
        for (pipeline in pipelines.values) context.destroyPipeline(pipeline)
        pipelines.clear()
        for (geometry in geometryListeners.keys.toList()) releaseGeometry(geometry)
        for (derived in derivedIndices.values) context.destroyBuffer(derived.buffer)
        derivedIndices.clear()
        attributes.dispose()
        environments.dispose()
        shadowMap.dispose()
        vsm.dispose()
        textures.dispose()
        renderTargets.dispose()
    }

    private data class PipelineKey(
        val defines: List<String>,
        val topology: Topology,
        val layouts: List<VertexBufferLayout>,
        val blend: Blend?,
        val colorWrite: Boolean,
        val output: VulkanContext.Output,
    )

    private enum class DerivedIndexKind { Wireframe, LineLoop }

    private class DerivedIndex(val buffer: Any, val source: BufferAttribute, val version: Int, val start: Int, val count: Int)

    /** What the built-in shaders read from a supported material. */
    private class Surface(
        val points: Boolean = false,
        val normals: Boolean = false,
        val vertexColors: Boolean = true,
    ) {
        fun color(material: Material): Color? = when (material) {
            is MeshBasicMaterial -> material.color
            is LineBasicMaterial -> material.color
            is PointsMaterial -> material.color
            is MeshLambertMaterial -> material.color
            is MeshPhongMaterial -> material.color
            is MeshStandardMaterial -> material.color
            is ShadowMaterial -> material.color
            else -> null
        }

        fun map(material: Material): Texture? = when (material) {
            is MeshBasicMaterial -> material.map
            is LineBasicMaterial -> material.map
            is PointsMaterial -> material.map
            is MeshLambertMaterial -> material.map
            is MeshPhongMaterial -> material.map
            is MeshStandardMaterial -> material.map
            is MeshDepthMaterial -> material.map
            else -> null
        }

        fun fog(material: Material): Boolean = when (material) {
            is MeshBasicMaterial -> material.fog
            is LineBasicMaterial -> material.fog
            is PointsMaterial -> material.fog
            is MeshLambertMaterial -> material.fog
            is MeshPhongMaterial -> material.fog
            is MeshStandardMaterial -> material.fog
            is ShadowMaterial -> material.fog
            else -> false
        }

        fun flatShading(material: Material): Boolean = when (material) {
            is MeshLambertMaterial -> material.flatShading
            is MeshPhongMaterial -> material.flatShading
            is MeshNormalMaterial -> material.flatShading
            is MeshStandardMaterial -> material.flatShading
            else -> false
        }
    }

    private fun surfaceOf(material: Material): Surface? = when (material) {
        is MeshBasicMaterial, is LineBasicMaterial -> UNLIT
        is PointsMaterial -> POINTS
        is MeshLambertMaterial, is MeshPhongMaterial, is MeshStandardMaterial -> LIT
        is MeshNormalMaterial -> NORMAL
        is MeshDepthMaterial -> DEPTH
        is ShadowMaterial -> SHADOW
        else -> null
    }

    private companion object {
        const val TAG = "engine:render:vulkan/render/vulkan/VulkanRenderer"
        val UNLIT = Surface()
        val POINTS = Surface(points = true)
        val LIT = Surface(normals = true)
        val NORMAL = Surface(normals = true, vertexColors = false)
        val DEPTH = Surface(vertexColors = false)
        val SHADOW = Surface(normals = true, vertexColors = false)

        fun writeMatrix4(data: FloatArray, offset: Int, matrix: Matrix4) {
            val elements = matrix.elements
            for (i in 0 until 16) data[offset + i] = elements[i].toFloat()
        }

        /** Writes a 3×3 matrix into the first three columns of a std140 `mat4`. */
        fun writeMatrix3(data: FloatArray, offset: Int, matrix: Matrix3) {
            val elements = matrix.elements
            for (column in 0 until 3) {
                for (row in 0 until 3) data[offset + column * 4 + row] = elements[column * 3 + row].toFloat()
                data[offset + column * 4 + 3] = 0f
            }
            for (row in 0 until 4) data[offset + 12 + row] = if (row == 3) 1f else 0f
        }

        fun writeVector(data: FloatArray, offset: Int, x: Double, y: Double, z: Double, w: Double) {
            data[offset] = x.toFloat()
            data[offset + 1] = y.toFloat()
            data[offset + 2] = z.toFloat()
            data[offset + 3] = w.toFloat()
        }
    }
}
