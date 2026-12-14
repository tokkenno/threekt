@file:OptIn(RendererApi::class)

package com.aitorgf.threekt.render.vulkan

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.cameras.CubeCamera
import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.lights.*
import com.aitorgf.threekt.math.Frustum
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.math.Vector4
import com.aitorgf.threekt.renderers.RendererApi
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureDataType

/**
 * Shadow-map settings of [VulkanRenderer], as `WebGLShadowMap` in the WebGL renderer, which it follows: the
 * depth views of every shadow-casting directional, spot and point light (six views for point lights) are
 * packed into the rows of one depth atlas, so that all lights share one sampler. At most
 * [VulkanShaderLib.MAX_SHADOW_VIEWS] views fit in the view uniform block; lights beyond them cast no shadow.
 * [ShadowMapType.VSM] stores the mean and standard deviation of the depth in a half-float color atlas, and
 * point lights cast no shadow with it, as in the WebGL renderer.
 */
class VulkanShadowMap internal constructor() {
    /** Whether lights and meshes can cast shadows. Disabled by default, as in Three.js. */
    var enabled = false

    /** Rebuilds the atlas each render when enabled. */
    var autoUpdate = true

    /** Requests one rebuild when [autoUpdate] is disabled. */
    var needsUpdate = false

    /** Shadow sampling. */
    var type = ShadowMapType.PCF
        set(value) {
            if (field == value) return
            field = value
            needsUpdate = true
        }

    internal class View(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val shadow: LightShadow,
        val matrix: Matrix4 = Matrix4(),
    )

    /** The filter of the views last rendered. */
    internal var renderedType = ShadowMapType.PCF
        private set
    internal val views = mutableListOf<View>()
    internal var target = VulkanRenderTarget(sampleDepth = true)
        private set
    private val firstViews = mutableMapOf<Light, Int>()
    private val renderList = VulkanRenderList {}
    private val frustum = Frustum()
    private val position = Vector3()
    private val targetPosition = Vector3()
    private val cubeCamera = CubeCamera()
    private val reported = mutableSetOf<String>()

    /** Returns the first atlas view of [light], or -1 when it casts no shadow. */
    internal fun indexOf(light: Light): Int = firstViews[light] ?: -1

    /**
     * Returns the renderer-owned depth texture for the light's first rendered shadow view, or for VSM the
     * texture that holds the depth moments. Writes the
     * normalized atlas bounds as x, y, width and height into [bounds]. Returns null before a view is rendered
     * or when the light has no view. Retrieve it again after rendering.
     */
    fun getDepthView(light: Light, bounds: Vector4): Texture? {
        val view = views.getOrNull(indexOf(light)) ?: return null
        bounds.set(
            view.x.toDouble() / target.width, view.y.toDouble() / target.height,
            view.width.toDouble() / target.width, view.height.toDouble() / target.height,
        )
        return if (renderedType == ShadowMapType.VSM) target.texture else target.depthTexture
    }

    /**
     * Lays out the views of [lights] in the atlas and draws them: [begin] selects and clears the atlas, and
     * [draw] draws the casters of each view, seen by its shadow camera, into its rectangle, and [finish] runs
     * after the last view.
     */
    internal fun render(
        scene: Scene, camera: Camera, lights: List<Light>, maxSize: Int,
        begin: (VulkanRenderTarget) -> Unit,
        finish: (VulkanRenderTarget, List<View>) -> Unit,
        draw: (View, Camera, VulkanRenderList) -> Unit,
    ) {
        if (enabled && !autoUpdate && !needsUpdate) return
        views.clear()
        firstViews.clear()
        if (!enabled) return
        var x = 0
        var y = 0
        var rowHeight = 0
        var usedWidth = 0
        val variance = type == ShadowMapType.VSM
        for (light in lights) {
            if (!light.castShadow || (variance && light is PointLight)) continue
            val shadow = when (light) {
                is DirectionalLight -> light.shadow
                is SpotLight -> light.shadow
                is PointLight -> light.shadow
                else -> continue
            }
            val count = if (light is PointLight) 6 else 1
            if (views.size + count > VulkanShaderLib.MAX_SHADOW_VIEWS) {
                if (reported.add("views")) {
                    Logger.w(tag = TAG) {
                        "VulkanShadowMap: Only ${VulkanShaderLib.MAX_SHADOW_VIEWS} shadow views are supported; further lights cast no shadow."
                    }
                }
                continue
            }
            val width = shadow.mapSize.x.toInt().coerceIn(1, maxSize)
            val height = shadow.mapSize.y.toInt().coerceIn(1, maxSize)
            firstViews[light] = views.size
            repeat(count) {
                if (x + width > maxSize) {
                    x = 0
                    y += rowHeight
                    rowHeight = 0
                }
                require(y + height <= maxSize) { "The requested shadow maps exceed the maximum atlas size." }
                views.add(View(x, y, width, height, shadow))
                x += width
                rowHeight = maxOf(rowHeight, height)
                usedWidth = maxOf(usedWidth, x)
            }
        }
        if (views.isEmpty()) {
            needsUpdate = false
            return
        }
        val format = if (variance) TextureDataType.HalfFloat else TextureDataType.UnsignedByte
        if (target.type != format) {
            target.dispose()
            target = VulkanRenderTarget(type = format, sampleDepth = true)
        }
        target.setSize(usedWidth, y + rowHeight)
        begin(target)
        for ((light, index) in firstViews) {
            position.setFromMatrixPosition(light.matrixWorld)
            val view = views[index]
            when (light) {
                is DirectionalLight -> renderSingleView(scene, camera, light.target, view, draw)
                is SpotLight -> {
                    light.shadow.updateMatrices(light, view.width.toDouble(), view.height.toDouble())
                    renderView(scene, camera, light.shadow.camera, view, draw)
                }
                is PointLight -> {
                    val configuration = light.shadow.camera as PerspectiveCamera
                    val far = if (light.distance > 0) light.distance else configuration.far
                    cubeCamera.near = configuration.near
                    cubeCamera.far = far
                    cubeCamera.position.copy(position)
                    cubeCamera.update { face, faceCamera ->
                        renderView(scene, camera, faceCamera, views[index + face.ordinal], draw)
                    }
                }
            }
        }
        finish(target, views)
        renderedType = type
        needsUpdate = false
    }

    private fun renderSingleView(
        scene: Scene, viewCamera: Camera, lightTarget: Object3D, view: View,
        draw: (View, Camera, VulkanRenderList) -> Unit,
    ) {
        val camera = view.shadow.camera
        camera.position.copy(position)
        camera.lookAt(targetPosition.setFromMatrixPosition(lightTarget.matrixWorld))
        camera.updateMatrixWorld()
        camera.updateProjectionMatrix()
        renderView(scene, viewCamera, camera, view, draw)
    }

    private fun renderView(
        scene: Scene, viewCamera: Camera, camera: Camera, view: View,
        draw: (View, Camera, VulkanRenderList) -> Unit,
    ) {
        camera.layers.mask = viewCamera.layers.mask
        view.matrix.multiplyMatrices(camera.projectionMatrix, camera.matrixWorldInverse)
        frustum.setFromProjectionMatrix(view.matrix)
        renderList.build(scene, camera, view.matrix, frustum)
        draw(view, camera, renderList)
    }

    internal fun dispose() = target.dispose()

    private companion object {
        const val TAG = "engine:render:vulkan/render/vulkan/VulkanShadowMap"
    }
}
