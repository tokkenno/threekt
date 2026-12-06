package com.aitorgf.threekt.loaders.animation

import com.aitorgf.threekt.animation.AnimationClip
import com.aitorgf.threekt.animation.tracks.NumberKeyframeTrack
import com.aitorgf.threekt.core.BufferAttribute
import com.aitorgf.threekt.core.Float32BufferAttribute
import kotlin.js.JsExport

/**
 * Decodes a big-endian MDD point cache: a sequence of vertex positions, one morph target per frame, with an
 * animation clip that shows each frame at its time.
 *
 * Deviation from Three.js: [parse] takes the bytes of the file, and there is no `load()`; fetch the file
 * with the platform.
 */
@JsExport
class MDDLoader {
    /** The [morphTargets] of the point cache and the [clip] that plays them. */
    class Result(val morphTargets: Array<BufferAttribute>, val clip: AnimationClip)

    /**
     * Returns the absolute positions of each frame as morph targets, in the vertex order of the original mesh,
     * and a clip called `default` whose `.morphTargetInfluences` track gives each frame full influence at its
     * time.
     */
    fun parse(data: ByteArray): Result {
        val reader = BinaryReader(data, false)
        val totalFrames = reader.int()
        val totalPoints = reader.int()
        require(totalFrames > 0 && totalPoints > 0 && totalPoints <= (data.size - 8) / 12 &&
            totalFrames <= (data.size - 8) / (4 + totalPoints * 12)) { "Invalid MDD frame or point count." }

        // animation clip
        val times = DoubleArray(totalFrames)
        val values = DoubleArray(totalFrames * totalFrames)
        for (i in 0 until totalFrames) {
            times[i] = reader.float().toDouble()
            values[(totalFrames * i) + i] = 1.0
        }
        val track = NumberKeyframeTrack(".morphTargetInfluences", times, values)
        val clip = AnimationClip("default", times[times.size - 1], arrayOf(track))

        // morph targets
        val morphTargets = Array<BufferAttribute>(totalFrames) { i ->
            val positions = FloatArray(totalPoints * 3) { reader.float() }
            Float32BufferAttribute(positions, 3).apply { name = "morph_$i" }
        }
        return Result(morphTargets, clip)
    }
}
