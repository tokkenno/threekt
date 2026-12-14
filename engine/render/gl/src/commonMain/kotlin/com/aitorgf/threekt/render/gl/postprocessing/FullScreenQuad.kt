package com.aitorgf.threekt.render.gl.postprocessing

import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.render.gl.WebGLRenderer
import com.aitorgf.threekt.scenes.Scene
import kotlin.js.JsExport

/** Draws a single triangle that covers the viewport and provides UVs in the visible 0–1 area. */
@JsExport
class FullScreenQuad(material: Material) {
    private val camera = OrthographicCamera(-1.0, 1.0, 1.0, -1.0, 0.0, 1.0)
    private val geometry = BufferGeometry().apply {
        setAttribute("position", Float32BufferAttribute(floatArrayOf(-1f, 3f, 0f, -1f, -1f, 0f, 3f, -1f, 0f), 3))
        setAttribute("uv", Float32BufferAttribute(floatArrayOf(0f, 2f, 0f, 0f, 2f, 0f), 2))
    }
    private val mesh = Mesh(geometry, material).apply { frustumCulled = false }
    private val scene = Scene().apply { add(mesh) }

    var material: Material
        get() = mesh.material
        set(value) { mesh.material = value }

    /** Draws to the renderer's current target. */
    fun render(renderer: WebGLRenderer) = renderer.render(scene, camera)

    /** Releases the triangle's geometry. The caller owns [material]. */
    fun dispose() = geometry.dispose()
}
