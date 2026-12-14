package com.aitorgf.threekt.serializers

import com.aitorgf.threekt.cameras.*
import com.aitorgf.threekt.core.*
import com.aitorgf.threekt.lights.*
import com.aitorgf.threekt.lights.webgpu.IESSpotLight
import com.aitorgf.threekt.lights.webgpu.ProjectorLight
import com.aitorgf.threekt.materials.*
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.objects.*
import com.aitorgf.threekt.scenes.Fog
import com.aitorgf.threekt.scenes.FogExp2
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.*
import kotlin.js.JsExport

/**
 * Creates engine objects from the class names of serialized nodes, for `deserialize()` when a referred
 * object cannot be restored in place. Replaces the `switch` on the type in Three.js `ObjectLoader`.
 *
 * The core classes are registered, and in the browser also `ImageTexture`, which loads the image from its
 * `src`. Other modules and applications [register] their own classes, such as `ShaderMaterial` or a custom
 * object. Objects and geometries of unregistered classes become an [Object3D] or a [BufferGeometry] with the
 * same properties, as in Three.js; other unregistered classes cannot be restored.
 */
@JsExport
object SerializableTypes {
    private val factories = mutableMapOf<String, (ObjectNode) -> Serializable>()

    init {
        for ((name, factory) in coreFactories()) register(name, factory)
        registerPlatformTypes(this)
    }

    /**
     * Makes [create] call [factory] for nodes named [name], replacing a previous factory. The factory gets the
     * node to read constructor arguments, such as the size of an attribute; `deserialize()` restores the
     * properties of the result afterwards.
     */
    fun register(name: String, factory: (ObjectNode) -> Serializable) {
        factories[name] = factory
    }

    /** Returns a new object of the class named by [node], with default properties, or null if none is registered. */
    fun create(node: ObjectNode): Serializable? = factories[node.name]?.invoke(node)

    /**
     * Restores [node] into [current] when it has the class named by the node, and otherwise into a new object
     * from [create], or from [fallback] when no class is registered. Returns the restored object, or null
     * when [node] is null.
     *
     * @throws IllegalArgumentException if no object of type [T] can be created for the node.
     */
    @JsExport.Ignore
    inline fun <reified T : Serializable> restore(node: ObjectNode?, current: T?, fallback: () -> T? = { null }): T? {
        if (node == null) return null
        val target = current?.takeIf { it::class.simpleName == node.name }
            ?: create(node) as? T
            ?: fallback()
            ?: throw IllegalArgumentException(
                "Cannot create a ${node.name} for a ${T::class.simpleName}: register it with SerializableTypes.register().",
            )
        target.deserialize(node)
        return target
    }

    private fun attributeSize(node: ObjectNode): Int = node.doubles("array")?.size ?: 0

    private fun itemSize(node: ObjectNode): Int = node.read("itemSize", 1)

    /** Creates a data texture with the size and format of [node], passing the number of values to [create]. */
    private fun dataTexture(node: ObjectNode, create: (Int, Int, Int, TextureFormat) -> DataTexture): DataTexture {
        val width = node.read("width", 1)
        val height = node.read("height", 1)
        val format = node.enum("format", TextureFormat.RGBA)
        return create(width * height * format.components, width, height, format)
    }

