package com.aitorgf.threekt.loaders.threemf

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.geometries.CylinderGeometry
import com.aitorgf.threekt.geometries.SphereGeometry
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.materials.MeshPhongMaterial
import com.aitorgf.threekt.materials.MeshStandardMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Group
import com.aitorgf.threekt.objects.InstancedMesh
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.textures.ImageTextureDecoder
import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureFilter
import com.aitorgf.threekt.textures.Wrapping

/** Resolves the model graph and embedded resources of one 3MF archive. */
internal class ThreeMFDocument(private val archive: ThreeMFArchive, private val extensions: Array<ThreeMFExtension>) {
    private class Model(val root: ThreeMFXmlElement, val xml: String) {
        val resources = root.child("resources")?.children()?.mapNotNull { element ->
            element.attribute("id")?.let { it to element }
        }?.toMap().orEmpty()
    }

    private val models = mutableMapOf<String, Model>()
    private val objects = mutableMapOf<Pair<String, String>, Group>()
    private val building = mutableSetOf<Pair<String, String>>()
    private val textures = mutableMapOf<Pair<String, String>, Texture>()
    private val materials = mutableMapOf<Triple<String, String, Int>, Material>()

    private fun readXml(path: String): String {
        val text = archive.read(path).decodeToString()
        require(!text.contains("<!DOCTYPE", ignoreCase = true)) { "ThreeMFLoader: XML document types are unsupported." }
        return text
    }

    private fun model(path: String): Model = models.getOrPut(path) {
        val xml = readXml(path)
        val root = parseThreeMFXml(xml)
        require(root.name == "model") { "ThreeMFLoader: No 3MF document found in '$path'." }
        if (root.child("resources")?.child("implicitfunction") != null) {
            Logger.w(tag = tag) { "ThreeMFLoader: Implicit Functions are implemented in data-only." }
        }
        Model(root, xml)
    }

    fun build(): Group {
        val relationships = parseThreeMFXml(readXml("_rels/.rels"))
        val target = relationships.children("Relationship").firstNotNullOfOrNull { relationship ->
            relationship.attribute("Target")?.takeIf { it.endsWith(".model", ignoreCase = true) }
        } ?: error("ThreeMFLoader: Cannot find a model relationship in the archive.")
        val path = resolve("", target)
        val root = Group()
        for (item in model(path).root.child("build")?.children("item").orEmpty()) {
            root.add(buildReference(path, item))
        }
        return root
    }

    private fun buildReference(path: String, reference: ThreeMFXmlElement): Group {
        val target = reference.attribute(production, "path")?.let { resolve(path, it) } ?: path
        val object3D = buildObject(target, reference.required("objectid")).clone(true)
        reference.attribute("transform")?.let { value ->
            val m = value.trim().split(whitespace).map(String::toDouble)
            require(m.size == 12 && m.all(Double::isFinite)) { "ThreeMFLoader: Invalid transform." }
            object3D.applyMatrix4(Matrix4().set(
                m[0], m[3], m[6], m[9], m[1], m[4], m[7], m[10], m[2], m[5], m[8], m[11],
                0.0, 0.0, 0.0, 1.0,
            ))
        }
        return object3D
    }

    private fun buildObject(path: String, id: String): Group {
        val key = path to id
        objects[key]?.let { return it }
        require(building.add(key)) { "ThreeMFLoader: Circular component reference '$id'." }
        try {
            val model = model(path)
            val objectData = requireNotNull(model.resources[id]?.takeIf { it.name == "object" }) {
                "ThreeMFLoader: Missing object '$id' in '$path'."
            }
            val group = Group()
            group.name = objectData.attribute("name").orEmpty()
            val mesh = objectData.child("mesh")
            if (mesh != null) {
                buildGroup(path, model, objectData, mesh, group)
            } else {
                for (component in objectData.child("components")?.children("component").orEmpty()) {
                    group.add(buildReference(path, component))
                }
            }
            objects[key] = group
            return group
        } finally {
            building.remove(key)
        }
    }

