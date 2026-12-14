package com.aitorgf.threekt.modifiers

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.math.Vector3
import kotlin.js.JsExport
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong

/**
 * Applies Loop subdivision to triangle geometry. Positions are welded for smoothing, and UV seams
 * are retained by a separate face-varying topology. Threekt supports positions, normals and UVs.
 */
@JsExport
class LoopSubdivision {
    private data class EdgeKey(val low: Int, val high: Int)
    private class Edge(val opposites: MutableList<Int> = mutableListOf(), var vertex: Int = -1)
    private class Topology(val vertices: List<Vector3>, val faces: IntArray)

    /**
     * Returns a subdivided copy. Stops before a pass would exceed [maxTriangles]. With [flatOnly],
     * each triangle is split without moving its vertices. [preserveEdges] keeps open borders fixed.
     */
    fun modify(
        geometry: BufferGeometry,
        iterations: Int = 1,
        uvSmooth: Boolean = false,
        preserveEdges: Boolean = false,
        flatOnly: Boolean = false,
        maxTriangles: Int = 25_000,
    ): BufferGeometry {
        require(iterations >= 0 && maxTriangles > 0)
        val position = requireNotNull(geometry.getAttribute("position"))
        val index = geometry.getIndex()
        val faceVertices = IntArray(index?.count ?: position.count) { index?.getX(it)?.toInt() ?: it }
        require(faceVertices.size % 3 == 0) { "LoopSubdivision requires triangles." }
        if (iterations == 0 || faceVertices.size / 3 > maxTriangles / 4) return geometry.clone()

        val positions = weld(faceVertices) { i, _ -> Vector3(position.getX(i), position.getY(i), position.getZ(i)) }
        val uv = geometry.getAttribute("uv")?.let { attribute ->
            weld(faceVertices) { i, corner -> Vector3(attribute.getX(i), attribute.getY(i), positions.faces[corner].toDouble()) }
        }
        var shape = positions
        var coordinates = uv
        repeat(iterations) {
            if (shape.faces.size / 3 > maxTriangles / 4) return createGeometry(shape, coordinates)
            shape = subdivide(shape, preserveEdges, flatOnly)
            coordinates = coordinates?.let { subdivide(it, preserveEdges, flatOnly || !uvSmooth) }
        }
        return createGeometry(shape, coordinates)
    }

    private fun weld(faces: IntArray, read: (Int, Int) -> Vector3): Topology {
        val lookup = mutableMapOf<Triple<Long, Long, Long>, Int>()
        val vertices = mutableListOf<Vector3>()
        val indices = IntArray(faces.size) { corner ->
            val value = read(faces[corner], corner)
            val key = Triple(quantize(value.x), quantize(value.y), quantize(value.z))
            lookup.getOrPut(key) {
                vertices.add(value)
                vertices.lastIndex
            }
        }
        return Topology(vertices, indices)
    }

    private fun quantize(value: Double) = (value * 1e6).roundToLong()

