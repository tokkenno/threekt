package com.aitorgf.threekt.animation

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.test.*

class AnimationSourceTest {
    private fun clipNode(name: String) = ObjectNode(
        "AnimationClip",
        listOf(ValueNode("name", name), ValueNode("uuid", "uuid-$name"), ValueNode("duration", 2.0)),
    )

    @Test
    fun keepsUnregisteredAnimationsAsNodes() {
        val source = Object3D()
        source.animations = arrayOf(SerializedAnimation(clipNode("walk")), SerializedAnimation(clipNode("run")))
        val restored = Object3D()
        restored.deserialize(SerializedNode.fromBinary(source.serialize().binary()))
        assertEquals(listOf("walk", "run"), restored.animations.map { it.name })
        assertEquals("uuid-run", restored.animations[1].uuid)
        val animation = assertIs<SerializedAnimation>(restored.animations[0])
        assertEquals(2.0, animation.serialize().value("duration"))

        val again = Object3D()
        again.deserialize(restored.serialize())
        assertEquals(listOf("walk", "run"), again.animations.map { it.name }, "A second round trip keeps them.")
        again.deserialize(Object3D().serialize())
        assertEquals(0, again.animations.size, "Missing animations are cleared.")
    }

    @Test
    fun copySharesTheAnimations() {
        val walk = SerializedAnimation(clipNode("walk"))
        val source = Object3D()
        source.animations = arrayOf(walk)
        val copy = source.clone()
        assertNotSame(source.animations, copy.animations)
        assertSame(walk, copy.animations[0])
    }
}
