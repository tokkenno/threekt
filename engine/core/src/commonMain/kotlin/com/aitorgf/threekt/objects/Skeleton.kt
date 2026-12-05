package com.aitorgf.threekt.objects

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.MathUtils
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.Serializable
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Float32DataTexture
import com.aitorgf.threekt.textures.TextureFormat
import kotlin.js.JsExport
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Represents a skeleton based on a hierarchy of bones.
 *
 * ```kotlin
 * val bones = arrayOf(Bone(), Bone())
 * bones[0].add(bones[1])
 * val skeleton = Skeleton(bones)
 * ```
 *
 * Threekt deviations:
 * - [bones] cannot hold null entries, so the null checks of Three.js are left out.
 * - `previousBoneMatrices` and `previousBoneTexture`, which only the WebGPU renderer uses for motion
 *   vectors, are not ported.
 * - `toJSON()` and `fromJSON()` are replaced by [serialize] and [deserialize]. The bones are serialized as
 *   their UUIDs; [deserialize] creates a placeholder [Bone] with each UUID, which the restored [SkinnedMesh]
 *   replaces with the bone of the same UUID once `Object3D.deserialize()` has restored the tree. Bones that
 *   are not found keep their placeholder, as Three.js creates a new bone for them.
 *
 * @param bones The bones of the skeleton. The array is copied.
 * @param boneInverses The inverse world matrices of the bones in their bind pose. When empty, they are
 * computed from the current world matrices of the bones.
 */
@JsExport
class Skeleton(bones: Array<Bone> = emptyArray(), boneInverses: Array<Matrix4> = emptyArray()) : Serializable {
    /** The UUID of this skeleton. */
    var uuid: String = MathUtils.generateUUID()

    /** The bones of the skeleton. */
    var bones: Array<Bone> = bones.copyOf()

    /** The inverse matrices of the bones' world matrices in the bind pose, one per bone. */
    var boneInverses: Array<Matrix4> = boneInverses

    /**
     * The offset of each bone from its bind pose, written by [update] as 16 floats per bone in column-major
     * order. [init] reallocates it, and [computeBoneTexture] replaces it with the data of [boneTexture].
     */
    var boneMatrices: FloatArray = FloatArray(0)
        private set

    /**
     * The texture that holds [boneMatrices] for the renderer, created by [computeBoneTexture], or null before
     * or after [dispose].
     */
    var boneTexture: Float32DataTexture? = null
        private set

    /** UUIDs of the bones read by [deserialize] that have not been found yet, or null when there are none. */
    internal var pendingBoneUuids: Array<String?>? = null

    init {
        init()
    }

    /**
     * Initializes the skeleton. Allocates [boneMatrices] and computes [boneInverses] when there are none. The
     * constructor calls it; call it again after replacing [bones].
     */
    fun init() {
        val bones = bones
        boneMatrices = FloatArray(bones.size * 16)
        // calculate inverse bone matrices if necessary
        if (boneInverses.isEmpty()) {
            calculateInverses()
        } else {
            // handle special case
            if (bones.size != boneInverses.size) {
                Logger.w(tag = "engine:core/objects/Skeleton") {
                    "Skeleton: Number of inverse bone matrices does not match amount of bones."
                }
                boneInverses = Array(bones.size) { Matrix4() }
            }
        }
    }

    /** Computes [boneInverses] from the current world matrices of the bones. */
    fun calculateInverses() {
        boneInverses = Array(bones.size) { Matrix4().copy(bones[it].matrixWorld).invert() }
    }

    /** Resets the skeleton to its bind pose, setting the transforms of the bones from [boneInverses]. */
    fun pose() {
        // recover the bind-time world matrices
        for (i in bones.indices) {
            bones[i].matrixWorld.copy(boneInverses[i]).invert()
        }
        // compute the local matrices, positions, rotations and scales
        for (bone in bones) {
            val parent = bone.parent
            if (parent is Bone) {
                bone.matrix.copy(parent.matrixWorld).invert()
                bone.matrix.multiply(bone.matrixWorld)
            } else {
                bone.matrix.copy(bone.matrixWorld)
            }
            bone.matrix.decompose(bone.position, bone.quaternion, bone.scale)
        }
    }

