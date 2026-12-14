package com.aitorgf.threekt.render.gl.misc

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Usage
import com.aitorgf.threekt.math.Matrix3
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.render.gl.RenderTargetType
import com.aitorgf.threekt.render.gl.WebGLRenderTarget
import com.aitorgf.threekt.render.gl.WebGLRenderer
import com.aitorgf.threekt.scenes.Scene
import kotlin.js.JsExport

/**
 * Computes light bounces into a mesh's vertex colors by rendering the scene from each vertex.
 * Each iteration samples the previous complete bounce. This implementation uses linear float
 * readback and retains a private geometry snapshot of the receiver between updates.
 */
@JsExport
class SimpleGI(
    private val renderer: WebGLRenderer,
    private val scene: Scene,
    private val receiver: Mesh,
    val bounces: Int = 3,
    val sampleSize: Int = 32,
) {
    private val geometry = receiver.geometry
    private val position = requireNotNull(geometry.getAttribute("position"))
    private val normal = requireNotNull(geometry.getAttribute("normal"))
    init {
        require(bounces >= 0 && sampleSize > 0)
        require(position.count == normal.count)
    }

    private val colors = Float32BufferAttribute(FloatArray(position.count * 3), 3).also {
        it.setUsage(Usage.DynamicDraw)
        geometry.setAttribute("color", it)
    }
    private val sourceGeometry = geometry.clone()
    private val sourceColors = sourceGeometry.getAttribute("color") as Float32BufferAttribute
    private val target = WebGLRenderTarget(sampleSize, sampleSize, RenderTargetType.Float)
    private val pixels = FloatArray(sampleSize * sampleSize * 4)
    private val camera = PerspectiveCamera(90.0, 1.0, 0.01, 100.0)
    private val normalMatrix = Matrix3()
    private val samplePosition = Vector3()
    private val sampleNormal = Vector3()
    private var currentVertex = 0

    /** Number of complete iterations already applied. */
    var completedBounces = 0
        private set

    /** Shades up to [vertices] additional vertices and returns the number updated. */
    fun update(vertices: Int = 32): Int {
        require(vertices > 0)
        if (completedBounces >= bounces) return 0
        scene.updateMatrixWorld()
        normalMatrix.getNormalMatrix(receiver.matrixWorld)
        val start = currentVertex
        val end = start + minOf(position.count - start, vertices)
        val destination = renderer.getRenderTarget()
        val destinationLayer = renderer.getActiveLayer()
        val autoClear = renderer.autoClear
        receiver.geometry = sourceGeometry
        renderer.autoClear = true
        try {
            renderer.setRenderTarget(target)
            while (currentVertex < end) {
                val index = currentVertex
                samplePosition.set(position.getX(index), position.getY(index), position.getZ(index))
                    .applyMatrix4(receiver.matrixWorld)
                sampleNormal.set(normal.getX(index), normal.getY(index), normal.getZ(index))
                    .applyMatrix3(normalMatrix).normalize()
                camera.position.copy(samplePosition)
                camera.lookAt(samplePosition.add(sampleNormal))
                renderer.render(scene, camera)
                renderer.readRenderTargetPixels(target, 0, 0, sampleSize, sampleSize, pixels)
                var r = 0.0
                var g = 0.0
                var b = 0.0
                for (offset in pixels.indices step 4) {
                    r += pixels[offset]
                    g += pixels[offset + 1]
                    b += pixels[offset + 2]
                }
                val samples = pixels.size / 4
                colors.setXYZ(index, r / samples, g / samples, b / samples)
                currentVertex++
            }
        } finally {
            receiver.geometry = geometry
            renderer.autoClear = autoClear
            renderer.setRenderTarget(destination, destinationLayer)
        }

        colors.addUpdateRange(start * 3, (end - start) * 3)
        colors.markUpdated()
        if (currentVertex == position.count) {
            colors.array.copyInto(sourceColors.array)
            sourceColors.markUpdated()
            currentVertex = 0
            completedBounces++
        }
        return end - start
    }

    /** Releases the source geometry and offscreen target. The baked colors stay on the receiver. */
    fun dispose() {
        target.dispose()
        sourceGeometry.dispose()
    }
}
