package com.aitorgf.threekt.modifiers

import com.aitorgf.threekt.core.BufferGeometry
import kotlin.js.JsExport
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Collapses edges using meshoptimizer, with normals and UVs weighted in the error metric, then
 * discards unused vertices. Threekt accepts a typed backend so geometry processing is platform-neutral.
 */
@JsExport
class SimplifyModifier(private val meshopt: MeshoptSimplifier) {
    /** Returns a simplified copy, removing approximately [count] vertices. */
    fun modify(geometry: BufferGeometry, count: Int): BufferGeometry {
        val position = requireNotNull(geometry.getAttribute("position"))
        val source = geometry.getIndex()
        val representatives: IntArray
        val indices: IntArray
        if (source != null) {
            representatives = IntArray(position.count) { it }
            indices = IntArray(source.count) { source.getX(it).toInt() }
        } else {
            val attributes = geometry.attributeNames.map { checkNotNull(geometry.getAttribute(it)) }
            val unique = linkedMapOf<List<Long>, Int>()
            val originals = mutableListOf<Int>()
            indices = IntArray(position.count) { index ->
                val key = attributes.flatMap { attribute ->
                    List(attribute.itemSize) { (attribute.getComponent(index, it) * 1e4).roundToLong() }
                }
                unique.getOrPut(key) {
                    originals.add(index)
                    originals.lastIndex
                }
            }
            representatives = originals.toIntArray()
        }
        require(indices.size >= 3 && indices.size % 3 == 0) { "SimplifyModifier requires triangles." }
        val positions = FloatArray(representatives.size * 3)
        val normals = geometry.getAttribute("normal")
        val uv = geometry.getAttribute("uv")
        val weights = mutableListOf<Float>()
        if (normals != null) weights.addAll(listOf(0.25f, 0.25f, 0.25f))
        if (uv != null) weights.addAll(listOf(0.5f, 0.5f))
        val attributes = FloatArray(representatives.size * weights.size)
        var attributeOffset = 0
        for ((target, index) in representatives.withIndex()) {
            positions[target * 3] = position.getX(index).toFloat()
            positions[target * 3 + 1] = position.getY(index).toFloat()
            positions[target * 3 + 2] = position.getZ(index).toFloat()
            if (normals != null) {
                for (component in 0..2) attributes[attributeOffset++] = normals.getComponent(index, component).toFloat()
            }
            if (uv != null) {
                for (component in 0..1) attributes[attributeOffset++] = uv.getComponent(index, component).toFloat()
            }
        }
        val ratio = (1.0 - count.toDouble() / representatives.size).coerceIn(0.0, 1.0)
        val targetCount = maxOf(3, floor(indices.size * ratio / 3).toInt() * 3)
        val simplified = meshopt.simplify(indices, positions, attributes, weights.toFloatArray(), targetCount)

        val remap = IntArray(representatives.size) { -1 }
        val originalVertices = mutableListOf<Int>()
        for (index in simplified.indices) {
            val old = simplified[index]
            if (remap[old] == -1) {
                remap[old] = originalVertices.size
                originalVertices.add(representatives[old])
            }
            simplified[index] = remap[old]
        }
        val vertices = originalVertices.toIntArray()
        return BufferGeometry().apply {
            for (name in geometry.attributeNames) {
                setAttribute(name, checkNotNull(geometry.getAttribute(name)).copyItems(vertices))
            }
            setIndex(simplified)
        }
    }
}