    /**
     * Writes the offset of each bone from its bind pose to [boneMatrices], from the current world matrices
     * of the bones. The renderer calls it every frame.
     */
    fun update() {
        val bones = bones
        val boneInverses = boneInverses
        val boneMatrices = boneMatrices
        // flatten bone matrices to array
        for (i in bones.indices) {
            // compute the offset between the current and the original transform
            offsetMatrix.multiplyMatrices(bones[i].matrixWorld, boneInverses[i])
            val elements = offsetMatrix.elements
            for (j in 0 until 16) boneMatrices[i * 16 + j] = elements[j].toFloat()
        }
        boneTexture?.markUpdated()
    }

    /** Returns a new skeleton with the same bones and inverse matrices. */
    fun clone(): Skeleton = Skeleton(bones, boneInverses)

    /**
     * Creates [boneTexture], a square RGBA float texture of four texels per bone, and makes its data the
     * new [boneMatrices], keeping their current values. Returns this skeleton.
     */
    fun computeBoneTexture(): Skeleton {
        // layout (1 matrix = 4 pixels)
        //      RGBA RGBA RGBA RGBA (=> column1, column2, column3, column4)
        //  with  8x8  pixel texture max   16 bones * 4 pixels =  (8 * 8)
        //       16x16 pixel texture max   64 bones * 4 pixels = (16 * 16)
        //       32x32 pixel texture max  256 bones * 4 pixels = (32 * 32)
        //       64x64 pixel texture max 1024 bones * 4 pixels = (64 * 64)
        var size = sqrt(bones.size * 4.0) // 4 pixels needed for 1 matrix
        size = ceil(size / 4) * 4
        size = max(size, 4.0)
        val textureSize = size.toInt()
        val boneMatrices = FloatArray(textureSize * textureSize * 4) // 4 floats per RGBA pixel
        this.boneMatrices.copyInto(boneMatrices) // copy current values
        val boneTexture = Float32DataTexture(boneMatrices, textureSize, textureSize, TextureFormat.RGBA)
        boneTexture.markUpdated()
        this.boneMatrices = boneMatrices
        this.boneTexture = boneTexture
        return this
    }

    /** Returns the first bone called [name], or null when there is none. */
    fun getBoneByName(name: String): Bone? = bones.firstOrNull { it.name == name }

    /** Releases the renderer resources of [boneTexture] and forgets it. */
    fun dispose() {
        boneTexture?.let {
            it.dispose()
            boneTexture = null
        }
    }

    override fun serialize(): ObjectNode = ObjectNode(
        "Skeleton",
        listOf(
            ValueNode("uuid", uuid),
            ValueNode("bones", Array(bones.size) { bones[it].uuid }),
            ValueNode("boneInverses", DoubleArray(boneInverses.size * 16).also { array ->
                boneInverses.forEachIndexed { i, matrix -> matrix.toArray(array, i * 16) }
            }),
        ),
    )

    override fun deserialize(node: SerializedNode) {
        val o = ObjectNode.of(node)
        uuid = o.read("uuid", uuid)
        val uuids = o.strings("bones") ?: emptyArray()
        val inverses = o.doubles("boneInverses") ?: DoubleArray(0)
        bones = Array(uuids.size) { Bone().also { bone -> bone.uuid = uuids[it] } }
        boneInverses = Array(minOf(uuids.size, inverses.size / 16)) { Matrix4().fromArray(inverses, it * 16) }
        pendingBoneUuids = if (uuids.isEmpty()) null else Array(uuids.size) { uuids[it] }
        init()
    }

    /** Replaces the placeholder bones of [pendingBoneUuids] with the objects of [root] that are bones with their UUIDs. */
    internal fun resolveBones(root: Object3D) {
        val pending = pendingBoneUuids ?: return
        root.traverse { node ->
            if (node !is Bone) return@traverse
            val index = pending.indexOf(node.uuid)
            if (index >= 0) {
                bones[index] = node
                pending[index] = null
            }
        }
        if (pending.all { it == null }) pendingBoneUuids = null
    }

    private companion object {
        val offsetMatrix = Matrix4()
    }
}
