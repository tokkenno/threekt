@file:OptIn(RendererApi::class)

package com.aitorgf.threekt.objects

import com.aitorgf.threekt.cameras.ArrayCamera
import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.core.*
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.math.*
import com.aitorgf.threekt.math.color.ColorManagement
import com.aitorgf.threekt.renderers.Renderer
import com.aitorgf.threekt.renderers.RendererApi
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Float32DataTexture
import com.aitorgf.threekt.textures.TextureFormat
import com.aitorgf.threekt.textures.Uint32DataTexture
import kotlin.js.JsExport
import kotlin.js.JsName
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/**
 * A special version of a mesh with multi draw batch rendering support. Use this class if you have to render a
 * large number of objects with the same material but with different geometries or world transformations.
 * Using a batched mesh helps you reduce the number of draw calls and thus improves the overall rendering
 * performance in your application.
 *
 * ```kotlin
 * val box = BoxGeometry(1.0, 1.0, 1.0)
 * val sphere = SphereGeometry(1.0, 12, 12)
 * val material = MeshBasicMaterial(Color.fromHex(0x00ff00))
 *
 * // initialize and add geometries into the batched mesh
 * val batchedMesh = BatchedMesh(10, 5000, 10000, material)
 * val boxGeometryId = batchedMesh.addGeometry(box)
 * val sphereGeometryId = batchedMesh.addGeometry(sphere)
 *
 * // create instances of those geometries
 * val boxInstancedId1 = batchedMesh.addInstance(boxGeometryId)
 * val boxInstancedId2 = batchedMesh.addInstance(boxGeometryId)
 * val sphereInstancedId1 = batchedMesh.addInstance(sphereGeometryId)
 * val sphereInstancedId2 = batchedMesh.addInstance(sphereGeometryId)
 *
 * // position the geometries
 * batchedMesh.setMatrixAt(boxInstancedId1, boxMatrix1)
 * batchedMesh.setMatrixAt(boxInstancedId2, boxMatrix2)
 * batchedMesh.setMatrixAt(sphereInstancedId1, sphereMatrix1)
 * batchedMesh.setMatrixAt(sphereInstancedId2, sphereMatrix2)
 *
 * scene.add(batchedMesh)
 * ```
 *
 * Threekt deviations:
 * - Invalid ids and exhausted capacity throw [IllegalArgumentException] or [IllegalStateException] instead
 *   of `Error`.
 * - [setColorAt] and [getColorAt] take a [Color], and their `Vector4` overloads, called
 *   `setColorAtVector4()` and `getColorAtVector4()` from JavaScript, also set and read the alpha.
 * - [getGeometryRangeAt] fills a [GeometryRange] instead of a plain object, and [customSort] receives an
 *   array of [DrawItem]s that it sorts in place.
 * - [dispose] releases the renderer resources of the geometry and the textures but keeps them, so that the
 *   mesh can be drawn again.
 * - The merged draw lists and the previous matrices texture, which only the WebGPU renderer uses, are not
 *   ported.
 * - The serialized mesh keeps its geometry, instances and textures; [deserialize] requires the same
 *   capacities, which the registered factory takes from the node.
 *
 * @param maxInstanceCount The maximum number of individual instances planned to be added and rendered.
 * @param maxVertexCount The maximum number of vertices to be used by all unique geometries.
 * @param maxIndexCount The maximum number of indices to be used by all unique geometries.
 * @param material The mesh material.
 */
