package com.aitorgf.threekt.loaders.gltf

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.animation.AnimationClip
import com.aitorgf.threekt.animation.Interpolation
import com.aitorgf.threekt.animation.KeyframeTrack
import com.aitorgf.threekt.animation.tracks.NumberKeyframeTrack
import com.aitorgf.threekt.animation.tracks.QuaternionKeyframeTrack
import com.aitorgf.threekt.animation.tracks.VectorKeyframeTrack
import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.lights.DirectionalLight
import com.aitorgf.threekt.lights.PointLight
import com.aitorgf.threekt.lights.SpotLight
import com.aitorgf.threekt.loaders.textures.KTX2Loader
import com.aitorgf.threekt.materials.LineBasicMaterial
import com.aitorgf.threekt.materials.PointsMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.objects.*
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.ValueNode

internal class GLTFParser(
    val json: ObjectNode,
    binary: ByteArray?,
    resources: Map<String, ByteArray>,
    private val dracoLoader: DRACOLoader?,
    meshoptDecoder: MeshoptDecoder?,
    ktx2Loader: KTX2Loader?,
) {
    private val data = GLTFAccessors(json, binary, resources, meshoptDecoder)
    val materials = GLTFMaterials(json, data, ktx2Loader)
    private val meshDefinitions = json.objects("meshes")
    private val nodeDefinitions = json.objects("nodes")
    private val skinDefinitions = json.objects("skins")
    private val sceneDefinitions = json.objects("scenes")
    private val boneIndices = skinDefinitions.flatMap { it.ints("joints")?.toList().orEmpty() }.toSet()
    private val geometries = mutableMapOf<Pair<Int, Int>, BufferGeometry>()
    private val defaultSceneIndex = json.read("scene", 0)
    private val builtScenes = mutableMapOf<Int, BuiltScene>()
    val scene: Group get() = loadScene(defaultSceneIndex).root
    val scenes: Array<Group> get() = Array(sceneDefinitions.size) { loadScene(it).root }
    val animations: Array<AnimationClip> by lazy {
        val sceneData = loadScene(defaultSceneIndex)
        Array(json.objects("animations").size) { index ->
            loadAnimation(index) { node, path ->
                if (path == "weights") sceneData.primitives[node].orEmpty().filter {
                    when (it) {
                        is Mesh -> it.morphTargetInfluences != null
                        is Points -> it.morphTargetInfluences != null
                        is Line -> it.morphTargetInfluences != null
                        else -> false
                    }
                }.map { it.uuid }
                else listOfNotNull(sceneData.nodes[node]?.uuid)
            }
        }.also { scene.animations = Array(it.size) { index -> it[index] } }
    }

    init {
        val required = json.strings("extensionsRequired") ?: emptyArray()
        for (extension in required) if (extension !in knownExtensions) {
            Logger.w(tag = tag) { "GLTFLoader: Unknown extension \"$extension\"." }
        }
    }

    fun loadAccessor(index: Int) = data.loadAccessor(index)
    fun primitive(mesh: Int, index: Int): ObjectNode = meshDefinitions[mesh].objects("primitives")[index]

    fun loadGeometry(mesh: Int, index: Int): BufferGeometry = geometries.getOrPut(mesh to index) {
        val primitive = primitive(mesh, index)
        val attributes = primitive.child("attributes")
        val compression = primitive.extension("KHR_draco_mesh_compression")
        val geometry = if (compression == null) BufferGeometry() else {
            val attributeIds = compression.child("attributes")?.children?.filterIsInstance<ValueNode<*>>().orEmpty()
            requireNotNull(dracoLoader) { "GLTFLoader: No DRACOLoader instance provided." }.decodeGeometry(
                data.loadBufferView(compression.read("bufferView", -1)),
                attributeIds.map { (it.value as Number).toInt() }.toIntArray(),
                attributeIds.map { attributeName(it.name) }.toTypedArray(),
            )
        }
        for (attribute in attributes?.children?.filterIsInstance<ValueNode<*>>().orEmpty()) {
            val name = attributeName(attribute.name)
            val accessor = (attribute.value as Number).toInt()
            val decoded = geometry.getAttribute(name)
            when {
                decoded == null -> geometry.setAttribute(name, loadAccessor(accessor))
                compression != null -> geometry.setAttribute(name, data.applyDracoAccessor(accessor, decoded))
            }
        }
        val indexAccessor = primitive.read("indices", -1)
        if (indexAccessor >= 0 && geometry.index == null) geometry.setIndex(loadAccessor(indexAccessor))
        val mode = primitive.read("mode", 4)
        if (mode == 5 || mode == 6) {
            val count = geometry.index?.count ?: geometry.getAttribute("position")!!.count
            fun source(i: Int) = geometry.index?.getX(i)?.toInt() ?: i
            val indices = IntArray(maxOf(0, count - 2) * 3)
            for (i in 0 until count - 2) {
                val offset = i * 3
                if (mode == 6) {
                    indices[offset] = source(0)
                    indices[offset + 1] = source(i + 1)
                } else {
                    indices[offset] = source(i + i % 2)
                    indices[offset + 1] = source(i + 1 - i % 2)
                }
                indices[offset + 2] = source(i + 2)
            }
            geometry.setIndex(indices)
        }
        val targets = primitive.objects("targets")
        if (targets.isNotEmpty()) {
            val names = meshDefinitions[mesh].child("extras")?.strings("targetNames")
            for (semantic in arrayOf("POSITION", "NORMAL", "COLOR_0")) {
                if (targets.none { it.has(semantic) }) continue
                val attribute = attributeName(semantic)
                val base = requireNotNull(geometry.getAttribute(attribute))
                geometry.setMorphAttribute(attribute, targets.mapIndexed { i, target ->
                    val accessor = target.read(semantic, -1)
                    val value = if (accessor >= 0) loadAccessor(accessor).clone()
                    else Float32BufferAttribute(FloatArray(base.count * base.itemSize), base.itemSize)
                    names?.getOrNull(i)?.let { value.name = it }
                    value
                }.toTypedArray())
            }
            geometry.morphTargetsRelative = true
        }
        if (mode in 4..6 && geometry.getAttribute("normal") == null && geometry.getAttribute("position") != null) {
            geometry.computeVertexNormals()
        }
        geometry
    }

    private class BuiltScene(val root: Group) {
        val nodes = mutableMapOf<Int, Object3D>()
        val primitives = mutableMapOf<Int, List<Object3D>>()
        val skinned = mutableMapOf<Int, MutableList<SkinnedMesh>>()
        val loading = mutableSetOf<Int>()
    }

    private fun loadScene(index: Int): BuiltScene = builtScenes.getOrPut(index) {
        val definition = sceneDefinitions.getOrNull(index)
        val root = Group().apply { name = definition?.read("name", "").orEmpty() }
        val result = BuiltScene(root)
        for (node in definition?.ints("nodes") ?: IntArray(0)) root.add(loadNode(node, result))
        root.updateMatrixWorld(true)
        for ((skinIndex, meshes) in result.skinned) {
            val skin = skinDefinitions[skinIndex]
            val joints = requireNotNull(skin.ints("joints"))
            val bones = Array(joints.size) { loadNode(joints[it], result) as Bone }
            val inverseIndex = skin.read("inverseBindMatrices", -1)
            val inverses = if (inverseIndex < 0) Array(joints.size) { Matrix4() } else {
                val values = data.values(inverseIndex)
                Array(joints.size) { Matrix4().fromArray(values, it * 16) }
            }
            val skeleton = Skeleton(bones, inverses)
            for (mesh in meshes) mesh.bind(skeleton, Matrix4())
        }
        result
    }

    private fun loadNode(index: Int, scene: BuiltScene): Object3D {
        require(index !in scene.loading) { "GLTFLoader: Circular node reference $index." }
        scene.nodes[index]?.let { return it }
        scene.loading.add(index)
        val definition = nodeDefinitions[index]
        val meshIndex = definition.read("mesh", -1)
        val skin = definition.read("skin", -1)
        val primitives = if (meshIndex < 0) emptyList() else loadMesh(meshIndex, definition, skin, scene)
        scene.primitives[index] = primitives
        val attachments = primitives.toMutableList()
        val camera = definition.read("camera", -1)
        if (camera >= 0) attachments.add(loadCamera(camera))
        definition.extension("KHR_lights_punctual")?.let { attachments.add(loadLight(it.read("light", -1))) }

        val node = when {
            index in boneIndices -> Bone()
            attachments.size == 1 -> attachments.single()
            else -> Group()
        }
        if (attachments.singleOrNull() !== node) for (attachment in attachments) node.add(attachment)
        node.name = definition.read("name", node.name)
        definition.doubles("matrix")?.let {
            node.applyMatrix4(Matrix4().fromArray(it))
        }
        definition.doubles("translation")?.let { node.position.set(it[0], it[1], it[2]) }
        definition.doubles("rotation")?.let { node.quaternion.set(it[0], it[1], it[2], it[3]) }
        definition.doubles("scale")?.let { node.scale.set(it[0], it[1], it[2]) }
        scene.nodes[index] = node
        for (child in definition.ints("children") ?: IntArray(0)) node.add(loadNode(child, scene))
        scene.loading.remove(index)
        return node
    }

    private fun loadMesh(index: Int, node: ObjectNode, skin: Int, scene: BuiltScene): List<Object3D> {
        val definition = meshDefinitions[index]
        val weights = node.doubles("weights") ?: definition.doubles("weights")
        val instancing = node.extension("EXT_mesh_gpu_instancing")?.child("attributes")
        return definition.objects("primitives").mapIndexed { primitiveIndex, primitive ->
            val geometry = loadGeometry(index, primitiveIndex)
            val vertexColors = geometry.getAttribute("color") != null
            val flat = primitive.child("attributes")?.has("NORMAL") != true
            val material = materials.loadMaterial(primitive.read("material", -1), vertexColors, flat)
            val lineMaterial by lazy { LineBasicMaterial().apply { this.vertexColors = vertexColors } }
            val object3D = when (primitive.read("mode", 4)) {
                0 -> Points(geometry, PointsMaterial().apply { this.vertexColors = vertexColors; sizeAttenuation = false })
                1 -> LineSegments(geometry, lineMaterial)
                2 -> LineLoop(geometry, lineMaterial)
                3 -> Line(geometry, lineMaterial)
                in 4..6 -> when {
                    skin >= 0 -> SkinnedMesh(geometry, material).also { scene.skinned.getOrPut(skin) { mutableListOf() }.add(it) }
                    instancing != null -> loadInstancedMesh(geometry, material, instancing)
                    else -> Mesh(geometry, material)
                }
                else -> error("GLTFLoader: Unsupported primitive mode.")
            }
            object3D.name = definition.read("name", "")
            val influences = when (object3D) {
                is Mesh -> object3D.morphTargetInfluences
                is Points -> object3D.morphTargetInfluences
                is Line -> object3D.morphTargetInfluences
                else -> null
            }
            if (weights != null && influences != null) weights.copyInto(influences, endIndex = minOf(weights.size, influences.size))
            object3D
        }
    }

    private fun loadInstancedMesh(
        geometry: BufferGeometry,
        material: com.aitorgf.threekt.materials.Material,
        attributes: ObjectNode,
    ): InstancedMesh {
        val accessors = attributes.children.filterIsInstance<ValueNode<*>>()
            .associate { it.name to loadAccessor((it.value as Number).toInt()) }
        val count = accessors.values.first().count
        require(accessors.values.all { it.count == count })
        val mesh = InstancedMesh(geometry, material, count)
        val transform = Object3D()
        val color = Color()
        for (i in 0 until count) {
            accessors["TRANSLATION"]?.let { transform.position.set(it.getX(i), it.getY(i), it.getZ(i)) }
            accessors["ROTATION"]?.let { transform.quaternion.set(it.getX(i), it.getY(i), it.getZ(i), it.getW(i)).normalize() }
            accessors["SCALE"]?.let { transform.scale.set(it.getX(i), it.getY(i), it.getZ(i)) }
            transform.updateMatrix()
            mesh.setMatrixAt(i, transform.matrix)
            accessors["_COLOR_0"]?.let { mesh.setColorAt(i, color.set(it.getX(i), it.getY(i), it.getZ(i))) }
        }
        return mesh
    }

    private fun loadCamera(index: Int): Object3D {
        val definition = json.objects("cameras")[index]
        val settings = definition.child(definition.name) ?: error("GLTFLoader: Missing camera parameters.")
        val near = settings.read("znear", 1.0)
        val far = settings.read("zfar", 2e6)
        return when (definition.name) {
            "perspective" -> PerspectiveCamera(settings.read("yfov", 1.0) * 180.0 / kotlin.math.PI,
                settings.read("aspectRatio", 1.0), near, far)
            "orthographic" -> {
                val x = settings.read("xmag", 1.0)
                val y = settings.read("ymag", 1.0)
                OrthographicCamera(-x, x, y, -y, near, far)
            }
            else -> error("GLTFLoader: Unsupported camera type '${definition.name}'.")
        }.apply { name = definition.read("name", "") }
    }

    private fun loadLight(index: Int): Object3D {
        val source = json.extension("KHR_lights_punctual")!!.objects("lights")[index]
        val rgb = source.doubles("color") ?: doubleArrayOf(1.0, 1.0, 1.0)
        val color = Color(rgb[0], rgb[1], rgb[2])
        val intensity = source.read("intensity", 1.0)
        val distance = source.read("range", 0.0)
        return when (source.name) {
            "point" -> PointLight(color, intensity, distance)
            "directional" -> DirectionalLight(color, intensity).apply { target.position.z = -1.0; add(target) }
            "spot" -> {
                val spot = source.child("spot")
                val angle = spot?.read("outerConeAngle", kotlin.math.PI / 4) ?: kotlin.math.PI / 4
                val inner = spot?.read("innerConeAngle", 0.0) ?: 0.0
                SpotLight(color, intensity, distance, angle, 1.0 - inner / angle).apply { target.position.z = -1.0; add(target) }
            }
            else -> error("GLTFLoader: Unsupported light type '${source.name}'.")
        }.apply { name = source.read("name", "") }
    }

    fun loadAnimation(index: Int, targets: (Int, String) -> List<String>): AnimationClip {
        val source = json.objects("animations")[index]
        val samplers = source.objects("samplers")
        val tracks = mutableListOf<KeyframeTrack>()
        for (channel in source.objects("channels")) {
            val target = channel.child("target") ?: continue
            val node = target.read("node", -1)
            if (node < 0) continue
            val path = target.read("path", "")
            val targetNames = targets(node, path)
            if (targetNames.isEmpty()) continue
            val sampler = samplers[channel.read("sampler", -1)]
            val interpolation = when (sampler.read("interpolation", "LINEAR")) {
                "STEP" -> Interpolation.Discrete
                "LINEAR" -> Interpolation.Linear
                "CUBICSPLINE" -> Interpolation.Bezier
                else -> error("GLTFLoader: Unsupported animation interpolation.")
            }
            val time = data.values(sampler.read("input", -1))
            val output = data.values(sampler.read("output", -1))
            val (values, tangents) = if (interpolation == Interpolation.Bezier) cubicSpline(time, output) else output to null
            for (targetName in targetNames) {
                val track = when (path) {
                    "translation" -> VectorKeyframeTrack("$targetName.position", time, values, interpolation)
                    "rotation" -> QuaternionKeyframeTrack("$targetName.quaternion", time, values, interpolation)
                    "scale" -> VectorKeyframeTrack("$targetName.scale", time, values, interpolation)
                    "weights" -> NumberKeyframeTrack("$targetName.morphTargetInfluences", time, values, interpolation)
                    else -> error("GLTFLoader: Unsupported animation path '$path'.")
                }
                track.settings = tangents?.let { KeyframeTrack.Settings(it.inTangents.copyOf(), it.outTangents.copyOf()) }
                tracks.add(track)
            }
        }
        return AnimationClip(source.read("name", "animation_$index").ifEmpty { "animation_$index" }, -1.0, tracks.toTypedArray())
    }

    /** A Hermite spline with derivatives per second is a Bézier curve with controls at thirds. */
    private fun cubicSpline(times: DoubleArray, output: DoubleArray): Pair<DoubleArray, KeyframeTrack.Settings> {
        require(times.isNotEmpty() && output.size % (times.size * 3) == 0)
        val width = output.size / (times.size * 3)
        val values = DoubleArray(times.size * width)
        val incoming = DoubleArray(values.size * 2)
        val outgoing = DoubleArray(values.size * 2)
        times.forEachIndexed { key, time ->
            val previousThird = if (key == 0) 0.0 else (time - times[key - 1]) / 3.0
            val nextThird = if (key == times.lastIndex) 0.0 else (times[key + 1] - time) / 3.0
            for (component in 0 until width) {
                val sample = key * width + component
                val input = key * 3 * width + component
                val value = output[input + width]
                values[sample] = value
                incoming[sample * 2] = time - previousThird
                incoming[sample * 2 + 1] = value - output[input] * previousThird
                outgoing[sample * 2] = time + nextThird
                outgoing[sample * 2 + 1] = value + output[input + width * 2] * nextThird
            }
        }
        return values to KeyframeTrack.Settings(incoming, outgoing)
    }

    fun loadVariantMaterial(mesh: Int, primitive: Int, name: String): com.aitorgf.threekt.materials.Material {
        val variants = json.extension("KHR_materials_variants")?.objects("variants").orEmpty()
        val index = variants.indexOfFirst { it.read("name", "") == name }
        val definition = primitive(mesh, primitive)
        val alternative = definition.extension("KHR_materials_variants")?.objects("mappings")
            ?.firstOrNull { index in (it.ints("variants") ?: IntArray(0)) }
        val material = alternative?.read("material", -1) ?: definition.read("material", -1)
        return materials.loadMaterial(material, loadGeometry(mesh, primitive).getAttribute("color") != null,
            definition.child("attributes")?.has("NORMAL") != true)
    }

    private companion object {
        const val tag = "engine:loaders:gltf/loaders/gltf/GLTFLoader"
        val knownExtensions = setOf(
            "KHR_draco_mesh_compression", "KHR_lights_punctual", "KHR_mesh_quantization", "EXT_meshopt_compression", "KHR_texture_basisu", "KHR_texture_transform",
            "EXT_mesh_gpu_instancing", "EXT_texture_avif", "EXT_texture_webp", "KHR_materials_variants",
            "KHR_materials_anisotropy", "KHR_materials_clearcoat", "KHR_materials_diffuse_roughness",
            "KHR_materials_dispersion", "KHR_materials_emissive_strength", "KHR_materials_ior",
            "KHR_materials_specular", "KHR_materials_transmission", "KHR_materials_iridescence",
            "KHR_materials_unlit", "KHR_materials_volume",
        )

        fun attributeName(semantic: String): String = when (semantic) {
            "POSITION" -> "position"
            "NORMAL" -> "normal"
            "TANGENT" -> "tangent"
            "TEXCOORD_0" -> "uv"
            "TEXCOORD_1" -> "uv1"
            "COLOR_0" -> "color"
            "JOINTS_0" -> "skinIndex"
            "WEIGHTS_0" -> "skinWeight"
            else -> semantic.lowercase()
        }
    }
}
