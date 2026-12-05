package com.aitorgf.threekt.lights

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.SphericalHarmonics3
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * Approximates diffuse illumination from incoming light in world space using spherical harmonics.
 * Moving or rotating the probe does not change the illumination.
 */
@JsExport
class LightProbe(
    /** Encoded lighting information. The constructor retains the supplied harmonics. */
    var sh: SphericalHarmonics3 = SphericalHarmonics3(),
    intensity: Double = 1.0,
) : Light(Color(), intensity) {
    override fun copy(source: Object3D, recursive: Boolean): LightProbe {
        super.copy(source, recursive)
        if (source is LightProbe) sh.copy(source.sh)
        return this
    }

    override fun clone(recursive: Boolean): LightProbe = LightProbe().copy(this, recursive)

    override fun serialize(): ObjectNode = super.serialize().append(ValueNode("sh", sh.toArray()))

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        ObjectNode.of(node).doubles("sh")?.let { sh.fromArray(it) }
    }
}