@JsExport
class BatchedMesh(
    maxInstanceCount: Int,
    maxVertexCount: Int,
    maxIndexCount: Int = maxVertexCount * 2,
    material: Material = MeshBasicMaterial(),
) : Mesh(BufferGeometry(), material) {
    /**
     * An instance to draw, as [customSort] receives it: the [start] and [count] of its geometry, in bytes and
     * indices for indexed geometries, its depth [z] along the camera direction, and its instance [index].
     */
    class DrawItem(var start: Int, var count: Int, var z: Double, var index: Int)

    /** The range of a geometry in the shared buffers, as returned by [getGeometryRangeAt]. */
    class GeometryRange {
        /** The first vertex of the geometry. */
        var vertexStart = -1

        /** The number of vertices of the geometry. */
        var vertexCount = -1

        /** The number of vertices reserved for the geometry. */
        var reservedVertexCount = -1

        /** The first index of the geometry, or -1 without an index. */
        var indexStart = -1

        /** The number of indices of the geometry, or -1 without an index. */
        var indexCount = -1

        /** The number of indices reserved for the geometry, or -1 without an index. */
        var reservedIndexCount = -1

        /** The first index, or vertex without an index, that is drawn. */
        var start = -1

        /** The number of indices, or vertices without an index, that are drawn. */
        var count = -1
    }



    /**
     * When set to true, the individual objects of a batch are frustum culled.
     */
    var perObjectFrustumCulled = true

    /**
     * When set to true, the individual objects of a batch are sorted to improve overdraw-related artifacts.
     * If the material is marked as "transparent" objects are rendered back to front and if not then they are
     * rendered front to back.
     */
    var sortObjects = true

    /** The bounding box of all instances, computed by [computeBoundingBox], or null before. */
    var boundingBox: Box3? = null

    /** The bounding sphere of all instances, computed by [computeBoundingSphere], or null before. */
    var boundingSphere: Sphere? = null

    /**
     * Takes a sort function that is run before render, receiving the instances to draw and the camera. It
     * must sort the array in place. When null, [sortObjects] sorts by depth.
     */
    var customSort: ((list: Array<DrawItem>, camera: Camera) -> Unit)? = null

    private var instanceInfo = mutableListOf<BatchedInstanceInfo>()
    private var geometryInfo = mutableListOf<BatchedGeometryInfo>()
    private var availableInstanceIds = mutableListOf<Int>()
    private var availableGeometryIds = mutableListOf<Int>()
    private var nextIndexStart = 0
    private var nextVertexStart = 0
    private var geometryCount = 0
    private var visibilityChanged = true
    private var geometryInitialized = false

    /** The maximum number of individual instances that can be stored in the batch. */
    var maxInstanceCount: Int = maxInstanceCount
        private set
    private var maxVertexCount = maxVertexCount
    private var maxIndexCount = maxIndexCount

    /** The byte offset of each draw of the last [onBeforeRender] or [onBeforeShadow], for the renderer. */
    @RendererApi
    var multiDrawStarts = IntArray(maxInstanceCount)
        private set

    /** The number of indices, or vertices, of each draw, for the renderer. */
    @RendererApi
    var multiDrawCounts = IntArray(maxInstanceCount)
        private set

    /** The number of draws in [multiDrawStarts] and [multiDrawCounts]. */
    @RendererApi
    var multiDrawCount = 0
        private set

    private var multiDrawBytesPerElement = 1

    /** The matrices of the instances, four RGBA float texels each, which the shaders read. */
    @RendererApi
    var matricesTexture: Float32DataTexture = createMatricesTexture(maxInstanceCount)
        private set

    /** The instance id of each draw, which the shaders read by draw id. */
    @RendererApi
    var indirectTexture: Uint32DataTexture = createIndirectTexture(maxInstanceCount)
        private set

    /** The colors of the instances, created by the first [setColorAt], or null before. */
    @RendererApi
    var colorsTexture: Float32DataTexture? = null
        private set

    /** The number of instances in use, excluding deleted ones. */
    val instanceCount: Int get() = instanceInfo.size - availableInstanceIds.size

    /** The number of vertices not used by any geometry yet. */
    val unusedVertexCount: Int get() = maxVertexCount - nextVertexStart

    /** The number of indices not used by any geometry yet. */
    val unusedIndexCount: Int get() = maxIndexCount - nextIndexStart

    private fun initColorsTexture() {
        val size = ceil(sqrt(maxInstanceCount.toDouble())).toInt()
        val colorsArray = FloatArray(size * size * 4) { 1f }
        val colorsTexture = Float32DataTexture(colorsArray, size, size, TextureFormat.RGBA)
        colorsTexture.colorSpace = ColorManagement.workingColorSpace
        this.colorsTexture = colorsTexture
    }

    private fun initializeGeometry(reference: BufferGeometry) {
        val geometry = geometry
        val maxVertexCount = maxVertexCount
        val maxIndexCount = maxIndexCount
        if (!geometryInitialized) {
            for (attributeName in reference.attributeNames) {
                val srcAttribute = reference.getAttribute(attributeName)!!
                val itemSize = srcAttribute.itemSize
                val dstAttribute = srcAttribute.createEmpty(maxVertexCount * itemSize, itemSize, srcAttribute.normalized)
                geometry.setAttribute(attributeName, dstAttribute)
            }
            if (reference.getIndex() != null) {
                val index = if (maxVertexCount > 65535) {
                    Uint32BufferAttribute(IntArray(maxIndexCount), 1)
                } else {
                    Uint16BufferAttribute(ShortArray(maxIndexCount), 1)
                }
                geometry.setIndex(index)
            }
            geometryInitialized = true
        }
    }

    /** Make sure the geometry is compatible with the existing combined geometry attributes. */
    private fun validateGeometry(geometry: BufferGeometry) {
        // check to ensure the geometries are using consistent attributes and indices
        val batchGeometry = this.geometry
        require((geometry.getIndex() != null) == (batchGeometry.getIndex() != null)) {
            "BatchedMesh: All geometries must consistently have \"index\"."
        }
        for (attributeName in batchGeometry.attributeNames) {
            require(geometry.hasAttribute(attributeName)) {
                "BatchedMesh: Added geometry missing \"$attributeName\". All geometries must have consistent attributes."
            }
            val srcAttribute = geometry.getAttribute(attributeName)!!
            val dstAttribute = batchGeometry.getAttribute(attributeName)!!
            require(srcAttribute.itemSize == dstAttribute.itemSize && srcAttribute.normalized == dstAttribute.normalized) {
                "BatchedMesh: Added geometry attribute \"$attributeName\" has an inconsistent itemSize or normalized value."
            }
        }
    }

    /** Throws [IllegalArgumentException] when [instanceId] is out of range or has been deleted. */
    fun validateInstanceId(instanceId: Int) {
        val instanceInfo = instanceInfo
        require(instanceId >= 0 && instanceId < instanceInfo.size && instanceInfo[instanceId].active) {
            "BatchedMesh: Invalid instanceId $instanceId. Instance is either out of range or has been deleted."
        }
    }

    /** Throws [IllegalArgumentException] when [geometryId] is out of range or has been deleted. */
    fun validateGeometryId(geometryId: Int) {
        val geometryInfoList = geometryInfo
        require(geometryId >= 0 && geometryId < geometryInfoList.size && geometryInfoList[geometryId].active) {
            "BatchedMesh: Invalid geometryId $geometryId. Geometry is either out of range or has been deleted."
        }
    }

    /** Sets [customSort] and returns this mesh. */
    fun setCustomSort(func: ((list: Array<DrawItem>, camera: Camera) -> Unit)?): BatchedMesh {
        customSort = func
        return this
    }

    /** Computes [boundingBox] around the bounding boxes of the active instances, in local space. */
    fun computeBoundingBox() {
        val boundingBox = boundingBox ?: Box3().also { boundingBox = it }
        val instanceInfo = instanceInfo
        boundingBox.makeEmpty()
        for (i in instanceInfo.indices) {
            if (!instanceInfo[i].active) continue
            val geometryId = instanceInfo[i].geometryIndex
            getMatrixAt(i, batchMatrix)
            getBoundingBoxAt(geometryId, batchBox)!!.applyMatrix4(batchMatrix)
            boundingBox.union(batchBox)
        }
    }

    /** Computes [boundingSphere] around the bounding spheres of the active instances, in local space. */
    fun computeBoundingSphere() {
        val boundingSphere = boundingSphere ?: Sphere().also { boundingSphere = it }
        val instanceInfo = instanceInfo
        boundingSphere.makeEmpty()
        for (i in instanceInfo.indices) {
            if (!instanceInfo[i].active) continue
            val geometryId = instanceInfo[i].geometryIndex
            getMatrixAt(i, batchMatrix)
            getBoundingSphereAt(geometryId, batchSphere)!!.applyMatrix4(batchMatrix)
            boundingSphere.union(batchSphere)
        }
    }

    /**
     * Adds a new instance of the geometry [geometryId], with an identity matrix and a white color, and
     * returns its id. Ids of deleted instances are reused first, lowest first. Throws
     * [IllegalStateException] when the batch is full.
     */
    fun addInstance(geometryId: Int): Int {
        val atCapacity = instanceInfo.size >= maxInstanceCount
        // ensure we're not over geometry
        check(!atCapacity || availableInstanceIds.isNotEmpty()) { "BatchedMesh: Maximum item count reached." }
        val instanceInfo = BatchedInstanceInfo(visible = true, active = true, geometryIndex = geometryId)
        val drawId: Int
        // Prioritize using previously freed instance ids
        if (availableInstanceIds.isNotEmpty()) {
            availableInstanceIds.sort()
            drawId = availableInstanceIds.removeAt(0)
            this.instanceInfo[drawId] = instanceInfo
        } else {
            drawId = this.instanceInfo.size
            this.instanceInfo.add(instanceInfo)
        }
        // update the matrix
        writeMatrix(batchMatrix.identity(), drawId)
        matricesTexture.markUpdated()
        // update the color
        colorsTexture?.let { colorsTexture ->
            writeColor(colorsTexture.data, drawId, 1.0, 1.0, 1.0, null)
            colorsTexture.markUpdated()
        }
        visibilityChanged = true
        return drawId
    }

    /**
     * Adds [geometry] to the batch and returns its id. [reservedVertexCount] and [reservedIndexCount] reserve
     * room for larger geometries set later with [setGeometryAt]; -1 reserves the size of [geometry]. Throws
     * [IllegalArgumentException] when the geometry is not compatible with the others or does not fit.
     */
    fun addGeometry(geometry: BufferGeometry, reservedVertexCount: Int = -1, reservedIndexCount: Int = -1): Int {
        initializeGeometry(geometry)
        validateGeometry(geometry)
        val geometryInfo = BatchedGeometryInfo()
        // update id
        val geometryInfoList = this.geometryInfo
        geometryInfo.vertexStart = nextVertexStart
        geometryInfo.reservedVertexCount =
            if (reservedVertexCount == -1) geometry.getAttribute("position")!!.count else reservedVertexCount
        val index = geometry.getIndex()
        if (index != null) {
            geometryInfo.indexStart = nextIndexStart
            geometryInfo.reservedIndexCount = if (reservedIndexCount == -1) index.count else reservedIndexCount
        }
        require(
            !(geometryInfo.indexStart != -1 && geometryInfo.indexStart + geometryInfo.reservedIndexCount > maxIndexCount ||
                geometryInfo.vertexStart + geometryInfo.reservedVertexCount > maxVertexCount),
        ) { "BatchedMesh: Reserved space request exceeds the maximum buffer size." }
        // update id
        val geometryId: Int
        if (availableGeometryIds.isNotEmpty()) {
            availableGeometryIds.sort()
            geometryId = availableGeometryIds.removeAt(0)
            geometryInfoList[geometryId] = geometryInfo
        } else {
            geometryId = geometryCount
            geometryCount++
            geometryInfoList.add(geometryInfo)
        }
        // update the geometry
        setGeometryAt(geometryId, geometry)
        // increment the next geometry position
        nextIndexStart = geometryInfo.indexStart + geometryInfo.reservedIndexCount
        nextVertexStart = geometryInfo.vertexStart + geometryInfo.reservedVertexCount
        return geometryId
    }

    /**
     * Replaces the geometry [geometryId] with [geometry], which must fit in the reserved space, and returns
     * the id.
     */
    fun setGeometryAt(geometryId: Int, geometry: BufferGeometry): Int {
        require(geometryId < geometryCount) { "BatchedMesh: Maximum geometry count reached." }
        validateGeometry(geometry)
        val batchGeometry = this.geometry
        val dstIndex = batchGeometry.getIndex()
        val hasIndex = dstIndex != null
        val srcIndex = geometry.getIndex()
        val geometryInfo = this.geometryInfo[geometryId]
        require(
            !(hasIndex && srcIndex!!.count > geometryInfo.reservedIndexCount ||
                geometry.getAttribute("position")!!.count > geometryInfo.reservedVertexCount),
        ) { "BatchedMesh: Reserved space not large enough for provided geometry." }
        // copy geometry buffer data over
        val vertexStart = geometryInfo.vertexStart
        val reservedVertexCount = geometryInfo.reservedVertexCount
        geometryInfo.vertexCount = geometry.getAttribute("position")!!.count
        for (attributeName in batchGeometry.attributeNames) {
            // copy attribute data
            val srcAttribute = geometry.getAttribute(attributeName)!!
            val dstAttribute = batchGeometry.getAttribute(attributeName)!!
            copyAttributeData(srcAttribute, dstAttribute, vertexStart)
            // fill the rest in with zeroes
            val itemSize = srcAttribute.itemSize
            for (i in srcAttribute.count until reservedVertexCount) {
                val index = vertexStart + i
                for (c in 0 until itemSize) {
                    dstAttribute.setComponent(index, c, 0.0)
                }
            }
            dstAttribute.markUpdated()
            dstAttribute.addUpdateRange(vertexStart * itemSize, reservedVertexCount * itemSize)
        }
        // copy index
        if (dstIndex != null) {
            val indexStart = geometryInfo.indexStart
            val reservedIndexCount = geometryInfo.reservedIndexCount
            geometryInfo.indexCount = srcIndex!!.count
            // copy index data over
            for (i in 0 until srcIndex.count) {
                dstIndex.setX(indexStart + i, vertexStart + srcIndex.getX(i))
            }
            // fill the rest in with zeroes
            for (i in srcIndex.count until reservedIndexCount) {
                dstIndex.setX(indexStart + i, vertexStart.toDouble())
            }
            dstIndex.markUpdated()
            dstIndex.addUpdateRange(indexStart, geometryInfo.reservedIndexCount)
        }
        // update the draw range
        geometryInfo.start = if (hasIndex) geometryInfo.indexStart else geometryInfo.vertexStart
        geometryInfo.count = if (hasIndex) geometryInfo.indexCount else geometryInfo.vertexCount
        // store the bounding boxes
        geometryInfo.boundingBox = geometry.boundingBox?.copy()
        geometryInfo.boundingSphere = geometry.boundingSphere?.copy()
        visibilityChanged = true
        return geometryId
    }

    /**
     * Deletes the geometry [geometryId] and the instances that use it, freeing the id for [addGeometry]. Its
     * space is reclaimed by [optimize]. Unknown ids are ignored. Returns this mesh.
     */
    fun deleteGeometry(geometryId: Int): BatchedMesh {
        val geometryInfoList = geometryInfo
        if (geometryId >= geometryInfoList.size || !geometryInfoList[geometryId].active) {
            return this
        }
        // delete any instances associated with this geometry
        val instanceInfo = instanceInfo
        for (i in instanceInfo.indices) {
            if (instanceInfo[i].active && instanceInfo[i].geometryIndex == geometryId) {
                deleteInstance(i)
            }
        }
        geometryInfoList[geometryId].active = false
        availableGeometryIds.add(geometryId)
        visibilityChanged = true
        return this
    }

    /** Deletes the instance [instanceId], freeing the id for [addInstance]. Returns this mesh. */
    fun deleteInstance(instanceId: Int): BatchedMesh {
        validateInstanceId(instanceId)
        instanceInfo[instanceId].active = false
        availableInstanceIds.add(instanceId)
        visibilityChanged = true
        return this
    }

    /**
     * Repacks the sub geometries to remove the space left by deleted geometries, so that new geometries can
     * use it. Returns this mesh.
     */
    fun optimize(): BatchedMesh {
        // track the next indices to copy data to
        var nextVertexStart = 0
        var nextIndexStart = 0
        // Iterate over all geometry ranges in order sorted from earliest in the geometry buffer to latest
        // in the geometry buffer. Because draw range objects can be reused there is no guarantee of their order.
        val geometryInfoList = geometryInfo
        val indices = geometryInfoList.indices.sortedBy { geometryInfoList[it].vertexStart }
        val geometry = geometry
        for (i in geometryInfoList.indices) {
            // if a geometry range is inactive then don't copy anything
            val geometryInfo = geometryInfoList[indices[i]]
            if (!geometryInfo.active) continue
            // if a geometry contains an index buffer then shift it, as well
            val index = geometry.index
            if (index != null) {
                if (geometryInfo.indexStart != nextIndexStart) {
                    val indexStart = geometryInfo.indexStart
                    val vertexStart = geometryInfo.vertexStart
                    val reservedIndexCount = geometryInfo.reservedIndexCount
                    // shift the index pointers based on how the vertex data will shift
                    // adjusting the index must happen first so the original vertex start value is available
                    val elementDelta = nextVertexStart - vertexStart
                    for (j in indexStart until indexStart + reservedIndexCount) {
                        index.writeRaw(j, index.readRaw(j) + elementDelta)
                    }
                    copyWithin(index, nextIndexStart, indexStart, indexStart + reservedIndexCount)
                    index.addUpdateRange(nextIndexStart, reservedIndexCount)
                    index.markUpdated()
                    geometryInfo.indexStart = nextIndexStart
                }
                nextIndexStart += geometryInfo.reservedIndexCount
            }
            // if a geometry needs to be moved then copy attribute data to overwrite unused space
            if (geometryInfo.vertexStart != nextVertexStart) {
                val vertexStart = geometryInfo.vertexStart
                val reservedVertexCount = geometryInfo.reservedVertexCount
                for (key in geometry.attributeNames) {
                    val attribute = geometry.getAttribute(key)!!
                    val itemSize = attribute.itemSize
                    copyWithin(attribute, nextVertexStart * itemSize, vertexStart * itemSize, (vertexStart + reservedVertexCount) * itemSize)
                    attribute.addUpdateRange(nextVertexStart * itemSize, reservedVertexCount * itemSize)
                    attribute.markUpdated()
                }
                geometryInfo.vertexStart = nextVertexStart
            }
            nextVertexStart += geometryInfo.reservedVertexCount
            geometryInfo.start = if (geometry.index != null) geometryInfo.indexStart else geometryInfo.vertexStart
        }
        this.nextIndexStart = nextIndexStart
        this.nextVertexStart = nextVertexStart
        visibilityChanged = true
        return this
    }

    /**
     * Copies the bounding box of the geometry [geometryId], computing it from its vertices the first time,
     * into [target] and returns it, or returns null when there is no such geometry.
     */
    fun getBoundingBoxAt(geometryId: Int, target: Box3): Box3? {
        if (geometryId >= geometryCount) return null
        // compute bounding box
        val geometry = geometry
        val geometryInfo = this.geometryInfo[geometryId]
        val boundingBox = geometryInfo.boundingBox ?: Box3().also { box ->
            val index = geometry.index
            val position = geometry.getAttribute("position")!!
            for (i in geometryInfo.start until geometryInfo.start + geometryInfo.count) {
                val iv = index?.getX(i)?.toInt() ?: i
                box.expandByPoint(CoreMutableVector.fromBufferAttribute(batchVector, position, iv))
            }
            geometryInfo.boundingBox = box
        }
        target.copy(boundingBox)
        return target
    }

    /**
     * Copies the bounding sphere of the geometry [geometryId], computing it from its vertices the first time,
     * into [target] and returns it, or returns null when there is no such geometry.
     */
    fun getBoundingSphereAt(geometryId: Int, target: Sphere): Sphere? {
        if (geometryId >= geometryCount) return null
        // compute bounding sphere
        val geometry = geometry
        val geometryInfo = this.geometryInfo[geometryId]
        val boundingSphere = geometryInfo.boundingSphere ?: Sphere().also { sphere ->
            getBoundingBoxAt(geometryId, batchBox)
            batchBox.getCenter(sphere.center)
            // get the max distance from the center
            val index = geometry.index
            val position = geometry.getAttribute("position")!!
            var maxRadiusSq = 0.0
            for (i in geometryInfo.start until geometryInfo.start + geometryInfo.count) {
                val iv = index?.getX(i)?.toInt() ?: i
                CoreMutableVector.fromBufferAttribute(batchVector, position, iv)
                maxRadiusSq = max(maxRadiusSq, sphere.center.distanceToSquared(batchVector))
            }
            sphere.radius = sqrt(maxRadiusSq)
            geometryInfo.boundingSphere = sphere
        }
        target.copy(boundingSphere)
        return target
    }

    /** Sets the local transform of the instance [instanceId]. Returns this mesh. */
    fun setMatrixAt(instanceId: Int, matrix: Matrix4): BatchedMesh {
        validateInstanceId(instanceId)
        writeMatrix(matrix, instanceId)
        matricesTexture.markUpdated()
        return this
    }

    /** Copies the local transform of the instance [instanceId] into [matrix] and returns it. */
    fun getMatrixAt(instanceId: Int, matrix: Matrix4): Matrix4 {
        validateInstanceId(instanceId)
        val data = matricesTexture.data
        val elements = matrix.elements
        for (i in 0 until 16) elements[i] = data[instanceId * 16 + i].toDouble()
        return matrix
    }

    /**
     * Sets the color of the instance [instanceId], creating [colorsTexture] on first use, with white for the
     * other instances. The colors multiply the material color. Returns this mesh.
     */
    fun setColorAt(instanceId: Int, color: Color): BatchedMesh {
        validateInstanceId(instanceId)
        if (colorsTexture == null) initColorsTexture()
        val colorsTexture = colorsTexture!!
        writeColor(colorsTexture.data, instanceId, color.r, color.g, color.b, null)
        colorsTexture.markUpdated()
        return this
    }

    /** Sets the color and alpha of the instance [instanceId], as [setColorAt] does with a [Color]. */
    @JsName("setColorAtVector4")
    fun setColorAt(instanceId: Int, color: Vector4): BatchedMesh {
        validateInstanceId(instanceId)
        if (colorsTexture == null) initColorsTexture()
        val colorsTexture = colorsTexture!!
        writeColor(colorsTexture.data, instanceId, color.x, color.y, color.z, color.w)
        colorsTexture.markUpdated()
        return this
    }

    /** Copies the color of the instance [instanceId] into [color], white when none was set, and returns it. */
    fun getColorAt(instanceId: Int, color: Color): Color {
        validateInstanceId(instanceId)
        val data = colorsTexture?.data ?: return color.setRGB(1.0, 1.0, 1.0)
        return color.setRGB(data[instanceId * 4].toDouble(), data[instanceId * 4 + 1].toDouble(), data[instanceId * 4 + 2].toDouble())
    }

    /** Copies the color and alpha of the instance [instanceId] into [color] and returns it. */
    @JsName("getColorAtVector4")
    fun getColorAt(instanceId: Int, color: Vector4): Vector4 {
        validateInstanceId(instanceId)
        val data = colorsTexture?.data ?: return color.set(1.0, 1.0, 1.0, 1.0)
        val offset = instanceId * 4
        return color.set(data[offset].toDouble(), data[offset + 1].toDouble(), data[offset + 2].toDouble(), data[offset + 3].toDouble())
    }

    /** Shows or hides the instance [instanceId]. Returns this mesh. */
    fun setVisibleAt(instanceId: Int, visible: Boolean): BatchedMesh {
        // if the geometry is out of range, not active, or visibility state
        // does not change then return early
        validateInstanceId(instanceId)
        if (instanceInfo[instanceId].visible == visible) return this
        instanceInfo[instanceId].visible = visible
        visibilityChanged = true
        return this
    }

    /** Returns whether the instance [instanceId] is shown. */
    fun getVisibleAt(instanceId: Int): Boolean {
        // return early if the geometry is out of range or not active
        validateInstanceId(instanceId)
        return instanceInfo[instanceId].visible
    }

    /** Makes the instance [instanceId] draw the geometry [geometryId]. Returns this mesh. */
    fun setGeometryIdAt(instanceId: Int, geometryId: Int): BatchedMesh {
        validateInstanceId(instanceId)
        validateGeometryId(geometryId)
        instanceInfo[instanceId].geometryIndex = geometryId
        visibilityChanged = true
        return this
    }

    /** Returns the id of the geometry that the instance [instanceId] draws. */
    fun getGeometryIdAt(instanceId: Int): Int {
        validateInstanceId(instanceId)
        return instanceInfo[instanceId].geometryIndex
    }

    /** Writes the range of the geometry [geometryId] in the shared buffers to [target] and returns it. */
    fun getGeometryRangeAt(geometryId: Int, target: GeometryRange = GeometryRange()): GeometryRange {
        validateGeometryId(geometryId)
        val geometryInfo = this.geometryInfo[geometryId]
        target.vertexStart = geometryInfo.vertexStart
        target.vertexCount = geometryInfo.vertexCount
        target.reservedVertexCount = geometryInfo.reservedVertexCount
        target.indexStart = geometryInfo.indexStart
        target.indexCount = geometryInfo.indexCount
        target.reservedIndexCount = geometryInfo.reservedIndexCount
        target.start = geometryInfo.start
        target.count = geometryInfo.count
        return target
    }

    /**
     * Resizes the instance capacity to [maxInstanceCount], keeping the instances, and recreates the textures.
     * Throws [IllegalArgumentException] when instances with higher ids are in use.
     */
    fun setInstanceCount(maxInstanceCount: Int) {
        // shrink the available instances as much as possible
        val availableInstanceIds = availableInstanceIds
        val instanceInfo = instanceInfo
        availableInstanceIds.sort()
        while (availableInstanceIds.isNotEmpty() && availableInstanceIds.last() == instanceInfo.size - 1) {
            instanceInfo.removeAt(instanceInfo.lastIndex)
            availableInstanceIds.removeAt(availableInstanceIds.lastIndex)
        }
        // throw an error if it can't be shrunk to the desired size
        require(maxInstanceCount >= instanceInfo.size) {
            "BatchedMesh: Instance ids outside the range $maxInstanceCount are being used. Cannot shrink instance count."
        }
        // copy the multi draw counts
        multiDrawCounts = multiDrawCounts.copyOf(maxInstanceCount)
        multiDrawStarts = multiDrawStarts.copyOf(maxInstanceCount)
        this.maxInstanceCount = maxInstanceCount
        // update texture data for instance sampling
        val indirectTexture = indirectTexture
        val matricesTexture = matricesTexture
        val colorsTexture = colorsTexture
        indirectTexture.dispose()
        this.indirectTexture = createIndirectTexture(maxInstanceCount)
        copyInts(indirectTexture.data, this.indirectTexture.data)
        matricesTexture.dispose()
        this.matricesTexture = createMatricesTexture(maxInstanceCount)
        copyFloats(matricesTexture.data, this.matricesTexture.data)
        if (colorsTexture != null) {
            colorsTexture.dispose()
            initColorsTexture()
            copyFloats(colorsTexture.data, this.colorsTexture!!.data)
        }
    }

    /**
     * Resizes the shared buffers to [maxVertexCount] vertices and [maxIndexCount] indices, keeping the
     * geometries, and replaces [geometry]. Throws [IllegalArgumentException] when a geometry would not fit.
     */
    fun setGeometrySize(maxVertexCount: Int, maxIndexCount: Int) {
        // Check if we can shrink to the requested vertex attribute size
        val validRanges = geometryInfo.filter { it.active }
        val requiredVertexLength = validRanges.maxOfOrNull { it.vertexStart + it.reservedVertexCount } ?: Int.MIN_VALUE
        require(requiredVertexLength <= maxVertexCount) {
            "BatchedMesh: Geometry vertex values are being used outside the range $maxVertexCount. Cannot shrink further."
        }
        // Check if we can shrink to the requested index attribute size
        if (geometry.index != null) {
            val requiredIndexLength = validRanges.maxOfOrNull { it.indexStart + it.reservedIndexCount } ?: Int.MIN_VALUE
            require(requiredIndexLength <= maxIndexCount) {
                "BatchedMesh: Geometry index values are being used outside the range $maxIndexCount. Cannot shrink further."
            }
        }
        // dispose of the previous geometry
        val oldGeometry = geometry
        oldGeometry.dispose()
        // recreate the geometry needed based on the previous variant
        this.maxVertexCount = maxVertexCount
        this.maxIndexCount = maxIndexCount
        if (geometryInitialized) {
            geometryInitialized = false
            geometry = BufferGeometry()
            initializeGeometry(oldGeometry)
        }
        // copy data from the previous geometry
        val geometry = geometry
        val oldIndex = oldGeometry.index
        if (oldIndex != null) copyAttributeContents(oldIndex, geometry.index!!)
        for (key in oldGeometry.attributeNames) {
            copyAttributeContents(oldGeometry.getAttribute(key)!!, geometry.getAttribute(key)!!)
        }
        visibilityChanged = true
    }

    /**
     * Adds the hits of every visible instance, each tagged with its [Intersection.batchId] and reported for
     * this mesh.
     */
    override fun raycast(raycaster: Raycaster, intersects: MutableList<Intersection>): Boolean {
        val instanceInfo = instanceInfo
        val geometryInfoList = geometryInfo
        val matrixWorld = matrixWorld
        val batchGeometry = geometry
        // iterate over each geometry
        raycastMesh.material = material
        raycastMesh.materials = null
        val raycastGeometry = raycastMesh.geometry
        raycastGeometry.setIndex(batchGeometry.index)
        for (name in batchGeometry.attributeNames) raycastGeometry.setAttribute(name, batchGeometry.getAttribute(name)!!)
        val boundingBox = raycastGeometry.boundingBox ?: Box3().also { raycastGeometry.boundingBox = it }
        val boundingSphere = raycastGeometry.boundingSphere ?: Sphere().also { raycastGeometry.boundingSphere = it }
        for (i in instanceInfo.indices) {
            if (!instanceInfo[i].visible || !instanceInfo[i].active) continue
            val geometryId = instanceInfo[i].geometryIndex
            val geometryInfo = geometryInfoList[geometryId]
            raycastGeometry.setDrawRange(geometryInfo.start, geometryInfo.count)
            // get the intersects
            getMatrixAt(i, raycastMesh.matrixWorld).premultiply(matrixWorld)
            getBoundingBoxAt(geometryId, boundingBox)
            getBoundingSphereAt(geometryId, boundingSphere)
            raycastMesh.raycast(raycaster, batchIntersects)
            // add batch id to the intersects
            for (intersect in batchIntersects) {
                intersect.obj = this
                intersect.batchId = i
                intersects.add(intersect)
            }
            batchIntersects.clear()
        }
        raycastMesh.material = defaultMaterial
        raycastGeometry.setIndex(null)
        for (name in raycastGeometry.attributeNames) raycastGeometry.deleteAttribute(name)
        raycastGeometry.setDrawRange(0, Int.MAX_VALUE)
        return true
    }

    /**
     * Copies [source] as [Mesh.copy] does and, when it is a batched mesh, clones its geometry and copies its
     * instances, geometries, settings and textures. Returns this mesh.
     */
    override fun copy(source: Object3D, recursive: Boolean): BatchedMesh {
        super.copy(source, recursive)
        if (source !is BatchedMesh) return this
        geometry = source.geometry.clone()
        perObjectFrustumCulled = source.perObjectFrustumCulled
        sortObjects = source.sortObjects
        boundingBox = source.boundingBox?.copy()
        boundingSphere = source.boundingSphere?.copy()
        geometryInfo = source.geometryInfo.mapTo(mutableListOf()) { it.copy() }
        instanceInfo = source.instanceInfo.mapTo(mutableListOf()) { it.copy() }
        availableInstanceIds = source.availableInstanceIds.toMutableList()
        availableGeometryIds = source.availableGeometryIds.toMutableList()
        nextIndexStart = source.nextIndexStart
        nextVertexStart = source.nextVertexStart
        geometryCount = source.geometryCount
        maxInstanceCount = source.maxInstanceCount
        maxVertexCount = source.maxVertexCount
        maxIndexCount = source.maxIndexCount
        geometryInitialized = source.geometryInitialized
        multiDrawCounts = source.multiDrawCounts.copyOf()
        multiDrawStarts = source.multiDrawStarts.copyOf()
        multiDrawBytesPerElement = source.multiDrawBytesPerElement
        indirectTexture = copyUintTexture(source.indirectTexture)
        matricesTexture = copyFloatTexture(source.matricesTexture)
        colorsTexture = source.colorsTexture?.let(::copyFloatTexture)
        return this
    }

    override fun clone(recursive: Boolean): BatchedMesh =
        BatchedMesh(maxInstanceCount, maxVertexCount, maxIndexCount, material).copy(this, recursive)

    /** Dispatches the `dispose` event and releases the renderer resources of the geometry and the textures. */
    override fun dispose() {
        super.dispose()
        // Assuming the geometry is not shared with other meshes
        geometry.dispose()
        matricesTexture.dispose()
        indirectTexture.dispose()
        colorsTexture?.dispose()
    }

    private fun updateDrawParameters(camera: Camera, geometry: BufferGeometry, material: Material) {
        // if visibility has not changed and batchFrustum culling and object sorting is not required
        // then skip iterating over all items
        if (!visibilityChanged && !perObjectFrustumCulled && !sortObjects) return
        // the indexed version of the multi draw function requires specifying the start
        // offset in bytes.
        val index = geometry.getIndex()
        var bytesPerElement = index?.bytesPerElement ?: 1
        var multiDrawMultiplier = 1
        if (material.wireframe) {
            multiDrawMultiplier = 2
            bytesPerElement = if (geometry.getAttribute("position")!!.count > 65535) 4 else 2
        }
        val instanceInfo = instanceInfo
        val multiDrawStarts = multiDrawStarts
        val multiDrawCounts = multiDrawCounts
        val geometryInfoList = geometryInfo
        val perObjectFrustumCulled = perObjectFrustumCulled
        val indirectTexture = indirectTexture
        val indirectArray = indirectTexture.data
        // prepare the batchFrustum in the local frame
        if (perObjectFrustumCulled) {
            if (camera is ArrayCamera) {
                batchFrustumArray.setFromArrayCamera(camera)
            } else {
                batchMatrix
                    .multiplyMatrices(camera.projectionMatrix, camera.matrixWorldInverse)
                    .multiply(matrixWorld)
                batchFrustum.setFromProjectionMatrix(batchMatrix, camera.coordinateSystem, camera.reversedDepth)
            }
        }
        fun visible(batchSphere: Sphere) = if (camera is ArrayCamera) batchFrustumArray.intersectsSphere(batchSphere) else batchFrustum.intersectsSphere(batchSphere)
        var multiDrawCount = 0
        if (sortObjects) {
            // get the camera position in the local frame
            batchMatrix.copy(matrixWorld).invert()
            batchCameraPosition.setFromMatrixPosition(camera.matrixWorld).applyMatrix4(batchMatrix)
            batchForward.set(0.0, 0.0, -1.0).transformDirection(camera.matrixWorld).transformDirection(batchMatrix)
            for (i in instanceInfo.indices) {
                if (instanceInfo[i].visible && instanceInfo[i].active) {
                    val geometryId = instanceInfo[i].geometryIndex
                    // get the bounds in world space
                    getMatrixAt(i, batchMatrix)
                    getBoundingSphereAt(geometryId, batchSphere)!!.applyMatrix4(batchMatrix)
                    // determine whether the batched geometry is within the batchFrustum
                    var culled = false
                    if (perObjectFrustumCulled) {
                        culled = !visible(batchSphere)
                    }
                    if (!culled) {
                        // get the distance from camera used for sorting
                        val geometryInfo = geometryInfoList[geometryId]
                        val z = batchTemp.subVectors(batchSphere.center, batchCameraPosition).dot(batchForward)
                        batchRenderList.push(geometryInfo.start, geometryInfo.count, z, i)
                    }
                }
            }
            // Sort the draw ranges and prep for rendering
            val list = batchRenderList.list
            val customSort = customSort
            val sorted: List<DrawItem> = if (customSort == null) {
                list.sortWith(if (material.transparent) SORT_TRANSPARENT else SORT_OPAQUE)
                list
            } else {
                list.toTypedArray().also { customSort(it, camera) }.asList()
            }
            for (item in sorted) {
                multiDrawStarts[multiDrawCount] = item.start * bytesPerElement * multiDrawMultiplier
                multiDrawCounts[multiDrawCount] = item.count * multiDrawMultiplier
                indirectArray[multiDrawCount] = item.index
                multiDrawCount++
            }
            batchRenderList.reset()
        } else {
            for (i in instanceInfo.indices) {
                if (instanceInfo[i].visible && instanceInfo[i].active) {
                    val geometryId = instanceInfo[i].geometryIndex
                    // determine whether the batched geometry is within the batchFrustum
                    var culled = false
                    if (perObjectFrustumCulled) {
                        // get the bounds in world space
                        getMatrixAt(i, batchMatrix)
                        getBoundingSphereAt(geometryId, batchSphere)!!.applyMatrix4(batchMatrix)
                        culled = !visible(batchSphere)
                    }
                    if (!culled) {
                        val geometryInfo = geometryInfoList[geometryId]
                        multiDrawStarts[multiDrawCount] = geometryInfo.start * bytesPerElement * multiDrawMultiplier
                        multiDrawCounts[multiDrawCount] = geometryInfo.count * multiDrawMultiplier
                        indirectArray[multiDrawCount] = i
                        multiDrawCount++
                    }
                }
            }
        }
        indirectTexture.markUpdated()
        this.multiDrawCount = multiDrawCount
        multiDrawBytesPerElement = bytesPerElement
        visibilityChanged = false
    }

    /** Culls and sorts the instances for [camera] and fills the draw lists. */
    override fun onBeforeRender(
        renderer: Renderer,
        scene: Scene,
        camera: Camera,
        geometry: BufferGeometry,
        material: Material,
        group: BufferGeometry.Group?,
    ) {
        updateDrawParameters(camera, geometry, material)
    }

    /** Culls and sorts the instances for [shadowCamera] and fills the draw lists. */
    override fun onBeforeShadow(
        renderer: Renderer,
        obj: Object3D,
        camera: Camera,
        shadowCamera: Camera,
        geometry: BufferGeometry,
        depthMaterial: Material,
        group: BufferGeometry.Group?,
    ) {
        updateDrawParameters(shadowCamera, geometry, depthMaterial)
    }

    private fun writeMatrix(matrix: Matrix4, instanceId: Int) {
        val data = matricesTexture.data
        val elements = matrix.elements
        for (i in 0 until 16) data[instanceId * 16 + i] = elements[i].toFloat()
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("maxInstanceCount", maxInstanceCount),
        ValueNode("maxVertexCount", maxVertexCount),
        ValueNode("maxIndexCount", maxIndexCount),
        ValueNode("perObjectFrustumCulled", perObjectFrustumCulled),
        ValueNode("sortObjects", sortObjects),
        ValueNode("instanceVisible", BooleanArray(instanceInfo.size) { instanceInfo[it].visible }),
        ValueNode("instanceActive", BooleanArray(instanceInfo.size) { instanceInfo[it].active }),
        ValueNode("instanceGeometry", IntArray(instanceInfo.size) { instanceInfo[it].geometryIndex }),
        ValueNode("geometryRanges", IntArray(geometryInfo.size * 8).also { array ->
            geometryInfo.forEachIndexed { i, info ->
                intArrayOf(
                    info.vertexStart, info.vertexCount, info.reservedVertexCount, info.indexStart,
                    info.indexCount, info.reservedIndexCount, info.start, info.count,
                ).copyInto(array, i * 8)
            }
        }),
        ValueNode("geometryActive", BooleanArray(geometryInfo.size) { geometryInfo[it].active }),
        ValueNode("availableInstanceIds", availableInstanceIds.toIntArray()),
        ValueNode("availableGeometryIds", availableGeometryIds.toIntArray()),
        ValueNode("nextIndexStart", nextIndexStart),
        ValueNode("nextVertexStart", nextVertexStart),
        ValueNode("geometryCount", geometryCount),
        ValueNode("geometryInitialized", geometryInitialized),
        ValueNode("matrices", matricesTexture.data.copyOf()),
        colorsTexture?.let { ValueNode("colors", it.data.copyOf()) },
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        require(
            o.read("maxInstanceCount", maxInstanceCount) == maxInstanceCount &&
                o.read("maxVertexCount", maxVertexCount) == maxVertexCount &&
                o.read("maxIndexCount", maxIndexCount) == maxIndexCount,
        ) { "BatchedMesh: The mesh holds $maxInstanceCount instances, $maxVertexCount vertices and $maxIndexCount indices." }
        perObjectFrustumCulled = o.read("perObjectFrustumCulled", perObjectFrustumCulled)
        sortObjects = o.read("sortObjects", sortObjects)
        val visible = o.value("instanceVisible") as? BooleanArray ?: BooleanArray(0)
        val active = o.value("instanceActive") as? BooleanArray ?: BooleanArray(0)
        val instanceGeometry = o.ints("instanceGeometry") ?: IntArray(0)
        instanceInfo = MutableList(instanceGeometry.size) { BatchedInstanceInfo(visible[it], active[it], instanceGeometry[it]) }
        val ranges = o.ints("geometryRanges") ?: IntArray(0)
        val geometryActive = o.value("geometryActive") as? BooleanArray ?: BooleanArray(0)
        geometryInfo = MutableList(geometryActive.size) { i ->
            BatchedGeometryInfo().also {
                it.vertexStart = ranges[i * 8]
                it.vertexCount = ranges[i * 8 + 1]
                it.reservedVertexCount = ranges[i * 8 + 2]
                it.indexStart = ranges[i * 8 + 3]
                it.indexCount = ranges[i * 8 + 4]
                it.reservedIndexCount = ranges[i * 8 + 5]
                it.start = ranges[i * 8 + 6]
                it.count = ranges[i * 8 + 7]
                it.active = geometryActive[i]
            }
        }
        availableInstanceIds = (o.ints("availableInstanceIds") ?: IntArray(0)).toMutableList()
        availableGeometryIds = (o.ints("availableGeometryIds") ?: IntArray(0)).toMutableList()
        nextIndexStart = o.read("nextIndexStart", nextIndexStart)
        nextVertexStart = o.read("nextVertexStart", nextVertexStart)
        geometryCount = o.read("geometryCount", geometryCount)
        geometryInitialized = o.read("geometryInitialized", geometryInitialized)
        o.doubles("matrices")?.let { values ->
            val data = matricesTexture.data
            for (i in 0 until minOf(values.size, data.size)) data[i] = values[i].toFloat()
            matricesTexture.markUpdated()
        }
        colorsTexture = null
        o.doubles("colors")?.let { values ->
            initColorsTexture()
            val data = colorsTexture!!.data
            for (i in 0 until minOf(values.size, data.size)) data[i] = values[i].toFloat()
        }
        boundingBox = null
        boundingSphere = null
        visibilityChanged = true
    }


}

