@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.animation

import com.aitorgf.threekt.animation.tracks.NumberKeyframeTrack
import com.aitorgf.threekt.core.BufferAttribute
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.MathUtils
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsName
import kotlin.js.JsStatic

/**
 * A reusable set of keyframe tracks which represent an animation.
 *
 * Instead of instantiating an animation clip directly with the constructor, you can use the static methods of
 * this class for creating clips. In most cases though, animation clips are created by loaders when importing
 * animated 3D assets.
 *
 * Deviations from Three.js:
 * - [serialize] and [deserialize] replace `toJSON()` and `parse()`. [userData] is not serialized, as for
 *   other engine objects, and keyframe times are always in seconds, without an `fps` property.
 * - The clip implements the core's [AnimationSource], because `Object3D.animations` cannot refer to this
 *   module. [of] returns the clips of an object, and [findByName] searches an array of clips or, from
 *   JavaScript as `findByNameInObject()`, the animations of an object.
 * - Objects restore their clips only after [registerSerializableType] has been called; until then they keep
 *   them as [SerializedAnimation]s.
 *
 * @param name The clip's name.
 * @param duration The clip's duration in seconds. A negative value computes it from the tracks.
 * @param tracks The keyframe tracks.
 * @param blendMode How the animation combines with others playing at the same time.
 */
