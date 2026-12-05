package com.aitorgf.threekt.objects

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Intersection
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.core.Raycaster
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.math.*
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport
import kotlin.js.JsName

/**
 * A mesh that has a [Skeleton] that can then be used to animate the vertices of the geometry with skinning
 * animation. The geometry needs `skinIndex` and `skinWeight` attributes with four components per vertex.
 *
 * ```kotlin
 * val mesh = SkinnedMesh(geometry, material)
 * mesh.add(bones[0])
 * mesh.bind(Skeleton(bones))
 * ```
 *
 * Threekt deviations:
 * - [bindMode] takes a [BindMode] instead of a string constant, so there is no warning for unknown modes.
 * - [skeleton] is null until [bind] is called.
 * - [applyBoneTransform] takes a [Vector3], and [applyBoneTransformVector4] a [Vector4], because Three.js
 *   checks `isVector4` at run time.
 * - The serialized mesh contains its skeleton. [deserialize] restores it, and once `Object3D.deserialize()`
 *   has restored the tree, the bones are found by UUID and skinned meshes whose skeletons have the same UUID
 *   share one skeleton, as `ObjectLoader` does.
 * - The renderer does not apply the skeleton yet, so the mesh is drawn in its bind pose. Bounds, raycasting
 *   and [getVertexPosition] already follow the bones.
 */