private class BatchedInstanceInfo(var visible: Boolean, var active: Boolean, var geometryIndex: Int) {
    fun copy() = BatchedInstanceInfo(visible, active, geometryIndex)
}

private class BatchedGeometryInfo {
    var vertexStart = -1
    var vertexCount = -1
    var reservedVertexCount = -1
    var indexStart = -1
    var indexCount = -1
    var reservedIndexCount = -1
    var start = -1
    var count = -1
    var boundingBox: Box3? = null
    var boundingSphere: Sphere? = null
    var active = true

    fun copy() = BatchedGeometryInfo().also {
        it.vertexStart = vertexStart
        it.vertexCount = vertexCount
        it.reservedVertexCount = reservedVertexCount
        it.indexStart = indexStart
        it.indexCount = indexCount
        it.reservedIndexCount = reservedIndexCount
        it.start = start
        it.count = count
        it.boundingBox = boundingBox?.copy()
        it.boundingSphere = boundingSphere?.copy()
        it.active = active
    }
}

/** A pool of [DrawItem]s, reused between frames. */
private class BatchedRenderList {
    var index = 0
    val pool = mutableListOf<BatchedMesh.DrawItem>()
    val list = mutableListOf<BatchedMesh.DrawItem>()

    fun push(start: Int, count: Int, z: Double, index: Int) {
        val pool = pool
        val list = list
        if (this.index >= pool.size) {
            pool.add(BatchedMesh.DrawItem(-1, -1, -1.0, -1))
        }
        val item = pool[this.index]
        list.add(item)
        this.index++
        item.start = start
        item.count = count
        item.z = z
        item.index = index
    }

