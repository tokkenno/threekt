package com.aitorgf.threekt.lights

import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.math.Vector2
import kotlin.js.JsExport

/** Renderer-neutral settings for a light's shadow. The renderer owns the shadow depth texture. */
@JsExport
abstract class LightShadow(val camera: Camera) {
    /** Shadow strength. Zero leaves the receiver fully lit. */
    var intensity = 1.0

    /** Depth offset added to the comparison. A small negative value can reduce self-shadowing. */
    var bias = 0.0

    /** Offset along the receiver's world normal before projecting it into the shadow map. */
    var normalBias = 0.0

    /** Radius in texels of the PCF or VSM filter. */
    var radius = 1.0

    /** Number of samples in each VSM blur pass. */
    var blurSamples = 8
        set(value) {
            require(value > 0) { "VSM requires at least one blur sample." }
            field = value
        }

    /** Requested shadow-map width and height in pixels per view. */
    val mapSize = Vector2(512.0, 512.0)

    /** Copies the settings and camera state into this shadow. */
    open fun copy(source: LightShadow): LightShadow {
        camera.copy(source.camera)
        camera.updateProjectionMatrix()
        intensity = source.intensity
        bias = source.bias
        normalBias = source.normalBias
        radius = source.radius
        blurSamples = source.blurSamples
        mapSize.copy(source.mapSize)
        return this
    }
}
