@file:OptIn(RendererApi::class)

package com.aitorgf.threekt.render.gl.webgl

import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.cameras.CubeCamera
import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.lights.*
import com.aitorgf.threekt.math.Frustum
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.math.Vector4
import com.aitorgf.threekt.render.gl.RenderTargetType
import com.aitorgf.threekt.render.gl.WebGLRenderTarget
import com.aitorgf.threekt.renderers.RendererApi
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/**
 * Shadow-map settings for the GL renderer. Threekt packs the depth views into one atlas so all
 * supported light types can share one sampler. VSM stores mean and standard deviation in the color atlas.
 */
@JsExport
class WebGLShadowMap internal constructor() {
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

    internal var renderedType = ShadowMapType.PCF
        private set
    internal val views = mutableListOf<View>()
    internal var target = WebGLRenderTarget(sampleDepth = true)
        private set
    private val firstViews = mutableMapOf<Light, Int>()
    private val renderList = WebGLRenderList()
    private val frustum = Frustum()
    private val position = Vector3()
    private val targetPosition = Vector3()

    internal fun indexOf(light: Light): Int = firstViews[light] ?: -1

    internal fun viewOf(light: Light): View? = views.getOrNull(indexOf(light))

    /**
     * Returns the renderer-owned depth texture for the light's first rendered shadow view. Writes
     * the normalized atlas bounds as x, y, width and height into [bounds]. Returns null before a
     * view is rendered or when the light has no view. Retrieve it again after rendering.
     */
    fun getDepthView(light: Light, bounds: Vector4): Texture? {
        val view = viewOf(light) ?: return null
        bounds.set(
            view.x.toDouble() / target.width, view.y.toDouble() / target.height,
            view.width.toDouble() / target.width, view.height.toDouble() / target.height,
        )
        return target.depthTexture
    }

    internal fun render(
        scene: Scene, camera: Camera, lights: List<Light>, maxSize: Int,
        begin: (WebGLRenderTarget) -> Unit,
        finish: (WebGLRenderTarget, List<View>) -> Unit,
        draw: (View, Camera, WebGLRenderList) -> Unit,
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
            val width = shadow.mapSize.x.toInt().coerceIn(1, maxSize)
            val height = shadow.mapSize.y.toInt().coerceIn(1, maxSize)
            firstViews[light] = views.size
            repeat(if (light is PointLight) 6 else 1) {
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
        val format = if (variance) RenderTargetType.HalfFloat else RenderTargetType.UnsignedByte
        if (target.type != format) {
            target.dispose()
            target = WebGLRenderTarget(type = format, sampleDepth = true)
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

    private val cubeCamera = CubeCamera()

    private fun renderSingleView(
        scene: Scene, viewCamera: Camera, lightTarget: Object3D, view: View,
        draw: (View, Camera, WebGLRenderList) -> Unit,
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
        draw: (View, Camera, WebGLRenderList) -> Unit,
    ) {
        camera.layers.mask = viewCamera.layers.mask
        view.matrix.multiplyMatrices(camera.projectionMatrix, camera.matrixWorldInverse)
        frustum.setFromProjectionMatrix(view.matrix)
        renderList.build(scene, camera, view.matrix, frustum)
        draw(view, camera, renderList)
    }
}
