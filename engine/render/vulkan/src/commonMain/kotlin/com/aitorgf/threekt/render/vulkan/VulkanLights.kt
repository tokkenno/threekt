package com.aitorgf.threekt.render.vulkan

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.lights.*
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.render.vulkan.VulkanShaderLib.View
import kotlin.math.cos

/**
 * Writes the light members of the view uniform block, as Three.js `WebGLLights` computes them: ambient lights
 * are summed, and the other lights store their color times intensity with positions and directions in view
 * space. Each kind holds at most the `MAX_*_LIGHTS` of [VulkanShaderLib]; further lights are ignored with a
 * warning. Directional, point and spot lights also store the index of their first view in the shadow atlas,
 * or -1 without one. Light probes, rectangular area lights and spotlight maps are not supported yet.
 */
internal class VulkanLights {
    private val position = Vector3()
    private val target = Vector3()
    private val reported = mutableSetOf<String>()

    /**
     * Writes the lights of [lights] seen through [viewMatrix] into the view block [data], with the first shadow
     * view that [shadowIndex] returns for each light.
     */
    fun write(lights: List<Light>, viewMatrix: Matrix4, data: FloatArray, shadowIndex: (Light) -> Int) {
        var ambientR = 0.0
        var ambientG = 0.0
        var ambientB = 0.0
        var directional = 0
        var point = 0
        var spot = 0
        var hemisphere = 0
        for (light in lights) {
            val color = light.color
            val intensity = light.intensity
            when (light) {
                is AmbientLight -> {
                    ambientR += color.r * intensity
                    ambientG += color.g * intensity
                    ambientB += color.b * intensity
                }
                is DirectionalLight -> {
                    if (directional == VulkanShaderLib.MAX_DIRECTIONAL_LIGHTS) {
                        report("directional", VulkanShaderLib.MAX_DIRECTIONAL_LIGHTS)
                        continue
                    }
                    val offset = View.DIRECTIONAL_LIGHTS + directional++ * View.DIRECTIONAL_LIGHT_SIZE
                    position.setFromMatrixPosition(light.matrixWorld)
                    target.setFromMatrixPosition(light.target.matrixWorld)
                    position.sub(target).transformDirection(viewMatrix)
                    writeVector(data, offset, position.x, position.y, position.z)
                    writeVector(data, offset + 4, color.r * intensity, color.g * intensity, color.b * intensity)
                    data[offset + 3] = shadowIndex(light).toFloat()
                }
                is PointLight -> {
                    if (point == VulkanShaderLib.MAX_POINT_LIGHTS) {
                        report("point", VulkanShaderLib.MAX_POINT_LIGHTS)
                        continue
                    }
                    val offset = View.POINT_LIGHTS + point++ * View.POINT_LIGHT_SIZE
                    position.setFromMatrixPosition(light.matrixWorld).applyMatrix4(viewMatrix)
                    writeVector(data, offset, position.x, position.y, position.z)
                    writeVector(data, offset + 4, color.r * intensity, color.g * intensity, color.b * intensity)
                    writeVector(data, offset + 8, light.distance, light.decay, shadowIndex(light).toDouble())
                }
                is SpotLight -> {
                    if (spot == VulkanShaderLib.MAX_SPOT_LIGHTS) {
                        report("spot", VulkanShaderLib.MAX_SPOT_LIGHTS)
                        continue
                    }
                    val offset = View.SPOT_LIGHTS + spot++ * View.SPOT_LIGHT_SIZE
                    position.setFromMatrixPosition(light.matrixWorld)
                    target.setFromMatrixPosition(light.target.matrixWorld)
                    target.subVectors(position, target).transformDirection(viewMatrix)
                    position.applyMatrix4(viewMatrix)
                    writeVector(data, offset, position.x, position.y, position.z)
                    data[offset + 3] = shadowIndex(light).toFloat()
                    writeVector(data, offset + 4, target.x, target.y, target.z)
                    writeVector(data, offset + 8, color.r * intensity, color.g * intensity, color.b * intensity)
                    data[offset + 12] = light.distance.toFloat()
                    data[offset + 13] = light.decay.toFloat()
                    data[offset + 14] = cos(light.angle).toFloat()
                    data[offset + 15] = cos(light.angle * (1 - light.penumbra)).toFloat()
                }
                is HemisphereLight -> {
                    if (hemisphere == VulkanShaderLib.MAX_HEMISPHERE_LIGHTS) {
                        report("hemisphere", VulkanShaderLib.MAX_HEMISPHERE_LIGHTS)
                        continue
                    }
                    val offset = View.HEMISPHERE_LIGHTS + hemisphere++ * View.HEMISPHERE_LIGHT_SIZE
                    position.setFromMatrixPosition(light.matrixWorld).transformDirection(viewMatrix)
                    val ground = light.groundColor
                    writeVector(data, offset, position.x, position.y, position.z)
                    writeVector(data, offset + 4, color.r * intensity, color.g * intensity, color.b * intensity)
                    writeVector(data, offset + 8, ground.r * intensity, ground.g * intensity, ground.b * intensity)
                }
                else -> if (reported.add(light::class.simpleName ?: "Light")) {
                    Logger.w(tag = TAG) { "VulkanRenderer: ${light::class.simpleName} is not supported yet and is ignored." }
                }
            }
        }
        writeVector(data, View.AMBIENT_LIGHT_COLOR, ambientR, ambientG, ambientB)
        data[View.LIGHT_COUNTS] = directional.toFloat()
        data[View.LIGHT_COUNTS + 1] = point.toFloat()
        data[View.LIGHT_COUNTS + 2] = spot.toFloat()
        data[View.LIGHT_COUNTS + 3] = hemisphere.toFloat()
    }

    private fun report(kind: String, max: Int) {
        if (reported.add(kind)) Logger.w(tag = TAG) { "VulkanRenderer: Only $max $kind lights are supported; ignoring the rest." }
    }

    private fun writeVector(data: FloatArray, offset: Int, x: Double, y: Double, z: Double) {
        data[offset] = x.toFloat()
        data[offset + 1] = y.toFloat()
        data[offset + 2] = z.toFloat()
        data[offset + 3] = 0f
    }

    private companion object {
        const val TAG = "engine:render:vulkan/render/vulkan/VulkanLights"
    }
}