    private fun coreFactories(): List<Pair<String, (ObjectNode) -> Serializable>> = listOf(
        "Object3D" to { _ -> Object3D() },
        "Group" to { _ -> Group() },
        "ClippingGroup" to { _ -> ClippingGroup() },
        "LOD" to { _ -> LOD() },
        "Scene" to { _ -> Scene() },
        "Mesh" to { _ -> Mesh() },
        "SkinnedMesh" to { _ -> SkinnedMesh() },
        "BatchedMesh" to { node ->
            val maxVertexCount = node.read("maxVertexCount", 0)
            BatchedMesh(node.read("maxInstanceCount", 0), maxVertexCount, node.read("maxIndexCount", maxVertexCount * 2))
        },
        "Bone" to { _ -> Bone() },
        "Skeleton" to { _ -> Skeleton() },
        "InstancedMesh" to { node ->
            val matrices = node.objects("instanceMatrix").firstOrNull()?.let(::attributeSize) ?: 0
            InstancedMesh(BufferGeometry(), MeshBasicMaterial(), matrices / 16)
        },
        "Line" to { _ -> Line() },
        "LineSegments" to { _ -> LineSegments() },
        "LineLoop" to { _ -> LineLoop() },
        "Points" to { _ -> Points() },
        "Sprite" to { _ -> Sprite() },
        "PerspectiveCamera" to { _ -> PerspectiveCamera() },
        "ArrayCamera" to { _ -> ArrayCamera() },
        "CalibratedPerspectiveCamera" to { _ -> CalibratedPerspectiveCamera() },
        "OrthographicCamera" to { _ -> OrthographicCamera() },
        "CubeCamera" to { _ -> CubeCamera() },
        "AmbientLight" to { _ -> AmbientLight() },
        "DirectionalLight" to { _ -> DirectionalLight() },
        "HemisphereLight" to { _ -> HemisphereLight() },
        "PointLight" to { _ -> PointLight() },
        "RectAreaLight" to { _ -> RectAreaLight() },
        "SpotLight" to { _ -> SpotLight() },
        "LightProbe" to { _ -> LightProbe() },
        "IESSpotLight" to { _ -> IESSpotLight() },
        "ProjectorLight" to { _ -> ProjectorLight() },
        "BufferGeometry" to { _ -> BufferGeometry() },
        "InstancedBufferGeometry" to { _ -> InstancedBufferGeometry() },
        "Float32BufferAttribute" to { node -> Float32BufferAttribute(FloatArray(attributeSize(node)), itemSize(node)) },
        "Float16BufferAttribute" to { node -> Float16BufferAttribute(ShortArray(attributeSize(node)), itemSize(node)) },
        "Int8BufferAttribute" to { node -> Int8BufferAttribute(ByteArray(attributeSize(node)), itemSize(node)) },
        "Uint8BufferAttribute" to { node -> Uint8BufferAttribute(ByteArray(attributeSize(node)), itemSize(node)) },
        "Uint8ClampedBufferAttribute" to { node ->
            Uint8ClampedBufferAttribute(ByteArray(attributeSize(node)), itemSize(node))
        },
        "Int16BufferAttribute" to { node -> Int16BufferAttribute(ShortArray(attributeSize(node)), itemSize(node)) },
        "Uint16BufferAttribute" to { node -> Uint16BufferAttribute(ShortArray(attributeSize(node)), itemSize(node)) },
        "Int32BufferAttribute" to { node -> Int32BufferAttribute(IntArray(attributeSize(node)), itemSize(node)) },
        "Uint32BufferAttribute" to { node -> Uint32BufferAttribute(IntArray(attributeSize(node)), itemSize(node)) },
        "InstancedBufferAttribute" to { node ->
            InstancedBufferAttribute(FloatArray(attributeSize(node)), itemSize(node))
        },
        "LineBasicMaterial" to { _ -> LineBasicMaterial() },
        "LineDashedMaterial" to { _ -> LineDashedMaterial() },
        "MeshBasicMaterial" to { _ -> MeshBasicMaterial() },
        "MeshDepthMaterial" to { _ -> MeshDepthMaterial() },
        "MeshDistanceMaterial" to { _ -> MeshDistanceMaterial() },
        "MeshLambertMaterial" to { _ -> MeshLambertMaterial() },
        "MeshMatcapMaterial" to { _ -> MeshMatcapMaterial() },
        "MeshNormalMaterial" to { _ -> MeshNormalMaterial() },
        "MeshPhongMaterial" to { _ -> MeshPhongMaterial() },
        "MeshPhysicalMaterial" to { _ -> MeshPhysicalMaterial() },
        "MeshStandardMaterial" to { _ -> MeshStandardMaterial() },
        "MeshToonMaterial" to { _ -> MeshToonMaterial() },
        "PointsMaterial" to { _ -> PointsMaterial() },
        "ShadowMaterial" to { _ -> ShadowMaterial() },
        "SpriteMaterial" to { _ -> SpriteMaterial() },
        "Data3DTexture" to { node ->
            val w = node.read("width", 1)
            val h = node.read("height", 1)
            val d = node.read("depth", 1)
            val format = node.enum("format", TextureFormat.RGBA)
            Data3DTexture(ByteArray(w * h * d * format.components), w, h, d, format)
        },
        "CompressedTexture" to { node ->
            CompressedTexture(arrayOf(CompressedMipmap(ByteArray(4), 1, 1)), node.enum("format", CompressedTextureFormat.Rgba))
        },
        "CompressedArrayTexture" to { node ->
            val w = node.read("width", 1)
            val h = node.read("height", 1)
            val d = node.read("depth", 1)
            CompressedArrayTexture(ByteArray(((w + 3) / 4) * ((h + 3) / 4) * d * 16), w, h, d)
        },
        "Uint8DataTexture" to { node -> dataTexture(node) { size, w, h, format -> Uint8DataTexture(ByteArray(size), w, h, format) } },
        "Float16DataTexture" to { node -> dataTexture(node) { size, w, h, format -> Float16DataTexture(ShortArray(size), w, h, format) } },
        "Float32DataTexture" to { node -> dataTexture(node) { size, w, h, format -> Float32DataTexture(FloatArray(size), w, h, format) } },
        "Int32DataTexture" to { node -> dataTexture(node) { size, w, h, format -> Int32DataTexture(IntArray(size), w, h, format) } },
        "Uint32DataTexture" to { node -> dataTexture(node) { size, w, h, format -> Uint32DataTexture(IntArray(size), w, h, format) } },
        "CubeTexture" to { node ->
            CubeTexture(
                node.objects("images").map { face ->
                    create(face) as? Texture ?: throw IllegalArgumentException("Cannot create the cube face ${face.name}.")
                }.toTypedArray(),
            )
        },
        "Fog" to { _ -> Fog(Color(1.0, 1.0, 1.0)) },
        "FogExp2" to { _ -> FogExp2(Color(1.0, 1.0, 1.0)) },
    )
}

/** Registers the serializable classes of the platform in [types], such as textures backed by browser images. */
internal expect fun registerPlatformTypes(types: SerializableTypes)