    fun reset() {
        list.clear()
        index = 0
    }
}

private val SORT_OPAQUE = compareBy<BatchedMesh.DrawItem> { it.z }
private val SORT_TRANSPARENT = compareByDescending<BatchedMesh.DrawItem> { it.z }

private val batchMatrix = Matrix4()
private val batchFrustum = Frustum()
private val batchFrustumArray = FrustumArray()
private val batchBox = Box3()
private val batchSphere = Sphere()
private val batchVector = Vector3()
private val batchCameraPosition = Vector3()
private val batchForward = Vector3()
private val batchTemp = Vector3()
private val batchRenderList = BatchedRenderList()
private val defaultMaterial = MeshBasicMaterial()
private val raycastMesh = Mesh()
private val batchIntersects = mutableListOf<Intersection>()

private fun createMatricesTexture(maxInstanceCount: Int): Float32DataTexture {
    var size = sqrt(maxInstanceCount * 4.0) // 4 pixels needed for 1 matrix
    size = ceil(size / 4) * 4
    size = max(size, 4.0)
    val textureSize = size.toInt()
    val matricesArray = FloatArray(textureSize * textureSize * 4) // 4 floats per RGBA pixel
    return Float32DataTexture(matricesArray, textureSize, textureSize, TextureFormat.RGBA)
}