    private fun subdivide(topology: Topology, preserveEdges: Boolean, flatOnly: Boolean): Topology {
        val vertices = topology.vertices
        val faces = topology.faces
        val edges = linkedMapOf<EdgeKey, Edge>()
        val neighbors = List(vertices.size) { mutableSetOf<Int>() }
        val boundary = List(vertices.size) { mutableSetOf<Int>() }

        fun collect(a: Int, b: Int, opposite: Int) {
            if (a == b) return
            neighbors[a].add(b)
            neighbors[b].add(a)
            edges.getOrPut(edgeKey(a, b)) { Edge() }.opposites.add(opposite)
        }
        for (i in faces.indices step 3) {
            val a = faces[i]
            val b = faces[i + 1]
            val c = faces[i + 2]
            collect(a, b, c)
            collect(b, c, a)
            collect(c, a, b)
        }
        for ((key, edge) in edges) if (edge.opposites.size != 2) {
            boundary[key.low].add(key.high)
            boundary[key.high].add(key.low)
        }

        val output = vertices.mapIndexed { i, point ->
            val border = boundary[i]
            val adjacent = neighbors[i]
            when {
                flatOnly || adjacent.size < 2 -> point.copy()
                border.isNotEmpty() -> {
                    if (preserveEdges || border.size != 2) point.copy()
                    else point.copy().multiplyScalar(0.75).also { value ->
                        for (neighbor in border) value.addScaledVector(vertices[neighbor], 0.125)
                    }
                }
                else -> {
                    val n = adjacent.size
                    val c = 0.375 + 0.25 * cos(2 * PI / n)
                    val beta = (0.625 - c * c) / n
                    point.copy().multiplyScalar(1 - n * beta).also { value ->
                        for (neighbor in adjacent) value.addScaledVector(vertices[neighbor], beta)
                    }
                }
            }
        }.toMutableList()

        for ((key, edge) in edges) {
            val point = vertices[key.low].copy().add(vertices[key.high])
            if (flatOnly || edge.opposites.size != 2) point.multiplyScalar(0.5)
            else {
                point.multiplyScalar(0.375)
                for (vertex in edge.opposites) point.addScaledVector(vertices[vertex], 0.125)
            }
            edge.vertex = output.size
            output.add(point)
        }

        val triangles = IntArray(faces.size * 4)
        for (i in faces.indices step 3) {
            val a = faces[i]
            val b = faces[i + 1]
            val c = faces[i + 2]
            val ab = edges[edgeKey(a, b)]?.vertex ?: a
            val bc = edges[edgeKey(b, c)]?.vertex ?: b
            val ca = edges[edgeKey(c, a)]?.vertex ?: c
            intArrayOf(a, ab, ca, b, bc, ab, c, ca, bc, ab, bc, ca).copyInto(triangles, i * 4)
        }
        return Topology(output, triangles)
    }

    private fun edgeKey(a: Int, b: Int) = EdgeKey(minOf(a, b), maxOf(a, b))

    private fun createGeometry(shape: Topology, uv: Topology?): BufferGeometry {
        val normals = List(shape.vertices.size) { Vector3() }
        val scratch = Vector3()
        val edge = Vector3()
        for (index in shape.faces.indices step 3) {
            val a = shape.faces[index]
            val b = shape.faces[index + 1]
            val c = shape.faces[index + 2]
            scratch.subVectors(shape.vertices[b], shape.vertices[a])
                .cross(edge.subVectors(shape.vertices[c], shape.vertices[a]))
            normals[a].add(scratch)
            normals[b].add(scratch)
            normals[c].add(scratch)
        }
        for (normal in normals) normal.normalize()

        val positions = FloatArray(shape.faces.size * 3)
        val packedNormals = FloatArray(positions.size)
        val coordinates = uv?.let { FloatArray(shape.faces.size * 2) }
        shape.faces.forEachIndexed { index, vertex ->
            val location = shape.vertices[vertex]
            positions[index * 3] = location.x.toFloat()
            positions[index * 3 + 1] = location.y.toFloat()
            positions[index * 3 + 2] = location.z.toFloat()
            val normal = normals[vertex]
            packedNormals[index * 3] = normal.x.toFloat()
            packedNormals[index * 3 + 1] = normal.y.toFloat()
            packedNormals[index * 3 + 2] = normal.z.toFloat()
            if (coordinates != null && uv != null) {
                val point = uv.vertices[uv.faces[index]]
                coordinates[index * 2] = point.x.toFloat()
                coordinates[index * 2 + 1] = point.y.toFloat()
            }
        }
        return BufferGeometry().apply {
            setAttribute("position", Float32BufferAttribute(positions, 3))
            setAttribute("normal", Float32BufferAttribute(packedNormals, 3))
            coordinates?.let { setAttribute("uv", Float32BufferAttribute(it, 2)) }
        }
    }
}
