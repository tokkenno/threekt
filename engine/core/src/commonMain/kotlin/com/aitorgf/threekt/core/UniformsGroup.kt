package com.aitorgf.threekt.core

import kotlin.js.JsExport

/**
 * An ordered uniform block shared by shader materials. Entries must follow the order and types in
 * the shader's `std140` declaration. Threekt uses [addArray] for an array inside the block.
 */
@JsExport
class UniformsGroup : EventDispatcher() {
    var name = ""
    var usage = Usage.StaticDraw

    private val entries = mutableListOf<Array<Uniform>>()
    private val arrayEntries = mutableListOf<Boolean>()

    /** Adds a single uniform and returns this group. */
    fun add(uniform: Uniform): UniformsGroup = apply {
        entries.add(arrayOf(uniform))
        arrayEntries.add(false)
    }

    /** Adds an array of uniforms and returns this group. All entries must have the same type. */
    fun addArray(uniforms: Array<Uniform>): UniformsGroup = apply {
        require(uniforms.isNotEmpty())
        entries.add(uniforms.copyOf())
        arrayEntries.add(true)
    }

    /** Returns the uniforms at [index] in order. The returned array is a snapshot. */
    fun getUniforms(index: Int): Array<Uniform> = entries[index].copyOf()

    /** Returns whether the entry at [index] represents a GLSL array. */
    fun isArray(index: Int): Boolean = arrayEntries[index]

    val size: Int get() = entries.size

    /** Releases cached GPU buffers for this group. */
    fun dispose() = dispatchEvent("dispose")
}
