package com.aitorgf.threekt.render.gl.webgl

import com.aitorgf.threekt.lights.*
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.SphericalHarmonics3
import com.aitorgf.threekt.math.Vector3
import kotlin.math.cos

/**
 * Light uniforms of a view, as Three.js `WebGLLights`. [setup] sums ambient lights and collects the
 * color of each directional light, multiplied by its intensity; [setupView] computes their directions
 * in view space. Point lights store their view-space position, range and decay. Hemisphere lights
 * provide separate sky and ground colors for indirect lighting.
 */
internal class WebGLLights {
    /** Direction toward the light in view space, and its color times intensity. */
    class DirectionalUniforms(
        val direction: Vector3 = Vector3(),
        val color: Color = Color(0.0, 0.0, 0.0),
        var shadowIndex: Int = -1,
    )

    class HemisphereUniforms(
        val direction: Vector3 = Vector3(),
        val skyColor: Color = Color(),
        val groundColor: Color = Color(),
    )

    val hemisphere = mutableListOf<HemisphereUniforms>()

    /** Position in view space, color times intensity, cutoff distance and decay exponent. */
    class PointUniforms(
        val position: Vector3 = Vector3(),
        val color: Color = Color(0.0, 0.0, 0.0),
        var distance: Double = 0.0,
        var decay: Double = 0.0,
        var shadowIndex: Int = -1,
    )

    /** One entry per point light, in the order of the lights passed to [setup]. */
    val point = mutableListOf<PointUniforms>()

    class SpotUniforms(
        val position: Vector3 = Vector3(),
        val direction: Vector3 = Vector3(),
        val color: Color = Color(),
        var distance: Double = 0.0,
        var decay: Double = 0.0,
        var shadowIndex: Int = -1,
        var coneCos: Double = 0.0,
        var penumbraCos: Double = 0.0,
    )

    val spot = mutableListOf<SpotUniforms>()

    class RectAreaUniforms(
        val position: Vector3 = Vector3(),
        val color: Color = Color(),
        val halfWidth: Vector3 = Vector3(),
        val halfHeight: Vector3 = Vector3(),
    )

    val rectArea = mutableListOf<RectAreaUniforms>()

    /** Sum of the ambient lights. */
    val ambient = Color(0.0, 0.0, 0.0)

    /** Sum of the probe coefficients in world space. */
    val probe = SphericalHarmonics3()
    var numLightProbes = 0
        private set

    /** One entry per directional light, in the order of the lights passed to [setup]. */
    val directional = mutableListOf<DirectionalUniforms>()

    private val vector = Vector3()
    private val matrix = Matrix4()
    private val rotation = Matrix4()

    fun setup(lights: List<Light>, shadowMap: WebGLShadowMap) {
        ambient.set(0.0, 0.0, 0.0)
        probe.zero()
        numLightProbes = 0
        var directionalLength = 0
        var hemisphereLength = 0
        var pointLength = 0
        var spotLength = 0
        var rectAreaLength = 0
        for (light in lights) {
            val color = light.color
            val intensity = light.intensity
            when (light) {
                is AmbientLight -> {
                    ambient.r += color.r * intensity
                    ambient.g += color.g * intensity
                    ambient.b += color.b * intensity
                }
                is LightProbe -> {
                    probe.addScaledSH(light.sh, intensity)
                    numLightProbes++
                }
                is DirectionalLight -> {
                    if (directional.size == directionalLength) directional.add(DirectionalUniforms())
                    directional[directionalLength].color.copy(color).multiplyScalar(intensity)
                    directional[directionalLength++].shadowIndex = shadowMap.indexOf(light)
                }
                is PointLight -> {
                    if (point.size == pointLength) point.add(PointUniforms())
                    val uniforms = point[pointLength++]
                    uniforms.color.copy(color).multiplyScalar(intensity)
                    uniforms.distance = light.distance
                    uniforms.decay = light.decay
                    uniforms.shadowIndex = shadowMap.indexOf(light)
                }
                is RectAreaLight -> {
                    if (rectArea.size == rectAreaLength) rectArea.add(RectAreaUniforms())
                    rectArea[rectAreaLength++].color.copy(color).multiplyScalar(intensity)
                }
                is SpotLight -> {
                    if (spot.size == spotLength) spot.add(SpotUniforms())
                    val uniforms = spot[spotLength++]
                    uniforms.color.copy(color).multiplyScalar(intensity)
                    uniforms.distance = light.distance
                    uniforms.decay = light.decay
                    uniforms.shadowIndex = shadowMap.indexOf(light)
                    uniforms.coneCos = cos(light.angle)
                    uniforms.penumbraCos = cos(light.angle * (1 - light.penumbra))
                }
                is HemisphereLight -> {
                    if (hemisphere.size == hemisphereLength) hemisphere.add(HemisphereUniforms())
                    val uniforms = hemisphere[hemisphereLength++]
                    uniforms.skyColor.copy(color).multiplyScalar(intensity)
                    uniforms.groundColor.copy(light.groundColor).multiplyScalar(intensity)
                }
            }
        }
        while (directional.size > directionalLength) directional.removeAt(directional.lastIndex)
        while (hemisphere.size > hemisphereLength) hemisphere.removeAt(hemisphere.lastIndex)
        while (rectArea.size > rectAreaLength) rectArea.removeAt(rectArea.lastIndex)
        while (spot.size > spotLength) spot.removeAt(spot.lastIndex)
        while (point.size > pointLength) point.removeAt(point.lastIndex)
    }

    fun setupView(lights: List<Light>, viewMatrix: Matrix4) {
        var directionalLength = 0
        var hemisphereLength = 0
        var pointLength = 0
        var spotLength = 0
        var rectAreaLength = 0
        for (light in lights) {
            when (light) {
                is PointLight -> point[pointLength++].position.setFromMatrixPosition(light.matrixWorld).applyMatrix4(viewMatrix)
                is DirectionalLight -> {
                    val uniforms = directional[directionalLength++]
                    uniforms.direction.setFromMatrixPosition(light.matrixWorld)
                    vector.setFromMatrixPosition(light.target.matrixWorld)
                    uniforms.direction.sub(vector).transformDirection(viewMatrix)
                }
                is RectAreaLight -> {
                    val uniforms = rectArea[rectAreaLength++]
                    uniforms.position.setFromMatrixPosition(light.matrixWorld).applyMatrix4(viewMatrix)
                    rotation.extractRotation(matrix.multiplyMatrices(viewMatrix, light.matrixWorld))
                    uniforms.halfWidth.set(light.width * 0.5, 0.0, 0.0).applyMatrix4(rotation)
                    uniforms.halfHeight.set(0.0, light.height * 0.5, 0.0).applyMatrix4(rotation)
                }
                is SpotLight -> {
                    val uniforms = spot[spotLength++]
                    uniforms.position.setFromMatrixPosition(light.matrixWorld)
                    vector.setFromMatrixPosition(light.target.matrixWorld)
                    uniforms.direction.copy(uniforms.position).sub(vector).transformDirection(viewMatrix)
                    uniforms.position.applyMatrix4(viewMatrix)
                }
                is HemisphereLight -> hemisphere[hemisphereLength++].direction
                    .setFromMatrixPosition(light.matrixWorld).transformDirection(viewMatrix)
            }
        }
    }
}
