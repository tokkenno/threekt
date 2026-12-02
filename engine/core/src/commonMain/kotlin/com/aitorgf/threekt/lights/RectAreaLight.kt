package com.aitorgf.threekt.lights

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Color
import kotlin.js.JsExport
import kotlin.math.PI

/**
 * Rectangular emitter facing local negative Z. Its intensity is measured in nits. Threekt takes
 * the light color as a [Color] and supplies the LTC lookup textures internally in the GL renderer.
 */
@JsExport
class RectAreaLight(
    color: Color = Color(1.0, 1.0, 1.0),
    intensity: Double = 1.0,
    /** Width of the emitting rectangle along its local X axis. */
    var width: Double = 10.0,
    /** Height of the emitting rectangle along its local Y axis. */
    var height: Double = 10.0,
) : Light(color, intensity) {
    /** Luminous power in lumens. Setting this property changes [intensity]. */
    var power: Double
        get() = intensity * width * height * PI
        set(value) {
            intensity = value / (width * height * PI)
        }

    override fun copy(source: Object3D, recursive: Boolean): RectAreaLight {
        super.copy(source, recursive)
        if (source is RectAreaLight) {
            width = source.width
            height = source.height
        }
        return this
    }

    override fun clone(recursive: Boolean): RectAreaLight = RectAreaLight().copy(this, recursive)
}
