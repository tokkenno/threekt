package com.aitorgf.threekt.lights

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.math.CoordinateSystem
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.renderers.RendererApi
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport
import kotlin.math.PI

/** Shadow settings for a [SpotLight]. */
@JsExport
class SpotLightShadow internal constructor() : LightShadow(PerspectiveCamera(50.0, 1.0, 0.5, 500.0)) {
    /** Fraction of the spotlight field of view covered by the shadow camera. */
    var focus = 1.0

    /** Multiplier of the shadow camera's aspect ratio. */
    var aspect = 1.0

    /** Reused matrix that projects world coordinates into the map's [0, 1] range after division by w. */
    @RendererApi
    val matrix = Matrix4()

    private val targetPosition = Vector3()
    private val projectionView = Matrix4()

    /**
     * Updates the shadow camera and [matrix] from the light and target's current world matrices.
     * Renderers can supply the actual view dimensions when the shadow atlas caps the requested size.
     */
    @RendererApi
    fun updateMatrices(light: SpotLight, width: Double = mapSize.x, height: Double = mapSize.y) {
        val camera = camera as PerspectiveCamera
        val fov = 180.0 / PI * 2.0 * light.angle * focus
        val aspect = width / height * this.aspect
        val far = if (light.distance > 0) light.distance else camera.far
        if (fov != camera.fov || aspect != camera.aspect || far != camera.far) {
            camera.fov = fov
            camera.aspect = aspect
            camera.far = far
            camera.updateProjectionMatrix()
        }

        camera.position.setFromMatrixPosition(light.matrixWorld)
        camera.lookAt(targetPosition.setFromMatrixPosition(light.target.matrixWorld))
        camera.updateMatrixWorld()
        projectionView.multiplyMatrices(camera.projectionMatrix, camera.matrixWorldInverse)
        val zeroToOne = camera.coordinateSystem == CoordinateSystem.WebGPU || camera.reversedDepth
        matrix.set(
            0.5, 0.0, 0.0, 0.5,
            0.0, 0.5, 0.0, 0.5,
            0.0, 0.0, if (zeroToOne) 1.0 else 0.5, if (zeroToOne) 0.0 else 0.5,
            0.0, 0.0, 0.0, 1.0,
        ).multiply(projectionView)
    }

    override fun copy(source: LightShadow): SpotLightShadow {
        super.copy(source)
        if (source is SpotLightShadow) {
            focus = source.focus
            aspect = source.aspect
        }
        return this
    }

    override fun serialize(): ObjectNode = super.serialize().append(ValueNode("focus", focus), ValueNode("aspect", aspect))

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        focus = o.read("focus", focus)
        aspect = o.read("aspect", aspect)
    }
}