private fun createIndirectTexture(maxInstanceCount: Int): Uint32DataTexture {
    val size = ceil(sqrt(maxInstanceCount.toDouble())).toInt()
    val indirectArray = IntArray(size * size)
    return Uint32DataTexture(indirectArray, size, size, TextureFormat.RedInteger)
}

private fun writeColor(data: FloatArray, instanceId: Int, r: Double, g: Double, b: Double, a: Double?) {
    data[instanceId * 4] = r.toFloat()
    data[instanceId * 4 + 1] = g.toFloat()
    data[instanceId * 4 + 2] = b.toFloat()
    if (a != null) data[instanceId * 4 + 3] = a.toFloat()
}

private fun copyAttributeData(src: BufferAttribute, target: BufferAttribute, targetOffset: Int = 0) {
    val itemSize = target.itemSize
    if (src is InterleavedBufferAttribute || src::class != target::class) {
        val vertexCount = src.count
        for (i in 0 until vertexCount) {
            for (c in 0 until itemSize) {
                target.setComponent(i + targetOffset, c, src.getComponent(i, c))
            }
        }
    } else {
        val offset = targetOffset * itemSize
        for (i in 0 until src.size) target.writeRaw(offset + i, src.readRaw(i))
    }
    target.markUpdated()
}

/** Copies the elements from [start] until [end] of [attribute] to [target], as `copyWithin`. */
private fun copyWithin(attribute: BufferAttribute, target: Int, start: Int, end: Int) {
    if (target < start) {
        for (i in 0 until end - start) attribute.writeRaw(target + i, attribute.readRaw(start + i))
    } else {
        for (i in end - start - 1 downTo 0) attribute.writeRaw(target + i, attribute.readRaw(start + i))
    }
}

private fun copyAttributeContents(src: BufferAttribute, target: BufferAttribute) {
    val len = minOf(src.size, target.size)
    for (i in 0 until len) target.writeRaw(i, src.readRaw(i))
}

private fun copyFloats(src: FloatArray, target: FloatArray) {
    src.copyInto(target, endIndex = minOf(src.size, target.size))
}

private fun copyInts(src: IntArray, target: IntArray) {
    src.copyInto(target, endIndex = minOf(src.size, target.size))
}

private fun copyFloatTexture(source: Float32DataTexture) =
    Float32DataTexture(source.data.copyOf(), source.width, source.height, source.format).also {
        it.colorSpace = source.colorSpace
    }

private fun copyUintTexture(source: Uint32DataTexture) =
    Uint32DataTexture(source.data.copyOf(), source.width, source.height, source.format)
