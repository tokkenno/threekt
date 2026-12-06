package com.aitorgf.threekt.loaders.animation

import com.aitorgf.threekt.animation.AnimationMixer
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.objects.Mesh
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class MDDLoaderTest {
    private fun cache(times: FloatArray, frames: List<FloatArray>): ByteArray {
        val words = mutableListOf(times.size, frames[0].size / 3)
        times.forEach { words.add(it.toRawBits()) }
        frames.forEach { frame -> frame.forEach { words.add(it.toRawBits()) } }
        return ByteArray(words.size * 4) { (words[it / 4] shr (24 - 8 * (it % 4))).toByte() }
    }

    @Test
    fun parsesMorphTargetsAndTheirClip() {
        val result = MDDLoader().parse(cache(floatArrayOf(0f, 1f), listOf(floatArrayOf(1f, 2f, 3f), floatArrayOf(4f, 5f, 6f))))
        assertEquals(listOf("morph_0", "morph_1"), result.morphTargets.map { it.name })
        assertEquals(6.0, result.morphTargets[1].getZ(0))
        assertEquals("default", result.clip.name)
        assertEquals(1.0, result.clip.duration)
        assertEquals(".morphTargetInfluences", result.clip.tracks[0].name)

        val geometry = BufferGeometry()
        geometry.setAttribute("position", Float32BufferAttribute(FloatArray(3), 3))
        geometry.setMorphAttribute("position", result.morphTargets)
        val mesh = Mesh(geometry)
        val mixer = AnimationMixer(mesh)
        mixer.clipAction(result.clip).play()
        mixer.update(0.25)
        assertContentEquals(doubleArrayOf(0.75, 0.25), mesh.morphTargetInfluences)
    }
}