    private fun buildGroup(path: String, model: Model, objectData: ThreeMFXmlElement, mesh: ThreeMFXmlElement, group: Group) {
        val nodes = mesh.child("vertices")?.children("vertex").orEmpty()
        val positions = FloatArray(nodes.size * 3)
        nodes.forEachIndexed { index, node ->
            positions[index * 3] = node.required("x").toFloat()
            positions[index * 3 + 1] = node.required("y").toFloat()
            positions[index * 3 + 2] = node.required("z").toFloat()
        }
        val objectPid = objectData.attribute("pid")
        val objectIndex = objectData.attribute("pindex")?.toInt() ?: 0
        val triangles = mesh.child("triangles")?.children("triangle").orEmpty().map { node ->
            val first = node.attribute("p1")?.toInt() ?: objectIndex
            val vertices = IntArray(3) { node.required(vertexAttributes[it]).toInt() }
            ThreeMFTriangle(vertices, intArrayOf(first, node.attribute("p2")?.toInt() ?: first,
                node.attribute("p3")?.toInt() ?: first), node.attribute("pid") ?: objectPid)
        }.toTypedArray()
        val meshData = ThreeMFMeshData(positions, triangles)
        for (extension in extensions) {
            val prefix = model.root.lookupPrefix(extension.ns) ?: continue
            extension.apply(model.xml, prefix, meshData)
        }
        val vertices = meshData.vertices
        require(vertices.size % 3 == 0) { "ThreeMFLoader: Invalid vertex data." }
        for (triangle in meshData.triangles) {
            require(triangle.vertex.size == 3 && triangle.property.size == 3 &&
                triangle.vertex.all { it in 0 until vertices.size / 3 }) { "ThreeMFLoader: Invalid vertex reference." }
        }
        for ((pid, faces) in meshData.triangles.groupBy { it.pid }) {
            val resource = model.resources[pid]
            val meshes = when (resource?.name) {
                "basematerials" -> {
                    val bases = resource.children("base")
                    faces.groupBy { it.property[0] }.map { (index, subset) ->
                        Mesh(expandGeometry(vertices, subset), buildBasematerial(path, model, pid!!, index, bases[index]))
                    }
                }
                "colorgroup" -> {
                    val colors = resource.children("color").map { color(it.required("color")) }
                    val geometry = expandGeometry(vertices, faces, "color", 3) { values, offset, index ->
                        val tint = colors[index]
                        values[offset] = tint.r.toFloat()
                        values[offset + 1] = tint.g.toFloat()
                        values[offset + 2] = tint.b.toFloat()
                    }
                    listOf(Mesh(geometry, MeshPhongMaterial().apply { vertexColors = true; flatShading = true }))
                }
                "texture2dgroup" -> {
                    val uv = resource.children("tex2coord").map { it.required("u").toFloat() to it.required("v").toFloat() }
                    val geometry = expandGeometry(vertices, faces, "uv", 2) { values, offset, index ->
                        values[offset] = uv[index].first
                        values[offset + 1] = uv[index].second
                    }
                    listOf(Mesh(geometry, MeshPhongMaterial().apply {
                        map = buildTexture(path, model, resource.required("texid"))
                        flatShading = true
                    }))
                }
                else -> if (pid == null) {
                    val indices = IntArray(faces.size * 3) { faces[it / 3].vertex[it % 3] }
                    val geometry = BufferGeometry().setAttribute("position", Float32BufferAttribute(vertices, 3)).setIndex(indices)
                    geometry.computeVertexNormals()
                    listOf(Mesh(geometry, defaultMaterial(flat = true)))
                } else {
                    Logger.e(tag = tag) { "ThreeMFLoader: Unsupported resource type." }
                    emptyList()
                }
            }
            for (part in meshes) {
                part.name = group.name
                group.add(part)
            }
        }

        mesh.children().firstOrNull { it.namespace == beamLattice && it.name == "beamlattice" }?.let {
            buildLatticeMesh(vertices, it, group)
        }
    }

