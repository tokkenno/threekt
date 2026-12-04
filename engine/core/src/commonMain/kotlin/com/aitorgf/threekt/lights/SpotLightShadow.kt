package com.aitorgf.threekt.lights

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/** Shadow settings for a [SpotLight]. */
@JsExport
class SpotLightShadow internal constructor() : LightShadow(PerspectiveCamera(50.0, 1.0, 0.5, 500.0)) {
    /** Fraction of the spotlight field of view covered by the shadow camera. */
    var focus = 1.0

    /** Multiplier of the shadow camera's aspect ratio. */
    var aspect = 1.0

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
