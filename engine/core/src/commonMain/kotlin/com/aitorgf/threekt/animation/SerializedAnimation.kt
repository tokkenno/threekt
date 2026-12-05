package com.aitorgf.threekt.animation

import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import kotlin.js.JsExport

/**
 * An animation restored by `Object3D.deserialize()` while no class was registered for its node, as happens
 * before the animation module calls `AnimationClip.registerSerializableType()`. It keeps the node, so that
 * serializing the object again does not lose the animation, but it cannot be played.
 *
 * @param node The serialized animation.
 */
@JsExport
class SerializedAnimation(node: ObjectNode) : AnimationSource {
    /** The serialized animation, as read. */
    var node: ObjectNode = node
        private set

    /** The `name` of [node], or an empty string. */
    override val name: String get() = node.value("name") as? String ?: ""

    /** The `uuid` of [node], or an empty string. */
    override val uuid: String get() = node.value("uuid") as? String ?: ""

    /** Returns [node]. */
    override fun serialize(): ObjectNode = node

    /** Keeps [node] as the serialized animation. */
    override fun deserialize(node: SerializedNode) {
        this.node = ObjectNode.of(node)
    }
}