    private fun expandGeometry(
        source: FloatArray,
        faces: List<ThreeMFTriangle>,
        attribute: String = "",
        itemSize: Int = 0,
        write: ((FloatArray, Int, Int) -> Unit)? = null,
    ): BufferGeometry {
        val positions = FloatArray(faces.size * 9)
        val values = FloatArray(faces.size * 3 * itemSize)
        faces.forEachIndexed { index, triangle ->
            for (corner in 0..2) {
                val point = index * 3 + corner
                val start = triangle.vertex[corner] * 3
                source.copyInto(positions, point * 3, start, start + 3)
                write?.invoke(values, point * itemSize, triangle.property[corner])
            }
        }
        val geometry = BufferGeometry().setAttribute("position", Float32BufferAttribute(positions, 3))
        if (write != null) geometry.setAttribute(attribute, Float32BufferAttribute(values, itemSize))
        geometry.computeVertexNormals()
        return geometry
    }

    private fun buildBasematerial(path: String, model: Model, pid: String, index: Int, base: ThreeMFXmlElement): Material =
        materials.getOrPut(Triple(path, pid, index)) {
            val display = base.attribute("displaypropertiesid")?.let { model.resources[it] }
            val metallic = display?.takeIf { it.name == "pbmetallicdisplayproperties" }?.children()?.getOrNull(index)
            val value = base.required("displaycolor")
            val tint = color(value)
            val material = if (metallic == null) MeshPhongMaterial(tint).apply { flatShading = true }
            else MeshStandardMaterial(tint).apply {
                flatShading = true
                roughness = metallic.required("roughness").toDouble()
                metalness = metallic.required("metallicness").toDouble()
            }
            if (value.length == 9) material.opacity = value.takeLast(2).toInt(16) / 255.0
            material
        }

    private fun buildTexture(path: String, model: Model, id: String): Texture? {
        val source = model.resources[id]?.takeIf { it.name == "texture2d" } ?: return null
        return textures.getOrPut(path to id) {
            val name = resolve(path, source.required("path"))
            ImageTextureDecoder.decode(archive.read(name), source.required("contenttype")).apply {
                wrapS = wrapping(source.attribute("tilestyleu"))
                wrapT = wrapping(source.attribute("tilestylev"))
                when (source.attribute("filter")) {
                    "linear" -> {
                        minFilter = TextureFilter.Linear
                        magFilter = TextureFilter.Linear
                        generateMipmaps = false
                    }
                    "nearest" -> {
                        minFilter = TextureFilter.Nearest
                        magFilter = TextureFilter.Nearest
                        generateMipmaps = false
                    }
                    else -> {
                        minFilter = TextureFilter.LinearMipmapLinear
                        magFilter = TextureFilter.Linear
                        generateMipmaps = true
                    }
                }
            }
        }
    }

    private class Beam(val a: Int, val b: Int, val radius: Double)