@JsExport
class AnimationClip(
    override var name: String = "",
    var duration: Double = -1.0,
    var tracks: Array<KeyframeTrack> = emptyArray(),
    var blendMode: AnimationBlendMode = AnimationBlendMode.Normal,
) : AnimationSource {
    /** The UUID of the clip, which the mixer uses to cache the actions created for it. */
    override var uuid: String = MathUtils.generateUUID()

    /** Custom data about the clip. [clone] copies the map without copying its values. */
    val userData: MutableMap<String, Any?> = linkedMapOf()

    init {
        // this means it should figure out its duration by scanning the tracks
        if (duration < 0) resetDuration()
    }

    /** Sets [duration] to the time of the last keyframe of the longest track. Returns this clip. */
    fun resetDuration(): AnimationClip {
        var duration = 0.0
        for (track in tracks) duration = maxOf(duration, track.times[track.times.size - 1])
        this.duration = duration
        return this
    }

    /** Trims all tracks to the clip's duration. Returns this clip. */
    fun trim(): AnimationClip {
        for (track in tracks) track.trim(0.0, duration)
        return this
    }

    /** Validates each track, as [KeyframeTrack.validate] does, and returns whether all are valid. */
    fun validate(): Boolean {
        var valid = true
        for (track in tracks) valid = valid && track.validate()
        return valid
    }

    /** Removes equivalent sequential keys from each track, as [KeyframeTrack.optimize] does. Returns this clip. */
    fun optimize(): AnimationClip {
        for (track in tracks) track.optimize()
        return this
    }

    /** Returns a new clip with clones of the tracks, the same name, duration and blend mode, and a new UUID. */
    fun clone(): AnimationClip {
        val clip = AnimationClip(name, duration, Array(tracks.size) { tracks[it].clone() }, blendMode)
        clip.userData.putAll(userData)
        return clip
    }

    override fun serialize(): ObjectNode = ObjectNode(
        "AnimationClip",
        listOfNotNull(
            ValueNode("name", name),
            ValueNode("duration", duration),
            ValueNode("uuid", uuid),
            ValueNode("blendMode", blendMode.name),
            ObjectNode.property("tracks", *Array(tracks.size) { tracks[it].serialize() }),
        ),
    )

    /**
     * Restores the clip from [node]. Tracks are created from the class names of their nodes.
     *
     * @throws IllegalArgumentException if a track node does not name a keyframe track class.
     */
    override fun deserialize(node: SerializedNode) {
        val o = ObjectNode.of(node)
        name = o.read("name", name)
        uuid = o.read("uuid", uuid)
        blendMode = o.enum("blendMode", blendMode)
        tracks = o.objects("tracks").map { trackNode ->
            val track = KeyframeTrack.forClass(trackNode.name)
                ?: throw IllegalArgumentException("THREE.KeyframeTrack: Unsupported track type: ${trackNode.name}")
            track.deserialize(trackNode)
            track
        }.toTypedArray()
        duration = o.read("duration", -1.0)
        if (duration < 0) resetDuration()
    }

    companion object {
        /**
         * Returns a new clip that shows the [morphTargetSequence] of a geometry one after another, at [fps]
         * targets per second. Each target gets a track named `.morphTargetInfluences[name]` after the name of
         * its attribute. Unless [noLoop] is set, a target that starts the sequence is repeated at its end so
         * that the clip loops seamlessly. Change the speed afterwards with [AnimationAction.setDuration].
         */
        @JsStatic
        fun createFromMorphTargetSequence(
            name: String,
            morphTargetSequence: Array<BufferAttribute>,
            fps: Double,
            noLoop: Boolean,
        ): AnimationClip {
            val numMorphTargets = morphTargetSequence.size
            val tracks = ArrayList<KeyframeTrack>()
            for (i in 0 until numMorphTargets) {
                var times = doubleArrayOf(
                    ((i + numMorphTargets - 1) % numMorphTargets).toDouble(),
                    i.toDouble(),
                    ((i + 1) % numMorphTargets).toDouble(),
                )
                var values = doubleArrayOf(0.0, 1.0, 0.0)
                val order = AnimationUtils.getKeyframeOrder(times)
                times = AnimationUtils.sortedArray(times, 1, order)
                values = AnimationUtils.sortedArray(values, 1, order)
                // if there is a key at the first frame, duplicate it as the last frame as well for perfect loop.
                if (!noLoop && times[0] == 0.0) {
                    times += numMorphTargets.toDouble()
                    values += values[0]
                }
                tracks.add(
                    NumberKeyframeTrack(".morphTargetInfluences[${morphTargetSequence[i].name}]", times, values)
                        .scale(1.0 / fps),
                )
            }
            return AnimationClip(name, -1.0, tracks.toTypedArray())
        }

        /** Returns the first clip of [clips] called [name], or null when there is none. */
        @JsStatic
        fun findByName(clips: Array<AnimationClip>, name: String): AnimationClip? = clips.firstOrNull { it.name == name }

        /**
         * Returns the first clip of the [Object3D.animations] of [obj] called [name], or null when there is
         * none. Animations that are not clips, such as a [SerializedAnimation], are skipped.
         */
        @JsStatic
        @JsName("findByNameInObject")
        fun findByName(obj: Object3D, name: String): AnimationClip? = findByName(of(obj), name)

        /** Returns the [Object3D.animations] of [obj] that are clips, in order. */
        @JsStatic
        fun of(obj: Object3D): Array<AnimationClip> = obj.animations.filterIsInstance<AnimationClip>().toTypedArray()

        /**
         * Registers [AnimationClip] with [SerializableTypes], so that `Object3D.deserialize()` restores the
         * animations of objects as clips. Call it once before deserializing; it has no effect when repeated.
         * Kotlin has no initialization code that runs when a module is loaded, so the module cannot register
         * itself.
         */
        @JsStatic
        fun registerSerializableType() {
            SerializableTypes.register("AnimationClip") { AnimationClip() }
        }

        /**
         * Returns new clips created from the morph target sequences of a geometry, grouping the targets by
         * name patterns such as `Walk_001, Walk_002, Run_001, Run_002`. Targets whose names do not end in a
         * number are skipped.
         */
        @JsStatic
        fun createClipsFromMorphTargetSequences(
            morphTargets: Array<BufferAttribute>,
            fps: Double,
            noLoop: Boolean,
        ): Array<AnimationClip> {
            val animationToMorphTargets = linkedMapOf<String, MutableList<BufferAttribute>>()
            // tested with https://regex101.com/ on trick sequences
            // such flamingo_flyA_003, flamingo_run1_003, crdeath0059
            val pattern = Regex("^([\\w-]*?)([\\d]+)$")
            // sort morph target names into animation groups based
            // patterns like Walk_001, Walk_002, Run_001, Run_002
            for (morphTarget in morphTargets) {
                val parts = pattern.find(morphTarget.name) ?: continue
                animationToMorphTargets.getOrPut(parts.groupValues[1]) { mutableListOf() }.add(morphTarget)
            }
            return animationToMorphTargets.map { (name, targets) ->
                createFromMorphTargetSequence(name, targets.toTypedArray(), fps, noLoop)
            }.toTypedArray()
        }
    }
}
