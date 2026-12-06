package com.aitorgf.threekt.loaders.animation

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.animation.AnimationClip
import com.aitorgf.threekt.animation.KeyframeTrack
import com.aitorgf.threekt.animation.tracks.QuaternionKeyframeTrack
import com.aitorgf.threekt.animation.tracks.VectorKeyframeTrack
import com.aitorgf.threekt.math.Quaternion
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Bone
import com.aitorgf.threekt.objects.Skeleton
import kotlin.js.JsExport
import kotlin.math.PI

private const val TAG = "engine:loaders:animation/loaders/animation/BVHLoader"

/**
 * Decodes a BVH motion-capture file into a bone hierarchy and an animation clip.
 *
 * The `HIERARCHY` section becomes a [Skeleton] whose first bone is the root joint; every `JOINT` and
 * `End Site` becomes a [Bone] named after the joint (end sites are named `ENDSITE`) and offset from its
 * parent by its `OFFSET`. The `MOTION` section becomes a clip called `animation` with a `.position`
 * [VectorKeyframeTrack] and a `.quaternion` [QuaternionKeyframeTrack] per joint, bound by bone name, so an
 * `AnimationMixer` created on the root bone plays it.
 *
 * Deviations from Three.js: [parse] takes the text of the file, and there is no `load()`; fetch the file
 * with the platform. Like upstream, structural problems are logged and parsing continues where it can, but
 * a file that ends before its hierarchy or frames are complete throws [IllegalArgumentException] instead of
 * a JavaScript `TypeError`.
 */
@JsExport
class BVHLoader {
    /** Whether the clip animates the bone positions. Defaults to `true`. */
    var animateBonePositions = true

    /** Whether the clip animates the bone rotations. Defaults to `true`. */
    var animateBoneRotations = true

    /** The [skeleton] of the file, whose first bone is the root joint, and the [clip] that animates it. */
    class Result(val skeleton: Skeleton, val clip: AnimationClip)

    /** One keyframe of a joint: its channel translation and the product of its channel rotations. */
    private class Keyframe(val time: Double) {
        val position = Vector3()
        val rotation = Quaternion()
    }

    /** A node of the `HIERARCHY` section, which keeps its keyframes until the clip is built. */
    private class Node(val name: String, val type: String) {
        var offset = Vector3()
        var channels: List<String> = emptyList()
        val children = mutableListOf<Node>()
        val frames = mutableListOf<Keyframe>()
    }

    /** The remaining lines of the file, consumed from the front as upstream does with `lines.shift()`. */
    private class Lines(text: String) {
        private val lines = text.split(Regex("[\r\n]+"))
        private var index = 0

        /** Returns the next non-empty, trimmed line. */
        fun next(): String {
            while (true) {
                require(index < lines.size) { "BVHLoader: Unexpected end of file." }
                val line = lines[index++].trim()
                if (line.isNotEmpty()) return line
            }
        }
    }

    /**
     * Parses the BVH [text] and returns its skeleton and clip. The clip's duration is the time of the last
     * frame, that is `(frames - 1) * frameTime`.
     */
    fun parse(text: String): Result {
        val lines = Lines(text)
        val bones = readBvh(lines)

        val threeBones = mutableListOf<Bone>()
        toTHREEBone(bones[0], threeBones)

        val threeClip = toTHREEAnimation(bones)

        return Result(Skeleton(threeBones.toTypedArray()), threeClip)
    }

    /** Reads the hierarchy and the motion data, and returns a flat list of all nodes, root first. */
    private fun readBvh(lines: Lines): List<Node> {
        // read model structure
        if (lines.next() != "HIERARCHY") {
            Logger.e(tag = TAG) { "BVHLoader: HIERARCHY expected." }
        }

        val list = mutableListOf<Node>() // collects flat array of all bones
        val root = readNode(lines, lines.next(), list)

        // read motion data
        if (lines.next() != "MOTION") {
            Logger.e(tag = TAG) { "BVHLoader: MOTION expected." }
        }

        // number of frames
        var tokens = split(lines.next())
        val numFrames = tokens.getOrNull(1)?.let(::parseInt)
        if (numFrames == null) {
            Logger.e(tag = TAG) { "BVHLoader: Failed to read number of frames." }
        }

        // frame time
        tokens = split(lines.next())
        val frameTime = parseFloat(tokens.getOrNull(2))
        if (frameTime.isNaN()) {
            Logger.e(tag = TAG) { "BVHLoader: Failed to read frame time." }
        }

        // read frame data line by line
        for (i in 0 until (numFrames ?: 0)) {
            val data = ArrayDeque(split(lines.next()))
            readFrameData(data, i * frameTime, root)
        }

        return list
    }

    /**
     * Recursively reads the values of one frame into the bone hierarchy, which has to be in the same order as
     * the file. Values are removed from the front of [data], so it is empty after the whole hierarchy.
     */
    private fun readFrameData(data: ArrayDeque<String>, frameTime: Double, bone: Node) {
        // end sites have no motion data
        if (bone.type == "ENDSITE") return

        // add keyframe
        val keyframe = Keyframe(frameTime)
        bone.frames.add(keyframe)

        val quat = Quaternion()

        val vx = Vector3(1.0, 0.0, 0.0)
        val vy = Vector3(0.0, 1.0, 0.0)
        val vz = Vector3(0.0, 0.0, 1.0)

        // parse values for each channel in node
        for (channel in bone.channels) {
            when (channel) {
                "Xposition" -> keyframe.position.x = nextValue(data)
                "Yposition" -> keyframe.position.y = nextValue(data)
                "Zposition" -> keyframe.position.z = nextValue(data)
                "Xrotation" -> keyframe.rotation.multiply(quat.setFromAxisAngle(vx, nextValue(data) * PI / 180))
                "Yrotation" -> keyframe.rotation.multiply(quat.setFromAxisAngle(vy, nextValue(data) * PI / 180))
                "Zrotation" -> keyframe.rotation.multiply(quat.setFromAxisAngle(vz, nextValue(data) * PI / 180))
                else -> Logger.w(tag = TAG) { "BVHLoader: Invalid channel type." }
            }
        }

        // parse child nodes
        for (child in bone.children) readFrameData(data, frameTime, child)
    }