    private fun buildLatticeMesh(positions: FloatArray, lattice: ThreeMFXmlElement, group: Group) {
        if (lattice.attribute("clippingmode") != null || lattice.attribute("clipping") != null) {
            Logger.w(tag = tag) { "ThreeMFLoader: Beam lattice clipping is not supported. The lattice is rendered unclipped." }
        }
        val radius = lattice.required("radius").toDouble()
        val minimum = lattice.attribute("minlength")?.toDouble() ?: 0.0
        val openEnded = lattice.attribute("cap") != "butt"
        val ballRadius = lattice.attribute(beamBalls, "ballradius")?.toDouble() ?: radius
        val ballsAtAllVertices = lattice.attribute(beamBalls, "ballmode") == "all"
        val buckets = linkedMapOf<Double, MutableList<Beam>>()
        val spheres = linkedMapOf<Int, Double>()
        val a = Vector3()
        val b = Vector3()

        fun point(target: Vector3, index: Int): Vector3 {
            require(index in 0 until positions.size / 3) { "ThreeMFLoader: Invalid lattice vertex reference." }
            val offset = index * 3
            return target.set(positions[offset].toDouble(), positions[offset + 1].toDouble(), positions[offset + 2].toDouble())
        }

        fun sphere(index: Int, size: Double) {
            spheres[index] = maxOf(size, spheres[index] ?: 0.0)
        }

        for (beam in lattice.child("beams")?.children("beam").orEmpty()) {
            val v1 = beam.required("v1").toInt()
            val v2 = beam.required("v2").toInt()
            val length = point(a, v1).distanceTo(point(b, v2))
            if (length == 0.0 || length < minimum) continue
            val r1 = beam.attribute("r1")?.toDouble() ?: radius
            val r2 = beam.attribute("r2")?.toDouble() ?: r1
            require(r1 > 0 && r2 > 0) { "ThreeMFLoader: Invalid lattice beam radius." }
            buckets.getOrPut(r2 / r1) { mutableListOf() }.add(Beam(v1, v2, r1))
            if (openEnded) {
                sphere(v1, r1)
                sphere(v2, r2)
            }
            if (ballsAtAllVertices) {
                sphere(v1, ballRadius)
                sphere(v2, ballRadius)
            }
        }
        val balls = lattice.children().firstOrNull { it.namespace == beamBalls && it.name == "balls" }
        for (ball in balls?.children("ball").orEmpty()) {
            sphere(ball.required("vindex").toInt(), ball.attribute("r")?.toDouble() ?: ballRadius)
        }

        val dummy = Object3D()
        val up = Vector3(0.0, 1.0, 0.0)
        val direction = Vector3()
        val material = defaultMaterial()
        for ((ratio, beams) in buckets) {
            val instances = InstancedMesh(CylinderGeometry(ratio, 1.0, 1.0, 8, 1, openEnded), material, beams.size)
            instances.name = group.name
            beams.forEachIndexed { index, beam ->
                point(a, beam.a)
                point(b, beam.b)
                direction.subVectors(b, a)
                val length = direction.length()
                dummy.position.addVectors(a, b).multiplyScalar(0.5)
                dummy.quaternion.setFromUnitVectors(up, direction.divideScalar(length))
                dummy.scale.set(beam.radius, length, beam.radius)
                dummy.updateMatrix()
                instances.setMatrixAt(index, dummy.matrix)
            }
            group.add(instances)
        }
        if (spheres.isNotEmpty()) {
            val instances = InstancedMesh(SphereGeometry(1.0, 8, 6), material, spheres.size)
            instances.name = group.name
            dummy.quaternion.set(0.0, 0.0, 0.0, 1.0)
            spheres.entries.forEachIndexed { index, (vertex, size) ->
                point(dummy.position, vertex)
                dummy.scale.setScalar(size)
                dummy.updateMatrix()
                instances.setMatrixAt(index, dummy.matrix)
            }
            group.add(instances)
        }
    }

    private companion object {
        const val tag = "engine:loaders:3mf/loaders/threemf/ThreeMFLoader"
        const val production = "http://schemas.microsoft.com/3dmanufacturing/production/2015/06"
        const val beamLattice = "http://schemas.microsoft.com/3dmanufacturing/beamlattice/2017/02"
        const val beamBalls = "http://schemas.microsoft.com/3dmanufacturing/beamlattice/balls/2020/07"
        val whitespace = Regex("\\s+")
        val vertexAttributes = arrayOf("v1", "v2", "v3")

        fun ThreeMFXmlElement.required(name: String): String =
            requireNotNull(attribute(name)) { "ThreeMFLoader: Missing '$name' on ${this.name}." }

        fun defaultMaterial(flat: Boolean = false) = MeshPhongMaterial(Color(0xffffff)).apply {
            flatShading = flat
        }

        fun color(value: String): Color = Color(value.substring(1, 7).toInt(16))

        fun wrapping(value: String?): Wrapping = when (value) {
            "mirror" -> Wrapping.MirroredRepeat
            "none", "clamp" -> Wrapping.ClampToEdge
            else -> Wrapping.Repeat
        }

        fun resolve(part: String, target: String): String {
            val path = if (target.startsWith('/')) target else part.substringBeforeLast('/', "") + "/" + target
            val segments = mutableListOf<String>()
            for (segment in path.split('/')) when (segment) {
                "", "." -> Unit
                ".." -> require(segments.removeLastOrNull() != null) { "ThreeMFLoader: Invalid package path '$target'." }
                else -> segments.add(segment)
            }
            return segments.joinToString("/")
        }
    }
}
