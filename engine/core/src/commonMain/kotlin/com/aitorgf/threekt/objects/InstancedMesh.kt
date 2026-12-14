package com.aitorgf.threekt.objects

import com.aitorgf.threekt.core.*
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.math.Box3
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.Sphere
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Float32DataTexture
import com.aitorgf.threekt.textures.TextureFormat
import kotlin.js.JsExport

/**
 * A [Mesh] drawn [count] times in one call, each instance with its own transform and optional color, as
 * Three.js `InstancedMesh`. Instance transforms are applied before the object's own world transform.
 * After changing matrices or colors through the setters, call [InstancedBufferAttribute.markUpdated] on
 * [instanceMatrix] or [instanceColor] so the renderer uploads them. Instanced morph targets are not
 * supported yet.
 */
@JsExport
class InstancedMesh(
    geometry: BufferGeometry,
    material: Material,
    /** Maximum number of instances, which sizes [instanceMatrix]. */
    maxCount: Int,
) : Mesh(geometry, material) {
    /** Column-major transform of each instance, 16 floats per instance. Initialized to identity. */
    val instanceMatrix = InstancedBufferAttribute(FloatArray(maxCount * 16), 16)

    /**
     * Color of each instance, created by the first [setColorAt] with white for the other instances, or
     * null when no color has been set. The colors multiply the material color.
     */
    var instanceColor: InstancedBufferAttribute? = null
        private set

    /** Number of instances drawn. Can be lowered below the initial count without reallocating. */
    var count = maxCount

    /** Box around all instances in local space, computed by [computeBoundingBox], or null before. */
    var boundingBox: Box3? = null
        private set

    /** Sphere around all instances in local space, computed by [computeBoundingSphere], or null before. */
    var boundingSphere: Sphere? = null
        private set

    private val instanceLocalMatrix = Matrix4()

    init {
        for (i in 0 until maxCount) setMatrixAt(i, instanceLocalMatrix)
    }

    /** Computes [boundingBox] from the geometry's box transformed by every instance matrix. */
    fun computeBoundingBox() {
        val box = boundingBox ?: Box3().also { boundingBox = it }
        if (geometry.boundingBox == null) geometry.computeBoundingBox()
        val geometryBox = geometry.boundingBox!!
        val instanceBox = Box3()
        box.makeEmpty()
        for (i in 0 until count) {
            getMatrixAt(i, instanceLocalMatrix)
            instanceBox.copy(geometryBox).applyMatrix4(instanceLocalMatrix)
            box.union(instanceBox)
        }
    }

    /** Computes [boundingSphere] from the geometry's sphere transformed by every instance matrix. */
    fun computeBoundingSphere() {
        val sphere = boundingSphere ?: Sphere().also { boundingSphere = it }
        if (geometry.boundingSphere == null) geometry.computeBoundingSphere()
        val geometrySphere = geometry.boundingSphere!!
        val instanceSphere = Sphere()
        sphere.makeEmpty()
        for (i in 0 until count) {
            getMatrixAt(i, instanceLocalMatrix)
            instanceSphere.copy(geometrySphere).applyMatrix4(instanceLocalMatrix)
            sphere.union(instanceSphere)
        }
    }

    /** Copies the color of instance [index] into [color] and returns it. Requires [instanceColor]. */
    fun getColorAt(index: Int, color: Color): Color {
        val colors = requireNotNull(instanceColor) { "No instance colors have been set." }.array
        return color.set(colors[index * 3].toDouble(), colors[index * 3 + 1].toDouble(), colors[index * 3 + 2].toDouble())
    }

    /** Copies the transform of instance [index] into [matrix] and returns it. */
    fun getMatrixAt(index: Int, matrix: Matrix4): Matrix4 {
        val elements = matrix.elements
        val array = instanceMatrix.array
        for (i in 0 until 16) elements[i] = array[index * 16 + i].toDouble()
        return matrix
    }

    /** Sets the color of instance [index], creating [instanceColor] on first use. */
    fun setColorAt(index: Int, color: Color) {
        val colors = instanceColor ?: InstancedBufferAttribute(FloatArray(instanceMatrix.count * 3) { 1f }, 3)
            .also { instanceColor = it }
        colors.array[index * 3] = color.r.toFloat()
        colors.array[index * 3 + 1] = color.g.toFloat()
        colors.array[index * 3 + 2] = color.b.toFloat()
    }

    /** Per-instance morph weights. Call [Float32DataTexture.markUpdated] after writing a batch. */
    var morphTexture: Float32DataTexture? = null
        private set

    /** Writes the weights of [mesh] into instance [index], allocating a texture on the first write. */
    fun setMorphAt(index: Int, mesh: Mesh) {
        val influences = requireNotNull(mesh.morphTargetInfluences)
        val width = influences.size + 1
        require(index in 0 until instanceMatrix.count && influences.size == morphTargetInfluences?.size)
        val texture = morphTexture ?: Float32DataTexture(
            FloatArray(width * instanceMatrix.count), width, instanceMatrix.count, TextureFormat.Red,
        ).also { morphTexture = it }
        require(texture.width == width)
        val offset = index * width
        texture.data[offset] = if (geometry.morphTargetsRelative) 1f else (1.0 - influences.sum()).toFloat()
        for (i in influences.indices) texture.data[offset + i + 1] = influences[i].toFloat()
    }

    /** Copies instance [index]'s morph weights into [mesh]. */
    fun getMorphAt(index: Int, mesh: Mesh) {
        val texture = requireNotNull(morphTexture)
        val influences = requireNotNull(mesh.morphTargetInfluences)
        require(index in 0 until texture.height && influences.size + 1 == texture.width)
        val offset = index * texture.width + 1
        for (i in influences.indices) influences[i] = texture.data[offset + i].toDouble()
    }

    /** Sets the transform of instance [index]. */
    fun setMatrixAt(index: Int, matrix: Matrix4) {
        val elements = matrix.elements
        val array = instanceMatrix.array
        for (i in 0 until 16) array[index * 16 + i] = elements[i].toFloat()
    }

    /**
     * Copies the instance transforms, colors, count and bounds of [source] when it is an instanced mesh with
     * the same capacity, in addition to what [Mesh.copy] copies. Returns this mesh.
     */
    override fun copy(source: Object3D, recursive: Boolean): InstancedMesh {
        super.copy(source, recursive)
        if (source is InstancedMesh) {
            source.instanceMatrix.array.copyInto(instanceMatrix.array, endIndex = minOf(source.instanceMatrix.array.size, instanceMatrix.array.size))
            instanceMatrix.markUpdated()
            instanceColor = source.instanceColor?.clone()
            morphTexture = source.morphTexture?.let {
                Float32DataTexture(it.data.copyOf(), it.width, it.height, it.format)
            }
            count = source.count
            boundingBox = source.boundingBox?.copy()
            boundingSphere = source.boundingSphere?.copy()
        }
        return this
    }

    override fun clone(recursive: Boolean): InstancedMesh =
        InstancedMesh(geometry, material, instanceMatrix.count).copy(this, recursive)

    /**
     * Adds the hits of every instance, each tagged with its [Intersection.instanceId] and reported for this
     * mesh, after rejecting meshes whose instance bounding sphere the ray misses.
     */
    override fun raycast(raycaster: Raycaster, intersects: MutableList<Intersection>): Boolean {
        val matrixWorld = matrixWorld
        raycastMesh.geometry = geometry
        raycastMesh.material = material
        raycastMesh.materials = materials
        if (boundingSphere == null) computeBoundingSphere()
        raycastSphere.copy(boundingSphere!!).applyMatrix4(matrixWorld)
        if (!raycaster.ray.intersectsSphere(raycastSphere)) return true
        for (instanceId in 0 until count) {
            getMatrixAt(instanceId, instanceLocalMatrix)
            raycastMesh.matrixWorld.multiplyMatrices(matrixWorld, instanceLocalMatrix)
            raycastMesh.raycast(raycaster, instanceIntersects)
            for (intersect in instanceIntersects) {
                intersect.instanceId = instanceId
                intersect.obj = this
                intersects.add(intersect)
            }
            instanceIntersects.clear()
        }
        return true
    }

    private companion object {
        val raycastMesh = Mesh()
        val raycastSphere = Sphere()
        val instanceIntersects = mutableListOf<Intersection>()
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("count", count),
        ObjectNode.property("instanceMatrix", instanceMatrix.serialize()),
        ObjectNode.property("instanceColor", instanceColor?.serialize()),
        ObjectNode.property("morphTexture", morphTexture?.serialize()),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        o.objects("instanceMatrix").firstOrNull()?.let { instanceMatrix.deserialize(it) }
        instanceColor = SerializableTypes.restore(o.objects("instanceColor").firstOrNull(), instanceColor)
        morphTexture = SerializableTypes.restore(o.objects("morphTexture").firstOrNull(), morphTexture)
        count = o.read("count", count)
        boundingBox = null
        boundingSphere = null
    }
}