    private fun nextValue(data: ArrayDeque<String>): Double {
        require(data.isNotEmpty()) { "BVHLoader: Missing frame values." }
        return parseFloat(data.removeFirst().trim())
    }

    /**
     * Recursively parses a node of the `HIERARCHY` section whose type and name are on [firstLine], such as
     * `JOINT hip`, and adds it and its descendants to [list] in file order.
     */
    private fun readNode(lines: Lines, firstLine: String, list: MutableList<Node>): Node {
        // parse node type and name
        var tokens = split(firstLine)
        val node = if (tokens[0].uppercase() == "END" && tokens.getOrNull(1)?.uppercase() == "SITE") {
            Node("ENDSITE", "ENDSITE") // bvh end sites have no name
        } else {
            Node(tokens.getOrElse(1) { "" }, tokens[0].uppercase())
        }
        list.add(node)

        if (lines.next() != "{") {
            Logger.e(tag = TAG) { "BVHLoader: Expected opening { after type & name" }
        }

        // parse OFFSET
        tokens = split(lines.next())
        if (tokens[0] != "OFFSET") {
            Logger.e(tag = TAG) { "BVHLoader: Expected OFFSET but got: ${tokens[0]}" }
        }
        if (tokens.size != 4) {
            Logger.e(tag = TAG) { "BVHLoader: Invalid number of values for OFFSET." }
        }
        val offset = Vector3(parseFloat(tokens.getOrNull(1)), parseFloat(tokens.getOrNull(2)), parseFloat(tokens.getOrNull(3)))
        if (offset.x.isNaN() || offset.y.isNaN() || offset.z.isNaN()) {
            Logger.e(tag = TAG) { "BVHLoader: Invalid values of OFFSET." }
        }
        node.offset = offset

        // parse CHANNELS definitions
        if (node.type != "ENDSITE") {
            tokens = split(lines.next())
            if (tokens[0] != "CHANNELS") {
                Logger.e(tag = TAG) { "BVHLoader: Expected CHANNELS definition." }
            }
            val numChannels = tokens.getOrNull(1)?.let(::parseInt) ?: 0
            node.channels = tokens.drop(2).take(numChannels)
        }

        // read children
        while (true) {
            val line = lines.next()
            if (line == "}") return node
            node.children.add(readNode(lines, line, list))
        }
    }

    /** Recursively converts [source] into a [Bone] hierarchy, collecting each bone in [list], and returns the root. */
    private fun toTHREEBone(source: Node, list: MutableList<Bone>): Bone {
        val bone = Bone()
        list.add(bone)

        bone.position.add(source.offset)
        bone.name = source.name

        if (source.type != "ENDSITE") {
            for (child in source.children) bone.add(toTHREEBone(child, list))
        }

        return bone
    }

    /** Builds a clip with a position and a quaternion track for each joint of [bones]. */
    private fun toTHREEAnimation(bones: List<Node>): AnimationClip {
        val tracks = mutableListOf<KeyframeTrack>()

        // create a position and quaternion animation track for each node
        for (bone in bones) {
            if (bone.type == "ENDSITE") continue

            // track data
            val frames = bone.frames
            val times = DoubleArray(frames.size)
            val positions = DoubleArray(frames.size * 3)
            val rotations = DoubleArray(frames.size * 4)

            for ((j, frame) in frames.withIndex()) {
                times[j] = frame.time

                // the animation system animates the position property,
                // so we have to add the joint offset to all values
                positions[j * 3] = frame.position.x + bone.offset.x
                positions[j * 3 + 1] = frame.position.y + bone.offset.y
                positions[j * 3 + 2] = frame.position.z + bone.offset.z

                rotations[j * 4] = frame.rotation.x
                rotations[j * 4 + 1] = frame.rotation.y
                rotations[j * 4 + 2] = frame.rotation.z
                rotations[j * 4 + 3] = frame.rotation.w
            }

            if (animateBonePositions) {
                tracks.add(VectorKeyframeTrack(bone.name + ".position", times, positions))
            }

            if (animateBoneRotations) {
                tracks.add(QuaternionKeyframeTrack(bone.name + ".quaternion", times, rotations))
            }
        }

        return AnimationClip("animation", -1.0, tracks.toTypedArray())
    }

    private companion object {
        private val whitespace = Regex("\\s+")
        private val leadingInteger = Regex("^[+-]?\\d+")

        fun split(line: String): List<String> = line.split(whitespace)

        /** Like JavaScript's `parseFloat`: NaN when the token is missing or not a number. */
        fun parseFloat(token: String?): Double = token?.trim()?.toDoubleOrNull() ?: Double.NaN

        /**
         * Like JavaScript's `parseInt` in base 10: reads the leading integer of the token, so `"2.0"` gives 2,
         * and returns null (JavaScript's NaN) when the token does not start with one.
         */
        fun parseInt(token: String): Int? = leadingInteger.find(token.trim())?.value?.toIntOrNull()
    }
}
