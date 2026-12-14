package com.aitorgf.threekt.render.gl.webgl

import com.aitorgf.threekt.core.DispatchedEvent
import com.aitorgf.threekt.core.Uniform
import com.aitorgf.threekt.core.UniformsGroup
import com.aitorgf.threekt.math.*

/** Packs and uploads shared shader uniform buffers using GLSL's std140 layout. */
internal class WebGLUniformsGroups(private val gl: GLContext) {
    private class Buffer(val handle: Any, val dispose: (DispatchedEvent) -> Unit, var size: Int = 0, var frame: Int = -1)
    private class Entry(val uniform: Uniform, val offset: Int)

    private val buffers = mutableMapOf<UniformsGroup, Buffer>()
    private val limit by lazy { gl.getParameterInt(GL.MAX_UNIFORM_BUFFER_BINDINGS) }
    private var frame = 0

    fun beginRender() { frame++ }

    fun bind(program: WebGLProgram, groups: Array<UniformsGroup>) {
        if (groups.isEmpty()) return
        var binding = 0
        for (group in groups) {
            val block = program.getUniformBlockIndex(group.name)
            if (block < 0) continue
            require(binding < limit) { "WebGLUniformsGroups: Too many active uniform blocks." }
            val buffer = buffers[group] ?: createBuffer(group)
            if (buffer.frame != frame) updateBuffer(group, buffer)
            gl.uniformBlockBinding(program.handle, block, binding)
            gl.bindBufferBase(GL.UNIFORM_BUFFER, binding, buffer.handle)
            binding++
        }
    }

    private fun createBuffer(group: UniformsGroup): Buffer {
        val handle = gl.createBuffer()
        val listener: (DispatchedEvent) -> Unit = { remove(group) }
        group.addEventListener("dispose", listener)
        return Buffer(handle, listener).also { buffers[group] = it }
    }

    private fun updateBuffer(group: UniformsGroup, buffer: Buffer) {
        var offset = 0
        val entries = mutableListOf<Entry>()
        for (index in 0 until group.size) {
            val values = group.getUniforms(index)
            val array = group.isArray(index)
            val first = values.first().value
            val elements = size(first)
            val alignment = if (array || elements >= 3) 4 else elements
            val stride = if (array) align(elements, 4) else elements
            offset = align(offset, alignment)
            for (uniform in values) {
                require(uniform.value::class == first::class) { "WebGLUniformsGroups: Mixed types in a uniform array." }
                entries.add(Entry(uniform, offset))
                offset += stride
            }
        }
        val packed = FloatArray(align(offset, 4))
        for (entry in entries) write(packed, entry.offset, entry.uniform.value)
        gl.bindBuffer(GL.UNIFORM_BUFFER, buffer.handle)
        if (buffer.size != packed.size) {
            gl.bufferFloatData(GL.UNIFORM_BUFFER, packed, WebGLUtils.convert(group.usage))
            buffer.size = packed.size
        } else {
            gl.bufferFloatSubData(GL.UNIFORM_BUFFER, 0, packed, 0, packed.size)
        }
        buffer.frame = frame
    }

    private fun align(offset: Int, alignment: Int) = ((offset + alignment - 1) / alignment) * alignment

    private fun size(value: Any): Int = when (value) {
        is Number, is Boolean -> 1
        is Vector2 -> 2
        is Vector3, is Color -> 3
        is Vector4, is Quaternion -> 4
        is Matrix3 -> 12
        is Matrix4 -> 16
        else -> throw IllegalArgumentException("WebGLUniformsGroups: Unsupported value in a uniform block.")
    }

    private fun write(target: FloatArray, offset: Int, value: Any) {
        val components = when (value) {
            is Boolean -> {
                target[offset] = Float.fromBits(if (value) 1 else 0)
                return
            }
            is Number -> doubleArrayOf(value.toDouble())
            is Vector2 -> doubleArrayOf(value.x, value.y)
            is Vector3 -> doubleArrayOf(value.x, value.y, value.z)
            is Color -> doubleArrayOf(value.r, value.g, value.b)
            is Vector4 -> doubleArrayOf(value.x, value.y, value.z, value.w)
            is Quaternion -> doubleArrayOf(value.x, value.y, value.z, value.w)
            is Matrix3 -> {
                for (column in 0..2) for (row in 0..2) {
                    target[offset + column * 4 + row] = value.elements[column * 3 + row].toFloat()
                }
                return
            }
            is Matrix4 -> value.elements
            else -> error("WebGLUniformsGroups: Unsupported value in a uniform block.")
        }
        for (index in components.indices) target[offset + index] = components[index].toFloat()
    }

    private fun remove(group: UniformsGroup) {
        buffers.remove(group)?.let {
            group.removeEventListener("dispose", it.dispose)
            gl.deleteBuffer(it.handle)
        }
    }

    fun dispose() {
        for (group in buffers.keys.toList()) remove(group)
    }
}