@JsExport
open class SkinnedMesh(
    geometry: BufferGeometry = BufferGeometry(),
    material: Material = MeshBasicMaterial(),
) : Mesh(geometry, material) {
    /**
     * How a skinned mesh relates to the world space of its [Skeleton], replacing the `AttachedBindMode` and
     * `DetachedBindMode` string constants of Three.js.
     */
    enum class BindMode {
        /** The skinned mesh shares the same world space as the skeleton. */
        Attached,

        /**
         * The skinned mesh does not share the same world space as the skeleton. This is useful when a skeleton
         * is shared across multiple skinned meshes.
         */
        Detached,
    }

    /** How the mesh relates to the world space of its skeleton. */
    var bindMode: BindMode = BindMode.Attached

    /** The base matrix that is used for the bound bone transforms. */
    val bindMatrix = Matrix4()

    /** The inverse of [bindMatrix], updated by [updateMatrixWorld]. */
    val bindMatrixInverse = Matrix4()

    /** The skeleton that animates the mesh, set by [bind], or null before. */
    var skeleton: Skeleton? = null

    /**
     * The bounding box of the skinned mesh in its current pose, computed by [computeBoundingBox], or null
     * before. Used for raycasting.
     */
    var boundingBox: Box3? = null

    /**
     * The bounding sphere of the skinned mesh in its current pose, computed by [computeBoundingSphere], or
     * null before. Used for raycasting and view frustum culling.
     */
    var boundingSphere: Sphere? = null

    /**
     * Computes [boundingBox] from the positions of the vertices in the current pose. It needs to be called
     * again when the pose changes the bounds.
     */
    fun computeBoundingBox() {
        val geometry = geometry
        val boundingBox = boundingBox ?: Box3().also { boundingBox = it }
        boundingBox.makeEmpty()
        val positionAttribute = geometry.getAttribute("position") ?: return
        for (i in 0 until positionAttribute.count) {
            getVertexPosition(i, vertex)
            boundingBox.expandByPoint(vertex)
        }
    }

    /**
     * Computes [boundingSphere] from the positions of the vertices in the current pose. It needs to be
     * called again when the pose changes the bounds.
     */
    fun computeBoundingSphere() {
        val geometry = geometry
        val boundingSphere = boundingSphere ?: Sphere().also { boundingSphere = it }
        boundingSphere.makeEmpty()
        val positionAttribute = geometry.getAttribute("position") ?: return
        for (i in 0 until positionAttribute.count) {
            getVertexPosition(i, vertex)
            boundingSphere.expandByPoint(vertex)
        }
    }

    /**
     * Copies [source] as [Mesh.copy] does, and when it is a skinned mesh, also its bind mode and matrices,
     * the bounds, and its skeleton, which is shared. Returns this mesh.
     */
    override fun copy(source: Object3D, recursive: Boolean): SkinnedMesh {
        super.copy(source, recursive)
        if (source is SkinnedMesh) {
            bindMode = source.bindMode
            bindMatrix.copy(source.bindMatrix)
            bindMatrixInverse.copy(source.bindMatrixInverse)
            skeleton = source.skeleton
            boundingBox = source.boundingBox?.copy()
            boundingSphere = source.boundingSphere?.copy()
        }
        return this
    }

    override fun clone(recursive: Boolean): SkinnedMesh = SkinnedMesh(geometry, material).copy(this, recursive)

    /**
     * Adds the triangles hit by the ray of [raycaster] in the current pose, after rejecting meshes whose
     * [boundingSphere] and [boundingBox] the ray misses.
     */
    override fun raycast(raycaster: Raycaster, intersects: MutableList<Intersection>): Boolean {
        val matrixWorld = matrixWorld
        // test with bounding sphere in world space
        if (boundingSphere == null) computeBoundingSphere()
        sphere.copy(boundingSphere!!)
        sphere.applyMatrix4(matrixWorld)
        if (!raycaster.ray.intersectsSphere(sphere)) return true
        // convert ray to local space of skinned mesh
        inverseMatrix.copy(matrixWorld).invert()
        ray.copy(raycaster.ray).applyMatrix4(inverseMatrix)
        // test with bounding box in local space
        val boundingBox = boundingBox
        if (boundingBox != null && !ray.intersectsBox(boundingBox)) return true
        // test for intersections with geometry
        computeIntersections(raycaster, intersects, ray)
        return true
    }

    /**
     * Writes the position of vertex [index] to [target], with the morph targets and the bone transforms of
     * the current pose applied, and returns it.
     */
    override fun getVertexPosition(index: Int, target: Vector3): Vector3 {
        super.getVertexPosition(index, target)
        applyBoneTransform(index, target)
        return target
    }

    /**
     * Binds [skeleton] to the mesh. [bindMatrix] is the base transform of the bones; when null, the world
     * matrix of the mesh is used and the inverse bone matrices of the skeleton are computed from the current
     * pose.
     */
    fun bind(skeleton: Skeleton, bindMatrix: Matrix4? = null) {
        this.skeleton = skeleton
        var matrix = bindMatrix
        if (matrix == null) {
            updateMatrixWorld(true)
            skeleton.calculateInverses()
            matrix = matrixWorld
        }
        this.bindMatrix.copy(matrix)
        bindMatrixInverse.copy(matrix).invert()
    }

    /** Resets the skeleton to its bind pose with [Skeleton.pose]. Requires a skeleton. */
    fun pose() {
        checkNotNull(skeleton) { "SkinnedMesh: Bind a skeleton first." }.pose()
    }

    /** Scales the `skinWeight` attribute of the geometry so that the weights of each vertex add up to one. */
    fun normalizeSkinWeights() {
        val vector = Vector4()
        val skinWeight = geometry.getAttribute("skinWeight") ?: return
        for (i in 0 until skinWeight.count) {
            CoreMutableVector.fromBufferAttribute(vector, skinWeight, i)
            val scale = 1.0 / vector.manhattanLength()
            if (scale != Double.POSITIVE_INFINITY) {
                vector.multiplyScalar(scale)
            } else {
                vector.set(1.0, 0.0, 0.0, 0.0) // do something reasonable
            }
            skinWeight.setXYZW(i, vector.x, vector.y, vector.z, vector.w)
        }
    }

    /** Updates the world matrix as [Object3D.updateMatrixWorld] does, then [bindMatrixInverse] for [bindMode]. */
    override fun updateMatrixWorld(force: Boolean) {
        super.updateMatrixWorld(force)
        when (bindMode) {
            BindMode.Attached -> bindMatrixInverse.copy(matrixWorld).invert()
            BindMode.Detached -> bindMatrixInverse.copy(bindMatrix).invert()
        }
    }

    /**
     * Applies the bone transforms of the current pose to [target], the position of vertex [index] in the
     * bind pose, and returns it. Requires a skeleton and the `skinIndex` and `skinWeight` attributes.
     */
    fun applyBoneTransform(index: Int, target: Vector3): Vector3 {
        baseVector.set(target.x, target.y, target.z, 1.0)
        target.set(0.0, 0.0, 0.0)
        accumulate(index)
        target.set(accumulated.x, accumulated.y, accumulated.z)
        return target.applyMatrix4(bindMatrixInverse)
    }

    /**
     * Applies the bone transforms of the current pose to the homogeneous [target] of vertex [index], keeping
     * its `w`, and returns it. From JavaScript, call it as `applyBoneTransformVector4()`.
     */
    @JsName("applyBoneTransformVector4")
    fun applyBoneTransform(index: Int, target: Vector4): Vector4 {
        baseVector.copy(target)
        accumulate(index)
        target.copy(accumulated)
        // ensure the homogenous coordinate remains unchanged after vector operations
        target.w = baseVector.w
        return target.applyMatrix4(bindMatrixInverse)
    }

    /** Sums into [accumulated] the [baseVector] transformed by each bone of vertex [index], by its weight. */
    private fun accumulate(index: Int) {
        val skeleton = checkNotNull(skeleton) { "SkinnedMesh: Bind a skeleton first." }
        val geometry = geometry
        CoreMutableVector.fromBufferAttribute(skinIndex, geometry.getAttribute("skinIndex")!!, index)
        CoreMutableVector.fromBufferAttribute(skinWeight, geometry.getAttribute("skinWeight")!!, index)
        accumulated.set(0.0, 0.0, 0.0, 0.0)
        baseVector.applyMatrix4(bindMatrix)
        for (i in 0 until 4) {
            val weight = skinWeight[i]
            if (weight != 0.0) {
                val boneIndex = skinIndex[i].toInt()
                matrix4.multiplyMatrices(skeleton.bones[boneIndex].matrixWorld, skeleton.boneInverses[boneIndex])
                accumulated.addScaledVector(vector4.copy(baseVector).applyMatrix4(matrix4), weight)
            }
        }
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("bindMode", bindMode.name),
        ValueNode("bindMatrix", bindMatrix.toArray()),
        skeleton?.let { ObjectNode.property("skeleton", it.serialize()) },
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        bindMode = o.enum("bindMode", bindMode)
        o.doubles("bindMatrix")?.let { bindMatrix.fromArray(it) }
        bindMatrixInverse.copy(bindMatrix).invert()
        skeleton = o.objects("skeleton").firstOrNull()?.let { SerializableTypes.restore(it, skeleton) { Skeleton() } }
    }

    /**
     * Shares the skeleton of the first skinned mesh of [root] whose skeleton has the same UUID, as Three.js
     * keeps one skeleton per UUID, and replaces its placeholder bones with the bones of [root].
     */
    override fun resolveReferences(root: Object3D) {
        val skeleton = skeleton ?: return
        if (skeleton.pendingBoneUuids == null) return
        var shared: Skeleton? = null
        root.traverse {
            if (shared == null && it is SkinnedMesh && it.skeleton?.uuid == skeleton.uuid) shared = it.skeleton
        }
        val resolved = shared ?: skeleton
        this.skeleton = resolved
        resolved.resolveBones(root)
    }

    private val vertex = Vector3()

    private companion object {
        val baseVector = Vector4()
        val skinIndex = Vector4()
        val skinWeight = Vector4()
        val vector4 = Vector4()
        val accumulated = Vector4()
        val matrix4 = Matrix4()
        val sphere = Sphere()
        val inverseMatrix = Matrix4()
        val ray = Ray()
    }
}
